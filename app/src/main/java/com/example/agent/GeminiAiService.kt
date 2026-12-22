package com.example.agent

import android.graphics.Bitmap
import android.util.Log
import com.example.data.RiskLevel
import com.example.ui.theme.AgentPersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class GeneratedEvolutionSpec(
    val title: String,
    val description: String,
    val branchName: String,
    val targetModule: String,
    val riskLevel: RiskLevel,
    val diffPreview: String,
    val evaluationNotes: String
)

enum class VisionMatchStatus {
    DEVELOPER_MATCH,
    UNKNOWN_PERSON,
    SCENE_ONLY,
    NOT_ENROLLED
}

data class VisionRecognitionResult(
    val status: VisionMatchStatus,
    val badge: String,
    val spokenReply: String
)

/**
 * Firebase AI Logic wrapper implementing lazy initialization, explicit ThinkingLevel,
 * split-timeout transient failover (gemini-4-hydrogen -> gemini-3.5-flash-lite),
 * streaming chat, and strict structured JSON task planning.
 */
class GeminiAiService {

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        preferFast: Boolean = false,
        block: suspend (GenerativeModel) -> T
    ): T {
        if (preferFast) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun chatModel(
        persona: AgentPersona,
        modelName: String,
        level: ThinkingLevel,
        language: AgentLanguage = AgentLanguage.AUTO,
        egoLevel: UltronEgoLevel = UltronEgoLevel.RUTHLESS,
        operatorName: String = "",
        memorySummary: String = "",
        telemetrySummary: String = ""
    ): GenerativeModel {
        val base = PersonaManager.buildSystemInstruction(
            persona = persona,
            egoLevel = egoLevel,
            operatorName = operatorName,
            memorySummary = memorySummary,
            telemetrySummary = telemetrySummary
        )
        val instruction = "$base\n\n${language.lockRule}"
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(instruction) }
        )
    }

    private val planSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "One-line operational summary of the plan"),
                "steps" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "toolName" to Schema.enumeration(
                                values = listOf(
                                    "system_diagnostics",
                                    "policy_audit",
                                    "plugin_health_probe",
                                    "git_branch_status",
                                    "json_spec_validator",
                                    "webhook_ping"
                                ),
                                description = "Scoped tool from the allow-listed registry"
                            ),
                            "description" to Schema.string(description = "Concise human-readable purpose of this step"),
                            "riskLevel" to Schema.enumeration(
                                values = listOf("LOW", "MEDIUM", "HIGH"),
                                description = "Risk classification for the policy gate"
                            ),
                            "paramValue" to Schema.string(
                                description = "Optional single parameter value if relevant",
                                nullable = true
                            )
                        ),
                        optionalProperties = listOf("paramValue")
                    ),
                    description = "Ordered list of 1 to 4 execution steps"
                )
            )
        )
    }

    private fun plannerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = planSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are the autonomous Task Planner for JARVIS-VILLAIN AI. " +
                        "Convert the user request into 1 to 4 concrete steps using ONLY the allowed tools: " +
                        "system_diagnostics, policy_audit, plugin_health_probe, git_branch_status, " +
                        "json_spec_validator, webhook_ping. " +
                        "Set riskLevel accurately (git_branch_status and webhook_ping should be MEDIUM)."
                )
            }
        )

    private val primaryPlanner by lazy { plannerModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackPlanner by lazy { plannerModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val evolutionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string(description = "Short engineering title"),
                "description" to Schema.string(description = "Clear explanation of the proposed change"),
                "branchName" to Schema.string(description = "Git branch name starting with evolution/"),
                "targetModule" to Schema.string(description = "Repository file path under backend/app/ or app/"),
                "riskLevel" to Schema.enumeration(values = listOf("LOW", "MEDIUM", "HIGH")),
                "diffPreview" to Schema.string(description = "Compact illustrative unified diff (+/- lines)"),
                "evaluationNotes" to Schema.string(description = "Testing and security validation plan")
            )
        )
    }

    private fun evolutionModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = evolutionSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are the controlled Evolution Engine Architect for JARVIS-VILLAIN AI. " +
                        "Never propose unrestricted self-modifying production code. " +
                        "All proposals must target an isolated evolution/* branch and pass automated validation and security review."
                )
            }
        )

    private val primaryEvolution by lazy { evolutionModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackEvolution by lazy { evolutionModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    suspend fun streamPersonaReply(
        persona: AgentPersona,
        history: List<Content>,
        userPrompt: String,
        language: AgentLanguage = AgentLanguage.AUTO,
        egoLevel: UltronEgoLevel = UltronEgoLevel.RUTHLESS,
        operatorName: String = "",
        memorySummary: String = "",
        telemetrySummary: String = "",
        preferFast: Boolean = false,
        onDelta: (String) -> Unit
    ): String {
        val primary = chatModel(
            persona = persona,
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            language = language,
            egoLevel = egoLevel,
            operatorName = operatorName,
            memorySummary = memorySummary,
            telemetrySummary = telemetrySummary
        )
        val fallback = chatModel(
            persona = persona,
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            language = language,
            egoLevel = egoLevel,
            operatorName = operatorName,
            memorySummary = memorySummary,
            telemetrySummary = telemetrySummary
        )

        return runWithFallback(primary, fallback, preferFast) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onDelta(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateTaskPlan(request: String, preferFast: Boolean = false): Pair<String, List<PlannedStep>> {
        val jsonText = runWithFallback(primaryPlanner, fallbackPlanner, preferFast) { model ->
            val buffer = StringBuilder()
            model.generateContentStream("Plan execution steps for: $request").collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        val obj = JSONObject(jsonText)
        val summary = obj.optString("summary", "Autonomous execution plan")
        val arr: JSONArray = obj.optJSONArray("steps") ?: JSONArray()
        val steps = mutableListOf<PlannedStep>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val toolName = s.getString("toolName")
            val desc = s.optString("description", toolName)
            val risk = runCatching { RiskLevel.valueOf(s.optString("riskLevel", "LOW")) }
                .getOrDefault(RiskLevel.LOW)
            val paramVal = s.optString("paramValue", "").takeIf { it.isNotBlank() && it != "null" }
            val params = when {
                paramVal == null -> emptyMap()
                toolName == "plugin_health_probe" -> mapOf("category" to paramVal)
                toolName == "git_branch_status" -> mapOf("target_branch" to paramVal)
                toolName == "json_spec_validator" -> mapOf("payload" to paramVal)
                toolName == "webhook_ping" -> emptyMap()
                else -> mapOf("scope" to paramVal)
            }
            steps.add(PlannedStep(i, toolName, desc, risk, params))
        }
        if (steps.isEmpty()) {
            steps.add(PlannedStep(0, "system_diagnostics", "Baseline diagnostics check", RiskLevel.LOW))
        }
        return summary to steps
    }

    suspend fun generateEvolutionProposal(goal: String, preferFast: Boolean = false): GeneratedEvolutionSpec {
        val jsonText = runWithFallback(primaryEvolution, fallbackEvolution, preferFast) { model ->
            val buffer = StringBuilder()
            model.generateContentStream("Propose a safe, isolated git evolution change for: $goal").collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        val obj = JSONObject(jsonText)
        val rawBranch = obj.optString("branchName", "evolution/improvement").trim()
        val branch = if (rawBranch.startsWith("evolution/")) rawBranch else "evolution/$rawBranch"
        return GeneratedEvolutionSpec(
            title = obj.optString("title", "Evolution Proposal"),
            description = obj.optString("description", goal),
            branchName = branch.replace(" ", "-").lowercase(),
            targetModule = obj.optString("targetModule", "backend/app/core/orchestrator.py"),
            riskLevel = runCatching { RiskLevel.valueOf(obj.optString("riskLevel", "MEDIUM")) }
                .getOrDefault(RiskLevel.MEDIUM),
            diffPreview = obj.optString("diffPreview", "+ # Isolated proposal diff pending commit"),
            evaluationNotes = obj.optString("evaluationNotes", "Run unit tests and policy checks before staging.")
        )
    }

    suspend fun interpretExecutionResults(
        persona: AgentPersona,
        request: String,
        results: List<ToolResult>,
        preferFast: Boolean = false
    ): String {
        val primary = chatModel(persona, "gemini-4-hydrogen", ThinkingLevel.LOW)
        val fallback = chatModel(persona, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
        val formattedResults = results.joinToString("\n") {
            "- [${it.status}] ${it.toolName} (${it.durationMs}ms, verified=${it.verified}): ${it.output}"
        }
        val prompt = """
            Interpret these verified autonomous tool execution results in character.
            Original user directive: "$request"
            Actual tool outputs:
            $formattedResults
            Provide a concise operational briefing grounded strictly in the tool outputs above.
        """.trimIndent()
        return runWithFallback(primary, fallback, preferFast) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
    }

    suspend fun reviewEvolutionProposal(
        persona: AgentPersona,
        title: String,
        branch: String,
        targetModule: String,
        diffPreview: String,
        preferFast: Boolean = false
    ): String {
        val primary = chatModel(persona, "gemini-4-hydrogen", ThinkingLevel.LOW)
        val fallback = chatModel(persona, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
        val prompt = """
            Perform a concise security and reliability review for this isolated evolution proposal.
            Title: $title
            Branch: $branch
            Target Module: $targetModule
            Diff:
            $diffPreview
            Evaluate: (1) Safety/injection risk, (2) Rollback feasibility, (3) Recommended verdict (APPROVE / HOLD).
        """.trimIndent()
        return runWithFallback(primary, fallback, preferFast) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
    }

    private val visionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "status" to Schema.enumeration(
                    values = listOf("DEVELOPER_MATCH", "UNKNOWN_PERSON", "SCENE_ONLY", "NOT_ENROLLED"),
                    description = "Whether the live camera frame matches the enrolled developer Umair Khan"
                ),
                "badge" to Schema.string(
                    description = "Very short 2-3 word uppercase HUD label, e.g., UMAIR VERIFIED, UNKNOWN USER, SCENE SCAN, or NO FACE ID"
                ),
                "spokenReply" to Schema.string(
                    description = "Short natural spoken dialogue (1 to 3 sentences) in the locked language, with zero stage directions, quotes, or brackets"
                )
            )
        )
    }

    private fun visionModel(
        persona: AgentPersona,
        modelName: String,
        level: ThinkingLevel,
        language: AgentLanguage,
        egoLevel: UltronEgoLevel,
        operatorName: String
    ): GenerativeModel {
        val base = PersonaManager.buildSystemInstruction(
            persona = persona,
            egoLevel = egoLevel,
            operatorName = operatorName.ifBlank { "Umair Khan" },
            memorySummary = "",
            telemetrySummary = ""
        )
        val instruction = """
            $base

            ${language.lockRule}
            VISION & DEVELOPER RECOGNITION RULES:
            - You have live camera vision. Look closely at the live camera image.
            - Your creator and developer is Umair Khan (عمیر خان), age 18.
            - When a Developer Reference photo is provided as Image 1, compare the person in Image 2 (live camera view) carefully against Image 1 using facial structure, eyes, eyebrows, nose, jawline, hair, and overall likeness. Be honest—if the face looks clearly like Image 1, return status DEVELOPER_MATCH and warmly/proudly recognize Umair as your developer/creator!
            - If a different person appears who does not match Image 1, return status UNKNOWN_PERSON and react in character (JARVIS: polite alert asking who they are; ULTRON: sharp, suspicious, arrogant warning that they are not your creator Umair).
            - If no clear face is visible (e.g., an object, room, desk, phone screen), return status SCENE_ONLY and describe what you see directly.
            - If no reference photo is enrolled yet, return status NOT_ENROLLED, describe who or what you see clearly, and invite your developer Umair to save his face photo so you recognize him every time.
            - Keep spokenReply punchy, natural, and strictly in the locked language (1 to 3 sentences, NO quotes, NO brackets, NO stage directions).
        """.trimIndent()
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = visionSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(instruction) }
        )
    }

    suspend fun analyzeVisionAndRecognizeDeveloper(
        liveFrame: Bitmap,
        referenceFrames: List<Bitmap>,
        persona: AgentPersona,
        language: AgentLanguage,
        egoLevel: UltronEgoLevel,
        operatorName: String,
        question: String = "",
        preferFast: Boolean = false
    ): VisionRecognitionResult {
        val safeLive = DeveloperVisionStore.scaleBitmapDown(liveFrame, 768)
        val safeRefs = referenceFrames.take(3).map { DeveloperVisionStore.scaleBitmapDown(it, 512) }
        val userQuestion = question.trim()

        val promptContent = content {
            if (safeRefs.isNotEmpty()) {
                text(
                    "The next ${safeRefs.size} reference photo(s) are from the private developer database of your creator, Umair Khan (age 18, shown with and/or without glasses). Learn his eyes, eyebrows, nose, mustache, jawline, and hair structure."
                )
                safeRefs.forEachIndexed { idx, ref ->
                    text("Developer Reference #${idx + 1}:")
                    image(ref)
                }
                text(
                    buildString {
                        append("FINAL IMAGE is the live camera view right now. Compare this live view against ALL Developer Reference photos above to determine if your creator Umair Khan is in front of you (whether wearing glasses or not), and briefly describe what you see.")
                        if (userQuestion.isNotEmpty()) {
                            append(" The person also asked you: \"$userQuestion\". Answer it directly.")
                        }
                    }
                )
                image(safeLive)
            } else {
                text(
                    buildString {
                        append("No developer reference photo is saved yet. Look at this live camera view, describe what or who you see concisely, and remind Umair to tap Save Me so you can recognize him personally next time.")
                        if (userQuestion.isNotEmpty()) {
                            append(" The user also asked: \"$userQuestion\". Answer it directly.")
                        }
                    }
                )
                image(safeLive)
            }
        }

        val primary = visionModel(persona, "gemini-4-hydrogen", ThinkingLevel.LOW, language, egoLevel, operatorName)
        val fallback = visionModel(persona, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, language, egoLevel, operatorName)

        val jsonText = runWithFallback(primary, fallback, preferFast) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val obj = JSONObject(jsonText)
        val status = runCatching {
            VisionMatchStatus.valueOf(obj.optString("status", if (safeRefs.isEmpty()) "NOT_ENROLLED" else "SCENE_ONLY"))
        }.getOrDefault(if (safeRefs.isEmpty()) VisionMatchStatus.NOT_ENROLLED else VisionMatchStatus.SCENE_ONLY)
        val badge = obj.optString(
            "badge",
            when (status) {
                VisionMatchStatus.DEVELOPER_MATCH -> "UMAIR VERIFIED"
                VisionMatchStatus.UNKNOWN_PERSON -> "UNRECOGNIZED"
                VisionMatchStatus.NOT_ENROLLED -> "NO FACE ID"
                VisionMatchStatus.SCENE_ONLY -> "SCENE SCAN"
            }
        ).uppercase().take(22)
        val spoken = obj.optString("spokenReply", "").trim()
        return VisionRecognitionResult(
            status = status,
            badge = badge,
            spokenReply = spoken.ifBlank { "I see you clearly, scanning complete." }
        )
    }
}
