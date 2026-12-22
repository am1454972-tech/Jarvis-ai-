package com.example.agent

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "GeminiAudioPlayer"

/**
 * Plays synthesized Gemini TTS audio bytes loudly and completely over the device speaker
 * (USAGE_MEDIA + AudioFocus), supporting both:
 *  - WAV containers (`audio/wav` with RIFF header), and
 *  - raw headerless 16-bit signed LE mono PCM (`audio/l16;rate=24000`).
 */
class GeminiAudioPlayer(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var tempFile: File? = null

    @Volatile
    private var stopRequested = false

    private fun requestSpeechFocus() {
        try {
            // Ensure speaker isn't stuck in call/communication routing from an earlier session
            if (audioManager.mode != AudioManager.MODE_NORMAL) {
                audioManager.mode = AudioManager.MODE_NORMAL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio focus request warning: ${e.localizedMessage}")
        }
    }

    private fun abandonSpeechFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            }
        } catch (_: Exception) {
        }
    }

    suspend fun play(audio: SynthesizedAudio, onFinished: () -> Unit) {
        stop()
        stopRequested = false
        requestSpeechFocus()

        try {
            val isWav = audio.mimeType.contains("wav", ignoreCase = true) || isRiffHeader(audio.bytes)
            if (isWav) {
                playWavViaMediaPlayer(audio.bytes, onFinished)
            } else {
                val sampleRate = parseSampleRate(audio.mimeType) ?: 24_000
                playPcmViaAudioTrack(audio.bytes, sampleRate, onFinished)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Audio playback failed (mime=${audio.mimeType}, size=${audio.bytes.size})", e)
            stop()
            onFinished()
            throw e
        }
    }

    private suspend fun playWavViaMediaPlayer(bytes: ByteArray, onFinished: () -> Unit) {
        val file = withContext(Dispatchers.IO) {
            File.createTempFile("bodi_tts_", ".wav", context.cacheDir).apply {
                writeBytes(bytes)
            }
        }
        tempFile = file

        withContext(Dispatchers.Main) {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    onFinished()
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    stop()
                    onFinished()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = player
        }
    }

    private suspend fun playPcmViaAudioTrack(
        pcmBytes: ByteArray,
        sampleRate: Int,
        onFinished: () -> Unit
    ) = withContext(Dispatchers.IO) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val totalFrames = (pcmBytes.size / 2).coerceAtLeast(1)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, minOf(pcmBytes.size, 65536)))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        var offset = 0
        val chunkSize = 4096
        while (offset < pcmBytes.size && !stopRequested) {
            val len = minOf(chunkSize, pcmBytes.size - offset)
            val written = track.write(pcmBytes, offset, len)
            if (written < 0) break
            offset += written
        }

        // Wait cleanly until the entire PCM clip has finished draining out of the speaker
        val maxWaitMs = ((totalFrames.toLong() * 1000L) / sampleRate).coerceIn(500L, 60_000L) + 1_200L
        var waitedMs = 0L
        while (!stopRequested && waitedMs < maxWaitMs) {
            val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
            if (head >= totalFrames.toLong() - 64L) break
            delay(80L)
            waitedMs += 80L
        }

        stop()
        withContext(Dispatchers.Main) {
            onFinished()
        }
    }

    fun stop() {
        stopRequested = true
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }

        try {
            audioTrack?.let {
                if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            audioTrack = null
        }

        try {
            tempFile?.delete()
        } catch (_: Exception) {
        } finally {
            tempFile = null
        }
        abandonSpeechFocus()
    }

    private fun isRiffHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
    }

    private fun parseSampleRate(mimeType: String): Int? {
        val match = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE).find(mimeType)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
}
