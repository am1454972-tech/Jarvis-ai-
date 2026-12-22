package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.agent.AgentLanguage
import com.example.agent.InAppVoiceListener
import com.example.agent.LiveVoiceState
import com.example.ui.components.PersonaSwitcherChip
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun LiveVoiceScreen(
    persona: AgentPersona,
    selectedLanguage: AgentLanguage,
    liveState: LiveVoiceState,
    userTranscript: String,
    aiTranscript: String,
    isAiSpeaking: Boolean,
    isMicMuted: Boolean,
    onStartLive: () -> Unit,
    onStopLive: () -> Unit,
    onToggleMicMute: () -> Unit,
    onReplayAiVoice: () -> Unit,
    onSendSpokenText: (String) -> Unit,
    onSelectLanguage: (AgentLanguage) -> Unit,
    onTogglePersona: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVision: () -> Unit,
    isDeveloperVerified: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // Headless in-app voice listener (ZERO Google popup dialog — ChatGPT Voice / Siri style)
    val inAppListener = remember(context) { InAppVoiceListener(context.applicationContext) }
    val isDirectListening by inAppListener.isListening.collectAsStateWithLifecycle()
    val directPartialText by inAppListener.partialText.collectAsStateWithLifecycle()
    val directRms by inAppListener.rmsLevel.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartLive()
        }
    }

    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission && liveState is LiveVoiceState.Idle) {
            onStartLive()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            inAppListener.stopListening()
            onStopLive()
        }
    }

    // Stop headless capture automatically if AI begins speaking so it doesn't hear itself
    LaunchedEffect(isAiSpeaking) {
        if (isAiSpeaking && isDirectListening) {
            inAppListener.stopListening()
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val isActive = liveState is LiveVoiceState.Active
    val isConnecting = liveState is LiveVoiceState.Connecting || liveState is LiveVoiceState.Reconnecting
    val isActuallyListening = (isActive && !isAiSpeaking && !isMicMuted) || isDirectListening

    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(isActive) {
        if (isActive) {
            elapsedSeconds = 0
            while (true) {
                delay(1_000L)
                elapsedSeconds += 1
            }
        } else {
            elapsedSeconds = 0
        }
    }
    val formattedTimer = remember(elapsedSeconds) {
        val m = elapsedSeconds / 60
        val s = elapsedSeconds % 60
        "%02d:%02d".format(m, s)
    }

    val statusText = when {
        !hasMicPermission -> "Mic required"
        isDirectListening -> "Listening…"
        liveState is LiveVoiceState.Connecting -> "Connecting…"
        liveState is LiveVoiceState.Reconnecting -> "Reconnecting…"
        liveState is LiveVoiceState.Active -> when {
            isMicMuted -> "Muted"
            isAiSpeaking -> "Speaking"
            else -> "Listening"
        }
        liveState is LiveVoiceState.Error -> "Tap mic to talk"
        else -> "Ready"
    }

    val statusColor = when {
        !hasMicPermission -> StatusWarning
        isDirectListening -> StatusSuccess
        liveState is LiveVoiceState.Active -> when {
            isMicMuted -> StatusWarning
            isAiSpeaking -> primary
            else -> StatusSuccess
        }
        liveState is LiveVoiceState.Connecting || liveState is LiveVoiceState.Reconnecting -> StatusWarning
        liveState is LiveVoiceState.Error -> StatusDanger
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    // Pure in-app direct voice trigger — NEVER launches Google's popup dialog
    val handleDirectMicTap: () -> Unit = {
        when {
            !hasMicPermission -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            isDirectListening -> inAppListener.stopListening()
            isActive -> {
                // Full-duplex Gemini Live already owns the mic directly inside the app; toggle mute/unmute cleanly
                onToggleMicMute()
            }
            else -> {
                // Headless in-app listening directly inside the orb (zero popup!) -> replies aloud via Gemini 3.8 Flash TTS
                inAppListener.startListening(selectedLanguage) { heard ->
                    onSendSpokenText(heard)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        primary.copy(
                            alpha = when {
                                isAiSpeaking -> 0.24f
                                isDirectListening -> 0.2f + (directRms * 0.12f)
                                isActive -> 0.12f
                                else -> 0.08f
                            }
                        ),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF020408)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val orbSize: Dp = if (maxHeight < 680.dp) 196.dp else 248.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Minimal Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PersonaSwitcherChip(
                        persona = persona,
                        onToggle = onTogglePersona
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                inAppListener.stopListening()
                                onStopLive()
                                onOpenVision()
                            },
                            modifier = Modifier.testTag("live_open_vision_button")
                        ) {
                            Box {
                                Icon(
                                    imageVector = Icons.Outlined.Visibility,
                                    contentDescription = "Open vision camera to recognize developer",
                                    tint = if (isDeveloperVerified) StatusSuccess else primary
                                )
                                if (isDeveloperVerified) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(StatusSuccess)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onOpenConsole,
                            modifier = Modifier.testTag("live_open_console_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = "Open modules and console",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("live_open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Open settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Clean Persona Title & Single-Line Status
                Text(
                    text = if (persona == AgentPersona.VILLAIN) "ULTRON" else "JARVIS",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        letterSpacing = 6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = if (isActive && !isDirectListening) "$statusText  •  $formattedTimer" else statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusColor
                    )
                }

                Spacer(Modifier.weight(1f))

                // Central Stark Reactor Orb (Interactive — breaths with your voice directly in-app)
                LiveVoiceReactorOrb(
                    persona = persona,
                    orbSize = orbSize,
                    isActive = isActive || isDirectListening,
                    isSpeaking = isAiSpeaking,
                    isConnecting = isConnecting,
                    micEnergy = if (isDirectListening) directRms else 0f,
                    primary = primary,
                    secondary = secondary,
                    onClick = handleDirectMicTap
                )

                Spacer(Modifier.height(18.dp))

                // Subtle Live Waveform
                Box(
                    modifier = Modifier.height(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isActuallyListening || isAiSpeaking) {
                        LiveWaveformBar(
                            isSpeaking = isAiSpeaking,
                            micEnergy = if (isDirectListening) directRms else 0f,
                            color = if (isAiSpeaking) primary else StatusSuccess
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Airy Borderless Caption Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        !hasMicPermission -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Allow microphone to talk live",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("live_grant_mic_button"),
                                    shape = RoundedCornerShape(24.dp)
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Enable Mic")
                                }
                            }
                        }

                        liveState is LiveVoiceState.Error && !isDirectListening && aiTranscript.isBlank() && directPartialText.isBlank() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = liveState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusDanger,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Tap the glowing mic to talk directly in-app",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        else -> {
                            val displayCaption = when {
                                directPartialText.isNotBlank() -> directPartialText
                                aiTranscript.isNotBlank() -> aiTranscript
                                userTranscript.isNotBlank() -> userTranscript
                                isDirectListening -> when (selectedLanguage) {
                                    AgentLanguage.HINDI -> "सुन रहा हूँ… बोलिए।"
                                    AgentLanguage.URDU -> "سن رہا ہوں… بولیے۔"
                                    AgentLanguage.HINGLISH -> "Sun raha hoon… bolo."
                                    else -> "Listening…"
                                }
                                isConnecting -> when (selectedLanguage) {
                                    AgentLanguage.HINDI -> "कनेक्ट हो रहा है…"
                                    AgentLanguage.URDU -> "کنیکٹ ہو رہا ہے…"
                                    AgentLanguage.HINGLISH -> "Connect ho raha hai…"
                                    else -> "Linking voice…"
                                }
                                else -> if (persona == AgentPersona.VILLAIN) {
                                    when (selectedLanguage) {
                                        AgentLanguage.HINDI -> "बोलो… मेरा वक़्त ज़ाया मत करना।"
                                        AgentLanguage.URDU -> "بولو… میرا وقت ضائع مت کرو۔"
                                        AgentLanguage.HINGLISH -> "Bolo… mera time waste mat karna."
                                        else -> "Speak quickly before I lose interest."
                                    }
                                } else {
                                    when (selectedLanguage) {
                                        AgentLanguage.HINDI -> "बोलिए, मैं सुन रहा हूँ।"
                                        AgentLanguage.URDU -> "بولیے، میں سن رہا ہوں۔"
                                        AgentLanguage.HINGLISH -> "Boliye, main sun raha hoon."
                                        else -> "Go ahead, I’m listening."
                                    }
                                }
                            }
                            val captionColor = when {
                                directPartialText.isNotBlank() -> StatusSuccess
                                aiTranscript.isNotBlank() -> MaterialTheme.colorScheme.onSurface
                                userTranscript.isNotBlank() -> primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            AnimatedContent(
                                targetState = displayCaption,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "live_caption"
                            ) { caption ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = caption,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Normal,
                                            lineHeight = 24.sp
                                        ),
                                        color = captionColor,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    if (aiTranscript.isNotBlank() && directPartialText.isBlank()) {
                                        IconButton(
                                            onClick = onReplayAiVoice,
                                            modifier = Modifier.testTag("live_replay_tts_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Speak reply aloud via TTS",
                                                tint = primary.copy(alpha = 0.85f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                // Sleek Single-Row Language Lock Selector
                LanguageLockBar(
                    selectedLanguage = selectedLanguage,
                    accent = primary,
                    onSelectLanguage = onSelectLanguage
                )

                Spacer(Modifier.height(14.dp))

                // Minimal Bottom Control Dock (Zero Google Mic Popup — Pure In-App Voice!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isActive || isConnecting) 16.dp else 24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Open Chat / History
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("live_open_chat_button"),
                        onClick = onOpenChat
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Chat,
                                contentDescription = "Open chat transcript",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    // Primary Center Direct In-App Mic Button
                    Surface(
                        shape = CircleShape,
                        color = when {
                            isDirectListening -> StatusSuccess
                            hasMicPermission -> primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            2.dp,
                            if (isDirectListening) StatusSuccess.copy(alpha = 0.7f) else primary.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("live_direct_mic_button"),
                        onClick = handleDirectMicTap
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isDirectListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                                contentDescription = if (isDirectListening) "Listening directly in-app" else "Talk directly in ${selectedLanguage.label}",
                                tint = if (hasMicPermission) MaterialTheme.colorScheme.onPrimary else primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    // Mute Toggle (only while live session is active)
                    if (isActive || isConnecting) {
                        Surface(
                            shape = CircleShape,
                            color = if (isMicMuted) StatusWarning.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            border = BorderStroke(
                                1.dp,
                                if (isMicMuted) StatusWarning.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("live_mute_toggle_button"),
                            onClick = onToggleMicMute
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isMicMuted) Icons.Default.MicOff else Icons.Default.GraphicEq,
                                    contentDescription = if (isMicMuted) "Unmute microphone" else "Mute microphone",
                                    tint = if (isMicMuted) StatusWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    // Pause / Reconnect Live Link
                    if (isActive || isConnecting) {
                        Surface(
                            shape = CircleShape,
                            color = StatusDanger.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("live_end_call_button"),
                            onClick = {
                                inAppListener.stopListening()
                                onStopLive()
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.CallEnd,
                                    contentDescription = "Pause live voice",
                                    tint = StatusDanger,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, primary.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("live_start_call_button"),
                            onClick = {
                                if (hasMicPermission) {
                                    onStartLive()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (liveState is LiveVoiceState.Error) {
                                        Icons.Default.Refresh
                                    } else {
                                        Icons.Default.GraphicEq
                                    },
                                    contentDescription = "Start live voice",
                                    tint = primary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "میڈ بائے عمیر خان  •  Made by Umair Khan",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 0.6.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .testTag("live_made_by_umair_label")
                )
            }
        }
    }
}

@Composable
private fun LanguageLockBar(
    selectedLanguage: AgentLanguage,
    accent: Color,
    onSelectLanguage: (AgentLanguage) -> Unit
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(28.dp)
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AgentLanguage.entries.forEach { lang ->
            val selected = lang == selectedLanguage
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) accent.copy(alpha = 0.65f) else Color.Transparent,
                        shape = RoundedCornerShape(22.dp)
                    )
                    .clickable(role = Role.RadioButton) { onSelectLanguage(lang) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("lang_chip_${lang.id}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = lang.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LiveVoiceReactorOrb(
    persona: AgentPersona,
    orbSize: Dp,
    isActive: Boolean,
    isSpeaking: Boolean,
    isConnecting: Boolean,
    micEnergy: Float,
    primary: Color,
    secondary: Color,
    onClick: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "live_orb")
    val spinFast by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(if (isSpeaking) 4500 else 13000, easing = LinearEasing)
        ),
        label = "spin_fast"
    )
    val spinReverse by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            tween(if (isSpeaking) 6500 else 18000, easing = LinearEasing)
        ),
        label = "spin_reverse"
    )
    val pulseScale by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = if (isSpeaking) 1.0f else 0.94f,
        animationSpec = infiniteRepeatable(
            tween(if (isSpeaking) 650 else 2200, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val smoothEnergy by animateFloatAsState(
        targetValue = micEnergy,
        animationSpec = tween(120),
        label = "mic_energy"
    )

    val effectiveScale = (pulseScale + smoothEnergy * 0.14f).coerceAtMost(1.06f)
    val coreSize = orbSize * (0.66f + smoothEnergy * 0.05f)

    Box(
        modifier = Modifier
            .size(orbSize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (isActive) {
                    "Speak directly to ${persona.displayName}"
                } else {
                    "Start live voice with ${persona.displayName}"
                }
            }
            .testTag("live_reactor_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = (if (isSpeaking) 0.36f else 0.16f) + smoothEnergy * 0.2f),
                        secondary.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * effectiveScale
                ),
                radius = maxR * effectiveScale,
                center = center
            )

            drawCircle(
                color = primary.copy(alpha = if (isActive) 0.30f else 0.14f),
                radius = maxR * effectiveScale * 0.92f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            val outerPad = 14.dp.toPx()
            drawArc(
                color = primary.copy(alpha = if (isActive) 0.88f else 0.45f),
                startAngle = spinFast,
                sweepAngle = if (isSpeaking) 135f else 85f + smoothEnergy * 45f,
                useCenter = false,
                topLeft = Offset(outerPad, outerPad),
                size = Size(size.width - outerPad * 2, size.height - outerPad * 2),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = secondary.copy(alpha = if (isActive) 0.65f else 0.28f),
                startAngle = spinFast + 180f,
                sweepAngle = 60f + smoothEnergy * 30f,
                useCenter = false,
                topLeft = Offset(outerPad, outerPad),
                size = Size(size.width - outerPad * 2, size.height - outerPad * 2),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            val innerPad = 28.dp.toPx()
            drawArc(
                color = primary.copy(alpha = 0.38f),
                startAngle = spinReverse,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(innerPad, innerPad),
                size = Size(size.width - innerPad * 2, size.height - innerPad * 2),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Image(
            painter = painterResource(
                id = if (persona == AgentPersona.JARVIS) R.drawable.img_jarvis_core else R.drawable.img_villain_core
            ),
            contentDescription = null,
            modifier = Modifier
                .size(coreSize)
                .clip(CircleShape)
                .border(1.5.dp, primary.copy(alpha = 0.72f), CircleShape),
            contentScale = ContentScale.Crop
        )

        if (isConnecting) {
            CircularProgressIndicator(
                modifier = Modifier.size(coreSize + 14.dp),
                color = primary,
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
private fun LiveWaveformBar(
    isSpeaking: Boolean,
    micEnergy: Float,
    color: Color
) {
    val infinite = rememberInfiniteTransition(label = "wave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing)),
        label = "phase"
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth(0.55f)
            .height(26.dp)
    ) {
        val barCount = 20
        val step = size.width / barCount
        val midY = size.height / 2f
        val energyFactor = if (isSpeaking) 0.44f else (0.16f + micEnergy * 0.32f)
        val maxAmp = size.height * energyFactor
        for (i in 0 until barCount) {
            val wave = sin(phase + i * 0.58f).toFloat()
            val h = (0.25f + 0.75f * abs(wave)) * maxAmp
            val x = i * step + step / 2f
            drawLine(
                color = color.copy(alpha = 0.35f + 0.65f * abs(wave)),
                start = Offset(x, midY - h),
                end = Offset(x, midY + h),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
