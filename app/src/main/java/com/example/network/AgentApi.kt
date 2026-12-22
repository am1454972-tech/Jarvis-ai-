package com.example.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface AgentApi {
    @POST("api/v1/chat")
    suspend fun sendChat(@Body request: ChatRequest): Response<ChatResponse>

    @POST("api/v1/tasks")
    suspend fun createTask(@Body request: CreateTaskRequest): Response<TaskResponse>

    @GET("api/v1/tasks/{task_id}")
    suspend fun getTask(@Path("task_id") taskId: String): Response<TaskResponse>

    @POST("api/v1/tasks/{task_id}/cancel")
    suspend fun cancelTask(@Path("task_id") taskId: String): Response<TaskResponse>

    @GET("api/v1/health")
    suspend fun getHealth(): Response<HealthResponse>

    @GET("api/v1/plugins")
    suspend fun getPlugins(): Response<List<RemotePluginDto>>

    @POST("api/v1/plugins/{plugin_id}/enable")
    suspend fun enablePlugin(@Path("plugin_id") pluginId: String): Response<RemotePluginDto>

    @POST("api/v1/plugins/{plugin_id}/disable")
    suspend fun disablePlugin(@Path("plugin_id") pluginId: String): Response<RemotePluginDto>

    @GET("api/v1/evolution/status")
    suspend fun getEvolutionStatus(): Response<EvolutionStatusResponse>

    @GET("api/v1/audit")
    suspend fun getAudit(): Response<List<AuditEntryDto>>
}
