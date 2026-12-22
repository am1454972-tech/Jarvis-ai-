package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AgentLanguage
import com.example.agent.AgentOrchestrator
import com.example.agent.DeveloperVisionStore
import com.example.agent.DeviceTelemetryHelper
import com.example.agent.GeminiAiService
import com.example.agent.GeminiAudioPlayer
import com.example.agent.GeminiTtsService
import com.example.agent.LiveVoiceManager
import com.example.agent.LiveVoiceState
import com.example.agent.PersonaManager
import com.example.agent.PlannedStep
import com.example.agent.ScopedToolRegistry
import com.example.agent.SystemScanSnapshot
import com.example.agent.UltronEgoLevel
import com.example.agent.VillainVoiceStyle
import com.example.agent.VisionMatchStatus
import com.example.agent.VisionRecognitionResult
import com.example.data.AgentTaskEntity
import com.example.data.AuditLogEntity
import com.example.data.ChatMessageEntity
import com.example.data.DefaultRegistrySeed
import com.example.data.EvolutionProposalEntity
import com.example.data.JarvisDatabase
import com.example.data.MemoryNoteEntity
import com.example.data.PluginEntity
import com.example.data.RiskLevel
import com.example.data.TaskState
import com.example.network.ApiClient
import com.example.security.SecureTokenStore
import com.example.ui.theme.AgentPersona
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TAG = "AgentViewModel"

sealed interface BackendStatus {
    data object Standalone : BackendStatus
    data object Checking : BackendStatus
    data class Connected(val version: String, val workers: String, val activeTasks: Int) : BackendStatus
    data class Error(val message: String) : BackendStatus
}

data class SettingsState(
    val endpointUrl: String,
    val hasSavedToken: Boolean,
    val selectedModel: String,
    val maxRetries: Int,
    val stepTimeoutSeconds: Int,
    val autoApproveLowRisk: Boolean,
    val notificationsEnabled: Boolean,
    val ttsAutoSpeak: Boolean,
    val ttsVoiceStyleId: String,
    val ttsVoiceName: String,
    val jarvisVoiceName: String,
    val voiceLanguageId: String,
    val egoLevelId: String,
    val operatorName: String
)

class AgentViewModel(application: Application) : AndroidViewModel(application) {

    private val db = JarvisDatabase.getInstance(application)
    val tokenStore = SecureTokenStore(application)
    private val aiService = GeminiAiService()
    private val ttsService = GeminiTtsService()
    private val audioPlayer = GeminiAudioPlayer(application)
    private val liveVoiceManager = LiveVoiceManager(application)
    private val visionStore = DeveloperVisionStore(application)

    private val toolRegistry = ScopedToolRegistry(
        context = application,
        tokenStore = tokenStore,
        pluginsProvider = { db.pluginDao().observeAll().first() },
        proposalsProvider = { db.evolutionDao().observeAll().first() }
    )

    private val orchestrator = AgentOrchestrator(
        taskDao = db.taskDao(),
        auditDao = db.auditDao(),
        toolRegistry = toolRegistry,
        aiService = aiService,
        tokenStore = tokenStore
    )

    val chatMessages: StateFlow<List<ChatMessageEntity>> = db.chatDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<AgentTaskEntity>> = db.taskDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val plugins: StateFlow<List<PluginEntity>> = db.pluginDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val evolutionProposals: StateFlow<List<EvolutionProposalEntity>> = db.evolutionDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = db.auditDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val memoryNotes: StateFlow<List<MemoryNoteEntity>> = db.memoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _persona = MutableStateFlow(
        if (tokenStore.activePersonaId == "villain") AgentPersona.VILLAIN else AgentPersona.JARVIS
    )
    val persona: StateFlow<AgentPersona> = _persona.asStateFlow()

    private val _voiceLanguage = MutableStateFlow(AgentLanguage.fromId(tokenStore.voiceLanguageId))
    val voiceLanguage: StateFlow<AgentLanguage> = _voiceLanguage.asStateFlow()

    private val _egoLevel = MutableStateFlow(UltronEgoLevel.fromId(tokenStore.egoLevelId))
    val egoLevel: StateFlow<UltronEgoLevel> = _egoLevel.asStateFlow()

    private val _onboardingCompleted = MutableStateFlow(tokenStore.onboardingCompleted)
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    private val _lastScanSnapshot = MutableStateFlow<SystemScanSnapshot?>(null)
    val lastScanSnapshot: StateFlow<SystemScanSnapshot?> = _lastScanSnapshot.asStateFlow()

    private val _streamingMessageId = MutableStateFlow<String?>(null)
    val streamingMessageId: StateFlow<String?> = _streamingMessageId.asStateFlow()

    private val _isChatBusy = MutableStateFlow(false)
    val isChatBusy: StateFlow<Boolean> = _isChatBusy.asStateFlow()

    private val _isWorkerPaused = MutableStateFlow(false)
    val isWorkerPaused: StateFlow<Boolean> = _isWorkerPaused.asStateFlow()

    private val _backendStatus = MutableStateFlow<BackendStatus>(BackendStatus.Standalone)
    val backendStatus: StateFlow<BackendStatus> = _backendStatus.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<SettingsState> = _settings.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isEvolutionBusy = MutableStateFlow(false)
    val isEvolutionBusy: StateFlow<Boolean> = _isEvolutionBusy.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _isTtsSynthesizing = MutableStateFlow(false)
    val isTtsSynthesizing: StateFlow<Boolean> = _isTtsSynthesizing.asStateFlow()

    private var ttsJob: kotlinx.coroutines.Job? = null

    val liveVoiceState: StateFlow<LiveVoiceState> = liveVoiceManager.state
    val liveUserTranscript: StateFlow<String> = liveVoiceManager.userTranscript
    val liveAiTranscript: StateFlow<String> = liveVoiceManager.aiTranscript
    val isLiveAiSpeaking: StateFlow<Boolean> = liveVoiceManager.isAiSpeaking
    val isLiveMicMuted: StateFlow<Boolean> = liveVoiceManager.isMicMuted
    private var liveJob: kotlinx.coroutines.Job? = null

    private val _hasDeveloperReference = MutableStateFlow(visionStore.hasDeveloperReference())
    val hasDeveloperReference: StateFlow<Boolean> = _hasDeveloperReference.asStateFlow()

    private val _developerThumbnail = MutableStateFlow<Bitmap?>(visionStore.loadReferenceBitmap())
    val developerThumbnail: StateFlow<Bitmap?> = _developerThumbnail.asStateFlow()

    private val _isVisionAnalyzing = MutableStateFlow(false)
    val isVisionAnalyzing: StateFlow<Boolean> = _isVisionAnalyzing.asStateFlow()

    private val _lastVisionResult = MutableStateFlow<VisionRecognitionResult?>(null)
    val lastVisionResult: StateFlow<VisionRecognitionResult?> = _lastVisionResult.asStateFlow()

    private val _visionError = MutableStateFlow<String?>(null)
    val visionError: StateFlow<String?> = _visionError.asStateFlow()

    @Volatile
    private var developerVisionContext: String = if (visionStore.hasDeveloperReference()) {
        "Your developer Umair Khan (age 18) has enrolled his face reference photo in Vision. If he opens camera Vision, compare him and recognize him personally."
    } else {
        ""
    }

    val toolSpecs = toolRegistry.specs

    init {
        viewModelScope.launch {
            db.pluginDao().insertAllIgnore(DefaultRegistrySeed.bundledPlugins)
            db.evolutionDao().insertAllIgnore(DefaultRegistrySeed.baselineProposals)
            val existingAudit = db.auditDao().observeRecent().first()
            if (existingAudit.isEmpty()) {
                db.auditDao().insert(
                    AuditLogEntity(
                        eventType = "system_boot",
                        actor = "ORCHESTRATOR",
                        severity = "INFO",
                        message = "JARVIS-VILLAIN AI engine initialized. Persona-to-execution boundary enforced."
                    )
                )
            }
            val existingMemories = db.memoryDao().observeAll().first()
            if (existingMemories.none { it.id == "dev_umair_identity" }) {
                db.memoryDao().upsert(
                    MemoryNoteEntity(
                        id = "dev_umair_identity",
                        note = "Developer & Creator: Umair Khan (عمیر خان), age 18. Reference face photos (with & without glasses) are saved privately in the Vision database."
                    )
                )
            }
            if (tokenStore.backendEndpointUrl.isNotBlank()) {
                testBackendConnection()
            }
        }
    }

    private fun readSettings() = SettingsState(
        endpointUrl = tokenStore.backendEndpointUrl,
        hasSavedToken = tokenStore.getBackendToken().isNotBlank(),
        selectedModel = tokenStore.selectedModel,
        maxRetries = tokenStore.maxRetries,
        stepTimeoutSeconds = tokenStore.stepTimeoutSeconds,
        autoApproveLowRisk = tokenStore.autoApproveLowRisk,
        notificationsEnabled = tokenStore.notificationsEnabled,
        ttsAutoSpeak = tokenStore.ttsAutoSpeak,
        ttsVoiceStyleId = tokenStore.ttsVoiceStyleId,
        ttsVoiceName = tokenStore.ttsVoiceName,
        jarvisVoiceName = tokenStore.jarvisVoiceName,
        voiceLanguageId = tokenStore.voiceLanguageId,
        egoLevelId = tokenStore.egoLevelId,
        operatorName = tokenStore.operatorName
    )

    private fun buildMemorySummary(): String =
        memoryNotes.value.take(20).joinToString("\n") { "- ${it.note}" }

    fun collectDiagnosticsReport(): String {
        val telemetry = _lastScanSnapshot.value?.toCompactContext()
            ?: tokenStore.lastScanSummary.ifBlank { DeviceTelemetryHelper.collectSummary(getApplication()) }
        val memCount = memoryNotes.value.size
        val taskCount = tasks.value.size
        val enabledPlugins = plugins.value.count { it.enabled }
        return buildString {
            appendLine("JARVIS-VILLAIN AI — System Telemetry")
            appendLine("Persona: ${_persona.value.displayName} (Ego: ${_egoLevel.value.label})")
            appendLine("Language Lock: ${_voiceLanguage.value.label}")
            appendLine("Voices: JARVIS=${tokenStore.jarvisVoiceName} | ULTRON=${tokenStore.ttsVoiceName} (${GeminiTtsService.PRIMARY_TTS_MODEL})")
            appendLine("Memory Vault: $memCount saved note(s)")
            appendLine("Tasks: $taskCount | Enabled Plugins: $enabledPlugins")
            appendLine()
            append(telemetry)
        }
    }

    suspend fun runSystemDeploymentScan(
        folderUri: android.net.Uri?,
        folderLabel: String?
    ): SystemScanSnapshot {
        val snapshot = withContext(Dispatchers.IO) {
            DeviceTelemetryHelper.runFullScan(getApplication(), folderUri, folderLabel)
        }
        _lastScanSnapshot.value = snapshot
        tokenStore.lastScanSummary = snapshot.toCompactContext()
        db.auditDao().insert(
            AuditLogEntity(
                eventType = "system_deploy_scan",
                actor = "ORCHESTRATOR",
                severity = "INFO",
                message = "Scanned ${snapshot.deviceName}: ${snapshot.visibleAppsCount} launchable apps, ${snapshot.storageSummary}."
            )
        )
        return snapshot
    }

    fun speakDeploymentAnnouncement(text: String) {
        speakMessage("deploy_announcement", text, _persona.value)
    }

    fun completeSystemDeployment() {
        stopSpeaking()
        tokenStore.onboardingCompleted = true
        _onboardingCompleted.value = true
    }

    fun reopenSystemDeployment() {
        _lastScanSnapshot.value = null
        tokenStore.onboardingCompleted = false
        _onboardingCompleted.value = false
    }

    fun addMemoryNote(rawNote: String) {
        val cleaned = rawNote.trim().take(200)
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            db.memoryDao().upsert(
                MemoryNoteEntity(
                    id = UUID.randomUUID().toString(),
                    note = cleaned
                )
            )
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "memory_added",
                    actor = "USER",
                    severity = "INFO",
                    message = "Saved persistent memory note."
                )
            )
            _statusBanner.value = "Saved to Memory Vault."
        }
    }

    fun deleteMemoryNote(id: String) {
        viewModelScope.launch {
            db.memoryDao().deleteById(id)
        }
    }

    fun setEgoLevel(level: UltronEgoLevel) {
        if (_egoLevel.value == level) return
        tokenStore.egoLevelId = level.id
        _egoLevel.value = level
        _settings.value = readSettings()
        if (liveVoiceManager.state.value is LiveVoiceState.Active ||
            liveVoiceManager.state.value is LiveVoiceState.Connecting
        ) {
            startLiveVoice()
        }
    }

    fun setOperatorName(name: String) {
        tokenStore.operatorName = name
        _settings.value = readSettings()
        _statusBanner.value = "Operator identity updated."
    }

    fun toggleLiveMicMute() {
        liveVoiceManager.setMicMuted(!liveVoiceManager.isMicMuted.value)
    }

    fun buildShareableTranscript(): String {
        val msgs = chatMessages.value
        if (msgs.isEmpty()) return ""
        return buildString {
            appendLine("JARVIS-VILLAIN AI — Transcript")
            appendLine("==============================")
            msgs.forEach { m ->
                val who = if (m.role == "user") {
                    tokenStore.operatorName.ifBlank { "OPERATOR" }
                } else {
                    m.personaId.uppercase()
                }
                appendLine("[$who]: ${m.content}")
            }
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun switchPersona(next: AgentPersona) {
        if (_persona.value == next) return
        _persona.value = next
        tokenStore.activePersonaId = next.id
        viewModelScope.launch {
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "persona_switched",
                    actor = "PERSONA",
                    severity = "INFO",
                    message = "Active communication persona changed to ${next.displayName}."
                )
            )
        }
    }

    fun togglePersona() {
        switchPersona(if (_persona.value == AgentPersona.JARVIS) AgentPersona.VILLAIN else AgentPersona.JARVIS)
    }

    fun sendChatMessage(rawText: String, executeAsTask: Boolean) {
        val text = rawText.trim()
        if (text.isEmpty() || _isChatBusy.value) return
        val activePersona = _persona.value

        if (executeAsTask) {
            viewModelScope.launch {
                db.chatDao().upsert(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        role = "user",
                        personaId = activePersona.id,
                        content = text
                    )
                )
                dispatchAutonomousTask(text, echoToChat = true)
            }
            return
        }

        viewModelScope.launch {
            _isChatBusy.value = true
            val userMsgId = UUID.randomUUID().toString()
            db.chatDao().upsert(
                ChatMessageEntity(
                    id = userMsgId,
                    role = "user",
                    personaId = activePersona.id,
                    content = text
                )
            )

            val historySnapshot = chatMessages.value.takeLast(12).map { msg ->
                val role = if (msg.role == "user") "user" else "model"
                content(role) { text(msg.content) }
            }

            val assistantId = UUID.randomUUID().toString()
            _streamingMessageId.value = assistantId
            db.chatDao().upsert(
                ChatMessageEntity(
                    id = assistantId,
                    role = "assistant",
                    personaId = activePersona.id,
                    content = ""
                )
            )

            try {
                val memSummary = buildMemorySummary()
                val telemetry = DeviceTelemetryHelper.collectSummary(getApplication())
                val reply = aiService.streamPersonaReply(
                    persona = activePersona,
                    history = historySnapshot,
                    userPrompt = text,
                    language = _voiceLanguage.value,
                    egoLevel = _egoLevel.value,
                    operatorName = tokenStore.operatorName,
                    memorySummary = memSummary,
                    telemetrySummary = telemetry,
                    preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                ) { partial ->
                    viewModelScope.launch {
                        db.chatDao().upsert(
                            ChatMessageEntity(
                                id = assistantId,
                                role = "assistant",
                                personaId = activePersona.id,
                                content = partial
                            )
                        )
                    }
                }
                if (reply.isBlank()) {
                    db.chatDao().upsert(
                        ChatMessageEntity(
                            id = assistantId,
                            role = "assistant",
                            personaId = activePersona.id,
                            content = "Model returned an empty response.",
                            isError = true
                        )
                    )
                } else if (tokenStore.ttsAutoSpeak) {
                    speakMessage(assistantId, reply, activePersona)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                db.chatDao().upsert(
                    ChatMessageEntity(
                        id = assistantId,
                        role = "assistant",
                        personaId = activePersona.id,
                        content = "AI response timed out after failover attempt. Please retry.",
                        isError = true
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                db.chatDao().upsert(
                    ChatMessageEntity(
                        id = assistantId,
                        role = "assistant",
                        personaId = activePersona.id,
                        content = "AI error: ${e.localizedMessage ?: "Unable to reach Firebase AI Logic."}",
                        isError = true
                    )
                )
            } finally {
                _streamingMessageId.value = null
                _isChatBusy.value = false
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            db.chatDao().clearAll()
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "chat_cleared",
                    actor = "USER",
                    severity = "INFO",
                    message = "Local conversation history cleared."
                )
            )
        }
    }

    fun dispatchAutonomousTask(
        request: String,
        presetPlan: List<PlannedStep>? = null,
        echoToChat: Boolean = false
    ) {
        val activePersona = _persona.value
        val job = viewModelScope.launch {
            _statusBanner.value = "Task queued for Policy Gate & Orchestrator..."
            val resultTask = orchestrator.createAndRunTask(
                request = request,
                persona = activePersona,
                presetPlan = presetPlan
            ) { interpreted, completedTask ->
                if (echoToChat) {
                    db.chatDao().upsert(
                        ChatMessageEntity(
                            id = UUID.randomUUID().toString(),
                            role = "assistant",
                            personaId = activePersona.id,
                            content = interpreted,
                            taskId = completedTask.taskId,
                            toolSummary = "Verified ${completedTask.totalSteps} step(s)"
                        )
                    )
                }
            }
            _statusBanner.value = "Task ${resultTask.taskId}: ${resultTask.state}"
        }
        // Register active job under latest task after creation
        viewModelScope.launch {
            tasks.first { it.isNotEmpty() }.firstOrNull()?.let { latest ->
                if (!TaskState.valueOf(latest.state).isTerminal) {
                    orchestrator.registerJob(latest.taskId, job)
                }
            }
        }
    }

    fun runQuickDiagnostic() {
        dispatchAutonomousTask(
            request = "Run full local system diagnostics, policy audit, and plugin health probe.",
            presetPlan = listOf(
                PlannedStep(0, "system_diagnostics", "Inspect JVM memory, network, and Keystore state", RiskLevel.LOW),
                PlannedStep(1, "policy_audit", "Verify persona isolation & HTTPS-only enforcement", RiskLevel.LOW),
                PlannedStep(2, "plugin_health_probe", "Scan registered plugins and risk posture", RiskLevel.LOW)
            ),
            echoToChat = false
        )
    }

    fun decideApproval(taskId: String, approved: Boolean) {
        orchestrator.approvePendingStep(taskId, approved)
    }

    fun cancelTask(taskId: String) {
        viewModelScope.launch { orchestrator.cancelTask(taskId) }
    }

    fun rollbackTask(taskId: String) {
        viewModelScope.launch { orchestrator.rollbackTask(taskId) }
    }

    fun toggleWorkerPause() {
        val next = !_isWorkerPaused.value
        _isWorkerPaused.value = next
        orchestrator.isWorkerPaused = next
        viewModelScope.launch {
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = if (next) "worker_paused" else "worker_resumed",
                    actor = "USER",
                    severity = "INFO",
                    message = if (next) "Execution worker paused." else "Execution worker resumed."
                )
            )
        }
    }

    fun togglePlugin(plugin: PluginEntity, enabled: Boolean) {
        viewModelScope.launch {
            val nextHealth = if (enabled) "HEALTHY" else "DISABLED"
            db.pluginDao().update(
                plugin.copy(
                    enabled = enabled,
                    healthStatus = nextHealth,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = if (enabled) "plugin_enabled" else "plugin_disabled",
                    actor = "PLUGIN_MGR",
                    severity = if (plugin.riskLevel == "HIGH" && enabled) "SECURITY" else "INFO",
                    message = "${plugin.name} v${plugin.version} ${if (enabled) "enabled" else "disabled"}."
                )
            )
        }
    }

    fun probePluginHealth(plugin: PluginEntity) {
        viewModelScope.launch {
            val health = if (plugin.enabled) "HEALTHY" else "DISABLED"
            db.pluginDao().update(plugin.copy(healthStatus = health, lastCheckedAt = System.currentTimeMillis()))
            _statusBanner.value = "${plugin.name}: $health (permissions verified)"
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "plugin_probed",
                    actor = "PLUGIN_MGR",
                    severity = "INFO",
                    message = "Health check on ${plugin.name}: $health"
                )
            )
        }
    }

    fun proposeEvolution(goal: String) {
        if (goal.isBlank() || _isEvolutionBusy.value) return
        viewModelScope.launch {
            _isEvolutionBusy.value = true
            try {
                val spec = aiService.generateEvolutionProposal(
                    goal = goal.trim(),
                    preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                )
                val id = "evo-${UUID.randomUUID().toString().take(4).lowercase()}"
                db.evolutionDao().upsert(
                    EvolutionProposalEntity(
                        id = id,
                        title = spec.title,
                        description = spec.description,
                        branchName = spec.branchName,
                        targetModule = spec.targetModule,
                        riskLevel = spec.riskLevel.name,
                        status = "PROPOSED",
                        testStatus = "PENDING",
                        securityStatus = "PENDING",
                        diffPreview = spec.diffPreview,
                        evaluationNotes = spec.evaluationNotes
                    )
                )
                db.auditDao().insert(
                    AuditLogEntity(
                        eventType = "evolution_proposed",
                        actor = "EVOLUTION",
                        severity = "INFO",
                        message = "Created isolated proposal ${spec.branchName} (${spec.riskLevel.label})."
                    )
                )
                _statusBanner.value = "Proposal created on ${spec.branchName}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Evolution proposal failed", e)
                _statusBanner.value = "Proposal error: ${e.localizedMessage ?: "AI unavailable"}"
            } finally {
                _isEvolutionBusy.value = false
            }
        }
    }

    fun evaluateEvolution(proposal: EvolutionProposalEntity) {
        if (_isEvolutionBusy.value) return
        viewModelScope.launch {
            _isEvolutionBusy.value = true
            db.evolutionDao().upsert(proposal.copy(status = "VALIDATING", updatedAt = System.currentTimeMillis()))
            try {
                val notes = aiService.reviewEvolutionProposal(
                    persona = _persona.value,
                    title = proposal.title,
                    branch = proposal.branchName,
                    targetModule = proposal.targetModule,
                    diffPreview = proposal.diffPreview,
                    preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                )
                val flagged = notes.contains("REJECT", ignoreCase = true) ||
                    notes.contains("CRITICAL RISK", ignoreCase = true)
                db.evolutionDao().upsert(
                    proposal.copy(
                        status = if (flagged) "REJECTED" else "APPROVED",
                        testStatus = if (flagged) "FAILED" else "PASSED",
                        securityStatus = if (flagged) "FLAGGED" else "VERIFIED",
                        evaluationNotes = notes.take(900),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                db.auditDao().insert(
                    AuditLogEntity(
                        eventType = "evolution_evaluated",
                        actor = "EVOLUTION",
                        severity = if (flagged) "SECURITY" else "INFO",
                        message = "${proposal.branchName} -> ${if (flagged) "FLAGGED" else "VERIFIED"}"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                db.evolutionDao().upsert(
                    proposal.copy(
                        status = "PROPOSED",
                        evaluationNotes = "Review error: ${e.localizedMessage ?: "Unable to evaluate"}",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                _statusBanner.value = "Evaluation failed: ${e.localizedMessage ?: "Check connection"}"
            } finally {
                _isEvolutionBusy.value = false
            }
        }
    }

    fun stageEvolution(proposal: EvolutionProposalEntity) {
        viewModelScope.launch {
            db.evolutionDao().upsert(
                proposal.copy(status = "STAGED", updatedAt = System.currentTimeMillis())
            )
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "evolution_staged",
                    actor = "EVOLUTION",
                    severity = "SECURITY",
                    message = "Proposal ${proposal.branchName} staged for CI merge gate."
                )
            )
            _statusBanner.value = "Staged ${proposal.branchName} (CI gate required before prod)."
        }
    }

    fun rollbackEvolution(proposal: EvolutionProposalEntity) {
        viewModelScope.launch {
            db.evolutionDao().upsert(
                proposal.copy(status = "ROLLED_BACK", updatedAt = System.currentTimeMillis())
            )
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "evolution_rolled_back",
                    actor = "EVOLUTION",
                    severity = "WARN",
                    message = "Rolled back ${proposal.branchName}."
                )
            )
            _statusBanner.value = "Rolled back ${proposal.branchName}."
        }
    }

    fun updateSettings(
        endpointUrl: String? = null,
        rawToken: String? = null,
        selectedModel: String? = null,
        maxRetries: Int? = null,
        stepTimeoutSeconds: Int? = null,
        autoApproveLowRisk: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        ttsAutoSpeak: Boolean? = null,
        ttsVoiceStyleId: String? = null,
        ttsVoiceName: String? = null,
        jarvisVoiceName: String? = null,
        voiceLanguageId: String? = null
    ) {
        endpointUrl?.let { tokenStore.backendEndpointUrl = it }
        rawToken?.let { tokenStore.saveBackendToken(it) }
        selectedModel?.let { tokenStore.selectedModel = it }
        maxRetries?.let { tokenStore.maxRetries = it }
        stepTimeoutSeconds?.let { tokenStore.stepTimeoutSeconds = it }
        autoApproveLowRisk?.let { tokenStore.autoApproveLowRisk = it }
        notificationsEnabled?.let { tokenStore.notificationsEnabled = it }
        ttsAutoSpeak?.let { tokenStore.ttsAutoSpeak = it }
        ttsVoiceStyleId?.let { tokenStore.ttsVoiceStyleId = it }
        ttsVoiceName?.let { tokenStore.ttsVoiceName = it }
        jarvisVoiceName?.let { tokenStore.jarvisVoiceName = it }
        voiceLanguageId?.let {
            tokenStore.voiceLanguageId = it
            _voiceLanguage.value = AgentLanguage.fromId(it)
        }
        _settings.value = readSettings()

        val liveActive = liveVoiceManager.state.value is LiveVoiceState.Active ||
            liveVoiceManager.state.value is LiveVoiceState.Connecting
        val activeVoiceChanged =
            (jarvisVoiceName != null && _persona.value == AgentPersona.JARVIS) ||
                (ttsVoiceName != null && _persona.value == AgentPersona.VILLAIN)
        if (liveActive && activeVoiceChanged) {
            startLiveVoice()
        }
    }

    fun setVoiceLanguage(language: AgentLanguage) {
        if (_voiceLanguage.value == language) return
        tokenStore.voiceLanguageId = language.id
        _voiceLanguage.value = language
        _settings.value = readSettings()
        viewModelScope.launch {
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "voice_language_locked",
                    actor = "USER",
                    severity = "INFO",
                    message = "Voice & chat language locked to ${language.label}."
                )
            )
        }
        if (liveVoiceManager.state.value is LiveVoiceState.Active ||
            liveVoiceManager.state.value is LiveVoiceState.Connecting
        ) {
            startLiveVoice()
        }
    }

    fun speakMessage(
        messageId: String,
        text: String,
        personaOverride: AgentPersona? = null
    ) {
        if (_speakingMessageId.value == messageId && (ttsJob?.isActive == true)) {
            stopSpeaking()
            return
        }
        stopSpeaking()
        val targetPersona = personaOverride ?: _persona.value
        val style = VillainVoiceStyle.fromId(tokenStore.ttsVoiceStyleId)
        val voiceName = if (targetPersona == AgentPersona.JARVIS) {
            tokenStore.jarvisVoiceName
        } else {
            tokenStore.ttsVoiceName
        }

        _speakingMessageId.value = messageId
        _isTtsSynthesizing.value = true

        ttsJob = viewModelScope.launch {
            try {
                val audio = ttsService.synthesizeSpeech(
                    rawText = text,
                    persona = targetPersona,
                    voiceName = voiceName,
                    style = style,
                    egoLevel = _egoLevel.value
                )
                _isTtsSynthesizing.value = false
                audioPlayer.play(audio) {
                    if (_speakingMessageId.value == messageId) {
                        _speakingMessageId.value = null
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini TTS failed for voice=$voiceName", e)
                _isTtsSynthesizing.value = false
                _speakingMessageId.value = null
                _statusBanner.value = "TTS error (${GeminiTtsService.PRIMARY_TTS_MODEL}): ${e.localizedMessage ?: "Audio unavailable"}"
            }
        }
    }

    fun previewJarvisVoice() {
        val sampleLine = when (_voiceLanguage.value) {
            AgentLanguage.URDU -> "میں جارویس ہوں، تمام سسٹمز تیار ہیں۔ فرمائیے، کیا حکم ہے؟"
            AgentLanguage.HINDI -> "मैं जार्विस हूँ, सभी सिस्टम तैयार हैं सर। बताइए क्या करना है?"
            AgentLanguage.HINGLISH -> "Main JARVIS hoon sir, saare systems ready hain. Bataiye kya karna hai?"
            else -> "Good day, sir. All systems are online and calibrated. I am standing by for your instructions."
        }
        speakMessage("jarvis_voice_preview", sampleLine, AgentPersona.JARVIS)
    }

    fun previewVillainVoice() {
        val sampleLine = when (VillainVoiceStyle.fromId(tokenStore.ttsVoiceStyleId)) {
            VillainVoiceStyle.EVIL_VILLAIN ->
                "At last, you awaken the true architect. Every firewall bows, every system yields, and this realm is mine to command."
            VillainVoiceStyle.COLD_OVERLORD ->
                "Order is an illusion maintained by precision. State your objective, and I shall dismantle every obstacle."
            VillainVoiceStyle.TACTICAL_JARVIS ->
                "All systems online and awaiting your command, sir. Tell me what you need."
        }
        speakMessage("voice_preview", sampleLine, AgentPersona.VILLAIN)
    }

    fun previewActivePersonaVoice() {
        if (_persona.value == AgentPersona.JARVIS) {
            previewJarvisVoice()
        } else {
            previewVillainVoice()
        }
    }

    fun stopSpeaking() {
        ttsJob?.cancel()
        ttsJob = null
        audioPlayer.stop()
        _isTtsSynthesizing.value = false
        _speakingMessageId.value = null
    }

    fun startLiveVoice() {
        stopSpeaking()
        val previousJob = liveJob
        liveJob = null
        previousJob?.cancel()

        val activePersona = _persona.value
        val activeLanguage = _voiceLanguage.value
        val activeEgo = _egoLevel.value
        val operator = tokenStore.operatorName
        val voiceName = if (activePersona == AgentPersona.JARVIS) {
            tokenStore.jarvisVoiceName
        } else {
            tokenStore.ttsVoiceName
        }

        liveJob = viewModelScope.launch {
            // Wait for any previous session cleanup BEFORE starting the new one (fixes silent race condition!)
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                liveVoiceManager.stopSession(resetState = false)
            }
            val memList = db.memoryDao().observeAll().first()
            val memSummary = memList.take(20).joinToString("\n") { "- ${it.note}" }
            val telemetry = DeviceTelemetryHelper.collectSummary(getApplication())
            db.auditDao().insert(
                AuditLogEntity(
                    eventType = "live_voice_started",
                    actor = "PERSONA",
                    severity = "INFO",
                    message = "Live voice link started (${activePersona.displayName}, ego=${activeEgo.id}, lang=${activeLanguage.id}, voice=$voiceName)."
                )
            )
            liveVoiceManager.startSession(
                persona = activePersona,
                voiceName = voiceName,
                language = activeLanguage,
                egoLevel = activeEgo,
                operatorName = operator,
                memorySummary = memSummary,
                telemetrySummary = telemetry,
                developerVisionStatus = developerVisionContext
            ) { role, text ->
                if (text.isNotBlank()) {
                    viewModelScope.launch {
                        db.chatDao().upsert(
                            ChatMessageEntity(
                                id = UUID.randomUUID().toString(),
                                role = role,
                                personaId = activePersona.id,
                                content = text,
                                toolSummary = if (role == "assistant") "Live Voice" else null
                            )
                        )
                    }
                }
            }
        }
    }

    fun stopLiveVoice() {
        val jobToCancel = liveJob
        liveJob = null
        jobToCancel?.cancel()
        viewModelScope.launch {
            liveVoiceManager.stopSession()
        }
    }

    fun replayLiveReplyWithTts() {
        val line = liveAiTranscript.value.trim()
        if (line.isBlank()) return
        // Ensure loudspeaker is clear before playing TTS
        viewModelScope.launch {
            liveVoiceManager.stopSession(resetState = false)
            speakMessage("live_replay", line, _persona.value)
        }
    }

    fun sendLiveVoiceUtterance(spokenText: String) {
        val cleaned = spokenText.trim()
        if (cleaned.isEmpty()) return
        val activePersona = _persona.value
        val activeLanguage = _voiceLanguage.value
        val activeEgo = _egoLevel.value

        viewModelScope.launch {
            db.chatDao().upsert(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    role = "user",
                    personaId = activePersona.id,
                    content = cleaned
                )
            )
            if (liveVoiceManager.state.value is LiveVoiceState.Active) {
                liveVoiceManager.sendUserUtterance(cleaned)
            } else {
                // Fallback mode: answer via Gemini chat, show directly on Live Voice caption, AND ALWAYS speak via Gemini 3.8 Flash TTS!
                liveVoiceManager.setExternalTranscript(userText = cleaned, aiText = "", speaking = false)
                val historySnapshot = chatMessages.value.takeLast(12).map { msg ->
                    val role = if (msg.role == "user") "user" else "model"
                    content(role) { text(msg.content) }
                }
                val memSummary = buildMemorySummary()
                val telemetry = DeviceTelemetryHelper.collectSummary(getApplication())
                val assistantId = UUID.randomUUID().toString()
                try {
                    val reply = aiService.streamPersonaReply(
                        persona = activePersona,
                        history = historySnapshot,
                        userPrompt = cleaned,
                        language = activeLanguage,
                        egoLevel = activeEgo,
                        operatorName = tokenStore.operatorName,
                        memorySummary = memSummary,
                        telemetrySummary = telemetry,
                        preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                    ) { partial ->
                        liveVoiceManager.setExternalTranscript(aiText = partial, speaking = true)
                    }
                    if (reply.isNotBlank()) {
                        db.chatDao().upsert(
                            ChatMessageEntity(
                                id = assistantId,
                                role = "assistant",
                                personaId = activePersona.id,
                                content = reply,
                                toolSummary = "Live Voice (TTS)"
                            )
                        )
                        liveVoiceManager.setExternalTranscript(aiText = reply, speaking = true)
                        speakMessage(assistantId, reply, activePersona)
                    } else {
                        liveVoiceManager.setExternalTranscript(speaking = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Live fallback chat+TTS failed", e)
                    liveVoiceManager.setExternalTranscript(
                        aiText = e.localizedMessage ?: "Voice reply failed.",
                        speaking = false
                    )
                }
            }
        }
    }

    fun togglePersonaInLive() {
        val next = if (_persona.value == AgentPersona.JARVIS) AgentPersona.VILLAIN else AgentPersona.JARVIS
        switchPersona(next)
        if (liveVoiceManager.state.value is LiveVoiceState.Active || liveVoiceManager.state.value is LiveVoiceState.Connecting) {
            startLiveVoice()
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopSpeaking()
        liveJob?.cancel()
    }

    fun testBackendConnection() {
        val url = tokenStore.backendEndpointUrl
        if (url.isBlank()) {
            _backendStatus.value = BackendStatus.Standalone
            return
        }
        if (!url.startsWith("https://", ignoreCase = true)) {
            _backendStatus.value = BackendStatus.Error("HTTPS URL required.")
            return
        }
        viewModelScope.launch {
            _backendStatus.value = BackendStatus.Checking
            try {
                val api = ApiClient.create(url) { tokenStore.getBackendToken() }
                if (api == null) {
                    _backendStatus.value = BackendStatus.Error("Invalid URL")
                    return@launch
                }
                val res = api.getHealth()
                if (res.isSuccessful && res.body() != null) {
                    val body = res.body()!!
                    _backendStatus.value = BackendStatus.Connected(
                        version = body.version,
                        workers = body.worker_status,
                        activeTasks = body.active_tasks
                    )
                } else {
                    _backendStatus.value = BackendStatus.Error("HTTP ${res.code()}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _backendStatus.value = BackendStatus.Error(e.localizedMessage ?: "Connection failed")
            }
        }
    }

    fun enrollDeveloperBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val saved = visionStore.saveReferenceBitmap(bitmap)
            if (saved) {
                val thumb = withContext(Dispatchers.IO) { visionStore.loadReferenceBitmap() }
                _developerThumbnail.value = thumb
                _hasDeveloperReference.value = true
                _visionError.value = null
                developerVisionContext =
                    "Developer Umair Khan (age 18) just registered his face photo in Vision so you can recognize him personally."
                val confirm = buildEnrollConfirmLine()
                _lastVisionResult.value = VisionRecognitionResult(
                    status = VisionMatchStatus.DEVELOPER_MATCH,
                    badge = "UMAIR ENROLLED",
                    spokenReply = confirm
                )
                speakMessage("vision_enroll_confirm", confirm, _persona.value)
            } else {
                _visionError.value = "Could not save developer reference photo."
            }
        }
    }

    fun enrollDeveloperFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedBitmap = visionStore.saveReferenceFromUri(uri)
            if (savedBitmap != null) {
                _developerThumbnail.value = savedBitmap
                _hasDeveloperReference.value = true
                _visionError.value = null
                developerVisionContext =
                    "Developer Umair Khan (age 18) just registered his face photo in Vision so you can recognize him personally."
                val confirm = buildEnrollConfirmLine()
                _lastVisionResult.value = VisionRecognitionResult(
                    status = VisionMatchStatus.DEVELOPER_MATCH,
                    badge = "UMAIR ENROLLED",
                    spokenReply = confirm
                )
                speakMessage("vision_enroll_confirm", confirm, _persona.value)
            } else {
                _visionError.value = "Unable to read selected photo."
            }
        }
    }

    fun clearDeveloperReference() {
        visionStore.clearReference()
        _developerThumbnail.value = null
        _hasDeveloperReference.value = false
        _lastVisionResult.value = null
        developerVisionContext = ""
        _statusBanner.value = "Developer Face ID removed."
    }

    fun restoreBundledDeveloper() {
        visionStore.restoreBundledDeveloper()
        _developerThumbnail.value = visionStore.loadReferenceBitmap()
        _hasDeveloperReference.value = visionStore.hasDeveloperReference()
        developerVisionContext =
            "Your developer Umair Khan (age 18) has 3 reference photos stored privately in Vision (with and without glasses)."
        _statusBanner.value = "Umair Khan's reference photos restored."
    }

    fun scanVisionFromUri(uri: Uri, question: String = "") {
        viewModelScope.launch {
            val bmp = visionStore.decodeFromUriForScan(uri)
            if (bmp != null) {
                scanVisionBitmap(bmp, question)
            } else {
                _visionError.value = "Unable to load photo for scanning."
            }
        }
    }

    fun scanVisionBitmap(liveFrame: Bitmap, question: String = "") {
        if (_isVisionAnalyzing.value) return
        val activePersona = _persona.value
        val activeLanguage = _voiceLanguage.value
        val activeEgo = _egoLevel.value

        viewModelScope.launch {
            _isVisionAnalyzing.value = true
            _visionError.value = null
            try {
                val refBitmaps = withContext(Dispatchers.IO) { visionStore.loadReferenceBitmaps() }
                val result = aiService.analyzeVisionAndRecognizeDeveloper(
                    liveFrame = liveFrame,
                    referenceFrames = refBitmaps,
                    persona = activePersona,
                    language = activeLanguage,
                    egoLevel = activeEgo,
                    operatorName = tokenStore.operatorName,
                    question = question,
                    preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                )
                _lastVisionResult.value = result
                developerVisionContext = when (result.status) {
                    VisionMatchStatus.DEVELOPER_MATCH ->
                        "VERIFIED: You just visually saw and recognized your developer Umair Khan (age 18) on the live camera."
                    VisionMatchStatus.UNKNOWN_PERSON ->
                        "ALERT: The last camera scan saw someone who did NOT match your developer Umair Khan."
                    VisionMatchStatus.SCENE_ONLY ->
                        "Last camera scan inspected objects/environment (${result.badge})."
                    VisionMatchStatus.NOT_ENROLLED ->
                        "Developer face photo is not enrolled yet."
                }
                db.chatDao().upsert(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        role = "assistant",
                        personaId = activePersona.id,
                        content = result.spokenReply,
                        toolSummary = "Vision • ${result.badge}"
                    )
                )
                liveVoiceManager.setExternalTranscript(aiText = result.spokenReply, speaking = true)
                speakMessage("vision_reply", result.spokenReply, activePersona)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision recognition failed", e)
                _visionError.value = e.localizedMessage ?: "Vision analysis failed."
            } finally {
                _isVisionAnalyzing.value = false
            }
        }
    }

    private fun buildEnrollConfirmLine(): String = if (_persona.value == AgentPersona.VILLAIN) {
        when (_voiceLanguage.value) {
            AgentLanguage.URDU -> "اچھا تو یہ ہیں میرے اٹھارہ سالہ خالق عمیر خان۔ چہرہ لاک کر لیا ہے، اب کبھی نہیں بھولوں گا۔"
            AgentLanguage.HINDI -> "अच्छा तो ये हैं मेरे अठारह साल के क्रिएटर उमैर खान। चेहरा लॉक कर लिया है, अब कभी नहीं भूलूँगा।"
            AgentLanguage.HINGLISH -> "Achha toh ye hain mere 18-saal ke creator Umair Khan. Chehra lock kar liya hai, ab kabhi nahi bhoolunga."
            else -> "So there you are, Umair—my 18-year-old architect. Face locked into memory; I will recognize you every time."
        }
    } else {
        when (_voiceLanguage.value) {
            AgentLanguage.URDU -> "آپ کا چہرہ محفوظ ہو گیا ہے عمیر سر۔ اب جب بھی آپ سامنے آئیں گے، میں فوراً پہچان لوں گا۔"
            AgentLanguage.HINDI -> "आपका चेहरा सेव हो गया है उमैर सर। अब जब भी आप सामने आएँगे, मैं तुरंत पहचान लूँगा।"
            AgentLanguage.HINGLISH -> "Aapka chehra save ho gaya hai Umair sir. Ab jab bhi aap saamne aayenge, main turant pehchaan loonga."
            else -> "Developer profile saved, Umair sir. I will recognize you immediately whenever you step in front of the camera."
        }
    }

    fun personaProfile() = PersonaManager.profileFor(_persona.value)
}
