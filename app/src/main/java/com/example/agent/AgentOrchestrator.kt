package com.example.agent

import android.util.Log
import com.example.data.AgentTaskEntity
import com.example.data.AuditDao
import com.example.data.AuditLogEntity
import com.example.data.RiskLevel
import com.example.data.TaskDao
import com.example.data.TaskState
import com.example.security.SecureTokenStore
import com.example.ui.theme.AgentPersona
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "AgentOrchestrator"

/**
 * Central autonomous task orchestrator enforcing:
 *   CREATED -> PLANNING -> QUEUED -> [WAITING_FOR_APPROVAL] -> RUNNING -> VERIFYING -> COMPLETED
 * with per-task locks, retry policy, policy gate approval suspension, cancellation,
 * rollback support, result verification, and immutable audit logging.
 */
class AgentOrchestrator(
    private val taskDao: TaskDao,
    private val auditDao: AuditDao,
    private val toolRegistry: ScopedToolRegistry,
    private val aiService: GeminiAiService,
    private val tokenStore: SecureTokenStore
) {
    private val taskLocks = ConcurrentHashMap<String, Mutex>()
    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    var isWorkerPaused: Boolean = false

    fun registerJob(taskId: String, job: Job) {
        activeJobs[taskId] = job
    }

    fun approvePendingStep(taskId: String, approved: Boolean) {
        pendingApprovals.remove(taskId)?.complete(approved)
    }

    suspend fun cancelTask(taskId: String) {
        pendingApprovals.remove(taskId)?.complete(false)
        activeJobs.remove(taskId)?.cancel()
        val current = taskDao.getById(taskId) ?: return
        val fromState = runCatching { TaskState.valueOf(current.state) }.getOrDefault(TaskState.RUNNING)
        if (!fromState.isTerminal) {
            taskDao.upsert(
                current.copy(
                    state = TaskState.CANCELLED.name,
                    pendingApprovalStep = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            audit("task_cancelled", "USER", taskId, "WARN", "Task cancelled by operator.")
        }
    }

    suspend fun rollbackTask(taskId: String) {
        val current = taskDao.getById(taskId) ?: return
        val fromState = runCatching { TaskState.valueOf(current.state) }.getOrDefault(TaskState.FAILED)
        if (TaskStateMachine.canTransition(fromState, TaskState.ROLLED_BACK)) {
            taskDao.upsert(
                current.copy(
                    state = TaskState.ROLLED_BACK.name,
                    pendingApprovalStep = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            audit("task_rolled_back", "ORCHESTRATOR", taskId, "WARN", "Task state rolled back to baseline.")
        }
    }

    suspend fun createAndRunTask(
        request: String,
        persona: AgentPersona,
        presetPlan: List<PlannedStep>? = null,
        onCompletedSummary: (suspend (String, AgentTaskEntity) -> Unit)? = null
    ): AgentTaskEntity {
        require(request.isNotBlank() && request.length <= 10_000) { "Invalid task request" }
        val taskId = "TSK-${UUID.randomUUID().toString().take(8).uppercase()}"
        val lock = taskLocks.computeIfAbsent(taskId) { Mutex() }

        var task = AgentTaskEntity(
            taskId = taskId,
            request = request.trim(),
            personaId = persona.id,
            state = TaskState.CREATED.name,
            riskLevel = RiskLevel.LOW.name
        )
        taskDao.upsert(task)
        audit("task_created", "ORCHESTRATOR", taskId, "INFO", "Task registered: ${request.take(80)}")

        return lock.withLock {
            try {
                // PLANNING
                task = transition(task, TaskState.PLANNING)
                val (planSummary, planSteps) = if (presetPlan != null) {
                    "Preset operational plan" to presetPlan
                } else {
                    try {
                        aiService.generateTaskPlan(
                            request = task.request,
                            preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "AI planner unavailable; using deterministic fallback diagnostic plan", e)
                        audit(
                            "planner_fallback",
                            "ORCHESTRATOR",
                            taskId,
                            "WARN",
                            "AI planner error (${e.localizedMessage ?: e.javaClass.simpleName}); applying safe read-only fallback."
                        )
                        "Fallback read-only diagnostics (AI planner unavailable)" to listOf(
                            PlannedStep(0, "system_diagnostics", "Inspect local runtime & network state", RiskLevel.LOW),
                            PlannedStep(1, "policy_audit", "Verify security isolation rules", RiskLevel.LOW)
                        )
                    }
                }

                val highestRisk = planSteps.maxByOrNull { it.riskLevel.ordinal }?.riskLevel ?: RiskLevel.LOW
                task = transition(
                    task.copy(
                        planJson = encodePlan(planSteps),
                        totalSteps = planSteps.size,
                        riskLevel = highestRisk.name,
                        summary = planSummary
                    ),
                    TaskState.QUEUED
                )
                audit("plan_ready", "ORCHESTRATOR", taskId, "INFO", "Planned ${planSteps.size} step(s), max risk=${highestRisk.label}")

                val results = mutableListOf<ToolResult>()
                val stepTimeoutMs = tokenStore.stepTimeoutSeconds * 1000L
                val maxRetries = tokenStore.maxRetries

                for (step in planSteps) {
                    while (isWorkerPaused) {
                        delay(400)
                    }

                    // POLICY AND PERMISSION GATE
                    if (toolRegistry.requiresApproval(step, tokenStore.autoApproveLowRisk)) {
                        val deferred = CompletableDeferred<Boolean>()
                        pendingApprovals[taskId] = deferred
                        task = transition(
                            task.copy(
                                currentStepIndex = step.stepIndex,
                                pendingApprovalStep = "${step.toolName} (${step.riskLevel.label}): ${step.description}"
                            ),
                            TaskState.WAITING_FOR_APPROVAL
                        )
                        audit(
                            "approval_required",
                            "POLICY_GATE",
                            taskId,
                            "SECURITY",
                            "Approval requested for ${step.toolName} [${step.riskLevel.label}]"
                        )
                        val approved = deferred.await()
                        pendingApprovals.remove(taskId)
                        if (!approved) {
                            task = transition(
                                task.copy(pendingApprovalStep = null, resultsJson = encodeResults(results)),
                                TaskState.CANCELLED
                            )
                            audit("approval_denied", "POLICY_GATE", taskId, "WARN", "Operator denied step ${step.toolName}.")
                            return@withLock task
                        }
                        audit("approval_granted", "POLICY_GATE", taskId, "INFO", "Operator approved step ${step.toolName}.")
                    }

                    // RUNNING with bounded retry for transient failures
                    task = transition(
                        task.copy(currentStepIndex = step.stepIndex, pendingApprovalStep = null),
                        TaskState.RUNNING
                    )

                    var attempt = 0
                    var stepResult: ToolResult? = null
                    while (attempt <= maxRetries) {
                        try {
                            stepResult = withTimeout(stepTimeoutMs) {
                                toolRegistry.execute(step)
                            }
                            if (stepResult.status != "ERROR" || attempt == maxRetries) break
                        } catch (e: TimeoutCancellationException) {
                            if (attempt == maxRetries) {
                                stepResult = ToolResult(
                                    stepIndex = step.stepIndex,
                                    toolName = step.toolName,
                                    status = "ERROR",
                                    output = "Step timed out after ${tokenStore.stepTimeoutSeconds}s.",
                                    verified = false,
                                    durationMs = stepTimeoutMs
                                )
                            }
                        }
                        attempt++
                        task = task.copy(retryCount = task.retryCount + 1)
                        taskDao.upsert(task)
                        delay(350L * attempt)
                    }

                    val finalized = stepResult ?: ToolResult(
                        step.stepIndex, step.toolName, "ERROR", "No tool result produced.", false, 0L
                    )
                    results.add(finalized)
                    task = task.copy(resultsJson = encodeResults(results), updatedAt = System.currentTimeMillis())
                    taskDao.upsert(task)
                    audit(
                        "step_executed",
                        "ORCHESTRATOR",
                        taskId,
                        if (finalized.status == "ERROR") "ERROR" else "INFO",
                        "${finalized.toolName} -> ${finalized.status} (${finalized.durationMs}ms)"
                    )
                }

                // RESULT VERIFICATION
                task = transition(task, TaskState.VERIFYING)
                val verified = results.isNotEmpty() && results.all { it.verified }
                if (!verified) {
                    val failedTools = results.filterNot { it.verified }.joinToString { it.toolName }
                    throw IllegalStateException("Result verification failed for: $failedTools")
                }

                task = transition(
                    task.copy(verified = true, currentStepIndex = planSteps.size),
                    TaskState.COMPLETED
                )
                audit("task_completed", "ORCHESTRATOR", taskId, "INFO", "Task verified and completed (${results.size} steps).")

                // PERSONA RESPONSE (strictly after verified execution)
                if (onCompletedSummary != null) {
                    val interpreted = try {
                        aiService.interpretExecutionResults(
                            persona = persona,
                            request = task.request,
                            results = results,
                            preferFast = tokenStore.selectedModel == "gemini-3.5-flash-lite"
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "Verified ${results.size} step(s) successfully:\n" +
                            results.joinToString("\n") { "• ${it.toolName} [${it.status}]: ${it.output}" }
                    }
                    onCompletedSummary(interpreted, task)
                }
                task
            } catch (e: CancellationException) {
                task = task.copy(
                    state = TaskState.CANCELLED.name,
                    pendingApprovalStep = null,
                    updatedAt = System.currentTimeMillis()
                )
                taskDao.upsert(task)
                audit("task_cancelled", "ORCHESTRATOR", taskId, "WARN", "Coroutine cancelled.")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Task $taskId failed", e)
                task = task.copy(
                    state = TaskState.FAILED.name,
                    pendingApprovalStep = null,
                    errorMessage = e.localizedMessage ?: e.javaClass.simpleName,
                    updatedAt = System.currentTimeMillis()
                )
                taskDao.upsert(task)
                audit("task_failed", "ORCHESTRATOR", taskId, "ERROR", task.errorMessage ?: "Task failed")
                task
            } finally {
                activeJobs.remove(taskId)
                pendingApprovals.remove(taskId)
            }
        }
    }

    private suspend fun transition(task: AgentTaskEntity, next: TaskState): AgentTaskEntity {
        val current = runCatching { TaskState.valueOf(task.state) }.getOrDefault(TaskState.CREATED)
        TaskStateMachine.requireTransition(current, next)
        val updated = task.copy(state = next.name, updatedAt = System.currentTimeMillis())
        taskDao.upsert(updated)
        return updated
    }

    private suspend fun audit(event: String, actor: String, taskId: String?, severity: String, message: String) {
        auditDao.insert(
            AuditLogEntity(
                eventType = event,
                actor = actor,
                taskId = taskId,
                severity = severity,
                message = message
            )
        )
    }

    companion object {
        fun encodePlan(steps: List<PlannedStep>): String {
            val arr = JSONArray()
            steps.forEach { s ->
                arr.put(JSONObject().apply {
                    put("stepIndex", s.stepIndex)
                    put("toolName", s.toolName)
                    put("description", s.description)
                    put("riskLevel", s.riskLevel.name)
                })
            }
            return arr.toString()
        }

        fun encodeResults(results: List<ToolResult>): String {
            val arr = JSONArray()
            results.forEach { r ->
                arr.put(JSONObject().apply {
                    put("stepIndex", r.stepIndex)
                    put("toolName", r.toolName)
                    put("status", r.status)
                    put("output", r.output)
                    put("verified", r.verified)
                    put("durationMs", r.durationMs)
                })
            }
            return arr.toString()
        }
    }
}
