package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ApprovalRequest
import com.example.data.model.Mission
import com.example.data.model.Subtask
import com.example.data.model.SubtaskStatus
import com.example.ui.components.AiCore3DCanvas
import com.example.ui.components.CoreVisualState
import com.example.ui.components.GroundedSearchSuggestionsBox
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalPanel
import com.example.ui.components.statusToneColors
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.AmberSurface
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtCharcoal
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.CyanVector
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.TerminalRedSurface
import com.example.ui.viewmodel.HaiViewModel
import com.example.ui.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommandCenterScreen(
    viewModel: HaiViewModel,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val missionsState by viewModel.missionsState.collectAsStateWithLifecycle()
    val activeMission by viewModel.activeMission.collectAsStateWithLifecycle()
    val subtasksState by viewModel.subtasksState.collectAsStateWithLifecycle()
    val approvalsState by viewModel.approvalsState.collectAsStateWithLifecycle()
    val runtimeInfo by viewModel.runtimeInfo.collectAsStateWithLifecycle()
    val profile by viewModel.operatorProfile.collectAsStateWithLifecycle()

    var objectiveInput by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var inspectingSubtask by remember { mutableStateOf<Subtask?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedBitmap = decodeSampledBitmap(context, uri)
        }
    }

    val subtasks = (subtasksState as? UiState.Success)?.data.orEmpty()
    val approvals = (approvalsState as? UiState.Success)?.data.orEmpty()
    val pendingApprovals = approvals.filter { it.status == "PENDING" }
    val missions = (missionsState as? UiState.Success)?.data.orEmpty()

    val coreVisualState = when {
        pendingApprovals.isNotEmpty() || activeMission?.status == "AWAITING_APPROVAL" -> CoreVisualState.GATE_PENDING
        activeMission?.status == "FAILED" || activeMission?.status == "INTERRUPTED" -> CoreVisualState.FAULT
        runtimeInfo.isBusy || activeMission?.status == "RUNNING" || activeMission?.status == "PLANNING" -> CoreVisualState.ACTIVE
        else -> CoreVisualState.NOMINAL
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Interactive 3D AI Core + Status Strip
        item {
            Column(
                modifier = Modifier.widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AiCore3DCanvas(
                    visualState = coreVisualState,
                    reducedMotion = reducedMotion,
                    statusLabel = runtimeInfo.statusBanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .testTag("ai_core_3d")
                )

                // Agent Roster Live Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgentRole.entries.forEach { role ->
                        val activeForRole = subtasks.firstOrNull {
                            it.assignedAgent == role.name &&
                                (it.status == "RUNNING" || it.status == "AWAITING_APPROVAL")
                        }
                        val isCoreActive = runtimeInfo.activeAgent == role && runtimeInfo.isBusy
                        val (tone, bg) = when {
                            activeForRole?.status == "AWAITING_APPROVAL" -> AmberAlert to AmberSurface
                            isCoreActive || activeForRole?.status == "RUNNING" -> CyanVector to PhosphorDeep
                            else -> TelemetryMuted to CrtCharcoal
                        }
                        Surface(
                            color = bg,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, tone.copy(alpha = 0.65f))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = role.code,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tone
                                )
                                Text(
                                    text = role.title.removeSuffix(" Agent"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PhosphorInk
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Natural-Language Objective Launcher
        item {
            TerminalPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "[DISPATCH::OBJECTIVE]",
                        style = MaterialTheme.typography.labelLarge,
                        color = PhosphorGreen
                    )
                    val activePolicy = ApprovalPolicy.fromRaw(profile?.approvalPolicy)
                    StatusChip(
                        label = activePolicy.label.uppercase(),
                        toneColor = AmberAlert,
                        bgColor = AmberSurface
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = objectiveInput,
                    onValueChange = { objectiveInput = it },
                    placeholder = {
                        Text(
                            "Describe a complex goal for multi-agent planning, research, analysis, and execution...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TelemetryMuted
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PhosphorGreen,
                        unfocusedBorderColor = CrtBorder,
                        focusedTextColor = PhosphorInk,
                        unfocusedTextColor = PhosphorInk,
                        cursorColor = PhosphorGreen
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("objective_input")
                )

                if (attachedBitmap != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = attachedBitmap!!.asImageBitmap(),
                            contentDescription = "Attached visual input",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = "Visual evidence attached (gemini-4-neon ready)",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanVector,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { attachedBitmap = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove image", tint = TerminalRed)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        border = BorderStroke(1.dp, CrtBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("attach_image_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "Attach Photo",
                            tint = PhosphorInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("PHOTO", style = MaterialTheme.typography.labelLarge, color = PhosphorInk)
                    }

                    Button(
                        onClick = {
                            val obj = objectiveInput.trim()
                            if (obj.isNotBlank()) {
                                viewModel.launchMission(obj, attachedBitmap)
                                objectiveInput = ""
                                attachedBitmap = null
                            }
                        },
                        enabled = objectiveInput.isNotBlank() && !runtimeInfo.isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PhosphorGreen,
                            contentColor = CrtVoid
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("launch_mission_button")
                    ) {
                        if (runtimeInfo.isBusy) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = CrtVoid, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("ACTIVE...", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("EXECUTE MISSION", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // 3. Mission Switcher Strip (if multiple missions exist)
        if (missions.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    missions.take(8).forEach { m ->
                        val selected = m.id == activeMission?.id
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectMission(m.id) },
                            label = {
                                Text(
                                    text = m.objective.take(26),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PhosphorDeep,
                                selectedLabelColor = PhosphorGreen
                            )
                        )
                    }
                }
            }
        }

        // 4. Backend-Enforced Human Approval Gates (Amber Alert Cards)
        if (pendingApprovals.isNotEmpty() && activeMission != null) {
            items(pendingApprovals, key = { it.id }) { approval ->
                ApprovalGateCard(
                    approval = approval,
                    onApprove = { note ->
                        viewModel.decideApproval(activeMission!!.id, approval, true, note)
                    },
                    onReject = { note ->
                        viewModel.decideApproval(activeMission!!.id, approval, false, note)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                )
            }
        }

        // 5. Active Mission Control Header & Progress
        activeMission?.let { mission ->
            item {
                val (tone, bg) = statusToneColors(mission.status)
                val completedCount = subtasks.count { it.status == SubtaskStatus.COMPLETED.name }
                val progress = if (subtasks.isEmpty()) 0f else completedCount.toFloat() / subtasks.size

                TerminalPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp),
                    borderColor = tone.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip("MISSION::${mission.status}", tone, bg)
                        Text(
                            text = "$completedCount / ${subtasks.size} SUBTASKS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryMuted
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = mission.objective,
                        style = MaterialTheme.typography.titleMedium,
                        color = PhosphorInk
                    )
                    if (!mission.finalSummary.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = mission.finalSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PhosphorGreen
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        color = tone,
                        trackColor = CrtCharcoal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    Spacer(Modifier.height(10.dp))

                    // Live Human-in-the-Loop Intervention Controls
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (mission.status == "RUNNING" || mission.status == "PLANNING") {
                            OutlinedButton(
                                onClick = { viewModel.pauseMission(mission.id) },
                                border = BorderStroke(1.dp, AmberAlert),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pause_mission_button")
                            ) {
                                Icon(Icons.Filled.Pause, contentDescription = null, tint = AmberAlert, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PAUSE", color = AmberAlert, style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = { viewModel.interruptMission(mission.id) },
                                border = BorderStroke(1.dp, TerminalRed),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("interrupt_mission_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, tint = TerminalRed, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("INTERRUPT", color = TerminalRed, style = MaterialTheme.typography.labelLarge)
                            }
                        } else if (mission.status == "PAUSED" || mission.status == "INTERRUPTED") {
                            Button(
                                onClick = { viewModel.resumeMission(mission.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("resume_mission_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("RESUME", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Search Entry Point Widget (Required when Google Search grounding returns suggestions)
        if (!runtimeInfo.searchEntryHtml.isNullOrBlank()) {
            item {
                GroundedSearchSuggestionsBox(
                    renderedHtml = runtimeInfo.searchEntryHtml!!,
                    modifier = Modifier.widthIn(max = 860.dp)
                )
            }
        }

        // 6. Subtask Pipeline Cards with Transparency & Intervention Tap
        if (subtasks.isEmpty() && missionsState is UiState.Success && activeMission == null) {
            item {
                TerminalPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                ) {
                    Text(
                        text = "[IDLE] Enter an objective above to spin up PLN-01, RSC-02, ANL-03, EXE-04, and REV-05.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TelemetryMuted
                    )
                }
            }
        } else {
            items(subtasks, key = { it.id }) { sub ->
                SubtaskPipelineCard(
                    subtask = sub,
                    onInspect = { inspectingSubtask = sub },
                    onRetry = {
                        activeMission?.let { viewModel.retrySubtask(it.id, sub) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                )
            }
        }
    }

    // Transparency + Mid-Flight Edit & Reassignment Modal Sheet
    inspectingSubtask?.let { sub ->
        BackHandler { inspectingSubtask = null }
        ModalBottomSheet(
            onDismissRequest = { inspectingSubtask = null },
            containerColor = CrtCharcoal,
            contentColor = PhosphorInk
        ) {
            SubtaskInspectionSheet(
                subtask = sub,
                onSaveAndRequeue = { newInstr, newRole ->
                    activeMission?.let { m ->
                        viewModel.editSubtask(m.id, sub, newInstr, newRole)
                    }
                    inspectingSubtask = null
                },
                onClose = { inspectingSubtask = null }
            )
        }
    }
}

@Composable
private fun ApprovalGateCard(
    approval: ApprovalRequest,
    onApprove: (String?) -> Unit,
    onReject: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var note by remember { mutableStateOf("") }
    TerminalPanel(
        modifier = modifier,
        borderColor = AmberAlert,
        containerColor = AmberSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = "Approval Required", tint = AmberAlert, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("HUMAN GATE REQUIRED", style = MaterialTheme.typography.labelLarge, color = AmberAlert)
            }
            StatusChip("RISK::${approval.riskLevel}", AmberAlert, CrtVoid)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${approval.agentRole} -> Tool: ${approval.toolName}",
            style = MaterialTheme.typography.bodySmall,
            color = PhosphorInk
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = approval.actionPreview,
            style = MaterialTheme.typography.bodyMedium,
            color = PhosphorInk
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            placeholder = { Text("Optional operator note / audit rationale...", style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AmberAlert,
                unfocusedBorderColor = CrtBorder,
                focusedTextColor = PhosphorInk,
                unfocusedTextColor = PhosphorInk
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onReject(note.ifBlank { null }) },
                border = BorderStroke(1.dp, TerminalRed),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("reject_gate_button")
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = TerminalRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("REJECT", color = TerminalRed, style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = { onApprove(note.ifBlank { null }) },
                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("approve_gate_button")
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("APPROVE", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SubtaskPipelineCard(
    subtask: Subtask,
    onInspect: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (tone, bg) = statusToneColors(subtask.status)
    val agent = AgentRole.fromRaw(subtask.assignedAgent)

    TerminalPanel(
        modifier = modifier
            .clickable(onClick = onInspect)
            .testTag("subtask_card_${subtask.orderIndex}"),
        borderColor = tone.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(agent.code, CyanVector, PhosphorDeep)
                StatusChip(subtask.status, tone, bg)
            }
            if (subtask.executionDurationMs > 0L) {
                Text(
                    text = "${subtask.executionDurationMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = TelemetryMuted
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtask.title,
            style = MaterialTheme.typography.titleMedium,
            color = PhosphorInk
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Why ${agent.title}: ${subtask.assignmentRationale}",
            style = MaterialTheme.typography.bodySmall,
            color = TelemetryMuted
        )
        if (!subtask.decisionSummary.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtask.decisionSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = PhosphorGreen,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (subtask.sources.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sources (${subtask.sources.size}): ${subtask.sources.take(2).joinToString(" • ")}",
                style = MaterialTheme.typography.labelSmall,
                color = CyanVector,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!subtask.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "[FAULT] ${subtask.errorMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = TerminalRed
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subtask.status == "FAILED" || subtask.status == "INTERRUPTED" || subtask.status == "PAUSED") {
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, PhosphorGreen),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("retry_subtask_button_${subtask.orderIndex}")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = PhosphorGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("RETRY", color = PhosphorGreen, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.width(8.dp))
            }
            OutlinedButton(
                onClick = onInspect,
                border = BorderStroke(1.dp, CrtBorder),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = PhosphorInk, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("INSPECT / EDIT", color = PhosphorInk, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtaskInspectionSheet(
    subtask: Subtask,
    onSaveAndRequeue: (String, AgentRole) -> Unit,
    onClose: () -> Unit
) {
    var editedInstructions by remember(subtask.id) { mutableStateOf(subtask.instructions) }
    var selectedAgent by remember(subtask.id) { mutableStateOf(AgentRole.fromRaw(subtask.assignedAgent)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "TRANSPARENCY & INTERVENTION // ${subtask.title}",
            style = MaterialTheme.typography.titleMedium,
            color = PhosphorGreen
        )
        Text(
            text = "Intended Action: ${subtask.intendedAction}",
            style = MaterialTheme.typography.bodySmall,
            color = TelemetryMuted
        )
        if (!subtask.evidenceSummary.isNullOrBlank()) {
            TerminalPanel(modifier = Modifier.fillMaxWidth()) {
                Text("EVIDENCE & OUTPUT", style = MaterialTheme.typography.labelSmall, color = CyanVector)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtask.evidenceSummary.take(1200),
                    style = MaterialTheme.typography.bodySmall,
                    color = PhosphorInk
                )
            }
        }
        Text("REASSIGN AGENT", style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AgentRole.entries.filter { it != AgentRole.PLANNER }.forEach { role ->
                FilterChip(
                    selected = selectedAgent == role,
                    onClick = { selectedAgent = role },
                    label = { Text(role.code, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        OutlinedTextField(
            value = editedInstructions,
            onValueChange = { editedInstructions = it },
            label = { Text("Edit Instructions") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClose,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("CLOSE")
            }
            Button(
                onClick = { onSaveAndRequeue(editedInstructions, selectedAgent) },
                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("save_subtask_intervention_button")
            ) {
                Text("APPLY & REQUEUE", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

fun decodeSampledBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1024
        val scale = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height, 1f)
        if (scale < 1f) {
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else raw
    } catch (_: Exception) {
        null
    }
}
