package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.ChatModelTier
import com.example.ai.GeminiAgentRouter
import com.example.ai.ImageResolutionOption
import com.example.data.model.AgentPolicy
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ApprovalRequest
import com.example.data.model.ArtifactRevision
import com.example.data.model.ArtifactType
import com.example.data.model.AuditLog
import com.example.data.model.AuditSeverity
import com.example.data.model.ChatMessage
import com.example.data.model.ComputedAnalytics
import com.example.data.model.ExperimentCondition
import com.example.data.model.ExperimentRun
import com.example.data.model.Mission
import com.example.data.model.OperatorProfile
import com.example.data.model.Subtask
import com.example.data.model.TelemetryEvent
import com.example.data.model.TelemetryEventType
import com.example.data.model.WorkspaceArtifact
import com.example.data.repository.HaiRepository
import com.example.domain.OrchestrationEngine
import com.example.domain.OrchestrationRuntimeInfo
import com.google.firebase.ai.Chat
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "HaiViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface VisionUiState {
    data object Idle : VisionUiState
    data object Loading : VisionUiState
    data class Success(val analysis: String) : VisionUiState
    data class Error(val message: String) : VisionUiState
}

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(val bitmap: Bitmap, val resolutionLabel: String) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

data class AbTrialState(
    val runningBaseline: Boolean = false,
    val baselinePrompt: String = "",
    val baselineResponse: String = "",
    val baselineDurationMs: Long = 0L,
    val baselineError: String? = null,
    val runningHai: Boolean = false,
    val haiMissionId: String? = null,
    val haiStartMs: Long = 0L,
    val statusNote: String = ""
)

data class LiveVoiceState(
    val isConnecting: Boolean = false,
    val isActive: Boolean = false,
    val statusText: String = "VOICE LINK STANDBY",
    val transcriptLog: List<String> = emptyList(),
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class HaiViewModel(
    private val repository: HaiRepository,
    private val router: GeminiAgentRouter,
    private val engine: OrchestrationEngine,
    private val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    private val _selectedMissionId = MutableStateFlow<String?>(null)
    val selectedMissionId: StateFlow<String?> = _selectedMissionId.asStateFlow()

    private val _selectedArtifactId = MutableStateFlow<String?>(null)
    val selectedArtifactId: StateFlow<String?> = _selectedArtifactId.asStateFlow()

    private val _bannerError = MutableStateFlow<String?>(null)
    val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

    val runtimeInfo: StateFlow<OrchestrationRuntimeInfo> = engine.runtimeInfo

    val operatorProfile: StateFlow<OperatorProfile?> = repository.observeOperatorProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error, "observeOperatorProfile")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val missionsState: StateFlow<UiState<List<Mission>>> = repository.observeMissions(currentUserId)
        .asUiState("Failed to observe missions")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val activeMission: StateFlow<Mission?> = combine(missionsState, _selectedMissionId) { state, selId ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == selId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val subtasksState: StateFlow<UiState<List<Subtask>>> = activeMission
        .flatMapLatest { mission ->
            if (mission == null) flowOf(UiState.Success(emptyList()))
            else repository.observeSubtasks(currentUserId, mission.id).asUiState("Failed to observe subtasks")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val approvalsState: StateFlow<UiState<List<ApprovalRequest>>> = activeMission
        .flatMapLatest { mission ->
            if (mission == null) flowOf(UiState.Success(emptyList()))
            else repository.observeApprovals(currentUserId, mission.id).asUiState("Failed to observe approvals")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val artifactsState: StateFlow<UiState<List<WorkspaceArtifact>>> = activeMission
        .flatMapLatest { mission ->
            if (mission == null) flowOf(UiState.Success(emptyList()))
            else repository.observeArtifacts(currentUserId, mission.id).asUiState("Failed to observe artifacts")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val selectedArtifactRevisions: StateFlow<List<ArtifactRevision>> = combine(
        activeMission,
        _selectedArtifactId
    ) { mission, artId -> mission?.id to artId }
        .flatMapLatest { (missionId, artId) ->
            if (missionId.isNullOrBlank() || artId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeArtifactRevisions(currentUserId, missionId, artId)
                .catch { error ->
                    unwrapFirestoreOrRethrow(error, "observeArtifactRevisions")
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val agentPolicies: StateFlow<Map<AgentRole, AgentPolicy>> = repository.observeAgentPolicies(currentUserId)
        .map { list -> list.associateBy { AgentRole.fromRaw(it.agentRole) } }
        .catch { error ->
            unwrapFirestoreOrRethrow(error, "observeAgentPolicies")
            emit(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val auditLogs: StateFlow<List<AuditLog>> = repository.observeAuditLogs(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error, "observeAuditLogs")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val telemetryEvents: StateFlow<List<TelemetryEvent>> = repository.observeTelemetryEvents(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error, "observeTelemetryEvents")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val experimentRuns: StateFlow<List<ExperimentRun>> = repository.observeExperimentRuns(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error, "observeExperimentRuns")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val analytics: StateFlow<ComputedAnalytics> = combine(
        missionsState,
        telemetryEvents
    ) { mState, events ->
        val missions = (mState as? UiState.Success)?.data.orEmpty()
        computeAnalytics(missions, events)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ComputedAnalytics())

    // Vision & Image Generation states
    private val _visionState = MutableStateFlow<VisionUiState>(VisionUiState.Idle)
    val visionState: StateFlow<VisionUiState> = _visionState.asStateFlow()

    private val _imageGenState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
    val imageGenState: StateFlow<ImageGenUiState> = _imageGenState.asStateFlow()

    // Multi-turn agent chat state
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _chatRole = MutableStateFlow(AgentRole.PLANNER)
    val chatRole: StateFlow<AgentRole> = _chatRole.asStateFlow()

    private val _chatTier = MutableStateFlow(ChatModelTier.SEARCH_GROUNDED)
    val chatTier: StateFlow<ChatModelTier> = _chatTier.asStateFlow()

    private val _customSystemRole = MutableStateFlow("")
    val customSystemRole: StateFlow<String> = _customSystemRole.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private var activeChatSession: Chat? = null

    // Live Voice state
    private val _liveVoiceState = MutableStateFlow(LiveVoiceState())
    val liveVoiceState: StateFlow<LiveVoiceState> = _liveVoiceState.asStateFlow()

    @OptIn(PublicPreviewAPI::class)
    private var liveSession: LiveSession? = null

    // A/B Research Trial state
    private val _abTrialState = MutableStateFlow(AbTrialState())
    val abTrialState: StateFlow<AbTrialState> = _abTrialState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureOperatorSetup(initialDisplayName)
        }
    }

    fun selectMission(missionId: String) {
        _selectedMissionId.value = missionId
    }

    fun selectArtifact(artifactId: String?) {
        _selectedArtifactId.value = artifactId
    }

    fun clearBannerError() {
        _bannerError.value = null
    }

    fun launchMission(
        objective: String,
        attachedBitmap: Bitmap? = null,
        attachmentNote: String? = null
    ) {
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.launchMission(
            userId = currentUserId,
            objective = objective,
            policy = policy,
            agentPolicies = agentPolicies.value,
            attachedBitmap = attachedBitmap,
            attachmentNote = attachmentNote,
            onMissionSelected = { missionId ->
                _selectedMissionId.value = missionId
            }
        )
    }

    fun pauseMission(missionId: String) {
        engine.pauseMission(missionId)
    }

    fun resumeMission(missionId: String) {
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.resumeOrStartMission(currentUserId, missionId, policy, agentPolicies.value)
    }

    fun interruptMission(missionId: String) {
        val subs = (subtasksState.value as? UiState.Success)?.data.orEmpty()
        engine.interruptMission(missionId, subs)
    }

    fun editSubtask(
        missionId: String,
        subtask: Subtask,
        newInstructions: String,
        newAgent: AgentRole
    ) {
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.editSubtaskAndRequeue(
            userId = currentUserId,
            missionId = missionId,
            subtask = subtask,
            newInstructions = newInstructions,
            newAgent = newAgent,
            policy = policy,
            agentPolicies = agentPolicies.value
        )
    }

    fun retrySubtask(missionId: String, subtask: Subtask) {
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.retryFailedSubtask(
            userId = currentUserId,
            missionId = missionId,
            subtask = subtask,
            policy = policy,
            agentPolicies = agentPolicies.value
        )
    }

    fun decideApproval(
        missionId: String,
        approval: ApprovalRequest,
        approved: Boolean,
        note: String?
    ) {
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.handleApprovalDecision(
            userId = currentUserId,
            missionId = missionId,
            approvalId = approval.id,
            subtaskId = approval.subtaskId,
            approved = approved,
            note = note,
            policy = policy,
            agentPolicies = agentPolicies.value
        )
    }

    fun saveWorkspaceArtifact(
        missionId: String,
        artifactId: String?,
        title: String,
        artifactType: ArtifactType,
        content: String
    ) {
        viewModelScope.launch {
            val res = repository.saveArtifact(
                missionId = missionId,
                artifactId = artifactId,
                title = title,
                artifactType = artifactType,
                content = content,
                editedBy = "OPERATOR"
            )
            if (res.isFailure) {
                _bannerError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save artifact."
            } else {
                repository.logTelemetry(
                    missionId = missionId,
                    eventType = TelemetryEventType.USER_CORRECTION
                )
            }
        }
    }

    fun undoArtifactRevision(missionId: String, artifactId: String) {
        viewModelScope.launch {
            val res = repository.undoLastArtifactRevision(missionId, artifactId)
            if (res.isFailure) {
                _bannerError.value = res.exceptionOrNull()?.localizedMessage ?: "Nothing to undo."
            }
        }
    }

    fun analyzeImage(bitmap: Bitmap, prompt: String) {
        viewModelScope.launch {
            _visionState.value = VisionUiState.Loading
            try {
                val result = router.analyzeImageWithNeon(bitmap, prompt)
                _visionState.value = VisionUiState.Success(result)
                activeMission.value?.let { mission ->
                    repository.saveArtifact(
                        missionId = mission.id,
                        title = "Vision Analysis (${prompt.take(28)})",
                        artifactType = ArtifactType.NOTE,
                        content = result,
                        editedBy = AgentRole.ANALYST.code
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision analysis failed", e)
                _visionState.value = VisionUiState.Error(e.localizedMessage ?: "Vision analysis failed.")
            }
        }
    }

    fun generateImage(prompt: String, resolution: ImageResolutionOption) {
        viewModelScope.launch {
            _imageGenState.value = ImageGenUiState.Loading
            try {
                val bitmap = router.generateHighQualityImage(prompt, resolution)
                _imageGenState.value = ImageGenUiState.Success(bitmap, resolution.label)
                activeMission.value?.let { mission ->
                    repository.saveArtifact(
                        missionId = mission.id,
                        title = "Generated Visual (${resolution.label})",
                        artifactType = ArtifactType.IMAGE_META,
                        content = "Prompt: $prompt\nResolution: ${resolution.label}\nModel: gemini-3-pro-image-preview",
                        editedBy = AgentRole.EXECUTION.code
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _imageGenState.value = ImageGenUiState.Error(e.localizedMessage ?: "Image generation failed.")
            }
        }
    }

    fun configureChat(role: AgentRole, tier: ChatModelTier, customInstruction: String) {
        _chatRole.value = role
        _chatTier.value = tier
        _customSystemRole.value = customInstruction
        activeChatSession = null
    }

    fun resetChatThread() {
        activeChatSession = null
        _chatMessages.value = emptyList()
        _chatError.value = null
    }

    fun sendChatMessage(text: String, attachedBitmap: Bitmap? = null) {
        val clean = text.trim()
        if (clean.isBlank() && attachedBitmap == null) return
        _chatError.value = null

        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = "OPERATOR",
            isUser = true,
            text = clean.ifBlank { "[Image Attached]" },
            timestampLabel = timeFmt
        )
        val modelMsgId = UUID.randomUUID().toString()
        val role = _chatRole.value
        val tier = _chatTier.value
        val modelPlaceholder = ChatMessage(
            id = modelMsgId,
            sender = "${role.code} // ${role.title}",
            isUser = false,
            text = "",
            modelTag = tier.badge,
            timestampLabel = timeFmt,
            isStreaming = true
        )
        _chatMessages.value = _chatMessages.value + userMsg + modelPlaceholder

        viewModelScope.launch {
            try {
                if (activeChatSession == null) {
                    activeChatSession = router.createAgentChatSession(
                        role = role,
                        tier = tier,
                        customSystemRole = _customSystemRole.value
                    )
                }
                val chat = activeChatSession!!
                val builder = StringBuilder()
                router.streamChatTurn(chat, clean.ifBlank { "Analyze this image." }, attachedBitmap)
                    .collect { chunk ->
                        builder.append(chunk)
                        val updatedText = builder.toString()
                        _chatMessages.value = _chatMessages.value.map { msg ->
                            if (msg.id == modelMsgId) msg.copy(text = updatedText, isStreaming = true)
                            else msg
                        }
                    }
                val finalText = builder.toString().ifBlank { "No text emitted by model." }
                _chatMessages.value = _chatMessages.value.map { msg ->
                    if (msg.id == modelMsgId) msg.copy(text = finalText, isStreaming = false)
                    else msg
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat turn failed", e)
                _chatError.value = e.localizedMessage ?: "Chat inference failed."
                _chatMessages.value = _chatMessages.value.filterNot { it.id == modelMsgId }
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun startLiveVoice() {
        if (_liveVoiceState.value.isActive || _liveVoiceState.value.isConnecting) return
        viewModelScope.launch {
            _liveVoiceState.value = LiveVoiceState(
                isConnecting = true,
                statusText = "CONNECTING GEMINI-3.8-LIVE...",
                transcriptLog = _liveVoiceState.value.transcriptLog
            )
            try {
                val session = router.startLiveVoiceSession(
                    onDispatchMissionCommand = { objective ->
                        launchMission(objective)
                        "Mission launched for: $objective"
                    },
                    onStatusQueryCommand = {
                        val m = activeMission.value
                        val subs = (subtasksState.value as? UiState.Success)?.data.orEmpty()
                        val pending = (approvalsState.value as? UiState.Success)?.data
                            ?.count { it.status == "PENDING" } ?: 0
                        if (m == null) {
                            "No active mission queued. Standby mode."
                        } else {
                            "Mission '${m.objective.take(50)}' is ${m.status}. ${subs.count { it.status == "COMPLETED" }} of ${subs.size} subtasks complete. $pending approvals pending."
                        }
                    }
                )
                liveSession = session
                _liveVoiceState.value = LiveVoiceState(
                    isConnecting = false,
                    isActive = true,
                    statusText = "LIVE AUDIO LINK // GEMINI-3.8-LIVE",
                    transcriptLog = _liveVoiceState.value.transcriptLog + "[SYS] Bidirectional Live API audio link established."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live voice start failed", e)
                _liveVoiceState.value = LiveVoiceState(
                    isConnecting = false,
                    isActive = false,
                    statusText = "VOICE LINK FAULT",
                    transcriptLog = _liveVoiceState.value.transcriptLog + "[ERR] ${e.localizedMessage ?: "Live API connection failed"}",
                    errorMessage = e.localizedMessage ?: "Live API connection failed."
                )
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun stopLiveVoice() {
        viewModelScope.launch {
            try {
                liveSession?.close()
            } catch (_: Exception) {
            } finally {
                liveSession = null
                _liveVoiceState.value = _liveVoiceState.value.copy(
                    isConnecting = false,
                    isActive = false,
                    statusText = "VOICE LINK CLOSED",
                    transcriptLog = _liveVoiceState.value.transcriptLog + "[SYS] Voice link closed by operator."
                )
            }
        }
    }

    fun updateOperatorSettings(
        approvalPolicy: ApprovalPolicy? = null,
        reducedMotion: Boolean? = null,
        crtScanlines: Boolean? = null
    ) {
        viewModelScope.launch {
            val res = repository.updateOperatorSettings(approvalPolicy, reducedMotion, crtScanlines)
            if (res.isFailure) {
                _bannerError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update settings."
            }
        }
    }

    fun updateAgentPolicy(
        role: AgentRole,
        allowSearchGrounding: Boolean,
        allowImageGeneration: Boolean,
        allowWorkspaceWrite: Boolean,
        requireApprovalOverride: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.updateAgentPolicy(
                role, allowSearchGrounding, allowImageGeneration, allowWorkspaceWrite, requireApprovalOverride
            )
            if (res.isFailure) {
                _bannerError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update policy."
            }
        }
    }

    fun runBaselineTrial(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _abTrialState.value = _abTrialState.value.copy(
                runningBaseline = true,
                baselinePrompt = clean,
                baselineError = null,
                statusNote = "Running Condition A: Baseline Prompt-and-Wait Chatbot..."
            )
            try {
                val (text, durationMs) = router.runBaselineChatbotPrompt(clean)
                _abTrialState.value = _abTrialState.value.copy(
                    runningBaseline = false,
                    baselineResponse = text,
                    baselineDurationMs = durationMs,
                    statusNote = "Baseline trial completed in ${durationMs}ms. Rate Condition A below."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _abTrialState.value = _abTrialState.value.copy(
                    runningBaseline = false,
                    baselineError = e.localizedMessage ?: "Baseline trial failed.",
                    statusNote = "Baseline trial encountered an error."
                )
            }
        }
    }

    fun runHaiTrial(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        val startMs = System.currentTimeMillis()
        _abTrialState.value = _abTrialState.value.copy(
            runningHai = true,
            haiStartMs = startMs,
            statusNote = "Dispatched Condition B to HAI Multi-Agent Orchestrator..."
        )
        val policy = ApprovalPolicy.fromRaw(operatorProfile.value?.approvalPolicy)
        engine.launchMission(
            userId = currentUserId,
            objective = clean,
            policy = policy,
            agentPolicies = agentPolicies.value,
            onMissionSelected = { missionId ->
                _selectedMissionId.value = missionId
                _abTrialState.value = _abTrialState.value.copy(
                    runningHai = false,
                    haiMissionId = missionId,
                    statusNote = "HAI Mission $missionId active in Command Center. Approve gates & record ratings."
                )
            }
        )
    }

    fun submitExperimentObservation(
        taskPrompt: String,
        condition: ExperimentCondition,
        completionTimeMs: Long,
        completed: Boolean,
        interventions: Long,
        errors: Long,
        recoveries: Long,
        effectiveness: Int,
        effort: Int,
        trust: Int,
        transparency: Int,
        control: Int,
        recoveryScore: Int,
        collaboration: Int,
        notes: String
    ) {
        viewModelScope.launch {
            val run = ExperimentRun(
                userId = currentUserId,
                taskPrompt = taskPrompt,
                condition = condition.name,
                completionTimeMs = completionTimeMs,
                completed = completed,
                interventionCount = interventions,
                errorCount = errors,
                recoveryCount = recoveries,
                effectivenessScore = effectiveness.toLong(),
                effortScore = effort.toLong(),
                trustScore = trust.toLong(),
                transparencyScore = transparency.toLong(),
                controlScore = control.toLong(),
                recoveryScore = recoveryScore.toLong(),
                collaborationScore = collaboration.toLong(),
                notes = notes
            )
            val res = repository.saveExperimentRun(run)
            if (res.isFailure) {
                _bannerError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save trial."
            } else {
                repository.logAudit(
                    missionId = null,
                    actor = "RESEARCH_LAB",
                    action = "EXPERIMENT_RECORDED",
                    detail = "Recorded ${condition.label} trial (${completionTimeMs}ms)",
                    severity = AuditSeverity.INFO
                )
            }
        }
    }

    fun buildExperimentExportMarkdown(runs: List<ExperimentRun>, stats: ComputedAnalytics): String =
        formatExperimentExportMarkdown(runs, stats)

    private fun computeAnalytics(missions: List<Mission>, events: List<TelemetryEvent>): ComputedAnalytics =
        computeAnalyticsMetrics(missions, events)

    private fun <T> Flow<T>.asUiState(fallbackError: String): Flow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreOrRethrow(error, fallbackError)
                val rootError = firestoreError ?: error
                emit(UiState.Error(rootError.message ?: fallbackError))
            }

    private fun unwrapFirestoreOrRethrow(error: Throwable, label: String): FirebaseFirestoreException? {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "$label error", firestoreError ?: error)
        return firestoreError
    }

    companion object {
        fun provideFactory(
            databaseId: String,
            currentUserId: String,
            initialDisplayName: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance(databaseId)
                val repo = HaiRepository(db)
                val router = GeminiAgentRouter()
                val engine = OrchestrationEngine(repo, router)
                HaiViewModel(repo, router, engine, currentUserId, initialDisplayName)
            }
        }

        fun computeAnalyticsMetrics(missions: List<Mission>, events: List<TelemetryEvent>): ComputedAnalytics {
            val totalMissions = missions.size
            val completedMissions = missions.count { it.status == "COMPLETED" }
            val failedMissions = missions.count { it.status == "FAILED" }
            val completionRate = if (totalMissions == 0) 0f else (completedMissions * 100f) / totalMissions

            val subCompletions = events.filter { it.eventType == TelemetryEventType.TASK_COMPLETED.name && !it.subtaskId.isNullOrBlank() }
            val avgDur = if (subCompletions.isEmpty()) 0L else subCompletions.map { it.durationMs }.average().toLong()
            val subFailures = events.filter { it.eventType == TelemetryEventType.TASK_FAILED.name }
            val recoveries = events.count { it.eventType == TelemetryEventType.TASK_RECOVERED.name }
            val recoveryRate = if (subFailures.isEmpty()) 0f else ((recoveries.coerceAtMost(subFailures.size)) * 100f) / subFailures.size

            val agentStats = AgentRole.entries.associateWith { role ->
                val ok = subCompletions.count { it.agentRole == role.name }
                val fail = subFailures.count { it.agentRole == role.name }
                ok to fail
            }

            return ComputedAnalytics(
                totalMissions = totalMissions,
                completedMissions = completedMissions,
                failedMissions = failedMissions,
                completionRatePercent = completionRate,
                avgSubtaskDurationMs = avgDur,
                totalSubtaskCompletions = subCompletions.size,
                totalSubtaskFailures = subFailures.size,
                totalRecoveries = recoveries,
                recoveryRatePercent = recoveryRate,
                humanInterventions = events.count { it.eventType == TelemetryEventType.INTERVENTION.name },
                approvalRequests = events.count { it.eventType == TelemetryEventType.APPROVAL_REQUESTED.name },
                approvalsGranted = events.count { it.eventType == TelemetryEventType.APPROVAL_GRANTED.name },
                approvalsRejected = events.count { it.eventType == TelemetryEventType.APPROVAL_REJECTED.name },
                userCorrections = events.count { it.eventType == TelemetryEventType.USER_CORRECTION.name },
                agentSuccessRates = agentStats
            )
        }

        fun formatExperimentExportMarkdown(runs: List<ExperimentRun>, stats: ComputedAnalytics): String {
            val baseline = runs.filter { it.condition == ExperimentCondition.BASELINE_CHATBOT.name }
            val hai = runs.filter { it.condition == ExperimentCondition.HAI_PLATFORM.name }
            fun List<ExperimentRun>.avg(selector: (ExperimentRun) -> Long): String =
                if (isEmpty()) "N/A" else String.format(Locale.US, "%.2f", map(selector).average())

            return buildString {
                appendLine("# HAI OS — Research Evaluation & Telemetry Export")
                appendLine("Generated: ${Date()}")
                appendLine()
                appendLine("## 1. Persisted Operational Telemetry (Measured)")
                appendLine("- Total Missions: ${stats.totalMissions}")
                appendLine("- Completed Missions: ${stats.completedMissions} (${String.format(Locale.US, "%.1f", stats.completionRatePercent)}%)")
                appendLine("- Failed Missions: ${stats.failedMissions}")
                appendLine("- Mean Subtask Duration: ${stats.avgSubtaskDurationMs} ms")
                appendLine("- Human Interventions: ${stats.humanInterventions}")
                appendLine("- Approval Requests: ${stats.approvalRequests} (Granted: ${stats.approvalsGranted}, Rejected: ${stats.approvalsRejected})")
                appendLine("- User Corrections: ${stats.userCorrections}")
                appendLine("- Failure Recoveries: ${stats.totalRecoveries} / ${stats.totalSubtaskFailures} faults")
                appendLine()
                appendLine("## 2. Comparative A/B Study (Baseline Chatbot vs. HAI Platform)")
                appendLine("- Sample Sizes: Baseline n=${baseline.size}, HAI n=${hai.size}")
                appendLine("- Methodology: Within/between-task operator trials comparing single-turn prompt-and-wait chatbot against HAI multi-agent orchestration with human-in-the-loop gates. Note: Small-n exploratory observations should not be interpreted as population-level statistical significance without formal hypothesis testing (n >= 30 per arm).")
                appendLine()
                appendLine("| Metric (1-7 Likert, Effort lower=better) | Baseline (n=${baseline.size}) | HAI OS (n=${hai.size}) |")
                appendLine("|---|---|---|")
                appendLine("| Task Effectiveness | ${baseline.avg { it.effectivenessScore }} | ${hai.avg { it.effectivenessScore }} |")
                appendLine("| Cognitive Effort | ${baseline.avg { it.effortScore }} | ${hai.avg { it.effortScore }} |")
                appendLine("| Operator Trust | ${baseline.avg { it.trustScore }} | ${hai.avg { it.trustScore }} |")
                appendLine("| Transparency | ${baseline.avg { it.transparencyScore }} | ${hai.avg { it.transparencyScore }} |")
                appendLine("| Perceived Control | ${baseline.avg { it.controlScore }} | ${hai.avg { it.controlScore }} |")
                appendLine("| Error Recovery | ${baseline.avg { it.recoveryScore }} | ${hai.avg { it.recoveryScore }} |")
                appendLine("| Collaboration Quality | ${baseline.avg { it.collaborationScore }} | ${hai.avg { it.collaborationScore }} |")
                appendLine("| Avg Completion Time (ms) | ${baseline.avg { it.completionTimeMs }} | ${hai.avg { it.completionTimeMs }} |")
            }
        }
    }
}
