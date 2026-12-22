package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.configureAppCheck
import com.example.ui.AgentViewModel
import com.example.ui.components.PersonaSwitcherChip
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EvolutionScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.PluginsScreen
import com.example.agent.VisionMatchStatus
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SystemDeployScreen
import com.example.ui.screens.VisionScannerScreen
import com.example.ui.theme.JarvisVillainTheme

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("Command", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    CHAT("Chat", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat, "nav_chat"),
    CONTROL("Control", Icons.Filled.Terminal, Icons.Outlined.Terminal, "nav_control"),
    PLUGINS("Plugins", Icons.Filled.Extension, Icons.Outlined.Extension, "nav_plugins"),
    EVOLUTION("Evolve", Icons.Filled.AccountTree, Icons.Outlined.AccountTree, "nav_evolution")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val vm: AgentViewModel = viewModel()
            val persona by vm.persona.collectAsStateWithLifecycle()

            JarvisVillainTheme(persona = persona) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JarvisVillainApp(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JarvisVillainApp(vm: AgentViewModel) {
    val persona by vm.persona.collectAsStateWithLifecycle()
    val messages by vm.chatMessages.collectAsStateWithLifecycle()
    val streamingMessageId by vm.streamingMessageId.collectAsStateWithLifecycle()
    val isChatBusy by vm.isChatBusy.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val plugins by vm.plugins.collectAsStateWithLifecycle()
    val proposals by vm.evolutionProposals.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val isWorkerPaused by vm.isWorkerPaused.collectAsStateWithLifecycle()
    val backendStatus by vm.backendStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
    val isEvolutionBusy by vm.isEvolutionBusy.collectAsStateWithLifecycle()
    val speakingMessageId by vm.speakingMessageId.collectAsStateWithLifecycle()
    val isTtsSynthesizing by vm.isTtsSynthesizing.collectAsStateWithLifecycle()
    val liveVoiceState by vm.liveVoiceState.collectAsStateWithLifecycle()
    val liveUserTranscript by vm.liveUserTranscript.collectAsStateWithLifecycle()
    val liveAiTranscript by vm.liveAiTranscript.collectAsStateWithLifecycle()
    val isLiveAiSpeaking by vm.isLiveAiSpeaking.collectAsStateWithLifecycle()
    val isLiveMicMuted by vm.isLiveMicMuted.collectAsStateWithLifecycle()
    val voiceLanguage by vm.voiceLanguage.collectAsStateWithLifecycle()
    val memoryNotes by vm.memoryNotes.collectAsStateWithLifecycle()
    val onboardingCompleted by vm.onboardingCompleted.collectAsStateWithLifecycle()
    val lastScanSnapshot by vm.lastScanSnapshot.collectAsStateWithLifecycle()
    val hasDeveloperReference by vm.hasDeveloperReference.collectAsStateWithLifecycle()
    val developerThumbnail by vm.developerThumbnail.collectAsStateWithLifecycle()
    val isVisionAnalyzing by vm.isVisionAnalyzing.collectAsStateWithLifecycle()
    val lastVisionResult by vm.lastVisionResult.collectAsStateWithLifecycle()
    val visionError by vm.visionError.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val sharePlainText: (String, String) -> Unit = { title, body ->
        if (body.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            runCatching {
                context.startActivity(Intent.createChooser(sendIntent, title))
            }
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showConsole by rememberSaveable { mutableStateOf(false) }
    var showVision by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            vm.dismissBanner()
        }
    }

    if (!onboardingCompleted) {
        SystemDeployScreen(
            persona = persona,
            selectedLanguage = voiceLanguage,
            scanSnapshot = lastScanSnapshot,
            isAnnouncingVoice = speakingMessageId == "deploy_announcement",
            onSelectLanguage = vm::setVoiceLanguage,
            onTogglePersona = vm::togglePersona,
            onRunSystemScan = vm::runSystemDeploymentScan,
            onSpeakDeploymentLine = vm::speakDeploymentAnnouncement,
            onCompleteDeploy = vm::completeSystemDeployment
        )
        return
    }

    if (showVision) {
        VisionScannerScreen(
            persona = persona,
            selectedLanguage = voiceLanguage,
            hasDeveloperReference = hasDeveloperReference,
            developerThumbnail = developerThumbnail,
            isAnalyzing = isVisionAnalyzing,
            lastResult = lastVisionResult,
            visionError = visionError,
            onScanBitmap = vm::scanVisionBitmap,
            onEnrollBitmap = vm::enrollDeveloperBitmap,
            onEnrollFromUri = vm::enrollDeveloperFromUri,
            onScanFromUri = vm::scanVisionFromUri,
            onClose = { showVision = false }
        )
        return
    }

    if (showSettings) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            SettingsScreen(
                persona = persona,
                settings = settings,
                backendStatus = backendStatus,
                memoryNotes = memoryNotes,
                onBack = { showSettings = false },
                onSwitchPersona = vm::switchPersona,
                onSaveEndpoint = { url, token ->
                    vm.updateSettings(
                        endpointUrl = url,
                        rawToken = if (token.isNotBlank()) token else null
                    )
                },
                onTestBackend = vm::testBackendConnection,
                onSelectModel = { vm.updateSettings(selectedModel = it) },
                onSelectLanguage = vm::setVoiceLanguage,
                onSelectEgoLevel = vm::setEgoLevel,
                onSaveOperatorName = vm::setOperatorName,
                onAddMemoryNote = vm::addMemoryNote,
                onDeleteMemoryNote = vm::deleteMemoryNote,
                onShareTelemetry = {
                    sharePlainText(
                        "JARVIS-VILLAIN Telemetry",
                        vm.collectDiagnosticsReport()
                    )
                },
                onRerunDeployScan = {
                    showSettings = false
                    showConsole = false
                    vm.reopenSystemDeployment()
                },
                onUpdateLimits = { retries, timeout, autoApprove, notifs ->
                    vm.updateSettings(
                        maxRetries = retries,
                        stepTimeoutSeconds = timeout,
                        autoApproveLowRisk = autoApprove,
                        notificationsEnabled = notifs
                    )
                },
                onUpdateTtsSettings = { autoSpeak, styleId ->
                    vm.updateSettings(ttsAutoSpeak = autoSpeak, ttsVoiceStyleId = styleId)
                },
                onSelectVoiceName = { vm.updateSettings(ttsVoiceName = it) },
                onSelectJarvisVoiceName = { vm.updateSettings(jarvisVoiceName = it) },
                onPreviewJarvisVoice = vm::previewJarvisVoice,
                onPreviewVoice = vm::previewVillainVoice,
                isSpeakingJarvisPreview = speakingMessageId == "jarvis_voice_preview",
                isSpeakingPreview = speakingMessageId == "voice_preview",
                isTtsSynthesizing = isTtsSynthesizing,
                hasDeveloperReference = hasDeveloperReference,
                developerThumbnail = developerThumbnail,
                onOpenVision = {
                    vm.stopLiveVoice()
                    showSettings = false
                    showVision = true
                },
                onEnrollDeveloperFromUri = vm::enrollDeveloperFromUri,
                onClearDeveloperReference = vm::clearDeveloperReference,
                modifier = Modifier.padding(padding)
            )
        }
        return
    }

    if (!showConsole) {
        LiveVoiceScreen(
            persona = persona,
            selectedLanguage = voiceLanguage,
            liveState = liveVoiceState,
            userTranscript = liveUserTranscript,
            aiTranscript = liveAiTranscript,
            isAiSpeaking = isLiveAiSpeaking,
            isMicMuted = isLiveMicMuted,
            onStartLive = vm::startLiveVoice,
            onStopLive = vm::stopLiveVoice,
            onToggleMicMute = vm::toggleLiveMicMute,
            onReplayAiVoice = vm::replayLiveReplyWithTts,
            onSendSpokenText = vm::sendLiveVoiceUtterance,
            onSelectLanguage = vm::setVoiceLanguage,
            onTogglePersona = vm::togglePersonaInLive,
            onOpenChat = {
                currentTab = AppTab.CHAT
                showConsole = true
            },
            onOpenConsole = {
                currentTab = AppTab.DASHBOARD
                showConsole = true
            },
            onOpenSettings = { showSettings = true },
            onOpenVision = { showVision = true },
            isDeveloperVerified = lastVisionResult?.status == VisionMatchStatus.DEVELOPER_MATCH
        )
        return
    }

    BackHandler {
        showConsole = false
    }



    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "${persona.displayName} // ${currentTab.label.uppercase()}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { showConsole = false },
                            modifier = Modifier.testTag("open_live_voice_topbar_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Return to live voice",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        PersonaSwitcherChip(
                            persona = persona,
                            onToggle = vm::togglePersona
                        )
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Open settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        AppTab.DASHBOARD -> DashboardScreen(
                            persona = persona,
                            backendStatus = backendStatus,
                            isWorkerPaused = isWorkerPaused,
                            tasks = tasks,
                            plugins = plugins,
                            proposals = proposals,
                            auditLogs = auditLogs,
                            onTogglePersona = vm::togglePersona,
                            onRunDiagnostic = {
                                vm.runQuickDiagnostic()
                                currentTab = AppTab.CONTROL
                            },
                            onPreviewVoice = vm::previewActivePersonaVoice,
                            isSpeakingPreview = speakingMessageId == "voice_preview" || speakingMessageId == "jarvis_voice_preview",
                            onOpenLiveVoice = { showConsole = false },
                            onOpenChat = { currentTab = AppTab.CHAT },
                            onOpenControl = { currentTab = AppTab.CONTROL },
                            onOpenEvolution = { currentTab = AppTab.EVOLUTION }
                        )
                        AppTab.CHAT -> ChatScreen(
                            persona = persona,
                            messages = messages,
                            streamingMessageId = streamingMessageId,
                            isBusy = isChatBusy,
                            ttsAutoSpeak = settings.ttsAutoSpeak,
                            speakingMessageId = speakingMessageId,
                            isTtsSynthesizing = isTtsSynthesizing,
                            onToggleAutoSpeak = {
                                vm.updateSettings(ttsAutoSpeak = !settings.ttsAutoSpeak)
                            },
                            onSpeakMessage = vm::speakMessage,
                            onSendMessage = vm::sendChatMessage,
                            onClearHistory = vm::clearChatHistory,
                            onShareTranscript = {
                                sharePlainText(
                                    "JARVIS-VILLAIN Chat Transcript",
                                    vm.buildShareableTranscript()
                                )
                            },
                            onOpenControl = { currentTab = AppTab.CONTROL }
                        )
                        AppTab.CONTROL -> ControlScreen(
                            tasks = tasks,
                            auditLogs = auditLogs,
                            isWorkerPaused = isWorkerPaused,
                            onToggleWorkerPause = vm::toggleWorkerPause,
                            onCreateTask = { directive -> vm.dispatchAutonomousTask(directive) },
                            onDecideApproval = vm::decideApproval,
                            onCancelTask = vm::cancelTask,
                            onRollbackTask = vm::rollbackTask
                        )
                        AppTab.PLUGINS -> PluginsScreen(
                            plugins = plugins,
                            onTogglePlugin = vm::togglePlugin,
                            onProbePlugin = vm::probePluginHealth
                        )
                        AppTab.EVOLUTION -> EvolutionScreen(
                            proposals = proposals,
                            isBusy = isEvolutionBusy,
                            onPropose = vm::proposeEvolution,
                            onEvaluate = vm::evaluateEvolution,
                            onStage = vm::stageEvolution,
                            onRollback = vm::rollbackEvolution
                        )
                    }
                }
            }
        }
    }
}
