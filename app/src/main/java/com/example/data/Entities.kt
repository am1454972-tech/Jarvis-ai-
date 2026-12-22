package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class TaskState(val label: String, val isTerminal: Boolean) {
    CREATED("CREATED", false),
    PLANNING("PLANNING", false),
    WAITING_FOR_APPROVAL("AWAITING APPROVAL", false),
    QUEUED("QUEUED", false),
    RUNNING("RUNNING", false),
    VERIFYING("VERIFYING", false),
    COMPLETED("COMPLETED", true),
    FAILED("FAILED", true),
    CANCELLED("CANCELLED", true),
    ROLLED_BACK("ROLLED BACK", true)
}

enum class RiskLevel(val label: String, val requiresApprovalByDefault: Boolean) {
    LOW("LOW", false),
    MEDIUM("MEDIUM", true),
    HIGH("HIGH", true),
    CRITICAL("CRITICAL", true)
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val role: String, // "user", "assistant", "system"
    val personaId: String,
    val content: String,
    val taskId: String? = null,
    val toolSummary: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey val taskId: String,
    val request: String,
    val personaId: String,
    val state: String, // TaskState.name
    val riskLevel: String, // RiskLevel.name
    val planJson: String = "[]",
    val resultsJson: String = "[]",
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val pendingApprovalStep: String? = null,
    val summary: String? = null,
    val errorMessage: String? = null,
    val verified: Boolean = false,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "plugins")
data class PluginEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val category: String,
    val enabled: Boolean,
    val riskLevel: String,
    val permissionsCsv: String,
    val healthStatus: String, // "HEALTHY", "DEGRADED", "DISABLED", "UNKNOWN"
    val updateStatus: String, // "UP_TO_DATE", "UPDATE_AVAILABLE"
    val entryPoint: String,
    val lastCheckedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "evolution_proposals")
data class EvolutionProposalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val branchName: String,
    val targetModule: String,
    val riskLevel: String,
    val status: String, // "PROPOSED", "VALIDATING", "APPROVED", "STAGED", "ROLLED_BACK", "REJECTED"
    val testStatus: String, // "PENDING", "PASSED", "FAILED"
    val securityStatus: String, // "PENDING", "VERIFIED", "FLAGGED"
    val diffPreview: String,
    val evaluationNotes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String,
    val actor: String, // "ORCHESTRATOR", "POLICY_GATE", "PLUGIN_MGR", "EVOLUTION", "PERSONA", "USER"
    val taskId: String? = null,
    val severity: String, // "INFO", "WARN", "ERROR", "SECURITY"
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey val id: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis()
)
