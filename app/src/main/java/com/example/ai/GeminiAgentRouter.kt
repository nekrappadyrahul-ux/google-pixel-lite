package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AgentRole
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject

private const val TAG = "GeminiAgentRouter"
private const val AI_TIMEOUT_MS = 60_000L

enum class ChatModelTier(val label: String, val modelName: String, val badge: String) {
    FAST("Low Latency", "gemini-3.1-flash-lite", "3.1-FLASH-LITE"),
    SEARCH_GROUNDED("Search Grounded", "gemini-4-hydrogen", "4-HYDROGEN + SEARCH"),
    DEEP_THINKING("High Thinking", "gemini-4-carbon", "4-CARBON [HIGH]"),
    MULTIMODAL("Complex Interactive", "gemini-4-neon", "4-NEON")
}

enum class ImageResolutionOption(val label: String, val sdkSize: ImageSize) {
    K1("1K (1024px)", ImageSize.SIZE_1K),
    K2("2K (2048px)", ImageSize.SIZE_2K),
    K4("4K (4096px)", ImageSize.SIZE_4K)
}

data class PlannedSubtaskSpec(
    val key: String,
    val title: String,
    val instructions: String,
    val assignedAgent: AgentRole,
    val assignmentRationale: String,
    val intendedAction: String,
    val dependsOnKeys: List<String>,
    val toolType: String
)

data class StructuredPlanResult(
    val missionSummary: String,
    val subtasks: List<PlannedSubtaskSpec>
)

data class AgentStepResult(
    val decisionSummary: String,
    val evidenceSummary: String,
    val sources: List<String> = emptyList(),
    val searchSuggestionHtml: String? = null,
    val durationMs: Long = 0L
)

class GeminiAgentRouter {

    private val ai by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    private val planSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "missionSummary" to Schema.string("Brief 1-2 sentence synthesis of the execution strategy."),
                "subtasks" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "key" to Schema.string("Short unique step key like step_1, step_2."),
                            "title" to Schema.string("Concise subtask title under 80 chars."),
                            "instructions" to Schema.string("Clear actionable instructions for the assigned agent."),
                            "assignedAgent" to Schema.enumeration(
                                listOf("RESEARCH", "ANALYST", "EXECUTION", "REVIEWER"),
                                "Specialized agent responsible for this subtask."
                            ),
                            "assignmentRationale" to Schema.string("Plain-language explanation of why this agent was selected."),
                            "intendedAction" to Schema.string("What concrete output or tool operation the agent will perform."),
                            "dependsOnKeys" to Schema.array(
                                items = Schema.string(),
                                description = "Keys of upstream subtasks that must complete first."
                            ),
                            "toolType" to Schema.enumeration(
                                listOf("SEARCH_GROUNDING", "DEEP_REASONING", "WORKSPACE_DRAFT", "QUALITY_REVIEW"),
                                "Primary tool or capability required."
                            )
                        )
                    ),
                    description = "Ordered list of 3 to 5 dependent subtasks."
                )
            )
        )
    }

    // Planner Agent: gemini-4-carbon with ThinkingLevel.HIGH (no maxOutputTokens)
    private val plannerModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
                responseMimeType = "application/json"
                responseSchema = planSchema
            },
            systemInstruction = content {
                text(
                    "You are PLN-01 (Planner Agent) in HAI OS. Decompose user objectives into 3 to 5 clear, " +
                        "dependent subtasks assigned across RESEARCH, ANALYST, EXECUTION, and REVIEWER. " +
                        "Ensure REVIEWER is the final validation step. Never expose private chain-of-thought; " +
                        "provide concise, transparent assignment rationales."
                )
            }
        )
    }

    // Deep Thinking Analyst / Reviewer: gemini-4-carbon with ThinkingLevel.HIGH (no maxOutputTokens)
    private val highThinkingCarbonModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = content {
                text(
                    "You are a precision reasoning specialist inside HAI OS. Deliver concise, structured " +
                        "decision summaries, pattern evaluations, and verification findings without exposing raw internal thoughts."
                )
            }
        )
    }

    // Research Agent: gemini-4-hydrogen with Google Search Grounding
    private val researchSearchModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content {
                text(
                    "You are RSC-02 (Research Agent) in HAI OS. Use Google Search grounding to gather current, " +
                        "verifiable facts, synthesize key findings clearly, and distinguish verified evidence from assumptions."
                )
            }
        )
    }

    // General / Execution Agent: gemini-4-hydrogen
    private val executionHydrogenModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = content {
                text(
                    "You are EXE-04 (Execution Agent) in HAI OS. Draft structured deliverables, action plans, " +
                        "and technical artifacts cleanly and accurately."
                )
            }
        )
    }

    // Low-latency workhorse: gemini-3.1-flash-lite
    private val fastLiteModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-3.1-flash-lite",
            systemInstruction = content {
                text(
                    "You are a low-latency HAI OS telemetry and triage assistant. Respond crisply, accurately, and concisely."
                )
            }
        )
    }

    // Multimodal / Complex Interactive: gemini-4-neon
    private val neonMultimodalModel: GenerativeModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-neon",
            systemInstruction = content {
                text(
                    "You are ANL-03 (Multimodal Analyst) in HAI OS. Inspect visual evidence carefully, extract " +
                        "observable details, identify anomalies or structure, and summarize clearly."
                )
            }
        )
    }

    suspend fun generateStructuredPlan(
        objective: String,
        attachmentContext: String? = null
    ): StructuredPlanResult {
        val prompt = buildString {
            appendLine("OBJECTIVE: $objective")
            if (!attachmentContext.isNullOrBlank()) {
                appendLine("ATTACHED VISUAL CONTEXT: $attachmentContext")
            }
            appendLine("Create an executable multi-agent DAG plan with 3 to 5 dependent subtasks.")
        }
        val response = withTimeout(AI_TIMEOUT_MS) {
            plannerModel.generateContent(prompt)
        }
        val jsonText = response.text ?: throw IllegalStateException("Planner returned empty output.")
        val root = JSONObject(jsonText)
        val summary = root.optString("missionSummary", "Multi-agent execution plan prepared.")
        val arr = root.getJSONArray("subtasks")
        val specs = mutableListOf<PlannedSubtaskSpec>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val depsArr = item.optJSONArray("dependsOnKeys")
            val deps = mutableListOf<String>()
            if (depsArr != null) {
                for (d in 0 until depsArr.length()) {
                    val depKey = depsArr.optString(d).trim()
                    if (depKey.isNotBlank()) deps.add(depKey)
                }
            }
            specs.add(
                PlannedSubtaskSpec(
                    key = item.optString("key", "step_${i + 1}").ifBlank { "step_${i + 1}" },
                    title = item.optString("title", "Subtask ${i + 1}"),
                    instructions = item.optString("instructions", objective),
                    assignedAgent = AgentRole.fromRaw(item.optString("assignedAgent", "EXECUTION")),
                    assignmentRationale = item.optString("assignmentRationale", "Matched to agent domain capability."),
                    intendedAction = item.optString("intendedAction", "Process subtask and produce artifact."),
                    dependsOnKeys = deps,
                    toolType = item.optString("toolType", "WORKSPACE_DRAFT")
                )
            )
        }
        if (specs.isEmpty()) {
            throw IllegalStateException("Planner produced zero subtasks.")
        }
        return StructuredPlanResult(missionSummary = summary, subtasks = specs)
    }

    suspend fun executeSubtaskWithAgent(
        role: AgentRole,
        missionObjective: String,
        subtaskTitle: String,
        instructions: String,
        upstreamContext: String,
        allowSearchGrounding: Boolean,
        attachedBitmap: Bitmap? = null
    ): AgentStepResult {
        val startMs = System.currentTimeMillis()
        val prompt = buildString {
            appendLine("MISSION OBJECTIVE: $missionObjective")
            appendLine("SUBTASK: $subtaskTitle")
            appendLine("INSTRUCTIONS: $instructions")
            if (upstreamContext.isNotBlank()) {
                appendLine("UPSTREAM AGENT OUTPUTS:")
                appendLine(upstreamContext.take(6000))
            }
            appendLine()
            appendLine("Provide two clear sections:")
            appendLine("1. DECISION SUMMARY: concise action & conclusion (no internal chain-of-thought).")
            appendLine("2. EVIDENCE & DELIVERABLE: concrete findings, structured output, or validation check.")
        }

        val response = withTimeout(AI_TIMEOUT_MS) {
            when (role) {
                AgentRole.RESEARCH -> {
                    if (allowSearchGrounding) {
                        researchSearchModel.generateContent(prompt)
                    } else {
                        executionHydrogenModel.generateContent(
                            "$prompt\n(Note: Google Search tool disabled by operator policy; synthesize from mission context only.)"
                        )
                    }
                }
                AgentRole.ANALYST -> {
                    if (attachedBitmap != null) {
                        neonMultimodalModel.generateContent(
                            content {
                                image(attachedBitmap)
                                text(prompt)
                            }
                        )
                    } else {
                        highThinkingCarbonModel.generateContent(prompt)
                    }
                }
                AgentRole.EXECUTION -> executionHydrogenModel.generateContent(prompt)
                AgentRole.REVIEWER, AgentRole.PLANNER -> highThinkingCarbonModel.generateContent(prompt)
            }
        }

        val text = response.text?.trim()
        if (text.isNullOrBlank()) {
            throw IllegalStateException("${role.title} returned an empty response.")
        }

        val groundingMetadata = response.candidates.firstOrNull()?.groundingMetadata
        val sources = groundingMetadata?.groundingChunks
            ?.mapNotNull { chunk ->
                val web = chunk.web
                if (web != null && !web.uri.isNullOrBlank()) {
                    "${web.title ?: "Source"} | ${web.uri}"
                } else null
            }
            ?.distinct()
            ?.take(12)
            ?: emptyList()
        val renderedSearch = groundingMetadata?.searchEntryPoint?.renderedContent

        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val lines = text.lines()
        val decisionSummary = lines.take(4).joinToString(" ").trim().take(600).ifBlank { text.take(400) }
        return AgentStepResult(
            decisionSummary = decisionSummary,
            evidenceSummary = text.take(7500),
            sources = sources,
            searchSuggestionHtml = renderedSearch,
            durationMs = elapsed
        )
    }

    suspend fun generateQuickSummary(text: String): String {
        val response = withTimeout(AI_TIMEOUT_MS) {
            fastLiteModel.generateContent(
                "Summarize this HAI OS event in 1 crisp telemetry sentence (max 25 words):\n$text"
            )
        }
        return response.text?.trim().orEmpty().ifBlank { text.take(120) }
    }

    suspend fun analyzeImageWithNeon(bitmap: Bitmap, prompt: String): String {
        val safePrompt = prompt.trim().ifBlank {
            "Analyze this image thoroughly: describe key elements, text, technical anomalies, and actionable insights."
        }
        val response = withTimeout(AI_TIMEOUT_MS) {
            neonMultimodalModel.generateContent(
                content {
                    image(bitmap)
                    text(safePrompt)
                }
            )
        }
        return response.text?.trim()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("gemini-4-neon returned empty image analysis.")
    }

    suspend fun generateHighQualityImage(
        prompt: String,
        resolution: ImageResolutionOption
    ): Bitmap {
        val cleanPrompt = prompt.trim()
        require(cleanPrompt.isNotBlank()) { "Image generation prompt cannot be blank." }
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setAspectRatio(AspectRatio.SQUARE_1x1)
                .setImageSize(resolution.sdkSize)
                .build()
        }
        val imageModel = ai.generativeModel(
            modelName = "gemini-3-pro-image-preview",
            generationConfig = config
        )
        val response = withTimeout(AI_TIMEOUT_MS) {
            imageModel.generateContent(cleanPrompt)
        }
        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
        return imagePart?.image
            ?: throw IllegalStateException("No image was returned by gemini-3-pro-image-preview.")
    }

    suspend fun runBaselineChatbotPrompt(prompt: String): Pair<String, Long> {
        val start = System.currentTimeMillis()
        val baselineModel = ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = content {
                text("You are a standard single-turn prompt-and-wait assistant. Answer the user's request directly.")
            }
        )
        val response = withTimeout(AI_TIMEOUT_MS) {
            baselineModel.generateContent(prompt)
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val text = response.text?.trim()
            ?: throw IllegalStateException("Baseline model returned empty response.")
        return text to elapsed
    }

    fun createAgentChatSession(
        role: AgentRole,
        tier: ChatModelTier,
        customSystemRole: String = "",
        history: List<Content> = emptyList()
    ): Chat {
        val roleInstruction = buildString {
            appendLine("You are ${role.title} (${role.code}) inside the HAI Human-Agent Interaction OS.")
            appendLine("Responsibility: ${role.responsibility}.")
            if (customSystemRole.isNotBlank()) {
                appendLine("Operator role override: ${customSystemRole.trim()}")
            }
            appendLine("Be concise, collaborative, transparent about assumptions, and clearly indicate when human approval is advisable.")
        }

        val model = when (tier) {
            ChatModelTier.FAST -> ai.generativeModel(
                modelName = "gemini-3.1-flash-lite",
                systemInstruction = content { text(roleInstruction) }
            )
            ChatModelTier.SEARCH_GROUNDED -> ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                tools = listOf(Tool.googleSearch()),
                systemInstruction = content { text(roleInstruction) }
            )
            ChatModelTier.DEEP_THINKING -> ai.generativeModel(
                modelName = "gemini-4-carbon",
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                    }
                },
                systemInstruction = content { text(roleInstruction) }
            )
            ChatModelTier.MULTIMODAL -> ai.generativeModel(
                modelName = "gemini-4-neon",
                systemInstruction = content { text(roleInstruction) }
            )
        }
        return model.startChat(history = history)
    }

    fun streamChatTurn(chat: Chat, message: String, attachedBitmap: Bitmap? = null): Flow<String> {
        val inputContent = content("user") {
            if (attachedBitmap != null) image(attachedBitmap)
            text(message)
        }
        return chat.sendMessageStream(inputContent).map { chunk ->
            chunk.text.orEmpty()
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun startLiveVoiceSession(
        onDispatchMissionCommand: (String) -> String,
        onStatusQueryCommand: () -> String
    ): LiveSession {
        val dispatchFn = FunctionDeclaration(
            name = "launch_hai_mission",
            description = "Launch a new multi-agent mission objective in the HAI Command Center.",
            parameters = mapOf(
                "objective" to Schema.string("The natural-language mission objective requested by the operator.")
            )
        )
        val statusFn = FunctionDeclaration(
            name = "get_hai_status",
            description = "Get current mission status and pending human approvals in HAI OS.",
            parameters = emptyMap()
        )
        val liveModel = ai.liveModel(
            modelName = "gemini-3.8-live",
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice("FENRIR"))
            },
            tools = listOf(Tool.functionDeclarations(listOf(dispatchFn, statusFn))),
            systemInstruction = content {
                text(
                    "You are HAI OS Live Voice Core. Speak concisely in a calm mission-control tone. " +
                        "Help the operator review active agents, clarify objectives, or call launch_hai_mission / get_hai_status when asked."
                )
            }
        )

        val session = withTimeout(30_000L) {
            liveModel.connect()
        }

        val handler: (FunctionCallPart) -> FunctionResponsePart = { functionCall ->
            when (functionCall.name) {
                "launch_hai_mission" -> {
                    val objective = try {
                        functionCall.args["objective"]?.jsonPrimitive?.content.orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    val resultMsg = if (objective.isNotBlank()) {
                        onDispatchMissionCommand(objective)
                    } else {
                        "Objective was empty; ask the operator for a clearer mission goal."
                    }
                    FunctionResponsePart(
                        functionCall.name,
                        JsonObject(mapOf("status" to JsonPrimitive(resultMsg)))
                    )
                }
                "get_hai_status" -> {
                    val statusMsg = onStatusQueryCommand()
                    FunctionResponsePart(
                        functionCall.name,
                        JsonObject(mapOf("status" to JsonPrimitive(statusMsg)))
                    )
                }
                else -> {
                    FunctionResponsePart(
                        functionCall.name,
                        JsonObject(mapOf("error" to JsonPrimitive("Unsupported function ${functionCall.name}")))
                    )
                }
            }
        }

        session.startAudioConversation(handler)
        return session
    }
}
