package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AgentPolicy
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ApprovalRequest
import com.example.data.model.ApprovalStatus
import com.example.data.model.ArtifactRevision
import com.example.data.model.ArtifactType
import com.example.data.model.AuditLog
import com.example.data.model.AuditSeverity
import com.example.data.model.ExperimentRun
import com.example.data.model.Mission
import com.example.data.model.MissionStatus
import com.example.data.model.OperatorProfile
import com.example.data.model.RiskLevel
import com.example.data.model.Subtask
import com.example.data.model.SubtaskStatus
import com.example.data.model.TelemetryEvent
import com.example.data.model.TelemetryEventType
import com.example.data.model.WorkspaceArtifact
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class HaiRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Operator must be signed in with Google before accessing HAI OS storage.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> safeSnapshotFlow(
        uid: String,
        path: String,
        op: OperationType,
        flowFactory: () -> Flow<T>
    ): Flow<T> = flow {
        emitAll(
            flowFactory().catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, op, path)
                }
                throw error
            }
        )
    }

    fun observeOperatorProfile(userId: String): Flow<OperatorProfile?> =
        safeSnapshotFlow(userId, "users/$userId", OperationType.GET) {
            userDoc(userId).snapshots().map { snapshot ->
                snapshot.toObject(OperatorProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeMissions(userId: String): Flow<List<Mission>> =
        safeSnapshotFlow(userId, "users/$userId/missions", OperationType.LIST) {
            userDoc(userId).collection("missions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(Mission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeSubtasks(userId: String, missionId: String): Flow<List<Subtask>> =
        safeSnapshotFlow(userId, "users/$userId/missions/$missionId/subtasks", OperationType.LIST) {
            userDoc(userId).collection("missions").document(missionId)
                .collection("subtasks")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(Subtask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeApprovals(userId: String, missionId: String): Flow<List<ApprovalRequest>> =
        safeSnapshotFlow(userId, "users/$userId/missions/$missionId/approvals", OperationType.LIST) {
            userDoc(userId).collection("missions").document(missionId)
                .collection("approvals")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(ApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeArtifacts(userId: String, missionId: String): Flow<List<WorkspaceArtifact>> =
        safeSnapshotFlow(userId, "users/$userId/missions/$missionId/artifacts", OperationType.LIST) {
            userDoc(userId).collection("missions").document(missionId)
                .collection("artifacts")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(WorkspaceArtifact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeArtifactRevisions(
        userId: String,
        missionId: String,
        artifactId: String
    ): Flow<List<ArtifactRevision>> =
        safeSnapshotFlow(
            userId,
            "users/$userId/missions/$missionId/artifacts/$artifactId/revisions",
            OperationType.LIST
        ) {
            userDoc(userId).collection("missions").document(missionId)
                .collection("artifacts").document(artifactId)
                .collection("revisions")
                .orderBy("version", Query.Direction.DESCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(ArtifactRevision::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeAgentPolicies(userId: String): Flow<List<AgentPolicy>> =
        safeSnapshotFlow(userId, "users/$userId/agentPolicies", OperationType.LIST) {
            userDoc(userId).collection("agentPolicies")
                .snapshots()
                .map { qs ->
                    qs.toObjects(AgentPolicy::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeAuditLogs(userId: String): Flow<List<AuditLog>> =
        safeSnapshotFlow(userId, "users/$userId/auditLogs", OperationType.LIST) {
            userDoc(userId).collection("auditLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { qs ->
                    qs.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeTelemetryEvents(userId: String): Flow<List<TelemetryEvent>> =
        safeSnapshotFlow(userId, "users/$userId/telemetryEvents", OperationType.LIST) {
            userDoc(userId).collection("telemetryEvents")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(300)
                .snapshots()
                .map { qs ->
                    qs.toObjects(TelemetryEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeExperimentRuns(userId: String): Flow<List<ExperimentRun>> =
        safeSnapshotFlow(userId, "users/$userId/experimentRuns", OperationType.LIST) {
            userDoc(userId).collection("experimentRuns")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { qs ->
                    qs.toObjects(ExperimentRun::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    suspend fun ensureOperatorSetup(displayName: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val profilePath = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = displayName.trim().ifBlank { "Operator" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "approvalPolicy" to ApprovalPolicy.BALANCED.name,
                    "reducedMotion" to false,
                    "crtScanlines" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }

            // Ensure default per-agent policies exist
            for (role in AgentRole.entries) {
                val policyRef = userDoc(uid).collection("agentPolicies").document(role.name)
                val pSnap = policyRef.get().await()
                if (!pSnap.exists()) {
                    val policyPayload = mapOf(
                        "userId" to uid,
                        "agentRole" to role.name,
                        "allowSearchGrounding" to (role == AgentRole.RESEARCH || role == AgentRole.ANALYST),
                        "allowImageGeneration" to (role == AgentRole.EXECUTION),
                        "allowWorkspaceWrite" to (role != AgentRole.REVIEWER),
                        "requireApprovalOverride" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    policyRef.set(policyPayload).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, profilePath)
            Result.failure(e)
        }
    }

    suspend fun updateOperatorSettings(
        approvalPolicy: ApprovalPolicy? = null,
        reducedMotion: Boolean? = null,
        crtScanlines: Boolean? = null
    ): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            approvalPolicy?.let { updates["approvalPolicy"] = it.name }
            reducedMotion?.let { updates["reducedMotion"] = it }
            crtScanlines?.let { updates["crtScanlines"] = it }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAgentPolicy(
        role: AgentRole,
        allowSearchGrounding: Boolean,
        allowImageGeneration: Boolean,
        allowWorkspaceWrite: Boolean,
        requireApprovalOverride: Boolean
    ): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agentPolicies/${role.name}"
        return try {
            val uid = requireUserId()
            userDoc(uid).collection("agentPolicies").document(role.name).update(
                mapOf(
                    "allowSearchGrounding" to allowSearchGrounding,
                    "allowImageGeneration" to allowImageGeneration,
                    "allowWorkspaceWrite" to allowWorkspaceWrite,
                    "requireApprovalOverride" to requireApprovalOverride,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(
                missionId = null,
                actor = "OPERATOR",
                action = "POLICY_UPDATED",
                detail = "Updated tool permissions for ${role.title}",
                severity = AuditSeverity.SECURITY
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createMission(
        objective: String,
        approvalPolicy: ApprovalPolicy,
        idempotencyKey: String,
        attachmentNote: String? = null
    ): Result<String> {
        val cleanObjective = objective.trim().take(4000)
        if (cleanObjective.isBlank()) {
            return Result.failure(IllegalArgumentException("Objective must not be blank."))
        }
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions"
        return try {
            val uid = requireUserId()
            // Idempotency guard against duplicate submissions
            val existing = userDoc(uid).collection("missions")
                .whereEqualTo("idempotencyKey", idempotencyKey)
                .limit(1)
                .get()
                .await()
            if (!existing.isEmpty) {
                return Result.success(existing.documents.first().id)
            }
            val missionId = "msn_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "objective" to cleanObjective,
                "approvalPolicy" to approvalPolicy.name,
                "status" to MissionStatus.PLANNING.name,
                "idempotencyKey" to idempotencyKey.take(128),
                "attachmentNote" to attachmentNote?.trim()?.take(1000)?.ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            userDoc(uid).collection("missions").document(missionId).set(payload).await()
            Result.success(missionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMissionStatus(
        missionId: String,
        status: MissionStatus,
        finalSummary: String? = null,
        objectiveOverride: String? = null
    ): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (finalSummary != null) {
                updates["finalSummary"] = finalSummary.take(16000)
            }
            if (objectiveOverride != null && objectiveOverride.isNotBlank()) {
                updates["objective"] = objectiveOverride.trim().take(4000)
            }
            if (status == MissionStatus.COMPLETED) {
                updates["completedAt"] = FieldValue.serverTimestamp()
            }
            userDoc(uid).collection("missions").document(missionId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createSubtask(
        missionId: String,
        subtaskId: String,
        title: String,
        instructions: String,
        assignedAgent: AgentRole,
        assignmentRationale: String,
        intendedAction: String,
        dependsOn: List<String>,
        requiresApproval: Boolean,
        orderIndex: Int
    ): Result<String> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/subtasks/$subtaskId"
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "userId" to uid,
                "missionId" to missionId,
                "title" to title.trim().ifBlank { "Subtask" }.take(200),
                "instructions" to instructions.trim().ifBlank { title }.take(6000),
                "assignedAgent" to assignedAgent.name,
                "assignmentRationale" to assignmentRationale.take(2000),
                "intendedAction" to intendedAction.take(2000),
                "dependsOn" to dependsOn.take(10),
                "status" to SubtaskStatus.QUEUED.name,
                "retryCount" to 0L,
                "requiresApproval" to requiresApproval,
                "executionDurationMs" to 0L,
                "orderIndex" to orderIndex.toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userDoc(uid).collection("missions").document(missionId)
                .collection("subtasks").document(subtaskId).set(payload).await()
            Result.success(subtaskId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSubtask(
        missionId: String,
        subtaskId: String,
        status: SubtaskStatus? = null,
        instructions: String? = null,
        assignedAgent: AgentRole? = null,
        assignmentRationale: String? = null,
        decisionSummary: String? = null,
        evidenceSummary: String? = null,
        sources: List<String>? = null,
        errorMessage: String? = null,
        retryCount: Long? = null,
        requiresApproval: Boolean? = null,
        approvalId: String? = null,
        executionDurationMs: Long? = null
    ): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/subtasks/$subtaskId"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            status?.let { updates["status"] = it.name }
            instructions?.let { updates["instructions"] = it.trim().take(6000) }
            assignedAgent?.let { updates["assignedAgent"] = it.name }
            assignmentRationale?.let { updates["assignmentRationale"] = it.take(2000) }
            decisionSummary?.let { updates["decisionSummary"] = it.take(8000) }
            evidenceSummary?.let { updates["evidenceSummary"] = it.take(8000) }
            sources?.let { updates["sources"] = it.take(20).map { s -> s.take(400) } }
            errorMessage?.let { updates["errorMessage"] = it.take(2000) }
            retryCount?.let { updates["retryCount"] = it }
            requiresApproval?.let { updates["requiresApproval"] = it }
            approvalId?.let { updates["approvalId"] = it.take(128) }
            executionDurationMs?.let { updates["executionDurationMs"] = it.coerceAtLeast(0L) }

            userDoc(uid).collection("missions").document(missionId)
                .collection("subtasks").document(subtaskId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createApprovalRequest(
        missionId: String,
        subtaskId: String,
        agentRole: AgentRole,
        toolName: String,
        actionPreview: String,
        riskLevel: RiskLevel
    ): Result<String> {
        val approvalId = "apr_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/approvals/$approvalId"
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "userId" to uid,
                "missionId" to missionId,
                "subtaskId" to subtaskId,
                "agentRole" to agentRole.name,
                "toolName" to toolName.trim().ifBlank { "tool_exec" }.take(100),
                "actionPreview" to actionPreview.trim().ifBlank { "Execute action" }.take(4000),
                "riskLevel" to riskLevel.name,
                "status" to ApprovalStatus.PENDING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userDoc(uid).collection("missions").document(missionId)
                .collection("approvals").document(approvalId).set(payload).await()
            Result.success(approvalId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun decideApprovalRequest(
        missionId: String,
        approvalId: String,
        approved: Boolean,
        reviewerNote: String? = null
    ): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/approvals/$approvalId"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any?>(
                "status" to if (approved) ApprovalStatus.APPROVED.name else ApprovalStatus.REJECTED.name,
                "reviewerNote" to reviewerNote?.trim()?.take(1000)?.ifBlank { null },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            userDoc(uid).collection("missions").document(missionId)
                .collection("approvals").document(approvalId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun getApprovalRequest(missionId: String, approvalId: String): ApprovalRequest? {
        return try {
            val uid = requireUserId()
            val snap = userDoc(uid).collection("missions").document(missionId)
                .collection("approvals").document(approvalId).get().await()
            snap.toObject(ApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveArtifact(
        missionId: String,
        artifactId: String? = null,
        title: String,
        artifactType: ArtifactType,
        content: String,
        editedBy: String
    ): Result<String> {
        val targetId = artifactId ?: "art_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/artifacts/$targetId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("missions").document(missionId)
                .collection("artifacts").document(targetId)
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "missionId" to missionId,
                    "title" to title.trim().ifBlank { "Untitled Artifact" }.take(200),
                    "artifactType" to artifactType.name,
                    "content" to content.take(30000),
                    "lastEditedBy" to editedBy.take(64),
                    "version" to 1L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val prevContent = existingSnap.getString("content") ?: ""
                val prevVersion = existingSnap.getLong("version") ?: 1L
                val revId = "rev_${UUID.randomUUID().toString().replace("-", "").take(14)}"
                val revPayload = mapOf(
                    "userId" to uid,
                    "artifactId" to targetId,
                    "version" to prevVersion,
                    "previousContent" to prevContent.take(30000),
                    "editedBy" to editedBy.take(64),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.collection("revisions").document(revId).set(revPayload).await()
                docRef.update(
                    mapOf(
                        "title" to title.trim().ifBlank { "Untitled Artifact" }.take(200),
                        "content" to content.take(30000),
                        "lastEditedBy" to editedBy.take(64),
                        "version" to (prevVersion + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(targetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun undoLastArtifactRevision(missionId: String, artifactId: String): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$missionId/artifacts/$artifactId"
        return try {
            val uid = requireUserId()
            val artRef = userDoc(uid).collection("missions").document(missionId)
                .collection("artifacts").document(artifactId)
            val artSnap = artRef.get().await()
            val currentContent = artSnap.getString("content") ?: ""
            val currentVersion = artSnap.getLong("version") ?: 1L

            val latestRev = artRef.collection("revisions")
                .orderBy("version", Query.Direction.DESCENDING)
                .limit(1)
                .get()
                .await()
                .documents
                .firstOrNull()
                ?: return Result.failure(IllegalStateException("No previous revision available to undo."))

            val restoredContent = latestRev.getString("previousContent") ?: ""
            val snapshotRevId = "rev_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            artRef.collection("revisions").document(snapshotRevId).set(
                mapOf(
                    "userId" to uid,
                    "artifactId" to artifactId,
                    "version" to currentVersion,
                    "previousContent" to currentContent.take(30000),
                    "editedBy" to "UNDO_RESTORE",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            artRef.update(
                mapOf(
                    "content" to restoredContent.take(30000),
                    "lastEditedBy" to "OPERATOR_UNDO",
                    "version" to (currentVersion + 1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            logAudit(
                missionId = missionId,
                actor = "OPERATOR",
                action = "ARTIFACT_UNDO",
                detail = "Restored artifact $artifactId to version ${latestRev.getLong("version") ?: 1L}",
                severity = AuditSeverity.INFO
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun logAudit(
        missionId: String?,
        actor: String,
        action: String,
        detail: String,
        severity: AuditSeverity = AuditSeverity.INFO
    ): Result<Unit> {
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/auditLogs/$logId"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "missionId" to missionId?.take(128),
                "actor" to actor.take(64),
                "action" to action.take(128),
                "detail" to detail.take(4000),
                "severity" to severity.name,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            userDoc(uid).collection("auditLogs").document(logId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun logTelemetry(
        missionId: String,
        eventType: TelemetryEventType,
        subtaskId: String? = null,
        agentRole: AgentRole? = null,
        durationMs: Long = 0L
    ): Result<Unit> {
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/telemetryEvents/$eventId"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "missionId" to missionId.take(128),
                "subtaskId" to subtaskId?.take(128),
                "agentRole" to agentRole?.name,
                "eventType" to eventType.name,
                "durationMs" to durationMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            userDoc(uid).collection("telemetryEvents").document(eventId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveExperimentRun(run: ExperimentRun): Result<String> {
        val runId = "exp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/experimentRuns/$runId"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "taskPrompt" to run.taskPrompt.trim().ifBlank { "Benchmark Task" }.take(2000),
                "condition" to run.condition,
                "completionTimeMs" to run.completionTimeMs.coerceAtLeast(0L),
                "completed" to run.completed,
                "interventionCount" to run.interventionCount.coerceAtLeast(0L),
                "errorCount" to run.errorCount.coerceAtLeast(0L),
                "recoveryCount" to run.recoveryCount.coerceAtLeast(0L),
                "effectivenessScore" to run.effectivenessScore.coerceIn(1L, 7L),
                "effortScore" to run.effortScore.coerceIn(1L, 7L),
                "trustScore" to run.trustScore.coerceIn(1L, 7L),
                "transparencyScore" to run.transparencyScore.coerceIn(1L, 7L),
                "controlScore" to run.controlScore.coerceIn(1L, 7L),
                "recoveryScore" to run.recoveryScore.coerceIn(1L, 7L),
                "collaborationScore" to run.collaborationScore.coerceIn(1L, 7L),
                "notes" to run.notes?.trim()?.take(2000)?.ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            userDoc(uid).collection("experimentRuns").document(runId).set(payload).await()
            Result.success(runId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
