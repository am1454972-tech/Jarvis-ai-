package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.agent.PersonaManager
import com.example.data.AgentTaskEntity
import com.example.data.AuditLogEntity
import com.example.data.EvolutionProposalEntity
import com.example.data.PluginEntity
import com.example.data.TaskState
import com.example.ui.BackendStatus
import com.example.ui.components.ReactorHeroOrb
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TacticalPanel
import com.example.ui.components.formatTime
import com.example.ui.components.stateColor
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.LocalTacticalExtras
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun DashboardScreen(
    persona: AgentPersona,
    backendStatus: BackendStatus,
    isWorkerPaused: Boolean,
    tasks: List<AgentTaskEntity>,
    plugins: List<PluginEntity>,
    proposals: List<EvolutionProposalEntity>,
    auditLogs: List<AuditLogEntity>,
    onTogglePersona: () -> Unit,
    onRunDiagnostic: () -> Unit,
    onPreviewVoice: () -> Unit,
    isSpeakingPreview: Boolean,
    onOpenLiveVoice: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenControl: () -> Unit,
    onOpenEvolution: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = PersonaManager.profileFor(persona)
    val extras = LocalTacticalExtras.current
    val activeTasks = tasks.count {
        runCatching { !TaskState.valueOf(it.state).isTerminal }.getOrDefault(false)
    }
    val pendingApprovals = tasks.count { it.state == TaskState.WAITING_FOR_APPROVAL.name }
    val enabledPlugins = plugins.count { it.enabled }
    val pendingProposals = proposals.count { it.status == "PROPOSED" || it.status == "VALIDATING" }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Command Core Card
        item {
            TacticalPanel(
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                contentPadding = 20.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ReactorHeroOrb(persona = persona, size = 112.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(
                            text = if (isWorkerPaused) "WORKER PAUSED" else "CORE ONLINE",
                            color = if (isWorkerPaused) StatusWarning else StatusSuccess
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = persona.codeName,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = persona.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = profile.greeting,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRunDiagnostic,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("run_diagnostics_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Audit", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onTogglePersona,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("toggle_persona_hero_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = if (persona == AgentPersona.JARVIS) "Villain Mode" else "JARVIS Mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenLiveVoice,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_live_voice_hero_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Talk Live", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onPreviewVoice,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("preview_bodi_voice_hero_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            if (isSpeakingPreview) Icons.Default.StopCircle else Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isSpeakingPreview) "Stop" else "Test ${persona.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        // System Telemetry Grid (2x2)
        item {
            SectionHeader(title = "System Telemetry", subtitle = "Live local orchestrator & gateway status")
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        icon = Icons.Default.Hub,
                        label = "BACKEND",
                        value = when (backendStatus) {
                            is BackendStatus.Connected -> "ONLINE"
                            is BackendStatus.Checking -> "PINGING"
                            is BackendStatus.Error -> "ERROR"
                            BackendStatus.Standalone -> "LOCAL"
                        },
                        subtext = when (backendStatus) {
                            is BackendStatus.Connected -> "v${backendStatus.version} • ${backendStatus.workers}"
                            is BackendStatus.Checking -> "Probing /api/v1/health"
                            is BackendStatus.Error -> backendStatus.message
                            BackendStatus.Standalone -> "On-device + Firebase AI"
                        },
                        accent = when (backendStatus) {
                            is BackendStatus.Connected -> StatusSuccess
                            is BackendStatus.Error -> StatusWarning
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        icon = Icons.Default.Terminal,
                        label = "ACTIVE TASKS",
                        value = activeTasks.toString(),
                        subtext = "$pendingApprovals awaiting gate",
                        accent = if (pendingApprovals > 0) StatusWarning else StatusInfo,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenControl)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        icon = Icons.Default.Extension,
                        label = "PLUGINS",
                        value = "$enabledPlugins/${plugins.size}",
                        subtext = "Scoped permissions",
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        icon = Icons.Default.Security,
                        label = "EVOLUTION",
                        value = "$pendingProposals",
                        subtext = "Pending branches",
                        accent = if (pendingProposals > 0) StatusWarning else StatusSuccess,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenEvolution)
                    )
                }
            }
        }

        // Architecture Separation Banner
        item {
            TacticalPanel(
                borderColor = extras.subtleBorder,
                contentPadding = 14.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Isolation verified",
                        tint = StatusSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PERSONA → PLANNER → POLICY GATE → TOOL REGISTRY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Personas never execute shell commands, access secrets, or bypass approval gates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Quick Launch Action Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_chat_banner")
                    .clickable(onClick = onOpenChat),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Open Neural Command Channel",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Stream live ${persona.displayName} reasoning or dispatch planned tasks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open chat",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Recent Activity Feed
        item {
            SectionHeader(
                title = "Recent Activity",
                subtitle = "Immutable local audit trail"
            )
        }

        items(auditLogs.take(6), key = { it.id }) { log ->
            TacticalPanel(contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatusPill(
                        text = log.actor.take(6),
                        color = stateColor(log.severity),
                        leadingDot = false
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${log.eventType} • ${formatTime(log.timestamp)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    subtext: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    TacticalPanel(
        modifier = modifier,
        borderColor = accent.copy(alpha = 0.35f),
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtext,
            style = MaterialTheme.typography.bodySmall,
            color = accent.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
