package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ExperimentCondition
import com.example.data.model.ExperimentRun
import com.example.ui.components.MetricReadout
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalPanel
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtCharcoal
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.CyanVector
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.viewmodel.HaiViewModel
import java.util.Locale
import kotlin.math.roundToInt

private enum class LabSubTab(val label: String) {
    ANALYTICS("ANALYTICS"),
    RESEARCH("A/B RESEARCH LAB"),
    TRUST("TRUST & AUDIT")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelemetryLabScreen(
    viewModel: HaiViewModel,
    onJumpToCommandCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val analytics by viewModel.analytics.collectAsStateWithLifecycle()
    val profile by viewModel.operatorProfile.collectAsStateWithLifecycle()
    val agentPolicies by viewModel.agentPolicies.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val experimentRuns by viewModel.experimentRuns.collectAsStateWithLifecycle()
    val abState by viewModel.abTrialState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(LabSubTab.ANALYTICS) }

    // A/B Trial input states
    var trialPrompt by remember {
        mutableStateOf("Evaluate migrating an Android monolith to modular Clean Architecture with offline sync.")
    }
    var ratingCondition by remember { mutableStateOf(ExperimentCondition.HAI_PLATFORM) }
    var effectiveness by remember { mutableFloatStateOf(6f) }
    var effort by remember { mutableFloatStateOf(3f) }
    var trust by remember { mutableFloatStateOf(6f) }
    var transparency by remember { mutableFloatStateOf(6f) }
    var control by remember { mutableFloatStateOf(6f) }
    var recovery by remember { mutableFloatStateOf(6f) }
    var collaboration by remember { mutableFloatStateOf(6f) }
    var trialNotes by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("[TELEMETRY::TRUST::RESEARCH]", style = MaterialTheme.typography.titleMedium, color = PhosphorGreen)
                    StatusChip("LIVE DB BACKED", PhosphorGreen, PhosphorDeep)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LabSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PhosphorDeep,
                                selectedLabelColor = PhosphorGreen
                            ),
                            modifier = Modifier.testTag("lab_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }
        }

        when (currentTab) {
            LabSubTab.ANALYTICS -> {
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("MEASURED OPERATIONAL ANALYTICS", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                            StatusChip("REAL EVENTS", CyanVector, PhosphorDeep)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "All figures below are computed exclusively from persisted Firestore Missions and TelemetryEvents.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TelemetryMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricReadout("MISSIONS", "${analytics.totalMissions}", PhosphorGreen, Modifier.width(155.dp))
                            MetricReadout(
                                "COMPLETION RATE",
                                String.format(Locale.US, "%.1f%%", analytics.completionRatePercent),
                                PhosphorGreen,
                                Modifier.width(155.dp)
                            )
                            MetricReadout("AVG SUBTASK", "${analytics.avgSubtaskDurationMs}ms", CyanVector, Modifier.width(155.dp))
                            MetricReadout("INTERVENTIONS", "${analytics.humanInterventions}", AmberAlert, Modifier.width(155.dp))
                            MetricReadout(
                                "APPROVALS",
                                "${analytics.approvalsGranted}/${analytics.approvalRequests}",
                                AmberAlert,
                                Modifier.width(155.dp)
                            )
                            MetricReadout("USER EDITS", "${analytics.userCorrections}", CyanVector, Modifier.width(155.dp))
                            MetricReadout(
                                "RECOVERY RATE",
                                String.format(Locale.US, "%.1f%%", analytics.recoveryRatePercent),
                                PhosphorGreen,
                                Modifier.width(155.dp)
                            )
                            MetricReadout("FAULTS", "${analytics.totalSubtaskFailures}", TerminalRed, Modifier.width(155.dp))
                        }
                    }
                }

                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Text("PER-AGENT RELIABILITY (COMPLETED vs FAILED)", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                        Spacer(Modifier.height(10.dp))
                        AgentRole.entries.forEach { role ->
                            val (ok, fail) = analytics.agentSuccessRates[role] ?: (0 to 0)
                            val total = ok + fail
                            val ratio = if (total == 0) 0f else ok.toFloat() / total
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${role.code} ${role.title}", style = MaterialTheme.typography.bodySmall, color = PhosphorInk)
                                    Text("OK: $ok | FAIL: $fail", style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = if (fail > ok) TerminalRed else PhosphorGreen,
                                    trackColor = CrtCharcoal,
                                    modifier = Modifier.fillMaxWidth().height(5.dp)
                                )
                            }
                        }
                    }
                }
            }

            LabSubTab.RESEARCH -> {
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Science, contentDescription = null, tint = CyanVector, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("LIVE A/B TRIAL RUNNER", style = MaterialTheme.typography.labelLarge, color = CyanVector)
                            }
                            OutlinedButton(
                                onClick = {
                                    val report = viewModel.buildExperimentExportMarkdown(experimentRuns, analytics)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "HAI OS Research Evaluation Export")
                                        putExtra(Intent.EXTRA_TEXT, report)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Export HAI Evaluation Report"))
                                },
                                border = BorderStroke(1.dp, PhosphorGreen),
                                modifier = Modifier.height(48.dp).testTag("export_evaluation_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, tint = PhosphorGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("EXPORT", color = PhosphorGreen, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Methodology: Run identical benchmark prompts under Condition A (Baseline single-turn chatbot) vs. Condition B (HAI multi-agent OS). Sample sizes and observations are persisted directly without fabricated improvements.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TelemetryMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = trialPrompt,
                            onValueChange = { trialPrompt = it },
                            label = { Text("Comparable Benchmark Task Prompt") },
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanVector,
                                unfocusedBorderColor = CrtBorder,
                                focusedTextColor = PhosphorInk,
                                unfocusedTextColor = PhosphorInk
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    ratingCondition = ExperimentCondition.BASELINE_CHATBOT
                                    viewModel.runBaselineTrial(trialPrompt)
                                },
                                enabled = !abState.runningBaseline && trialPrompt.isNotBlank(),
                                border = BorderStroke(1.dp, AmberAlert),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("run_baseline_trial_button")
                            ) {
                                if (abState.runningBaseline) {
                                    CircularProgressIndicator(Modifier.size(16.dp), color = AmberAlert, strokeWidth = 2.dp)
                                } else {
                                    Text("RUN A: BASELINE", color = AmberAlert, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            Button(
                                onClick = {
                                    ratingCondition = ExperimentCondition.HAI_PLATFORM
                                    viewModel.runHaiTrial(trialPrompt)
                                    onJumpToCommandCenter()
                                },
                                enabled = !abState.runningHai && trialPrompt.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("run_hai_trial_button")
                            ) {
                                Text("RUN B: HAI OS", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        if (abState.statusNote.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(abState.statusNote, style = MaterialTheme.typography.bodySmall, color = CyanVector)
                        }
                        if (abState.baselineError != null) {
                            Spacer(Modifier.height(6.dp))
                            Text("[BASELINE ERROR] ${abState.baselineError}", style = MaterialTheme.typography.bodySmall, color = TerminalRed)
                        }
                        if (abState.baselineResponse.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            TerminalPanel(borderColor = AmberAlert.copy(alpha = 0.5f)) {
                                Text("CONDITION A OUTPUT (${abState.baselineDurationMs}ms)", style = MaterialTheme.typography.labelSmall, color = AmberAlert)
                                Spacer(Modifier.height(4.dp))
                                Text(abState.baselineResponse.take(700), style = MaterialTheme.typography.bodySmall, color = PhosphorInk)
                            }
                        }
                    }
                }

                // Post-Task Observation Recorder
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Text("RECORD POST-TASK OBSERVATION (1-7 LIKERT)", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExperimentCondition.entries.forEach { cond ->
                                FilterChip(
                                    selected = ratingCondition == cond,
                                    onClick = { ratingCondition = cond },
                                    label = { Text(cond.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        LikertSlider("Task Effectiveness", effectiveness) { effectiveness = it }
                        LikertSlider("Cognitive Effort (lower = easier)", effort) { effort = it }
                        LikertSlider("Trust", trust) { trust = it }
                        LikertSlider("Transparency", transparency) { transparency = it }
                        LikertSlider("Human Control", control) { control = it }
                        LikertSlider("Error Recovery", recovery) { recovery = it }
                        LikertSlider("Collaboration Quality", collaboration) { collaboration = it }
                        OutlinedTextField(
                            value = trialNotes,
                            onValueChange = { trialNotes = it },
                            label = { Text("Qualitative Observation Notes") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val duration = if (ratingCondition == ExperimentCondition.BASELINE_CHATBOT) {
                                    abState.baselineDurationMs
                                } else if (abState.haiStartMs > 0L) {
                                    (System.currentTimeMillis() - abState.haiStartMs).coerceAtLeast(1L)
                                } else {
                                    analytics.avgSubtaskDurationMs
                                }
                                viewModel.submitExperimentObservation(
                                    taskPrompt = trialPrompt,
                                    condition = ratingCondition,
                                    completionTimeMs = duration,
                                    completed = true,
                                    interventions = analytics.humanInterventions.toLong(),
                                    errors = analytics.totalSubtaskFailures.toLong(),
                                    recoveries = analytics.totalRecoveries.toLong(),
                                    effectiveness = effectiveness.roundToInt(),
                                    effort = effort.roundToInt(),
                                    trust = trust.roundToInt(),
                                    transparency = transparency.roundToInt(),
                                    control = control.roundToInt(),
                                    recoveryScore = recovery.roundToInt(),
                                    collaboration = collaboration.roundToInt(),
                                    notes = trialNotes
                                )
                                trialNotes = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_experiment_run_button")
                        ) {
                            Text("PERSIST OBSERVATION", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                // Live Comparison Summary
                item {
                    ComparisonSummaryPanel(
                        runs = experimentRuns,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp)
                    )
                }
            }

            LabSubTab.TRUST -> {
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Text("DISPLAY & HUMAN-IN-THE-LOOP POLICY", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                        Spacer(Modifier.height(8.dp))
                        val activePolicy = ApprovalPolicy.fromRaw(profile?.approvalPolicy)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ApprovalPolicy.entries.forEach { policy ->
                                FilterChip(
                                    selected = activePolicy == policy,
                                    onClick = { viewModel.updateOperatorSettings(approvalPolicy = policy) },
                                    label = { Text(policy.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PhosphorDeep,
                                        selectedLabelColor = AmberAlert
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(activePolicy.summary, style = MaterialTheme.typography.bodySmall, color = TelemetryMuted)
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CRT Scanline & Glow Overlay", style = MaterialTheme.typography.bodyMedium, color = PhosphorInk)
                            Switch(
                                checked = profile?.crtScanlines ?: true,
                                onCheckedChange = { viewModel.updateOperatorSettings(crtScanlines = it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = PhosphorDeep, checkedThumbColor = PhosphorGreen),
                                modifier = Modifier.testTag("toggle_crt_scanlines")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Reduced Motion Accessibility", style = MaterialTheme.typography.bodyMedium, color = PhosphorInk)
                            Switch(
                                checked = profile?.reducedMotion ?: false,
                                onCheckedChange = { viewModel.updateOperatorSettings(reducedMotion = it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = PhosphorDeep, checkedThumbColor = PhosphorGreen),
                                modifier = Modifier.testTag("toggle_reduced_motion")
                            )
                        }
                    }
                }

                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Text("PER-AGENT TOOL PERMISSIONS", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                        Spacer(Modifier.height(8.dp))
                        AgentRole.entries.forEach { role ->
                            val pol = agentPolicies[role]
                            val allowSearch = pol?.allowSearchGrounding ?: true
                            val allowImg = pol?.allowImageGeneration ?: (role == AgentRole.EXECUTION)
                            val allowWrite = pol?.allowWorkspaceWrite ?: true
                            val forceGate = pol?.requireApprovalOverride ?: false

                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text("${role.code} — ${role.title}", style = MaterialTheme.typography.titleMedium, color = CyanVector)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = allowSearch,
                                        onClick = { viewModel.updateAgentPolicy(role, !allowSearch, allowImg, allowWrite, forceGate) },
                                        label = { Text("Search Grounding", style = MaterialTheme.typography.labelSmall) }
                                    )
                                    FilterChip(
                                        selected = allowWrite,
                                        onClick = { viewModel.updateAgentPolicy(role, allowSearch, allowImg, !allowWrite, forceGate) },
                                        label = { Text("Workspace Write", style = MaterialTheme.typography.labelSmall) }
                                    )
                                    FilterChip(
                                        selected = forceGate,
                                        onClick = { viewModel.updateAgentPolicy(role, allowSearch, allowImg, allowWrite, !forceGate) },
                                        label = { Text("Force Approval Gate", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "IMMUTABLE AUDIT LOGS (${auditLogs.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = PhosphorGreen,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp)
                    )
                }

                items(auditLogs, key = { it.id }) { log ->
                    val sevColor = when (log.severity) {
                        "SECURITY" -> AmberAlert
                        "ERROR" -> TerminalRed
                        "WARN" -> AmberAlert
                        else -> PhosphorGreen
                    }
                    TerminalPanel(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp),
                        borderColor = sevColor.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("[${log.severity}] ${log.action}", style = MaterialTheme.typography.labelSmall, color = sevColor)
                            Text(log.actor, style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(log.detail, style = MaterialTheme.typography.bodySmall, color = PhosphorInk)
                    }
                }
            }
        }
    }
}

@Composable
private fun LikertSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = PhosphorInk)
            Text("${value.roundToInt()} / 7", style = MaterialTheme.typography.labelSmall, color = PhosphorGreen)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 1f..7f,
            steps = 5,
            colors = SliderDefaults.colors(thumbColor = PhosphorGreen, activeTrackColor = PhosphorGreen)
        )
    }
}

@Composable
private fun ComparisonSummaryPanel(runs: List<ExperimentRun>, modifier: Modifier = Modifier) {
    val baseline = runs.filter { it.condition == ExperimentCondition.BASELINE_CHATBOT.name }
    val hai = runs.filter { it.condition == ExperimentCondition.HAI_PLATFORM.name }
    fun List<ExperimentRun>.fmt(fn: (ExperimentRun) -> Long): String =
        if (isEmpty()) "—" else String.format(Locale.US, "%.2f", map(fn).average())

    TerminalPanel(modifier = modifier, borderColor = CyanVector.copy(alpha = 0.55f)) {
        Text("OBSERVED COMPARISON (n_A=${baseline.size}, n_B=${hai.size})", style = MaterialTheme.typography.labelLarge, color = CyanVector)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (baseline.size < 30 || hai.size < 30) {
                "Sample sizes are below n=30 per arm; values reflect observed pilot trials without claiming statistical significance."
            } else {
                "Sufficient observations collected for paired/independent comparative analysis."
            },
            style = MaterialTheme.typography.bodySmall,
            color = TelemetryMuted
        )
        Spacer(Modifier.height(8.dp))
        val rows = listOf(
            Triple("Effectiveness", baseline.fmt { it.effectivenessScore }, hai.fmt { it.effectivenessScore }),
            Triple("Trust", baseline.fmt { it.trustScore }, hai.fmt { it.trustScore }),
            Triple("Transparency", baseline.fmt { it.transparencyScore }, hai.fmt { it.transparencyScore }),
            Triple("Control", baseline.fmt { it.controlScore }, hai.fmt { it.controlScore }),
            Triple("Error Recovery", baseline.fmt { it.recoveryScore }, hai.fmt { it.recoveryScore }),
            Triple("Collaboration", baseline.fmt { it.collaborationScore }, hai.fmt { it.collaborationScore }),
            Triple("Effort (low=best)", baseline.fmt { it.effortScore }, hai.fmt { it.effortScore }),
            Triple("Latency (ms)", baseline.fmt { it.completionTimeMs }, hai.fmt { it.completionTimeMs })
        )
        rows.forEach { (metric, a, b) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(metric, style = MaterialTheme.typography.bodySmall, color = PhosphorInk, modifier = Modifier.weight(1.4f))
                Text("A: $a", style = MaterialTheme.typography.bodySmall, color = AmberAlert, modifier = Modifier.weight(0.8f))
                Text("B: $b", style = MaterialTheme.typography.bodySmall, color = PhosphorGreen, modifier = Modifier.weight(0.8f))
            }
        }
    }
}
