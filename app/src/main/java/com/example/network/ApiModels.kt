package com.example.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ChatRequest(
    val message: String,
    val persona: String,
    val request_id: String
)

@JsonClass(generateAdapter = true)
data class ChatResponse(
    val request_id: String,
    val persona: String,
    val reply: String,
    val task_id: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateTaskRequest(
    val request: String,
    val persona: String
)

@JsonClass(generateAdapter = true)
data class TaskResponse(
    val task_id: String,
    val state: String,
    val request: String,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class HealthResponse(
    val status: String,
    val version: String,
    val worker_status: String = "idle",
    val active_tasks: Int = 0
)

@JsonClass(generateAdapter = true)
data class RemotePluginDto(
    val id: String,
    val name: String,
    val version: String,
    val enabled: Boolean,
    val health: String
)

@JsonClass(generateAdapter = true)
data class EvolutionStatusResponse(
    val current_branch: String,
    val pending_proposals: Int,
    val last_validation: String
)

@JsonClass(generateAdapter = true)
data class AuditEntryDto(
    val event: String,
    val task_id: String? = null,
    val timestamp: String
)
