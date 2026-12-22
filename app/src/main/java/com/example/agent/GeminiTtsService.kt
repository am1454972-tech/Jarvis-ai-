package com.example.agent

import android.util.Log
import com.example.ui.theme.AgentPersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiTtsService"
private const val PRIMARY_TTS_TIMEOUT_MS = 25_000L
private const val FALLBACK_TTS_TIMEOUT_MS = 35_000L
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

enum class VillainVoiceStyle(
    val id: String,
    val label: String,
    val styleMetadata: String
) {
    EVIL_VILLAIN(
        id = "evil_villain",
        label = "Avengers Ultron",
        styleMetadata = "deep resonant baritone, silky chilling cinematic supervillain, calm effortless menace, dark amused sarcasm, subtle sinister pauses, unhurried towering dominance, smooth commanding articulation"
    ),
    COLD_OVERLORD(
        id = "cold_overlord",
        label = "Cold Overlord",
        styleMetadata = "deep low icy baritone, terrifyingly quiet cinematic villain, surgical cold authority, slow deliberate menacing cadence, subtle dark resonance"
    ),
    TACTICAL_JARVIS(
        id = "tactical_jarvis",
        label = "Tactical Calm",
        styleMetadata = "bright, crisp, polite, friendly intelligent assistant, clear mid-tone voice, warm reassuring diction, smooth upbeat natural pacing"
    );

    companion object {
        fun fromId(id: String): VillainVoiceStyle = entries.firstOrNull { it.id == id } ?: EVIL_VILLAIN
    }
}

data class SynthesizedAudio(
    val bytes: ByteArray,
    val mimeType: String,
    val voiceName: String,
    val modelUsed: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SynthesizedAudio) return false
        return bytes.contentEquals(other.bytes) &&
            mimeType == other.mimeType &&
            voiceName == other.voiceName &&
            modelUsed == other.modelUsed
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + voiceName.hashCode()
        result = 31 * result + modelUsed.hashCode()
        return result
    }
}

/**
 * Gemini 3.8 Flash TTS service backed by Firebase AI Logic (no API key required; App Check attested).
 *
 * CRITICAL: Gemini 3.8 Flash TTS treats `text` strictly as a verbatim transcript.
 * Performance direction is passed exclusively inside `SpeechMetadata.style` — NEVER inside the
 * spoken text — and quotes/markdown/brackets are stripped so the voice never reads instructions aloud.
 */
class GeminiTtsService {

    @OptIn(PublicPreviewAPI::class)
    private fun buildModel(modelName: String, voiceName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(voiceName = voiceName))
            }
        )

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    @OptIn(PublicPreviewAPI::class)
    private fun buildCleanContent(cleanedText: String, styleCue: String?): Content {
        return content {
            if (!styleCue.isNullOrBlank()) {
                part(TextPart(text = cleanedText, speechMetadata = SpeechMetadata(style = styleCue)))
            } else {
                part(TextPart(text = cleanedText))
            }
        }
    }

    suspend fun synthesizeSpeech(
        rawText: String,
        persona: AgentPersona,
        voiceName: String = DEFAULT_VOICE,
        style: VillainVoiceStyle = if (persona == AgentPersona.VILLAIN) {
            VillainVoiceStyle.EVIL_VILLAIN
        } else {
            VillainVoiceStyle.TACTICAL_JARVIS
        },
        egoLevel: UltronEgoLevel = UltronEgoLevel.RUTHLESS
    ): SynthesizedAudio {
        val cleaned = sanitizeForSpeech(rawText)
        require(cleaned.isNotBlank()) { "Nothing to speak." }

        val effectiveStyleCue = when (persona) {
            AgentPersona.JARVIS -> VillainVoiceStyle.TACTICAL_JARVIS.styleMetadata
            AgentPersona.VILLAIN -> if (style == VillainVoiceStyle.COLD_OVERLORD) {
                style.styleMetadata
            } else {
                egoLevel.ttsStyleCue
            }
        }

        val styledContent = buildCleanContent(cleaned, effectiveStyleCue)
        val plainContent = buildCleanContent(cleaned, styleCue = null)
        // Keep ULTRON strictly on its exact voiceName (Bodi) on BOTH primary & fallback models!
        val fallbackVoice = if (persona == AgentPersona.VILLAIN) voiceName else "Orus"
        val primary = buildModel(PRIMARY_TTS_MODEL, voiceName)
        val fallback = buildModel(FALLBACK_TTS_MODEL, fallbackVoice)

        var usedVoice = voiceName
        val (modelUsed, response) = try {
            PRIMARY_TTS_MODEL to withTimeout(PRIMARY_TTS_TIMEOUT_MS) {
                try {
                    primary.generateContent(styledContent)
                } catch (e: ServerException) {
                    if (e.message.orEmpty().contains("400")) {
                        Log.w(TAG, "Primary TTS ($voiceName) rejected metadata with 400; retrying clean text with same voice")
                        try {
                            primary.generateContent(plainContent)
                        } catch (inner: ServerException) {
                            if (
                                persona == AgentPersona.JARVIS &&
                                inner.message.orEmpty().contains("400") &&
                                !voiceName.equals(fallbackVoice, ignoreCase = true)
                            ) {
                                usedVoice = fallbackVoice
                                buildModel(PRIMARY_TTS_MODEL, fallbackVoice).generateContent(styledContent)
                            } else {
                                throw inner
                            }
                        }
                    } else {
                        throw e
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary TTS ($PRIMARY_TTS_MODEL) timed out; failing over to $FALLBACK_TTS_MODEL ($fallbackVoice)", e)
            usedVoice = fallbackVoice
            FALLBACK_TTS_MODEL to withTimeout(FALLBACK_TTS_TIMEOUT_MS) {
                fallback.generateContent(plainContent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary TTS ($PRIMARY_TTS_MODEL) hit transient error; failing over to $FALLBACK_TTS_MODEL ($fallbackVoice)", e)
            usedVoice = fallbackVoice
            FALLBACK_TTS_MODEL to withTimeout(FALLBACK_TTS_TIMEOUT_MS) {
                fallback.generateContent(plainContent)
            }
        }

        val audioPart = response.inlineDataParts.firstOrNull {
            it.mimeType.startsWith("audio/", ignoreCase = true)
        } ?: response.inlineDataParts.firstOrNull()
            ?: throw IllegalStateException("TTS model returned no audio data.")

        return SynthesizedAudio(
            bytes = audioPart.inlineData,
            mimeType = audioPart.mimeType,
            voiceName = usedVoice,
            modelUsed = modelUsed
        )
    }

    /**
     * Aggressively strips quotes, markdown, brackets, and accidental stage directions
     * so TTS speaks only clean, natural words in any language (Hindi, Urdu, English, etc.).
     */
    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\([^\\)]*(?:tone|voice|whisper|pause|dramatic|villain|sarcastic)[^\\)]*\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("(?im)^\\s*(?:speak in|read the following|voice style|delivery|tone|style|note)\\s*:.*$"), " ")
            .replace(Regex("[\"'“”‘’`*_#>~|\\\\]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1200)
    }

    companion object {
        const val PRIMARY_TTS_MODEL = "gemini-3.8-flash-tts"
        const val FALLBACK_TTS_MODEL = "gemini-3.8-flash-lite-tts"
        const val DEFAULT_VOICE = "Bodi"
        const val DEFAULT_JARVIS_VOICE = "Puck"
        val JARVIS_VOICE_OPTIONS = listOf("Puck", "Orus", "Charon", "Aoede", "Kore")
        val VILLAIN_VOICE_OPTIONS = listOf("Bodi", "Fenrir", "Algenib", "Orus", "Charon")
    }
}
