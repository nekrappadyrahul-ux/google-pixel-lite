package com.example.domain

import android.graphics.Bitmap
import android.util.Log
import com.example.ai.GeminiAgentRouter
import com.example.data.model.AgentPolicy
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ApprovalStatus
import com.example.data.model.ArtifactType
import com.example.data.model.AuditSeverity
import com.example.data.model.MissionStatus
import com.example.data.model.RiskLevel
import com.example.data.model.Subtask
import com.example.data.model.SubtaskStatus
import com.example.data.model.TelemetryEventType
import com.example.data.repository.HaiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "OrchestrationEngine"

data class OrchestrationRuntimeInfo(
    val activeMissionId: String? = null,
    val activeAgent: AgentRole? = null,
    val statusBanner: String = "STANDBY // AWAITING OBJECTIVE",
    val searchEntryHtml: String? = null,
    val isBusy: Boolean = false
)

class OrchestrationEngine(
    private val repository: HaiRepository,
    private val router: GeminiAgentRouter
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedMissions = ConcurrentHashMap<String, Boolean>()
    private val recentIdempotency = ConcurrentHashMap<String, Long>()

    private val _runtimeInfo = MutableStateFlow(OrchestrationRuntimeInfo())
    val runtimeInfo: StateFlow<OrchestrationRuntimeInfo> = _runtimeInfo.asStateFlow()

    fun launchMission(
        userId: String,
        objective: String,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>,
        attachedBitmap: Bitmap? = null,
        attachmentNote: String? = null,
        onMissionSelected: (String) -> Unit
    ) {
        val cleanObj = objective.trim()
        if (cleanObj.isBlank()) return

        val normalizedKey = "${userId}_${cleanObj.lowercase().hashCode()}_${System.currentTimeMillis() / 4000L}"
        val prevLaunch = recentIdempotency[normalizedKey]
        if (prevLaunch != null && System.currentTimeMillis() - prevLaunch < 4000L) {
            Log.w(TAG, "Duplicate rapid launch prevented by idempotency guard.")
            return
        }
        recentIdempotency[normalizedKey] = System.currentTimeMillis()

        engineScope.launch {
            _runtimeInfo.value = OrchestrationRuntimeInfo(
                activeAgent = AgentRole.PLANNER,
                statusBanner = "PLN-01 // DECOMPOSING OBJECTIVE",
                isBusy = true
            )

            val noteSummary = if (attachedBitmap != null) {
                try {
                    val visionSummary = router.analyzeImageWithNeon(
                        attachedBitmap,
                        "Summarize this attached visual context concisely for multi-agent planning."
                    )
                    (attachmentNote?.takeIf { it.isNotBlank() }?.let { "$it — " } ?: "") + visionSummary.take(600)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    attachmentNote ?: "Image attachment provided (vision pre-scan error: ${e.message})"
                }
            } else {
                attachmentNote
            }

            val missionRes = repository.createMission(
                objective = cleanObj,
                approvalPolicy = policy,
                idempotencyKey = normalizedKey,
                attachmentNote = noteSummary
            )
            val missionId = missionRes.getOrElse { err ->
                _runtimeInfo.value = OrchestrationRuntimeInfo(
                    statusBanner = "FAULT // ${err.message ?: "Failed to create mission"}",
                    isBusy = false
                )
                return@launch
            }

            onMissionSelected(missionId)
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "MISSION_LAUNCHED",
                detail = "Launched mission (${policy.label}): ${cleanObj.take(160)}",
                severity = AuditSeverity.INFO
            )
            repository.logTelemetry(
                missionId = missionId,
                eventType = TelemetryEventType.TASK_STARTED,
                agentRole = AgentRole.PLANNER
            )

            try {
                val plan = retryWithBackoff(maxAttempts = 2) {
                    router.generateStructuredPlan(cleanObj, noteSummary)
                }

                val keyToId = mutableMapOf<String, String>()
                plan.subtasks.forEachIndexed { idx, spec ->
                    keyToId[spec.key] = "sub_${idx + 1}_${missionId.takeLast(6)}"
                }

                val planDocBuilder = StringBuilder()
                planDocBuilder.appendLine("# Mission Execution Plan")
                planDocBuilder.appendLine("Strategy: ${plan.missionSummary}")
                planDocBuilder.appendLine()

                plan.subtasks.forEachIndexed { idx, spec ->
                    val subId = keyToId[spec.key]!!
                    val depIds = spec.dependsOnKeys.mapNotNull { keyToId[it] }
                    val agentPolicy = agentPolicies[spec.assignedAgent]
                    val requiresApproval = shouldRequireApproval(
                        policy = policy,
                        role = spec.assignedAgent,
                        toolType = spec.toolType,
                        agentPolicy = agentPolicy
                    )
                    repository.createSubtask(
                        missionId = missionId,
                        subtaskId = subId,
                        title = spec.title,
                        instructions = spec.instructions,
                        assignedAgent = spec.assignedAgent,
                        assignmentRationale = spec.assignmentRationale,
                        intendedAction = spec.intendedAction,
                        dependsOn = depIds,
                        requiresApproval = requiresApproval,
                        orderIndex = idx
                    )
                    planDocBuilder.appendLine("${idx + 1}. [${spec.assignedAgent.code}] ${spec.title}")
                    planDocBuilder.appendLine("   - Rationale: ${spec.assignmentRationale}")
                    planDocBuilder.appendLine("   - Action: ${spec.intendedAction} | Gate: ${if (requiresApproval) "HUMAN_APPROVAL" else "AUTO"}")
                }

                repository.saveArtifact(
                    missionId = missionId,
                    title = "Structured Execution Plan",
                    artifactType = ArtifactType.PLAN,
                    content = planDocBuilder.toString(),
                    editedBy = AgentRole.PLANNER.code
                )

                repository.updateMissionStatus(missionId, MissionStatus.RUNNING)
                runMissionLoop(userId, missionId, policy, agentPolicies, attachedBitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Planner failed for mission $missionId", e)
                repository.updateMissionStatus(
                    missionId,
                    MissionStatus.FAILED,
                    finalSummary = "Planner fault: ${e.localizedMessage ?: "Unable to decompose objective."}"
                )
                repository.logAudit(
                    missionId = missionId,
                    actor = AgentRole.PLANNER.code,
                    action = "PLANNER_FAILED",
                    detail = e.localizedMessage ?: "Planner error",
                    severity = AuditSeverity.ERROR
                )
                repository.logTelemetry(
                    missionId = missionId,
                    eventType = TelemetryEventType.TASK_FAILED,
                    agentRole = AgentRole.PLANNER
                )
                _runtimeInfo.value = OrchestrationRuntimeInfo(
                    activeMissionId = missionId,
                    statusBanner = "PLN-01 FAULT // ${e.localizedMessage ?: "Planning failed"}",
                    isBusy = false
                )
            }
        }
    }

    fun resumeOrStartMission(
        userId: String,
        missionId: String,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>,
        attachedBitmap: Bitmap? = null
    ) {
        pausedMissions[missionId] = false
        if (activeJobs[missionId]?.isActive == true) return
        engineScope.launch {
            repository.updateMissionStatus(missionId, MissionStatus.RUNNING)
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "MISSION_RESUMED",
                detail = "Resumed orchestration pipeline",
                severity = AuditSeverity.INFO
            )
            runMissionLoop(userId, missionId, policy, agentPolicies, attachedBitmap)
        }
    }

    fun pauseMission(missionId: String) {
        pausedMissions[missionId] = true
        activeJobs[missionId]?.cancel()
        activeJobs.remove(missionId)
        engineScope.launch {
            repository.updateMissionStatus(missionId, MissionStatus.PAUSED)
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "MISSION_PAUSED",
                detail = "Operator paused active mission execution.",
                severity = AuditSeverity.WARN
            )
            repository.logTelemetry(
                missionId = missionId,
                eventType = TelemetryEventType.INTERVENTION
            )
            _runtimeInfo.value = _runtimeInfo.value.copy(
                activeMissionId = missionId,
                statusBanner = "PAUSED // OPERATOR HOLD",
                isBusy = false
            )
        }
    }

    fun interruptMission(missionId: String, activeSubtasks: List<Subtask>) {
        pausedMissions[missionId] = true
        activeJobs[missionId]?.cancel()
        activeJobs.remove(missionId)
        engineScope.launch {
            activeSubtasks
                .filter { it.status == SubtaskStatus.RUNNING.name || it.status == SubtaskStatus.AWAITING_APPROVAL.name }
                .forEach { sub ->
                    repository.updateSubtask(
                        missionId = missionId,
                        subtaskId = sub.id,
                        status = SubtaskStatus.INTERRUPTED,
                        errorMessage = "Interrupted by operator mid-execution."
                    )
                }
            repository.updateMissionStatus(missionId, MissionStatus.INTERRUPTED)
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "AGENT_INTERRUPTED",
                detail = "Operator interrupted running agents.",
                severity = AuditSeverity.SECURITY
            )
            repository.logTelemetry(
                missionId = missionId,
                eventType = TelemetryEventType.INTERVENTION
            )
            _runtimeInfo.value = _runtimeInfo.value.copy(
                activeMissionId = missionId,
                statusBanner = "INTERRUPTED // HALTED BY OPERATOR",
                isBusy = false
            )
        }
    }

    fun editSubtaskAndRequeue(
        userId: String,
        missionId: String,
        subtask: Subtask,
        newInstructions: String,
        newAgent: AgentRole,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>
    ) {
        pausedMissions[missionId] = false
        activeJobs[missionId]?.cancel()
        activeJobs.remove(missionId)
        engineScope.launch {
            repository.updateSubtask(
                missionId = missionId,
                subtaskId = subtask.id,
                status = SubtaskStatus.QUEUED,
                instructions = newInstructions,
                assignedAgent = newAgent,
                assignmentRationale = if (newAgent.name != subtask.assignedAgent) {
                    "Reassigned by operator from ${subtask.assignedAgent} to ${newAgent.title}."
                } else {
                    subtask.assignmentRationale
                },
                errorMessage = ""
            )
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "SUBTASK_EDITED",
                detail = "Edited '${subtask.title}' -> ${newAgent.code}",
                severity = AuditSeverity.INFO
            )
            repository.logTelemetry(
                missionId = missionId,
                eventType = TelemetryEventType.USER_CORRECTION,
                subtaskId = subtask.id,
                agentRole = newAgent
            )
            repository.updateMissionStatus(missionId, MissionStatus.RUNNING)
            runMissionLoop(userId, missionId, policy, agentPolicies)
        }
    }

    fun retryFailedSubtask(
        userId: String,
        missionId: String,
        subtask: Subtask,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>
    ) {
        pausedMissions[missionId] = false
        engineScope.launch {
            repository.updateSubtask(
                missionId = missionId,
                subtaskId = subtask.id,
                status = SubtaskStatus.QUEUED,
                retryCount = subtask.retryCount + 1L,
                errorMessage = ""
            )
            repository.logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "SUBTASK_RETRY_TRIGGERED",
                detail = "Retrying '${subtask.title}' (attempt #${subtask.retryCount + 1})",
                severity = AuditSeverity.INFO
            )
            repository.logTelemetry(
                missionId = missionId,
                eventType = TelemetryEventType.TASK_RECOVERED,
                subtaskId = subtask.id,
                agentRole = AgentRole.fromRaw(subtask.assignedAgent)
            )
            repository.updateMissionStatus(missionId, MissionStatus.RUNNING)
            runMissionLoop(userId, missionId, policy, agentPolicies)
        }
    }

    fun handleApprovalDecision(
        userId: String,
        missionId: String,
        approvalId: String,
        subtaskId: String,
        approved: Boolean,
        note: String?,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>
    ) {
        engineScope.launch {
            val res = repository.decideApprovalRequest(missionId, approvalId, approved, note)
            if (res.isFailure) {
                _runtimeInfo.value = _runtimeInfo.value.copy(
                    statusBanner = "GATE ERROR // ${res.exceptionOrNull()?.message ?: "Decision failed"}"
                )
                return@launch
            }
            if (approved) {
                repository.logAudit(
                    missionId = missionId,
                    actor = "OPERATOR",
                    action = "APPROVAL_GRANTED",
                    detail = "Approved gate $approvalId for subtask $subtaskId",
                    severity = AuditSeverity.SECURITY
                )
                repository.logTelemetry(
                    missionId = missionId,
                    eventType = TelemetryEventType.APPROVAL_GRANTED,
                    subtaskId = subtaskId
                )
                repository.updateSubtask(
                    missionId = missionId,
                    subtaskId = subtaskId,
                    status = SubtaskStatus.QUEUED,
                    approvalId = approvalId
                )
                resumeOrStartMission(userId, missionId, policy, agentPolicies)
            } else {
                repository.logAudit(
                    missionId = missionId,
                    actor = "OPERATOR",
                    action = "APPROVAL_REJECTED",
                    detail = "Rejected gate $approvalId: ${note ?: "No reason provided"}",
                    severity = AuditSeverity.SECURITY
                )
                repository.logTelemetry(
                    missionId = missionId,
                    eventType = TelemetryEventType.APPROVAL_REJECTED,
                    subtaskId = subtaskId
                )
                repository.updateSubtask(
                    missionId = missionId,
                    subtaskId = subtaskId,
                    status = SubtaskStatus.PAUSED,
                    errorMessage = "Action rejected by operator: ${note ?: "Needs instruction revision."}"
                )
                repository.updateMissionStatus(missionId, MissionStatus.PAUSED)
            }
        }
    }

    private fun runMissionLoop(
        userId: String,
        missionId: String,
        policy: ApprovalPolicy,
        agentPolicies: Map<AgentRole, AgentPolicy>,
        attachedBitmap: Bitmap? = null
    ) {
        activeJobs[missionId]?.cancel()
        val job = engineScope.launch {
            try {
                while (true) {
                    if (pausedMissions[missionId] == true) break

                    val mission = repository.observeMissions(userId).first()
                        .firstOrNull { it.id == missionId } ?: break
                    val subtasks = repository.observeSubtasks(userId, missionId).first()
                    if (subtasks.isEmpty()) break

                    if (subtasks.any { it.status == SubtaskStatus.FAILED.name }) {
                        repository.updateMissionStatus(missionId, MissionStatus.FAILED)
                        _runtimeInfo.value = _runtimeInfo.value.copy(
                            activeMissionId = missionId,
                            statusBanner = "FAULT // SUBTASK FAILED — RETRY OR EDIT TO RECOVER",
                            isBusy = false
                        )
                        break
                    }

                    val completedIds = subtasks
                        .filter { it.status == SubtaskStatus.COMPLETED.name }
                        .map { it.id }
                        .toSet()

                    if (completedIds.size == subtasks.size) {
                        val consolidated = buildString {
                            appendLine("# HAI Mission Final Deliverable")
                            appendLine("Objective: ${mission.objective}")
                            appendLine()
                            subtasks.forEach { sub ->
                                appendLine("## ${sub.title} [${sub.assignedAgent}]")
                                appendLine("Decision: ${sub.decisionSummary ?: "Completed"}")
                                if (!sub.evidenceSummary.isNullOrBlank()) {
                                    appendLine(sub.evidenceSummary)
                                }
                                if (sub.sources.isNotEmpty()) {
                                    appendLine("Sources: ${sub.sources.joinToString("; ")}")
                                }
                                appendLine()
                            }
                        }
                        repository.saveArtifact(
                            missionId = missionId,
                            title = "Final Deliverable Report",
                            artifactType = ArtifactType.REPORT,
                            content = consolidated,
                            editedBy = AgentRole.REVIEWER.code
                        )
                        val summaryLine = try {
                            router.generateQuickSummary(consolidated.take(1500))
                        } catch (_: Exception) {
                            "All ${subtasks.size} subtasks verified and completed."
                        }
                        repository.updateMissionStatus(
                            missionId = missionId,
                            status = MissionStatus.COMPLETED,
                            finalSummary = summaryLine
                        )
                        repository.logTelemetry(
                            missionId = missionId,
                            eventType = TelemetryEventType.TASK_COMPLETED
                        )
                        repository.logAudit(
                            missionId = missionId,
                            actor = "ORCHESTRATOR",
                            action = "MISSION_COMPLETED",
                            detail = "Mission completed with ${subtasks.size} verified subtasks.",
                            severity = AuditSeverity.INFO
                        )
                        _runtimeInfo.value = _runtimeInfo.value.copy(
                            activeMissionId = missionId,
                            activeAgent = null,
                            statusBanner = "COMPLETED // DELIVERABLE VERIFIED",
                            isBusy = false
                        )
                        break
                    }

                    // Pick next ready QUEUED subtask whose dependencies are all COMPLETED
                    val nextSub = subtasks.firstOrNull { sub ->
                        (sub.status == SubtaskStatus.QUEUED.name || sub.status == SubtaskStatus.INTERRUPTED.name) &&
                            sub.dependsOn.all { dep -> dep in completedIds }
                    }

                    if (nextSub == null) {
                        val awaiting = subtasks.any { it.status == SubtaskStatus.AWAITING_APPROVAL.name }
                        if (awaiting) {
                            repository.updateMissionStatus(missionId, MissionStatus.AWAITING_APPROVAL)
                            _runtimeInfo.value = _runtimeInfo.value.copy(
                                activeMissionId = missionId,
                                statusBanner = "GATE // AWAITING HUMAN APPROVAL",
                                isBusy = false
                            )
                        }
                        break
                    }

                    val role = AgentRole.fromRaw(nextSub.assignedAgent)
                    val rolePolicy = agentPolicies[role]

                    // Check Backend-Enforced Approval Gate
                    if (nextSub.requiresApproval) {
                        val existingApproval = nextSub.approvalId?.let { aprId ->
                            repository.getApprovalRequest(missionId, aprId)
                        }
                        if (existingApproval == null || existingApproval.status != ApprovalStatus.APPROVED.name) {
                            val aprId = if (existingApproval != null && existingApproval.status == ApprovalStatus.PENDING.name) {
                                existingApproval.id
                            } else {
                                repository.createApprovalRequest(
                                    missionId = missionId,
                                    subtaskId = nextSub.id,
                                    agentRole = role,
                                    toolName = role.code,
                                    actionPreview = "${nextSub.title}: ${nextSub.intendedAction}",
                                    riskLevel = if (role == AgentRole.EXECUTION) RiskLevel.HIGH else RiskLevel.MEDIUM
                                ).getOrThrow()
                            }
                            repository.updateSubtask(
                                missionId = missionId,
                                subtaskId = nextSub.id,
                                status = SubtaskStatus.AWAITING_APPROVAL,
                                approvalId = aprId
                            )
                            repository.updateMissionStatus(missionId, MissionStatus.AWAITING_APPROVAL)
                            repository.logTelemetry(
                                missionId = missionId,
                                eventType = TelemetryEventType.APPROVAL_REQUESTED,
                                subtaskId = nextSub.id,
                                agentRole = role
                            )
                            _runtimeInfo.value = _runtimeInfo.value.copy(
                                activeMissionId = missionId,
                                activeAgent = role,
                                statusBanner = "GATE // ${role.code} REQUIRES APPROVAL",
                                isBusy = false
                            )
                            break
                        }
                    }

                    // Execute subtask via real Gemini agent
                    _runtimeInfo.value = _runtimeInfo.value.copy(
                        activeMissionId = missionId,
                        activeAgent = role,
                        statusBanner = "${role.code} // EXECUTING: ${nextSub.title.take(36)}",
                        isBusy = true
                    )
                    repository.updateSubtask(
                        missionId = missionId,
                        subtaskId = nextSub.id,
                        status = SubtaskStatus.RUNNING
                    )

                    val upstreamContext = subtasks
                        .filter { it.id in nextSub.dependsOn || it.status == SubtaskStatus.COMPLETED.name }
                        .joinToString("\n\n") { dep ->
                            "[${dep.assignedAgent}] ${dep.title}:\n${dep.evidenceSummary ?: dep.decisionSummary ?: ""}"
                        }

                    val stepResult = try {
                        retryWithBackoff(maxAttempts = 2) {
                            router.executeSubtaskWithAgent(
                                role = role,
                                missionObjective = mission.objective,
                                subtaskTitle = nextSub.title,
                                instructions = nextSub.instructions,
                                upstreamContext = upstreamContext,
                                allowSearchGrounding = rolePolicy?.allowSearchGrounding ?: true,
                                attachedBitmap = if (role == AgentRole.ANALYST) attachedBitmap else null
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        repository.updateSubtask(
                            missionId = missionId,
                            subtaskId = nextSub.id,
                            status = SubtaskStatus.FAILED,
                            errorMessage = e.localizedMessage ?: "Agent execution failed."
                        )
                        repository.logTelemetry(
                            missionId = missionId,
                            eventType = TelemetryEventType.TASK_FAILED,
                            subtaskId = nextSub.id,
                            agentRole = role
                        )
                        repository.logAudit(
                            missionId = missionId,
                            actor = role.code,
                            action = "SUBTASK_FAILED",
                            detail = e.localizedMessage ?: "Execution fault",
                            severity = AuditSeverity.ERROR
                        )
                        continue
                    }

                    val updateRes = repository.updateSubtask(
                        missionId = missionId,
                        subtaskId = nextSub.id,
                        status = SubtaskStatus.COMPLETED,
                        decisionSummary = stepResult.decisionSummary,
                        evidenceSummary = stepResult.evidenceSummary,
                        sources = stepResult.sources,
                        executionDurationMs = stepResult.durationMs
                    )
                    if (updateRes.isFailure) {
                        val errMsg = updateRes.exceptionOrNull()?.localizedMessage
                            ?: "Backend security gate rejected completion."
                        repository.updateSubtask(
                            missionId = missionId,
                            subtaskId = nextSub.id,
                            status = SubtaskStatus.FAILED,
                            errorMessage = errMsg
                        )
                        continue
                    }

                    if (role == AgentRole.RESEARCH && (rolePolicy?.allowWorkspaceWrite != false)) {
                        repository.saveArtifact(
                            missionId = missionId,
                            title = "Research Brief: ${nextSub.title.take(40)}",
                            artifactType = ArtifactType.RESEARCH_BRIEF,
                            content = buildString {
                                appendLine(stepResult.evidenceSummary)
                                if (stepResult.sources.isNotEmpty()) {
                                    appendLine("\n### Grounded Sources")
                                    stepResult.sources.forEach { appendLine("- $it") }
                                }
                            },
                            editedBy = role.code
                        )
                    }

                    if (!stepResult.searchSuggestionHtml.isNullOrBlank()) {
                        _runtimeInfo.value = _runtimeInfo.value.copy(
                            searchEntryHtml = stepResult.searchSuggestionHtml
                        )
                    }

                    repository.logTelemetry(
                        missionId = missionId,
                        eventType = TelemetryEventType.TASK_COMPLETED,
                        subtaskId = nextSub.id,
                        agentRole = role,
                        durationMs = stepResult.durationMs
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Orchestration loop fault", e)
                _runtimeInfo.value = _runtimeInfo.value.copy(
                    statusBanner = "ENGINE ERROR // ${e.localizedMessage ?: "Loop interrupted"}",
                    isBusy = false
                )
            }
        }
        activeJobs[missionId] = job
    }

    private fun shouldRequireApproval(
        policy: ApprovalPolicy,
        role: AgentRole,
        toolType: String,
        agentPolicy: AgentPolicy?
    ): Boolean = evaluateApprovalRequirement(policy, role, toolType, agentPolicy)

    private suspend fun <T> retryWithBackoff(
        maxAttempts: Int,
        block: suspend () -> T
    ): T {
        var attempt = 0
        var lastErr: Exception? = null
        while (attempt < maxAttempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
                attempt++
                if (attempt < maxAttempts) {
                    delay(1200L * attempt)
                }
            }
        }
        throw lastErr ?: IllegalStateException("Operation failed after retries")
    }

    companion object {
        fun evaluateApprovalRequirement(
            policy: ApprovalPolicy,
            role: AgentRole,
            toolType: String,
            agentPolicy: AgentPolicy?
        ): Boolean {
            if (agentPolicy?.requireApprovalOverride == true) return true
            return when (policy) {
                ApprovalPolicy.STRICT -> true
                ApprovalPolicy.BALANCED -> role == AgentRole.EXECUTION ||
                    role == AgentRole.REVIEWER ||
                    toolType == "SEARCH_GROUNDING" ||
                    toolType == "WORKSPACE_DRAFT"
                ApprovalPolicy.AUTONOMOUS -> role == AgentRole.EXECUTION
            }
        }
    }
}
