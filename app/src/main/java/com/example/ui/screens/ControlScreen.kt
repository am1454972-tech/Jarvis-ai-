package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AgentTaskEntity
import com.example.data.AuditLogEntity
import com.example.data.TaskState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TacticalPanel
import com.example.ui.components.formatTime
import com.example.ui.components.riskColor
import com.example.ui.components.stateColor
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import org.json.JSONArray

@Composable
fun ControlScreen(
    tasks: List<AgentTaskEntity>,
    auditLogs: List<AuditLogEntity>,
    isWorkerPaused: Boolean,
    onToggleWorkerPause: () -> Unit,
    onCreateTask: (String) -> Unit,
    onDecideApproval: (String, Boolean) -> Unit,
    onCancelTask: (String) -> Unit,
    onRollbackTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var newDirective by rememberSaveable { mutableStateOf("") }

    val pendingApprovals = tasks.filter { it.state == TaskState.WAITING_FOR_APPROVAL.name }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Dispatch Autonomous Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "The Task Planner converts your goal into scoped tool steps and enforces Policy Gate approvals.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newDirective,
                        onValueChange = { newDirective = it },
                        label = { Text("Task Directive") },
                        placeholder = { Text("e.g., Audit plugins and inspect evolution branches") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_task_input"),
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newDirective.isNotBlank()) {
                            onCreateTask(newDirective)
                            newDirective = ""
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_task_button")
                ) {
                    Text("Plan & Queue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Worker Control Bar
        item {
            TacticalPanel(
                borderColor = if (isWorkerPaused) StatusWarning.copy(alpha = 0.5f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                contentPadding = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "ORCHESTRATOR WORKER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (isWorkerPaused) "PAUSED" else "ACTIVE",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isWorkerPaused) StatusWarning else StatusSuccess,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onToggleWorkerPause,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("toggle_worker_pause_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                if (isWorkerPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (isWorkerPaused) "Resume worker" else "Pause worker",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isWorkerPaused) "Resume" else "Pause")
                        }
                        Button(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("new_task_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Task")
                        }
                    }
                }
            }
        }

        // Pending Approvals Gate
        if (pendingApprovals.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Policy Gate Approvals (${pendingApprovals.size})",
                    subtitle = "Human-in-the-loop required for MEDIUM/HIGH risk tools"
                )
            }
            items(pendingApprovals, key = { "approval_${it.taskId}" }) { task ->
                TacticalPanel(borderColor = StatusWarning.copy(alpha = 0.7f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = "Policy gate", tint = StatusWarning)
                        Text(
                            task.taskId,
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusWarning,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        StatusPill(text = task.riskLevel, color = riskColor(task.riskLevel))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = task.pendingApprovalStep ?: task.request,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onDecideApproval(task.taskId, true) },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("approve_task_${task.taskId}")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Approve")
                        }
                        OutlinedButton(
                            onClick = { onDecideApproval(task.taskId, false) },
                            border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("deny_task_${task.taskId}")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Deny", color = StatusDanger)
                        }
                    }
                }
            }
        }

        // Execution History
        item {
            SectionHeader(
                title = "Execution History (${tasks.size})",
                subtitle = "Verified state machine transitions & tool outputs"
            )
        }

        if (tasks.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.Terminal,
                    title = "No Autonomous Tasks Yet",
                    description = "Tap '+ Task' above or run diagnostics from the Command dashboard to inspect live orchestration."
                )
            }
        } else {
            items(tasks, key = { it.taskId }) { task ->
                TaskCard(
                    task = task,
                    onCancel = { onCancelTask(task.taskId) },
                    onRollback = { onRollbackTask(task.taskId) }
                )
            }
        }

        // Audit Trail Section
        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader(title = "Audit Log", subtitle = "Structured operational & security events")
        }
        items(auditLogs.take(15), key = { "audit_${it.id}" }) { log ->
            TacticalPanel(contentPadding = 10.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${log.actor} • ${log.eventType}",
                        style = MaterialTheme.typography.labelSmall,
                        color = stateColor(log.severity)
                    )
                    Text(
                        formatTime(log.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    log.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: AgentTaskEntity,
    onCancel: () -> Unit,
    onRollback: () -> Unit
) {
    val stateEnum = runCatching { TaskState.valueOf(task.state) }.getOrDefault(TaskState.CREATED)
    val progress = if (task.totalSteps > 0) {
        (task.currentStepIndex.toFloat() / task.totalSteps.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val parsedResults = runCatching {
        val arr = JSONArray(task.resultsJson)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            "[${o.optString("status")}] ${o.optString("toolName")}: ${o.optString("output").take(140)}"
        }
    }.getOrDefault(emptyList())

    TacticalPanel(borderColor = stateColor(task.state).copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                task.taskId,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(text = task.riskLevel, color = riskColor(task.riskLevel), leadingDot = false)
                StatusPill(text = stateEnum.label, color = stateColor(task.state))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            task.request,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!task.summary.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                task.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (task.totalSteps > 0) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (stateEnum == TaskState.COMPLETED) 1f else progress },
                modifier = Modifier.fillMaxWidth(),
                color = stateColor(task.state),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Step ${task.currentStepIndex}/${task.totalSteps} • retries=${task.retryCount} • verified=${task.verified}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (parsedResults.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                parsedResults.forEach { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (!task.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Error: ${task.errorMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = StatusDanger
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!stateEnum.isTerminal) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_task_${task.taskId}"),
                    border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel", color = StatusDanger)
                }
            }
            if (stateEnum == TaskState.COMPLETED || stateEnum == TaskState.FAILED) {
                OutlinedButton(
                    onClick = onRollback,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("rollback_task_${task.taskId}")
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Rollback")
                }
            }
        }
    }
}
