package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        AgentTaskEntity::class,
        PluginEntity::class,
        EvolutionProposalEntity::class,
        AuditLogEntity::class,
        MemoryNoteEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun taskDao(): TaskDao
    abstract fun pluginDao(): PluginDao
    abstract fun evolutionDao(): EvolutionDao
    abstract fun auditDao(): AuditDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `memory_notes` (
                        `id` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_villain_agent.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object DefaultRegistrySeed {
    val bundledPlugins = listOf(
        PluginEntity(
            id = "plg-termux-bridge",
            name = "Termux CLI Bridge",
            version = "1.4.0",
            description = "Scoped wrapper for authorized Termux scripts, git sync, and environment verification.",
            category = "AUTOMATION",
            enabled = true,
            riskLevel = RiskLevel.MEDIUM.name,
            permissionsCsv = "script:read,git:status,env:inspect",
            healthStatus = "HEALTHY",
            updateStatus = "UP_TO_DATE",
            entryPoint = "plugins/examples/termux_bridge.py"
        ),
        PluginEntity(
            id = "plg-policy-guard",
            name = "Policy & Input Isolator",
            version = "2.1.0",
            description = "Enforces separation between Persona output and tool invocation with strict schema checks.",
            category = "SECURITY",
            enabled = true,
            riskLevel = RiskLevel.LOW.name,
            permissionsCsv = "policy:evaluate,audit:write",
            healthStatus = "HEALTHY",
            updateStatus = "UP_TO_DATE",
            entryPoint = "backend/app/security/input_isolation.py"
        ),
        PluginEntity(
            id = "plg-git-sentinel",
            name = "Git Evolution Sentinel",
            version = "1.2.3",
            description = "Monitors isolated evolution branches, runs diff safety checks, and prepares rollback tags.",
            category = "EVOLUTION",
            enabled = true,
            riskLevel = RiskLevel.HIGH.name,
            permissionsCsv = "git:branch,git:diff,git:tag",
            healthStatus = "HEALTHY",
            updateStatus = "UPDATE_AVAILABLE",
            entryPoint = "backend/app/evolution/git_manager.py"
        ),
        PluginEntity(
            id = "plg-webhook-relay",
            name = "Webhook Relay",
            version = "1.0.8",
            description = "Dispatches signed HTTPS status notifications to configured FastAPI or CI endpoints.",
            category = "NETWORK",
            enabled = false,
            riskLevel = RiskLevel.MEDIUM.name,
            permissionsCsv = "network:https_post",
            healthStatus = "DISABLED",
            updateStatus = "UP_TO_DATE",
            entryPoint = "backend/app/tools/webhook.py"
        ),
        PluginEntity(
            id = "plg-spec-verifier",
            name = "Result Spec Verifier",
            version = "1.5.1",
            description = "Validates structured JSON task plans and tool execution outputs before task completion.",
            category = "CORE",
            enabled = true,
            riskLevel = RiskLevel.LOW.name,
            permissionsCsv = "task:verify,schema:read",
            healthStatus = "HEALTHY",
            updateStatus = "UP_TO_DATE",
            entryPoint = "backend/app/core/result_verifier.py"
        )
    )

    val baselineProposals = listOf(
        EvolutionProposalEntity(
            id = "evo-001",
            title = "Retry Backoff Jitter on Transient 503",
            description = "Add bounded exponential backoff with jitter to backend webhook and LLM failover adapters.",
            branchName = "evolution/retry-backoff-jitter",
            targetModule = "backend/app/core/retry.py",
            riskLevel = RiskLevel.LOW.name,
            status = "APPROVED",
            testStatus = "PASSED",
            securityStatus = "VERIFIED",
            diffPreview = "+ delay = min(max_delay, base * (2 ** attempt)) + random.uniform(0, 0.35)\n- delay = base * attempt",
            evaluationNotes = "Verified deterministic ceiling <= 30s; eliminates synchronized retry storms."
        ),
        EvolutionProposalEntity(
            id = "evo-002",
            title = "Strict Tool Schema Allow-List Gate",
            description = "Reject unknown parameter keys prior to tool execution to harden against prompt injection.",
            branchName = "evolution/strict-tool-allowlist",
            targetModule = "backend/app/core/policy_engine.py",
            riskLevel = RiskLevel.MEDIUM.name,
            status = "PROPOSED",
            testStatus = "PASSED",
            securityStatus = "PENDING",
            diffPreview = "+ extra = set(params.keys()) - set(tool.allowed_params)\n+ if extra: raise PolicyViolationError(extra)",
            evaluationNotes = "Requires security review and explicit approval before staging."
        )
    )
}
