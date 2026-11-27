package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.AmberSurface
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtCharcoal
import com.example.ui.theme.CrtPanel
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.CyanVector
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.TerminalRedSurface
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Non-intercepting CRT scanlines + radial phosphor vignette overlay.
 */
@Composable
fun CrtOverlay(
    enabled: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val flickerAlpha = if (reducedMotion) {
        0.04f
    } else {
        val transition = rememberInfiniteTransition(label = "crtFlicker")
        val pulse by transition.animateFloat(
            initialValue = 0.035f,
            targetValue = 0.065f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "flickerAlpha"
        )
        pulse
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val step = 6f
        var y = 0f
        while (y < size.height) {
            drawLine(
                color = Color.Black.copy(alpha = flickerAlpha + 0.14f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.5f
            )
            y += step
        }
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                center = Offset(size.width / 2f, size.height / 2f),
                radius = maxOf(size.width, size.height) * 0.72f
            )
        )
    }
}

enum class CoreVisualState { NOMINAL, ACTIVE, GATE_PENDING, FAULT }

/**
 * Interactive 3D wireframe icosahedron AI Core with orbital telemetry rings.
 * Responds to touch drag rotation and shifts phosphor state by mission telemetry.
 */
@Composable
fun AiCore3DCanvas(
    visualState: CoreVisualState,
    reducedMotion: Boolean,
    statusLabel: String,
    modifier: Modifier = Modifier
) {
    var userYaw by remember { mutableFloatStateOf(0f) }
    var userPitch by remember { mutableFloatStateOf(0.28f) }

    val transition = rememberInfiniteTransition(label = "aiCoreOrbit")
    val autoAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (visualState == CoreVisualState.ACTIVE) 5500 else 11000,
                easing = LinearEasing
            )
        ),
        label = "autoYaw"
    )
    val pulseScale by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val effectiveYaw = if (reducedMotion) userYaw + 0.6f else autoAngle + userYaw
    val effectiveScale = if (reducedMotion) 1.0f else pulseScale

    val primaryGlow = when (visualState) {
        CoreVisualState.NOMINAL -> PhosphorGreen
        CoreVisualState.ACTIVE -> CyanVector
        CoreVisualState.GATE_PENDING -> AmberAlert
        CoreVisualState.FAULT -> TerminalRed
    }

    val vertices = remember {
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val raw = listOf(
            floatArrayOf(-1f, phi, 0f), floatArrayOf(1f, phi, 0f),
            floatArrayOf(-1f, -phi, 0f), floatArrayOf(1f, -phi, 0f),
            floatArrayOf(0f, -1f, phi), floatArrayOf(0f, 1f, phi),
            floatArrayOf(0f, -1f, -phi), floatArrayOf(0f, 1f, -phi),
            floatArrayOf(phi, 0f, -1f), floatArrayOf(phi, 0f, 1f),
            floatArrayOf(-phi, 0f, -1f), floatArrayOf(-phi, 0f, 1f)
        )
        raw.map { v ->
            val len = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            floatArrayOf(v[0] / len, v[1] / len, v[2] / len)
        }
    }

    val edges = remember {
        listOf(
            0 to 11, 0 to 5, 0 to 1, 0 to 7, 0 to 10,
            1 to 5, 5 to 11, 11 to 10, 10 to 7, 7 to 1,
            3 to 9, 3 to 4, 3 to 2, 3 to 6, 3 to 8,
            4 to 9, 2 to 4, 6 to 2, 8 to 6, 9 to 8,
            1 to 9, 5 to 4, 11 to 2, 10 to 6, 7 to 8,
            5 to 9, 11 to 4, 10 to 2, 7 to 6, 1 to 8
        )
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(primaryGlow.copy(alpha = 0.14f), CrtVoid)
                )
            )
            .border(1.dp, CrtBorder, RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    userYaw += dragAmount.x * 0.01f
                    userPitch = (userPitch + dragAmount.y * 0.01f).coerceIn(-1.2f, 1.2f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val minDim = minOf(size.width, size.height)
            val radius = minDim * 0.28f * effectiveScale

            // Technical background grid
            val gridStep = 28f
            var gx = 0f
            while (gx < size.width) {
                drawLine(CrtBorder.copy(alpha = 0.22f), Offset(gx, 0f), Offset(gx, size.height), 1f)
                gx += gridStep
            }
            var gy = 0f
            while (gy < size.height) {
                drawLine(CrtBorder.copy(alpha = 0.22f), Offset(0f, gy), Offset(size.width, gy), 1f)
                gy += gridStep
            }

            // Outer orbital telemetry rings
            drawCircle(
                color = primaryGlow.copy(alpha = 0.25f),
                radius = minDim * 0.41f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
            )
            drawCircle(
                color = primaryGlow.copy(alpha = 0.14f),
                radius = minDim * 0.34f,
                center = Offset(cx, cy),
                style = Stroke(width = 1f)
            )

            // 3D projection of icosahedron vertices
            val cosY = cos(effectiveYaw)
            val sinY = sin(effectiveYaw)
            val cosX = cos(userPitch)
            val sinX = sin(userPitch)

            val projected = vertices.map { v ->
                val x1 = v[0] * cosY - v[2] * sinY
                val z1 = v[0] * sinY + v[2] * cosY
                val y2 = v[1] * cosX - z1 * sinX
                val z2 = v[1] * sinX + z1 * cosX
                val depth = 2.6f / (2.6f - z2)
                Triple(cx + x1 * radius * depth, cy + y2 * radius * depth, z2)
            }

            edges.forEach { (a, b) ->
                val p1 = projected[a]
                val p2 = projected[b]
                val avgZ = (p1.third + p2.third) * 0.5f
                val alpha = ((avgZ + 1f) * 0.4f + 0.25f).coerceIn(0.2f, 0.95f)
                drawLine(
                    color = primaryGlow.copy(alpha = alpha),
                    start = Offset(p1.first, p1.second),
                    end = Offset(p2.first, p2.second),
                    strokeWidth = if (avgZ > 0f) 2.4f else 1.2f
                )
            }

            projected.forEach { (px, py, pz) ->
                drawCircle(
                    color = if (pz > 0f) PhosphorInk else primaryGlow.copy(alpha = 0.5f),
                    radius = if (pz > 0f) 3.8f else 2.2f,
                    center = Offset(px, py)
                )
            }
        }

        // Top-left & bottom-left HUD telemetry tags
        Text(
            text = "[CORE::3D] DRAG TO ORBIT",
            style = MaterialTheme.typography.labelSmall,
            color = TelemetryMuted,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        )
        Surface(
            color = CrtPanel.copy(alpha = 0.88f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, primaryGlow.copy(alpha = 0.55f)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = primaryGlow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun TerminalPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = CrtBorder,
    containerColor: Color = CrtPanel,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

@Composable
fun StatusChip(
    label: String,
    toneColor: Color = PhosphorGreen,
    bgColor: Color = PhosphorDeep,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = bgColor,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, toneColor.copy(alpha = 0.65f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = toneColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

fun statusToneColors(status: String): Pair<Color, Color> = when (status) {
    "COMPLETED", "APPROVED" -> PhosphorGreen to PhosphorDeep
    "RUNNING", "PLANNING" -> CyanVector to Color(0xFF0A2E2C)
    "AWAITING_APPROVAL", "PAUSED", "PENDING" -> AmberAlert to AmberSurface
    "FAILED", "REJECTED", "INTERRUPTED" -> TerminalRed to TerminalRedSurface
    else -> TelemetryMuted to CrtCharcoal
}

@Composable
fun MetricReadout(
    label: String,
    value: String,
    accent: Color = PhosphorGreen,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = CrtCharcoal,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, CrtBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GroundedSearchSuggestionsBox(
    renderedHtml: String,
    modifier: Modifier = Modifier
) {
    val isPreview = LocalInspectionMode.current
    if (isPreview) return
    TerminalPanel(
        modifier = modifier.fillMaxWidth(),
        borderColor = CyanVector.copy(alpha = 0.5f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusChip("GOOGLE SEARCH GROUNDING", CyanVector, Color(0xFF0B2B29))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Related Queries",
                style = MaterialTheme.typography.labelLarge,
                color = PhosphorInk
            )
        }
        Spacer(Modifier.height(8.dp))
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                }
            },
            update = { webView ->
                webView.loadDataWithBaseURL(null, renderedHtml, "text/html", "UTF-8", null)
            }
        )
    }
}
