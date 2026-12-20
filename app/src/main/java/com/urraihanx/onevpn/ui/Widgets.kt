package com.urraihanx.onevpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.vpn.Stage
import kotlin.math.max

/** A looping float that costs nothing when animations are switched off. */
@Composable
private fun loop(
    enabled: Boolean,
    from: Float,
    to: Float,
    millis: Int,
    easing: Easing,
    mode: RepeatMode,
    label: String,
): Float {
    if (!enabled) return from
    val transition = rememberInfiniteTransition(label = label)
    val value by transition.animateFloat(
        initialValue = from,
        targetValue = to,
        animationSpec = infiniteRepeatable(tween(millis, easing = easing), mode),
        label = label,
    )
    return value
}

/**
 * The 1-tap connect button. Idle: calm ring. Connecting: three glowing rings pulse
 * outward. Connected: solid emerald ring with a soft halo. Pure Canvas, no assets.
 */
@Composable
fun ConnectDial(
    stage: Stage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 250.dp,
    description: String = "",
) {
    val p = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(source, 0.96f)
    val animate = LocalAnimations.current
    val connected = stage == Stage.CONNECTED
    val busy = stage != Stage.IDLE && !connected

    val ring by animateColorAsState(
        targetValue = when {
            connected -> p.emerald
            busy -> p.accent
            else -> p.dim
        },
        // Slow into connecting and connected, quick on the way back to idle.
        animationSpec = tween(motionMs(if (connected || busy) Motion.hero else Motion.base)),
        label = "ring",
    )
    val halo by animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = tween(motionMs(if (connected) Motion.hero else Motion.base), easing = FastOutSlowInEasing),
        label = "halo",
    )
    val pulseOn by animateFloatAsState(
        targetValue = if (busy) 1f else 0f,
        animationSpec = tween(motionMs(Motion.base)),
        label = "pulseOn",
    )

    // One-shot ring that leaves the core when the tunnel comes up. 1f = finished or not running.
    // Skipped when the dial first appears already connected, so reopening the app stays calm.
    val haptic = LocalHaptic.current
    val bloom = remember { Animatable(1f) }
    var wasConnected by remember { mutableStateOf(connected) }
    LaunchedEffect(connected) {
        if (connected && !wasConnected) {
            haptic()
            if (animate) {
                bloom.snapTo(0f)
                bloom.animateTo(1f, tween(Motion.hero, easing = Motion.enter))
            }
        }
        wasConnected = connected
    }

    val phase = loop(animate && busy, 0f, 1f, 2400, LinearEasing, RepeatMode.Restart, "phase")
    val spin = loop(animate && busy, 0f, 360f, 1800, LinearEasing, RepeatMode.Restart, "spin")
    val breathe = loop(animate && connected, 1f, 0.85f, 2200, FastOutSlowInEasing, RepeatMode.Reverse, "breathe")

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
            }
            .semantics { if (description.isNotEmpty()) contentDescription = description }
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val c = center
            val half = this.size.minDimension / 2f
            val core = half * 0.52f

            if (halo > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(p.emerald.copy(alpha = 0.34f * halo * breathe), Color.Transparent),
                        center = c,
                        radius = half,
                    ),
                    radius = half,
                    center = c,
                )
            }

            if (pulseOn > 0f) {
                for (i in 0 until 3) {
                    val t = (phase + i / 3f) % 1f
                    val r = core + (half - core) * t
                    val alpha = (1f - t) * 0.65f * pulseOn
                    drawCircle(
                        color = p.accent.copy(alpha = alpha * 0.35f),
                        radius = r,
                        center = c,
                        style = Stroke(width = 10.dp.toPx() * (1f - t) + 2.dp.toPx()),
                    )
                    drawCircle(
                        color = p.accent.copy(alpha = alpha),
                        radius = r,
                        center = c,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            val b = bloom.value
            if (b < 1f) {
                drawCircle(
                    color = p.emerald.copy(alpha = (1f - b) * 0.6f),
                    radius = core + (half - core) * b,
                    center = c,
                    style = Stroke(width = 3.dp.toPx() * (1f - b) + 1.dp.toPx()),
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.raised, p.surface),
                    center = c,
                    radius = core,
                ),
                radius = core,
                center = c,
            )
            drawCircle(color = ring, radius = core, center = c, style = Stroke(width = 3.dp.toPx()))

            if (pulseOn > 0f) {
                val arcR = core + 8.dp.toPx()
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, p.accent.copy(alpha = pulseOn)),
                        center = c,
                    ),
                    startAngle = spin,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(c.x - arcR, c.y - arcR),
                    size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            drawShield(c, core * 0.78f, ring, connected)
        }
    }
}

private fun DrawScope.drawShield(center: Offset, r: Float, color: Color, check: Boolean) {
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
 * Smooth download (accent) and upload (emerald) sparkline. Both series share one
 * vertical scale that eases toward the current peak, so the graph never jumps.
 */
@Composable
fun SpeedGraph(
    download: List<Long>,
    upload: List<Long>,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val peak = max(1L, max(download.maxOrNull() ?: 0L, upload.maxOrNull() ?: 0L)).toFloat()
    val scale by animateFloatAsState(
        targetValue = peak * 1.15f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "graphScale",
    )

    Canvas(modifier) {
        val grid = p.line.copy(alpha = 0.55f)
        for (i in 1..3) {
            val y = size.height * i / 4f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        drawSeries(upload, scale, p.emerald)
        drawSeries(download, scale, p.accent)
    }
}

private fun DrawScope.drawSeries(data: List<Long>, scale: Float, color: Color) {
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

/** Four-bar signal indicator driven by latency. Null means not measured yet. */
@Composable
fun SignalBars(pingMs: Int?, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val level = when {
        pingMs == null -> 0
        pingMs < 100 -> 4
        pingMs < 200 -> 3
        pingMs < 400 -> 2
        else -> 1
    }
    val lit = when {
        pingMs == null -> p.faint
        pingMs < 150 -> p.emerald
        pingMs < 400 -> p.amber
        else -> p.alert
    }
    Canvas(modifier.size(width = 22.dp, height = 18.dp)) {
        val barW = 4.dp.toPx()
        val gap = (size.width - barW * 4) / 3f
        for (i in 0 until 4) {
            val h = size.height * (0.35f + 0.65f * (i / 3f))
            drawRoundRect(
                color = if (i < level) lit else p.line,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}

private const val SAMPLES = 60
