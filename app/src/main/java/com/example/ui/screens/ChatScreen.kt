package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.agent.PersonaManager
import com.example.data.ChatMessageEntity
import com.example.ui.components.StatusPill
import com.example.ui.components.TacticalPanel
import com.example.ui.components.formatTime
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.LocalTacticalExtras
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess

@Composable
fun ChatScreen(
    persona: AgentPersona,
    messages: List<ChatMessageEntity>,
    streamingMessageId: String?,
    isBusy: Boolean,
    ttsAutoSpeak: Boolean,
    speakingMessageId: String?,
    isTtsSynthesizing: Boolean,
    onToggleAutoSpeak: () -> Unit,
    onSpeakMessage: (String, String, AgentPersona) -> Unit,
    onSendMessage: (String, Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onShareTranscript: () -> Unit,
    onOpenControl: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = PersonaManager.profileFor(persona)
    val extras = LocalTacticalExtras.current
    var input by rememberSaveable { mutableStateOf("") }
    var executeAsTask by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Compact Mode Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !executeAsTask,
                onClick = { executeAsTask = false },
                label = { Text("Dialogue", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("chat_mode_dialogue")
            )
            FilterChip(
                selected = executeAsTask,
                onClick = { executeAsTask = true },
                label = { Text("Plan & Execute", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("chat_mode_task")
            )
            FilterChip(
                selected = ttsAutoSpeak,
                onClick = onToggleAutoSpeak,
                label = { Text("Voice", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(
                        if (ttsAutoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (ttsAutoSpeak) "Auto-speak enabled" else "Auto-speak muted",
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("chat_tts_auto_toggle")
            )
            Spacer(Modifier.weight(1f))
            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = onShareTranscript,
                    modifier = Modifier.testTag("share_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share conversation transcript",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onClearHistory,
                    modifier = Modifier.testTag("clear_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear conversation history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    TacticalPanel(
                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        contentPadding = 18.dp
                    ) {
                        Text(
                            text = "${persona.displayName} CHANNEL READY",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = profile.greeting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Toggle 'Plan & Execute' to route requests through the Task Planner, Policy Gate, and Scoped Tool Registry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                val isStreaming = msg.id == streamingMessageId
                val msgPersona = if (msg.personaId.equals("villain", ignoreCase = true)) {
                    AgentPersona.VILLAIN
                } else {
                    AgentPersona.JARVIS
                }
                ChatBubble(
                    message = msg,
                    isUser = isUser,
                    isStreaming = isStreaming,
                    isSpeaking = speakingMessageId == msg.id && !isTtsSynthesizing,
                    isSynthesizingAudio = speakingMessageId == msg.id && isTtsSynthesizing,
                    borderColor = if (msg.isError) StatusDanger.copy(alpha = 0.6f) else extras.subtleBorder,
                    onSpeakClick = { onSpeakMessage(msg.id, msg.content, msgPersona) },
                    onTaskClick = onOpenControl
                )
            }
        }

        // Quick Prompt Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            profile.quickPrompts.forEach { prompt ->
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, extras.subtleBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .clickable(enabled = !isBusy) { onSendMessage(prompt, executeAsTask) }
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Composer Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        text = if (executeAsTask) {
                            "Directive for autonomous planner..."
                        } else {
                            "Message ${persona.displayName}..."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input"),
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = extras.subtleBorder,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (input.isNotBlank() && !isBusy) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .size(52.dp)
                    .testTag("send_message_button")
                    .clickable(enabled = input.isNotBlank() && !isBusy) {
                        val toSend = input
                        input = ""
                        onSendMessage(toSend, executeAsTask)
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = if (input.isNotBlank()) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    isUser: Boolean,
    isStreaming: Boolean,
    isSpeaking: Boolean,
    isSynthesizingAudio: Boolean,
    borderColor: Color,
    onSpeakClick: () -> Unit,
    onTaskClick: () -> Unit
) {
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val bubbleColor = when {
        isUser -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        message.isError -> StatusDanger.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surface
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = bubbleColor,
            border = BorderStroke(
                width = 1.dp,
                color = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else borderColor
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isUser) "OPERATOR" else message.personaId.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.isError) StatusDanger else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = formatTime(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isStreaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(10.dp),
                            strokeWidth = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!isUser && !message.isError && !isStreaming && message.content.isNotBlank()) {
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = onSpeakClick,
                            modifier = Modifier.testTag("speak_msg_${message.id}")
                        ) {
                            when {
                                isSynthesizingAudio -> CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                isSpeaking -> Icon(
                                    Icons.Default.StopCircle,
                                    contentDescription = "Stop speaking",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                else -> Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = "Speak reply aloud",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (message.isError) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = "Error",
                            tint = StatusDanger,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusDanger
                        )
                    }
                } else {
                    Text(
                        text = message.content.ifEmpty { "Synthesizing response..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (message.taskId != null && message.toolSummary != null) {
                    Spacer(Modifier.height(8.dp))
                    StatusPill(
                        text = "${message.taskId} • ${message.toolSummary}",
                        color = StatusSuccess,
                        modifier = Modifier.clickable(onClick = onTaskClick)
                    )
                }
            }
        }
    }
}
