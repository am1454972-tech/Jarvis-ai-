package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.agent.AgentLanguage
import com.example.agent.GeminiTtsService
import com.example.agent.UltronEgoLevel
import com.example.agent.VillainVoiceStyle
import com.example.data.MemoryNoteEntity
import com.example.ui.BackendStatus
import com.example.ui.SettingsState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TacticalPanel
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    persona: AgentPersona,
    settings: SettingsState,
    backendStatus: BackendStatus,
    memoryNotes: List<MemoryNoteEntity>,
    onBack: () -> Unit,
    onSwitchPersona: (AgentPersona) -> Unit,
    onSaveEndpoint: (String, String) -> Unit,
    onTestBackend: () -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectLanguage: (AgentLanguage) -> Unit,
    onSelectEgoLevel: (UltronEgoLevel) -> Unit,
    onSaveOperatorName: (String) -> Unit,
    onAddMemoryNote: (String) -> Unit,
    onDeleteMemoryNote: (String) -> Unit,
    onShareTelemetry: () -> Unit,
    onRerunDeployScan: () -> Unit,
    onUpdateLimits: (maxRetries: Int, timeoutSec: Int, autoApproveLow: Boolean, notifications: Boolean) -> Unit,
    onUpdateTtsSettings: (autoSpeak: Boolean, styleId: String) -> Unit,
    onSelectVoiceName: (String) -> Unit,
    onSelectJarvisVoiceName: (String) -> Unit,
    onPreviewJarvisVoice: () -> Unit,
    onPreviewVoice: () -> Unit,
    isSpeakingJarvisPreview: Boolean,
    isSpeakingPreview: Boolean,
    isTtsSynthesizing: Boolean,
    hasDeveloperReference: Boolean,
    developerThumbnail: Bitmap?,
    onOpenVision: () -> Unit,
    onEnrollDeveloperFromUri: (Uri) -> Unit,
    onClearDeveloperReference: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val developerPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onEnrollDeveloperFromUri(uri)
    }

    var endpointDraft by remember(settings.endpointUrl) { mutableStateOf(settings.endpointUrl) }
    var tokenDraft by remember { mutableStateOf("") }
    var operatorDraft by remember(settings.operatorName) { mutableStateOf(settings.operatorName) }
    var memoryDraft by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text("System Settings", style = MaterialTheme.typography.titleLarge)
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Operator Identity & Ultron Ego Intensity
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Operator & Ultron Ego Mode", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Control how ruthless and self-egotistical Ultron replies in Urdu, Hindi, and English.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UltronEgoLevel.entries.forEach { level ->
                            FilterChip(
                                selected = settings.egoLevelId == level.id,
                                onClick = { onSelectEgoLevel(level) },
                                label = { Text(level.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ego_level_${level.id}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = operatorDraft,
                            onValueChange = { operatorDraft = it },
                            label = { Text("Your Name / Callsign") },
                            placeholder = { Text("e.g., Ali") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("operator_name_input")
                        )
                        Button(
                            onClick = { onSaveOperatorName(operatorDraft) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_operator_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }

            // Persistent Memory Vault
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("Memory Vault", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(text = "${memoryNotes.size} SAVED", color = StatusInfo, leadingDot = false)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Facts saved here are remembered by both JARVIS & ULTRON across restarts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = memoryDraft,
                            onValueChange = { memoryDraft = it },
                            label = { Text("Add memory fact") },
                            placeholder = { Text("e.g., Reply in short savage Urdu") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("memory_note_input")
                        )
                        Button(
                            onClick = {
                                if (memoryDraft.isNotBlank()) {
                                    onAddMemoryNote(memoryDraft)
                                    memoryDraft = ""
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_memory_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Save memory note", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (memoryNotes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            memoryNotes.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "• ${item.note}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDeleteMemoryNote(item.id) },
                                        modifier = Modifier.testTag("delete_memory_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete memory note",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Backend Gateway Section
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("FastAPI Backend Gateway", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(
                            text = when (backendStatus) {
                                is BackendStatus.Connected -> "ONLINE"
                                is BackendStatus.Checking -> "PINGING"
                                is BackendStatus.Error -> "ERROR"
                                BackendStatus.Standalone -> "LOCAL"
                            },
                            color = when (backendStatus) {
                                is BackendStatus.Connected -> StatusSuccess
                                is BackendStatus.Error -> StatusWarning
                                else -> StatusInfo
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Optional HTTPS endpoint. Leave blank to operate standalone with Firebase AI Logic and Room.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = { endpointDraft = it },
                        label = { Text("HTTPS Endpoint URL") },
                        placeholder = { Text("https://your-gateway.example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_endpoint_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        label = {
                            Text(
                                if (settings.hasSavedToken) "Bearer Token (stored in Keystore — enter to replace)"
                                else "Bearer Auth Token (Android Keystore)"
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_token_input")
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveEndpoint(endpointDraft, tokenDraft)
                                tokenDraft = ""
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_endpoint_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Save Securely")
                        }
                        OutlinedButton(
                            onClick = {
                                onSaveEndpoint(endpointDraft, tokenDraft)
                                tokenDraft = ""
                                onTestBackend()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_backend_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Test Health")
                        }
                    }
                    if (backendStatus is BackendStatus.Error) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            backendStatus.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarning
                        )
                    }
                }
            }

            // AI Model Selection
            item {
                TacticalPanel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("AI Reasoning Provider", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Powered by Firebase AI Logic with App Check attestation (zero embedded API keys).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.selectedModel == "gemini-4-hydrogen",
                            onClick = { onSelectModel("gemini-4-hydrogen") },
                            label = { Text("gemini-4-hydrogen") },
                            modifier = Modifier.testTag("model_hydrogen_chip")
                        )
                        FilterChip(
                            selected = settings.selectedModel == "gemini-3.5-flash-lite",
                            onClick = { onSelectModel("gemini-3.5-flash-lite") },
                            label = { Text("flash-lite (fast)") },
                            modifier = Modifier.testTag("model_flash_lite_chip")
                        )
                    }
                }
            }

            // Gemini 3.8 Flash TTS Voice Synthesis
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("Gemini 3.8 Flash TTS Voice", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(
                            text = if (persona == AgentPersona.JARVIS) {
                                "JARVIS: ${settings.jarvisVoiceName.uppercase()}"
                            } else {
                                "ULTRON: ${settings.ttsVoiceName.uppercase()}"
                            },
                            color = StatusInfo,
                            leadingDot = false
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Uses ${GeminiTtsService.PRIMARY_TTS_MODEL} with separate voices for JARVIS and ULTRON via Firebase AI Logic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "JARVIS Voice (${settings.jarvisVoiceName})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GeminiTtsService.JARVIS_VOICE_OPTIONS.forEach { voice ->
                            FilterChip(
                                selected = settings.jarvisVoiceName.equals(voice, ignoreCase = true),
                                onClick = { onSelectJarvisVoiceName(voice) },
                                label = { Text(voice, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("jarvis_voice_actor_${voice.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onPreviewJarvisVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_preview_jarvis_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            if (isSpeakingJarvisPreview) Icons.Default.StopCircle else Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                isTtsSynthesizing && isSpeakingJarvisPreview -> "Synthesizing ${settings.jarvisVoiceName}..."
                                isSpeakingJarvisPreview -> "Stop JARVIS Preview"
                                else -> "Preview JARVIS (${settings.jarvisVoiceName})"
                            }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "ULTRON / Villain Voice (${settings.ttsVoiceName})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GeminiTtsService.VILLAIN_VOICE_OPTIONS.forEach { voice ->
                            FilterChip(
                                selected = settings.ttsVoiceName.equals(voice, ignoreCase = true),
                                onClick = { onSelectVoiceName(voice) },
                                label = { Text(voice, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("voice_actor_${voice.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VillainVoiceStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.ttsVoiceStyleId == style.id,
                                onClick = { onUpdateTtsSettings(settings.ttsAutoSpeak, style.id) },
                                label = { Text(style.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("voice_style_${style.id}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Language Lock",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Lock responses and mic recognition to one language so it never switches unexpectedly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AgentLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.voiceLanguageId == lang.id,
                                onClick = { onSelectLanguage(lang) },
                                label = { Text(lang.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("settings_lang_${lang.id}")
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Auto-speak AI replies", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.ttsAutoSpeak,
                            onCheckedChange = { onUpdateTtsSettings(it, settings.ttsVoiceStyleId) },
                            modifier = Modifier.testTag("tts_auto_speak_switch")
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onPreviewVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_preview_bodi_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            if (isSpeakingPreview) Icons.Default.StopCircle else Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                isTtsSynthesizing && isSpeakingPreview -> "Synthesizing ${settings.ttsVoiceName}..."
                                isSpeakingPreview -> "Stop ULTRON Preview"
                                else -> "Preview ULTRON (${settings.ttsVoiceName})"
                            }
                        )
                    }
                }
            }

            // Persona Preference
            item {
                TacticalPanel {
                    SectionHeader(title = "Default Persona", subtitle = "Visual theme, greeting style, and interpretation tone")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AgentPersona.entries.forEach { p ->
                            FilterChip(
                                selected = persona == p,
                                onClick = { onSwitchPersona(p) },
                                label = { Text(p.displayName) },
                                modifier = Modifier.testTag("settings_persona_${p.id}")
                            )
                        }
                    }
                }
            }

            // Execution Limits & Policy Gate
            item {
                TacticalPanel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Policy Gate & Execution Limits", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Max retries per step: ${settings.maxRetries}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.maxRetries.toFloat(),
                        onValueChange = {
                            onUpdateLimits(it.toInt(), settings.stepTimeoutSeconds, settings.autoApproveLowRisk, settings.notificationsEnabled)
                        },
                        valueRange = 0f..5f,
                        steps = 4
                    )
                    Text(
                        "Step timeout: ${settings.stepTimeoutSeconds}s",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.stepTimeoutSeconds.toFloat(),
                        onValueChange = {
                            onUpdateLimits(settings.maxRetries, it.toInt(), settings.autoApproveLowRisk, settings.notificationsEnabled)
                        },
                        valueRange = 10f..60f,
                        steps = 4
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-approve LOW risk tools", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "MEDIUM/HIGH tools always require explicit operator approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoApproveLowRisk,
                            onCheckedChange = {
                                onUpdateLimits(settings.maxRetries, settings.stepTimeoutSeconds, it, settings.notificationsEnabled)
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Operational notifications", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.notificationsEnabled,
                            onCheckedChange = {
                                onUpdateLimits(settings.maxRetries, settings.stepTimeoutSeconds, settings.autoApproveLowRisk, it)
                            }
                        )
                    }
                }
            }

            // Termux Quickstart Reference
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.outline) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Termux Companion CLI", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Companion FastAPI backend, YAML personas, plugins, and Termux scripts are scaffolded in the repository root.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "bash scripts/termux_setup.sh\nbash scripts/health_check.sh\nbash scripts/test.sh",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onShareTelemetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_telemetry_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share Live Device Telemetry")
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRerunDeployScan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("rerun_deploy_scan_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Re-run System Deployment Scan")
                    }
                }
            }

            // Developer Vision & Face ID
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Developer Vision & Face ID", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(
                            text = if (hasDeveloperReference) "ENROLLED" else "UNSET",
                            color = if (hasDeveloperReference) StatusSuccess else StatusWarning,
                            leadingDot = false
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (developerThumbnail != null) {
                            Image(
                                bitmap = developerThumbnail.asImageBitmap(),
                                contentDescription = "Saved developer reference photo",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, StatusSuccess, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Text(
                            "Includes Umair Khan's 3 reference photos (with & without glasses) stored privately on-device. Cameras never open without your permission.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenVision,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_open_vision_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Open Vision")
                        }
                        OutlinedButton(
                            onClick = {
                                developerPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_pick_dev_photo_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Pick Photo")
                        }
                    }
                    if (hasDeveloperReference) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onClearDeveloperReference,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_clear_dev_photo_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Clear Developer Face ID")
                        }
                    }
                }
            }

            // Creator Attribution
            item {
                TacticalPanel(borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)) {
                    Text(
                        "میڈ بائے عمیر خان  •  Made by Umair Khan (Age 18)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Engineered as an autonomous dual-persona AI voice assistant supporting Urdu, Hindi, Hinglish, and English.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
