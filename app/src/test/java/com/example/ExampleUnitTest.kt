package com.example

import com.example.data.model.AgentPolicy
import com.example.data.model.AgentRole
import com.example.data.model.ApprovalPolicy
import com.example.data.model.ExperimentCondition
import com.example.data.model.ExperimentRun
import com.example.data.model.Mission
import com.example.data.model.MissionStatus
import com.example.data.model.SubtaskStatus
import com.example.data.model.TelemetryEvent
import com.example.data.model.TelemetryEventType
import com.example.domain.OrchestrationEngine
import com.example.ui.viewmodel.HaiViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `enum deserializers fall back safely on unknown raw values`() {
        assertEquals(AgentRole.PLANNER, AgentRole.fromRaw("UNKNOWN_ROLE"))
        assertEquals(AgentRole.RESEARCH, AgentRole.fromRaw("RESEARCH"))
        assertEquals(ApprovalPolicy.BALANCED, ApprovalPolicy.fromRaw(null))
        assertEquals(ApprovalPolicy.STRICT, ApprovalPolicy.fromRaw("STRICT"))
        assertEquals(MissionStatus.PLANNING, MissionStatus.fromRaw("INVALID"))
        assertEquals(SubtaskStatus.QUEUED, SubtaskStatus.fromRaw("INVALID"))
        assertEquals(ExperimentCondition.HAI_PLATFORM, ExperimentCondition.fromRaw(null))
    }

    @Test
    fun `approval policy gate rules respect balanced, strict, autonomous, and per-agent override`() {
        val defaultPolicy = AgentPolicy(agentRole = AgentRole.RESEARCH.name)
        val forcedPolicy = AgentPolicy(agentRole = AgentRole.RESEARCH.name, requireApprovalOverride = true)

        assertTrue(
            OrchestrationEngine.evaluateApprovalRequirement(
                policy = ApprovalPolicy.STRICT,
                role = AgentRole.ANALYST,
                toolType = "DEEP_REASONING",
                agentPolicy = defaultPolicy
            )
        )
        assertTrue(
            OrchestrationEngine.evaluateApprovalRequirement(
                policy = ApprovalPolicy.BALANCED,
                role = AgentRole.EXECUTION,
                toolType = "WORKSPACE_DRAFT",
                agentPolicy = defaultPolicy
            )
        )
        assertFalse(
            OrchestrationEngine.evaluateApprovalRequirement(
                policy = ApprovalPolicy.BALANCED,
                role = AgentRole.ANALYST,
                toolType = "DEEP_REASONING",
                agentPolicy = defaultPolicy
            )
        )
        assertTrue(
            OrchestrationEngine.evaluateApprovalRequirement(
                policy = ApprovalPolicy.AUTONOMOUS,
                role = AgentRole.RESEARCH,
                toolType = "SEARCH_GROUNDING",
                agentPolicy = forcedPolicy
            )
        )
        assertFalse(
            OrchestrationEngine.evaluateApprovalRequirement(
                policy = ApprovalPolicy.AUTONOMOUS,
                role = AgentRole.RESEARCH,
                toolType = "SEARCH_GROUNDING",
                agentPolicy = defaultPolicy
            )
        )
    }

    @Test
    fun `analytics and experiment markdown export compute real metrics accurately`() {
        val missions = listOf(
            Mission(id = "m1", status = MissionStatus.COMPLETED.name),
            Mission(id = "m2", status = MissionStatus.FAILED.name)
        )
        val events = listOf(
            TelemetryEvent(missionId = "m1", subtaskId = "s1", agentRole = AgentRole.RESEARCH.name, eventType = TelemetryEventType.TASK_COMPLETED.name, durationMs = 1200L),
            TelemetryEvent(missionId = "m1", subtaskId = "s2", agentRole = AgentRole.EXECUTION.name, eventType = TelemetryEventType.TASK_COMPLETED.name, durationMs = 800L),
            TelemetryEvent(missionId = "m2", subtaskId = "s3", agentRole = AgentRole.ANALYST.name, eventType = TelemetryEventType.TASK_FAILED.name, durationMs = 0L),
            TelemetryEvent(missionId = "m2", subtaskId = "s3", agentRole = AgentRole.ANALYST.name, eventType = TelemetryEventType.TASK_RECOVERED.name, durationMs = 0L),
            TelemetryEvent(missionId = "m1", eventType = TelemetryEventType.APPROVAL_REQUESTED.name),
            TelemetryEvent(missionId = "m1", eventType = TelemetryEventType.APPROVAL_GRANTED.name)
        )

        val stats = HaiViewModel.computeAnalyticsMetrics(missions, events)
        assertEquals(2, stats.totalMissions)
        assertEquals(1, stats.completedMissions)
        assertEquals(1, stats.failedMissions)
        assertEquals(50f, stats.completionRatePercent, 0.01f)
        assertEquals(1000L, stats.avgSubtaskDurationMs)
        assertEquals(100f, stats.recoveryRatePercent, 0.01f)
        assertEquals(1 to 0, stats.agentSuccessRates[AgentRole.RESEARCH])
        assertEquals(0 to 1, stats.agentSuccessRates[AgentRole.ANALYST])

        val runs = listOf(
            ExperimentRun(condition = ExperimentCondition.BASELINE_CHATBOT.name, effectivenessScore = 4, trustScore = 3, completionTimeMs = 1500),
            ExperimentRun(condition = ExperimentCondition.HAI_PLATFORM.name, effectivenessScore = 6, trustScore = 6, completionTimeMs = 2500)
        )
        val md = HaiViewModel.formatExperimentExportMarkdown(runs, stats)
        assertTrue(md.contains("Total Missions: 2"))
        assertTrue(md.contains("Baseline n=1, HAI n=1"))
        assertTrue(md.contains("| Task Effectiveness | 4.00 | 6.00 |"))
    }
}
