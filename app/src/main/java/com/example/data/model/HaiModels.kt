package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AgentRole(
    val code: String,
    val title: String,
    val responsibility: String
) {
    PLANNER("PLN-01", "Planner Agent", "Decomposes objectives into dependent subtasks with rationale"),
    RESEARCH("RSC-02", "Research Agent", "Collects verified web evidence via Google Search grounding"),
    ANALYST("ANL-03", "Analyst Agent", "Evaluates patterns, evidence, and multimodal visual inputs"),
    EXECUTION("EXE-04", "Execution Agent", "Performs gated tool actions, workspace drafts, and visual assets"),
    REVIEWER("REV-05", "Reviewer Agent", "Validates quality, consistency, and final deliverable readiness");

    companion object {
        fun fromRaw(raw: String?): AgentRole =
            entries.firstOrNull { it.name == raw } ?: PLANNER
    }
}

enum class ApprovalPolicy(val label: String, val summary: String) {
    BALANCED("Balanced Gate", "Pauses for external tools, workspace writes, and final deliverables"),
    STRICT("Strict Gate", "Requires explicit human sign-off on every subtask before execution"),
    AUTONOMOUS("Autonomous Draft", "Auto-runs internal steps; gates only high-risk/image tools");

    companion object {
        fun fromRaw(raw: String?): ApprovalPolicy =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

enum class MissionStatus {
    PLANNING, RUNNING, PAUSED, AWAITING_APPROVAL, FAILED, INTERRUPTED, COMPLETED;

    companion object {
        fun fromRaw(raw: String?): MissionStatus =
            entries.firstOrNull { it.name == raw } ?: PLANNING
    }
}

enum class SubtaskStatus {
    QUEUED, AWAITING_APPROVAL, RUNNING, PAUSED, FAILED, INTERRUPTED, COMPLETED;

    companion object {
        fun fromRaw(raw: String?): SubtaskStatus =
            entries.firstOrNull { it.name == raw } ?: QUEUED
    }
}

enum class ApprovalStatus {
    PENDING, APPROVED, REJECTED;

    companion object {
        fun fromRaw(raw: String?): ApprovalStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class RiskLevel {
    LOW, MEDIUM, HIGH;

    companion object {
        fun fromRaw(raw: String?): RiskLevel =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class ArtifactType {
    PLAN, RESEARCH_BRIEF, REPORT, NOTE, IMAGE_META;

    companion object {
        fun fromRaw(raw: String?): ArtifactType =
            entries.firstOrNull { it.name == raw } ?: NOTE
    }
}

enum class AuditSeverity {
    INFO, WARN, ERROR, SECURITY;

    companion object {
        fun fromRaw(raw: String?): AuditSeverity =
            entries.firstOrNull { it.name == raw } ?: INFO
    }
}

enum class TelemetryEventType {
    TASK_STARTED,
    TASK_COMPLETED,
    TASK_FAILED,
    TASK_RECOVERED,
    APPROVAL_REQUESTED,
    APPROVAL_GRANTED,
    APPROVAL_REJECTED,
    INTERVENTION,
    USER_CORRECTION;

    companion object {
        fun fromRaw(raw: String?): TelemetryEventType =
            entries.firstOrNull { it.name == raw } ?: TASK_STARTED
    }
}

enum class ExperimentCondition(val label: String) {
    BASELINE_CHATBOT("Baseline Chatbot"),
    HAI_PLATFORM("HAI Collaborative OS");

    companion object {
        fun fromRaw(raw: String?): ExperimentCondition =
            entries.firstOrNull { it.name == raw } ?: HAI_PLATFORM
    }
}

@Keep
@IgnoreExtraProperties
data class OperatorProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Operator",
    val approvalPolicy: String = ApprovalPolicy.BALANCED.name,
    val reducedMotion: Boolean = false,
    val crtScanlines: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Mission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val objective: String = "",
    val approvalPolicy: String = ApprovalPolicy.BALANCED.name,
    val status: String = MissionStatus.PLANNING.name,
    val idempotencyKey: String = "",
    val finalSummary: String? = null,
    val attachmentNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val completedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Subtask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val missionId: String = "",
    val title: String = "",
    val instructions: String = "",
    val assignedAgent: String = AgentRole.PLANNER.name,
    val assignmentRationale: String = "",
    val intendedAction: String = "",
    val dependsOn: List<String> = emptyList(),
    val status: String = SubtaskStatus.QUEUED.name,
    val decisionSummary: String? = null,
    val evidenceSummary: String? = null,
    val sources: List<String> = emptyList(),
    val errorMessage: String? = null,
    val retryCount: Long = 0L,
    val requiresApproval: Boolean = false,
    val approvalId: String? = null,
    val executionDurationMs: Long = 0L,
    val orderIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ApprovalRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val missionId: String = "",
    val subtaskId: String = "",
    val agentRole: String = AgentRole.EXECUTION.name,
    val toolName: String = "",
    val actionPreview: String = "",
    val riskLevel: String = RiskLevel.MEDIUM.name,
    val status: String = ApprovalStatus.PENDING.name,
    val reviewerNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkspaceArtifact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val missionId: String = "",
    val title: String = "",
    val artifactType: String = ArtifactType.NOTE.name,
    val content: String = "",
    val lastEditedBy: String = "OPERATOR",
    val version: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ArtifactRevision(
    @DocumentId val id: String = "",
    val userId: String = "",
    val artifactId: String = "",
    val version: Long = 1L,
    val previousContent: String = "",
    val editedBy: String = "OPERATOR",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentPolicy(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentRole: String = AgentRole.PLANNER.name,
    val allowSearchGrounding: Boolean = true,
    val allowImageGeneration: Boolean = true,
    val allowWorkspaceWrite: Boolean = true,
    val requireApprovalOverride: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val missionId: String? = null,
    val actor: String = "SYSTEM",
    val action: String = "",
    val detail: String = "",
    val severity: String = AuditSeverity.INFO.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TelemetryEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val missionId: String = "",
    val subtaskId: String? = null,
    val agentRole: String? = null,
    val eventType: String = TelemetryEventType.TASK_STARTED.name,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ExperimentRun(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskPrompt: String = "",
    val condition: String = ExperimentCondition.HAI_PLATFORM.name,
    val completionTimeMs: Long = 0L,
    val completed: Boolean = true,
    val interventionCount: Long = 0L,
    val errorCount: Long = 0L,
    val recoveryCount: Long = 0L,
    val effectivenessScore: Long = 5L,
    val effortScore: Long = 3L,
    val trustScore: Long = 5L,
    val transparencyScore: Long = 5L,
    val controlScore: Long = 5L,
    val recoveryScore: Long = 5L,
    val collaborationScore: Long = 5L,
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class ComputedAnalytics(
    val totalMissions: Int = 0,
    val completedMissions: Int = 0,
    val failedMissions: Int = 0,
    val completionRatePercent: Float = 0f,
    val avgSubtaskDurationMs: Long = 0L,
    val totalSubtaskCompletions: Int = 0,
    val totalSubtaskFailures: Int = 0,
    val totalRecoveries: Int = 0,
    val recoveryRatePercent: Float = 0f,
    val humanInterventions: Int = 0,
    val approvalRequests: Int = 0,
    val approvalsGranted: Int = 0,
    val approvalsRejected: Int = 0,
    val userCorrections: Int = 0,
    val agentSuccessRates: Map<AgentRole, Pair<Int, Int>> = emptyMap()
)

data class ChatMessage(
    val id: String,
    val sender: String,
    val isUser: Boolean,
    val text: String,
    val modelTag: String = "",
    val timestampLabel: String = "",
    val isStreaming: Boolean = false
)
