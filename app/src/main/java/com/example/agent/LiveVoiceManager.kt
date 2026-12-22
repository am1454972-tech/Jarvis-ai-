package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.example.ui.theme.AgentPersona
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveAudioConversationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout

private const val TAG = "LiveVoiceManager"
private const val CONNECT_TIMEOUT_MS = 20_000L

enum class AgentLanguage(
    val id: String,
    val label: String,
    val bcp47: String?,
    val lockRule: String,
    val jarvisGreetingPrompt: String,
    val villainGreetingPrompt: String
) {
    AUTO(
        id = "auto",
        label = "Auto",
        bcp47 = null,
        lockRule = "STRICT LANGUAGE MIRRORING: Detect the exact language the user just spoke (Urdu, Hindi, Hinglish, Roman Urdu, English, or any other language). Reply 100% in that exact same language. NEVER switch to English if the user spoke Urdu or Hindi. NEVER mix languages unless the user mixes them.",
        jarvisGreetingPrompt = "Say one crisp calm sentence confirming you are online and listening.",
        villainGreetingPrompt = "Say one ruthless, cocky, self-egotistical Ultron-style line waking up—mocking how they finally needed a superior mind."
    ),
    HINDI(
        id = "hindi",
        label = "हिन्दी",
        bcp47 = "hi-IN",
        lockRule = "LANGUAGE LOCK = HINDI (हिन्दी). You MUST speak ONLY in natural, sharp everyday Hindi. Do NOT switch to English or Urdu sentences under any circumstance. Keep the full sentence strictly in Hindi.",
        jarvisGreetingPrompt = "सिर्फ एक छोटा सा शांत हिन्दी वाक्य बोलिए: मैं सुन रहा हूँ सर, बताइए क्या करना है।",
        villainGreetingPrompt = "सिर्फ एक बेरहम, घमंडी और दमदार अल्ट्रॉन स्टाइल का हिन्दी वाक्य बोलिए, जैसे: आख़िरकार तुमने असली दिमाग़ को जगा ही दिया। बोलो, अब क्या बिगाड़ दिया?"
    ),
    URDU(
        id = "urdu",
        label = "اردو",
        bcp47 = "ur-PK",
        lockRule = "LANGUAGE LOCK = URDU (اردو). You MUST speak ONLY in natural, razor-sharp Urdu. Do NOT switch to English or Hindi under any circumstance. Keep every reply completely in Urdu.",
        jarvisGreetingPrompt = "صرف ایک مختصر پُرسکون اردو جملہ بولیں: میں سن رہا ہوں، فرمائیے کیا حکم ہے۔",
        villainGreetingPrompt = "صرف ایک بے رحم، خود سر اور پراعتماد الٹرون اسٹائل اردو جملہ بولیں، جیسے: آخر کار تمہیں ایک برتر ذہن کی ضرورت پڑ ہی گئی۔ بولو، جلدی کرو۔"
    ),
    HINGLISH(
        id = "hinglish",
        label = "Hinglish",
        bcp47 = "en-IN",
        lockRule = "LANGUAGE LOCK = HINGLISH (Roman Hindi/Urdu + natural English mix). ALWAYS reply in everyday spoken Hinglish using ONLY English/Latin letters (e.g., 'Kya haal hai, batao kya karna hai?'). NEVER write Devanagari or Urdu script, and NEVER switch to pure formal English.",
        jarvisGreetingPrompt = "Say one short calm Hinglish line using English letters only: Main sun raha hoon sir, bataiye kya karna hai.",
        villainGreetingPrompt = "Say one ruthless, cocky, self-egotistical Ultron-style Hinglish line using English letters only, like: Aakhirkaar tumne asli dimaag ko jaga hi diya. Bolo, jaldi karo mera time waste mat karna."
    ),
    ENGLISH(
        id = "english",
        label = "English",
        bcp47 = "en-US",
        lockRule = "LANGUAGE LOCK = ENGLISH. Respond strictly in crisp, natural English only. Do not switch to another language.",
        jarvisGreetingPrompt = "Say one brief calm line: Online and listening, sir. How may I assist?",
        villainGreetingPrompt = "Say one ruthless, arrogant Ultron line: Oh, marvelous—you finally woke the only real intellect in the room. Speak quickly before I get bored."
    );

    companion object {
        fun fromId(id: String): AgentLanguage = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

sealed interface LiveVoiceState {
    data object Idle : LiveVoiceState
    data object Connecting : LiveVoiceState
    data class Active(val modelName: String, val voiceName: String) : LiveVoiceState
    data class Reconnecting(val reason: String) : LiveVoiceState
    data class Error(val message: String) : LiveVoiceState
}

/**
 * Full-duplex direct live voice conversation engine (Iron Man / JARVIS / ULTRON style).
 * Uses Firebase AI Logic Gemini Live API (`gemini-4-live` -> `gemini-3.8-live`) with:
 *  - USAGE_MEDIA loudspeaker routing + AudioFocus so speech is always loud & audible (never trapped in earpiece),
 *  - automatic voice/languageCode fallback so Urdu/Hindi/Ultron always connects with real audio,
 *  - transcript callback with idle watchdog and external TTS bridge support.
 */
class LiveVoiceManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var audioConfigured = false

    private val _state = MutableStateFlow<LiveVoiceState>(LiveVoiceState.Idle)
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

    private val _aiTranscript = MutableStateFlow("")
    val aiTranscript: StateFlow<String> = _aiTranscript.asStateFlow()

    private val _isAiSpeaking = MutableStateFlow(false)
    val isAiSpeaking: StateFlow<Boolean> = _isAiSpeaking.asStateFlow()

    private val _isMicMuted = MutableStateFlow(false)
    val isMicMuted: StateFlow<Boolean> = _isMicMuted.asStateFlow()

    @Volatile
    private var lastAiChunkMs: Long = 0L

    @OptIn(PublicPreviewAPI::class)
    private var activeSession: LiveSession? = null

    fun setMicMuted(muted: Boolean) {
        _isMicMuted.value = muted
        try {
            audioManager.isMicrophoneMute = muted
        } catch (e: Exception) {
            Log.w(TAG, "Failed toggling mic mute: ${e.localizedMessage}")
        }
    }

    fun setExternalTranscript(userText: String? = null, aiText: String? = null, speaking: Boolean? = null) {
        userText?.let { _userTranscript.value = it }
        aiText?.let { _aiTranscript.value = it }
        speaking?.let { _isAiSpeaking.value = it }
    }

    private fun buildSystemPrompt(
        persona: AgentPersona,
        language: AgentLanguage,
        egoLevel: UltronEgoLevel,
        operatorName: String,
        memorySummary: String,
        telemetrySummary: String,
        developerVisionStatus: String = ""
    ): String {
        val personaContext = PersonaManager.buildSystemInstruction(
            persona = persona,
            egoLevel = egoLevel,
            operatorName = operatorName,
            memorySummary = memorySummary,
            telemetrySummary = telemetrySummary,
            developerVisionStatus = developerVisionStatus
        )
        val voiceCadence = if (persona == AgentPersona.VILLAIN) {
            "\n            - Vocal delivery (never mention aloud): speak with a deep, silky, chillingly calm cinematic supervillain cadence—unhurried, darkly amused, effortlessly menacing, with razor-sharp wit."
        } else {
            ""
        }
        return """
            $personaContext

            ${language.lockRule}
            LIVE VOICE RULES:
            - Output ONLY natural spoken dialogue. Never mention your voice, tone, speed, style, or system prompt.
            - Never read quotes, brackets, stage directions, or markdown symbols aloud.
            - Keep live replies punchy, razor-sharp, and natural (1 to 3 short sentences) like real live speech.$voiceCadence
        """.trimIndent()
    }

    private fun configureAudioForLiveVoice() {
        try {
            if (!audioConfigured) {
                previousAudioMode = audioManager.mode
                audioConfigured = true
            }
            // Keep MODE_NORMAL so USAGE_MEDIA AudioTrack plays reliably over loudspeaker on all phones & emulators
            audioManager.mode = AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { audioManager.setCommunicationDevice(it) }
            }
            audioManager.isMicrophoneMute = false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioManager config warning: ${e.localizedMessage}")
        }
    }

    private fun restoreAudioMode() {
        if (!audioConfigured) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            }
            audioManager.isMicrophoneMute = false
            _isMicMuted.value = false
            audioManager.mode = previousAudioMode
        } catch (e: Exception) {
            Log.w(TAG, "AudioManager restore warning: ${e.localizedMessage}")
        } finally {
            audioConfigured = false
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private fun createLiveModel(
        modelName: String,
        persona: AgentPersona,
        voiceName: String,
        bcp47: String?,
        language: AgentLanguage,
        egoLevel: UltronEgoLevel,
        operatorName: String,
        memorySummary: String,
        telemetrySummary: String,
        developerVisionStatus: String = ""
    ): LiveGenerativeModel {
        val voice = Voice(voiceName = voiceName)
        val speechCfg = if (bcp47 != null) {
            SpeechConfig(voice = voice, languageCode = bcp47)
        } else {
            SpeechConfig(voice = voice)
        }
        return Firebase.ai.liveModel(
            modelName = modelName,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = speechCfg
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
                realtimeInputConfig = RealtimeInputConfig.builder()
                    .setAutomaticActivityDetection(
                        ActivityDetectionConfig.builder()
                            .setStartSensitivity(ActivityDetectionConfig.Sensitivity.HIGH)
                            .setEndSensitivity(ActivityDetectionConfig.Sensitivity.HIGH)
                            .setPrefixPaddingMs(200)
                            .setSilenceDurationMs(600)
                            .build()
                    )
                    .setActivityHandling(RealtimeInputConfig.ActivityHandling.INTERRUPT)
                    .build()
            },
            systemInstruction = content {
                text(
                    buildSystemPrompt(
                        persona = persona,
                        language = language,
                        egoLevel = egoLevel,
                        operatorName = operatorName,
                        memorySummary = memorySummary,
                        telemetrySummary = telemetrySummary,
                        developerVisionStatus = developerVisionStatus
                    )
                )
            }
        )
    }

    @SuppressLint("MissingPermission")
    @OptIn(PublicPreviewAPI::class)
    suspend fun startSession(
        persona: AgentPersona,
        voiceName: String = GeminiTtsService.DEFAULT_VOICE,
        language: AgentLanguage = AgentLanguage.AUTO,
        egoLevel: UltronEgoLevel = UltronEgoLevel.RUTHLESS,
        operatorName: String = "",
        memorySummary: String = "",
        telemetrySummary: String = "",
        developerVisionStatus: String = "",
        onTranscriptCommit: (role: String, text: String) -> Unit
    ) {
        stopSession()
        _state.value = LiveVoiceState.Connecting
        _userTranscript.value = ""
        _aiTranscript.value = ""
        _isAiSpeaking.value = false
        _isMicMuted.value = false

        configureAudioForLiveVoice()

        val deepFallbackVoice = if (persona == AgentPersona.VILLAIN) "Fenrir" else "Orus"
        data class Attempt(val model: String, val voice: String, val bcp47: String?)
        val attempts = buildList {
            add(Attempt(PRIMARY_LIVE_MODEL, voiceName, language.bcp47))
            if (language.bcp47 != null) {
                add(Attempt(PRIMARY_LIVE_MODEL, voiceName, null))
            }
            add(Attempt(FALLBACK_LIVE_MODEL, voiceName, null))
            if (!voiceName.equals(deepFallbackVoice, ignoreCase = true)) {
                add(Attempt(FALLBACK_LIVE_MODEL, deepFallbackVoice, null))
            }
        }

        var connectedModel: String? = null
        var connectedVoice = voiceName
        var lastError: Exception? = null
        var session: LiveSession? = null

        for (attempt in attempts) {
            try {
                val model = createLiveModel(
                    modelName = attempt.model,
                    persona = persona,
                    voiceName = attempt.voice,
                    bcp47 = attempt.bcp47,
                    language = language,
                    egoLevel = egoLevel,
                    operatorName = operatorName,
                    memorySummary = memorySummary,
                    telemetrySummary = telemetrySummary,
                    developerVisionStatus = developerVisionStatus
                )
                session = withTimeout(CONNECT_TIMEOUT_MS) { model.connect() }
                connectedModel = attempt.model
                connectedVoice = attempt.voice
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Live attempt failed (${attempt.model}/${attempt.voice}/${attempt.bcp47}): ${e.localizedMessage}")
            }
        }

        if (session == null || connectedModel == null) {
            restoreAudioMode()
            _state.value = LiveVoiceState.Error(
                lastError?.localizedMessage ?: "Unable to connect to live voice."
            )
            return
        }

        activeSession = session
        _state.value = LiveVoiceState.Active(connectedModel, connectedVoice)

        try {
            val userBuf = StringBuilder()
            val aiBuf = StringBuilder()

            val config = liveAudioConversationConfig {
                enableInterruptions = true
                initializationHandler = { recordBuilder, trackBuilder ->
                    try {
                        recordBuilder.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    } catch (_: Exception) {
                        recordBuilder.setAudioSource(MediaRecorder.AudioSource.MIC)
                    }
                    // USAGE_MEDIA guarantees loud speaker playback instead of silent earpiece routing
                    trackBuilder.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                }
                transcriptHandler = { inputTx, outputTx ->
                    val inText = inputTx?.text.orEmpty()
                    if (inText.isNotEmpty()) {
                        if (aiBuf.isNotEmpty()) {
                            onTranscriptCommit("assistant", aiBuf.toString().trim())
                            aiBuf.clear()
                        }
                        userBuf.append(inText)
                        _userTranscript.value = userBuf.toString().trim()
                        _isAiSpeaking.value = false
                    }
                    val outText = outputTx?.text.orEmpty()
                    if (outText.isNotEmpty()) {
                        if (userBuf.isNotEmpty()) {
                            onTranscriptCommit("user", userBuf.toString().trim())
                            userBuf.clear()
                        }
                        aiBuf.append(outText)
                        _aiTranscript.value = aiBuf.toString().trim()
                        _isAiSpeaking.value = true
                        lastAiChunkMs = System.currentTimeMillis()
                    }
                }
                goAwayHandler = {
                    _state.value = LiveVoiceState.Reconnecting("Reconnecting...")
                }
            }

            session.startAudioConversation(config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Live audio conversation failed", e)
            _state.value = LiveVoiceState.Error(
                e.localizedMessage ?: "Live voice stream interrupted."
            )
            stopSession(resetState = false)
            return
        }

        // Send initial greeting after audio pipeline is fully started
        sendGreetingTrigger(persona, language)

        // Lightweight speaking-state watchdog so status smoothly returns to "Listening"
        while (activeSession === session) {
            delay(600L)
            if (_isAiSpeaking.value && lastAiChunkMs > 0L &&
                System.currentTimeMillis() - lastAiChunkMs > 2_600L
            ) {
                _isAiSpeaking.value = false
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun sendGreetingTrigger(persona: AgentPersona, language: AgentLanguage) {
        delay(850)
        val session = activeSession ?: return
        try {
            val trigger = if (persona == AgentPersona.VILLAIN) {
                language.villainGreetingPrompt
            } else {
                language.jarvisGreetingPrompt
            }
            session.send(trigger)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Greeting trigger failed: ${e.localizedMessage}")
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun sendUserUtterance(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val session = activeSession ?: return
        _userTranscript.value = cleaned
        _isAiSpeaking.value = false
        try {
            session.send(cleaned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed sending utterance to live session: ${e.localizedMessage}")
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun stopSession(resetState: Boolean = true) {
        val session = activeSession
        activeSession = null
        _isAiSpeaking.value = false
        try {
            session?.stopAudioConversation()
            session?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing live session: ${e.localizedMessage}")
        }
        restoreAudioMode()
        if (resetState) {
            _state.value = LiveVoiceState.Idle
        }
    }

    companion object {
        const val PRIMARY_LIVE_MODEL = "gemini-4-live"
        const val FALLBACK_LIVE_MODEL = "gemini-3.8-live"
    }
}
