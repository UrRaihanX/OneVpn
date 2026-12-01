package com.urraihanx.onevpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.vpn.Stage
import kotlin.math.max

/**
 * The 1-tap connect button. Idle: calm cyan ring. Connecting: three glowing rings
 * pulse outward. Connected: solid emerald ring with a soft halo. Pure Canvas, no assets.
 */
@Composable
fun ConnectDial(
    stage: Stage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 250.dp,
) {
    val connected = stage == Stage.CONNECTED
    val busy = stage != Stage.IDLE && !connected

    val accent by animateColorAsState(
        targetValue = when {
            connected -> Ov.emerald
            busy -> Ov.cyan
            else -> Ov.dim
        },
        animationSpec = tween(600),
        label = "accent",
    )
    val halo by animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "halo",
    )
    val pulseOn by animateFloatAsState(
        targetValue = if (busy) 1f else 0f,
        animationSpec = tween(400),
        label = "pulseOn",
    )

    val transition = rememberInfiniteTransition(label = "dial")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "spin",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val c = center
            val half = this.size.minDimension / 2f
            val core = half * 0.52f

            // Soft halo behind the core (connected).
            if (halo > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Ov.emerald.copy(alpha = 0.34f * halo * breathe), Color.Transparent),
                        center = c,
                        radius = half,
                    ),
                    radius = half,
                    center = c,
                )
            }

            // Pulsing rings (connecting).
            if (pulseOn > 0f) {
                for (i in 0 until 3) {
                    val t = (phase + i / 3f) % 1f
                    val r = core + (half - core) * t
                    val alpha = (1f - t) * 0.65f * pulseOn
                    drawCircle(
                        color = Ov.cyan.copy(alpha = alpha * 0.35f),
                        radius = r,
                        center = c,
                        style = Stroke(width = 10.dp.toPx() * (1f - t) + 2.dp.toPx()),
                    )
                    drawCircle(
                        color = Ov.cyan.copy(alpha = alpha),
                        radius = r,
                        center = c,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            // Core disc and ring.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Ov.raised, Ov.surface),
                    center = c,
                    radius = core,
                ),
                radius = core,
                center = c,
            )
            drawCircle(
                color = accent,
                radius = core,
                center = c,
                style = Stroke(width = 3.dp.toPx()),
            )

            // Sweeping arc while connecting.
            if (pulseOn > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, Ov.cyan.copy(alpha = pulseOn)),
                        center = c,
                    ),
                    startAngle = spin,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(c.x - core - 8.dp.toPx(), c.y - core - 8.dp.toPx()),
                    size = Size((core + 8.dp.toPx()) * 2, (core + 8.dp.toPx()) * 2),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            drawShield(c, core * 0.78f, accent, connected)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShield(
    center: Offset,
    r: Float,
    color: Color,
    check: Boolean,
) {
    val w = r * 1.5f
    val h = r * 1.85f
    val left = center.x - w / 2
    val top = center.y - h / 2
    val shield = Path().apply {
        moveTo(center.x, top)
        lineTo(left + w, top + h * 0.16f)
        lineTo(left + w, top + h * 0.52f)
        cubicTo(left + w, top + h * 0.78f, center.x + w * 0.2f, top + h * 0.95f, center.x, top + h)
        cubicTo(center.x - w * 0.2f, top + h * 0.95f, left, top + h * 0.78f, left, top + h * 0.52f)
        lineTo(left, top + h * 0.16f)
        close()
    }
    drawPath(shield, color = color.copy(alpha = 0.14f), style = Fill)
    drawPath(shield, color = color, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))

    if (check) {
        val tick = Path().apply {
            moveTo(center.x - w * 0.22f, center.y + h * 0.02f)
            lineTo(center.x - w * 0.04f, center.y + h * 0.18f)
            lineTo(center.x + w * 0.26f, center.y - h * 0.14f)
        }
        drawPath(tick, color = color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
        // Globe meridians inside the shield.
        val cx = center.x
        val cy = center.y + h * 0.04f
        val gr = w * 0.27f
        drawCircle(color = color, radius = gr, center = Offset(cx, cy), style = Stroke(width = 1.8.dp.toPx()))
        drawLine(color, Offset(cx - gr, cy), Offset(cx + gr, cy), strokeWidth = 1.5.dp.toPx())
        drawLine(color, Offset(cx, cy - gr), Offset(cx, cy + gr), strokeWidth = 1.5.dp.toPx())
        drawOval(
            color = color,
            topLeft = Offset(cx - gr * 0.5f, cy - gr),
            size = Size(gr, gr * 2),
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}

/**
 * Smooth download (cyan) and upload (emerald) sparkline. Both series share one
 * vertical scale that eases toward the current peak, so the graph never jumps.
 */
@Composable
fun SpeedGraph(
    download: List<Long>,
    upload: List<Long>,
    modifier: Modifier = Modifier,
) {
    val peak = max(1L, max(download.maxOrNull() ?: 0L, upload.maxOrNull() ?: 0L)).toFloat()
    val scale by animateFloatAsState(
        targetValue = peak * 1.15f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "graphScale",
    )

    Canvas(modifier) {
        val gridColor = Ov.line.copy(alpha = 0.55f)
        for (i in 1..3) {
            val y = size.height * i / 4f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        drawSeries(upload, scale, Ov.emerald)
        drawSeries(download, scale, Ov.cyan)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeries(
    data: List<Long>,
    scale: Float,
    color: Color,
) {
    if (data.size < 2) return
    val n = data.size
    val stepX = size.width / (SAMPLES - 1).toFloat()
    val startX = size.width - stepX * (n - 1)
    fun x(i: Int) = startX + stepX * i
    fun y(v: Long) = size.height - (v.toFloat() / scale).coerceIn(0f, 1f) * (size.height - 6.dp.toPx()) - 3.dp.toPx()

    val line = Path().apply {
        moveTo(x(0), y(data[0]))
        for (i in 1 until n) {
            val mx = (x(i - 1) + x(i)) / 2f
            cubicTo(mx, y(data[i - 1]), mx, y(data[i]), x(i), y(data[i]))
        }
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(x(n - 1), size.height)
        lineTo(x(0), size.height)
        close()
    }
    drawPath(
        fill,
        brush = Brush.verticalGradient(
            colors = listOf(color.copy(alpha = 0.28f), Color.Transparent),
            startY = 0f,
            endY = size.height,
        ),
    )
    drawPath(line, color = color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(x(n - 1), y(data[n - 1])))
}

private const val SAMPLES = 60
