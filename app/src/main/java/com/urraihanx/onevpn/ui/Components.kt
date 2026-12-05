package com.urraihanx.onevpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.urraihanx.onevpn.R

/*
 * Shared components. Built on the tokens in Tokens.kt and the palette in Theme.kt.
 * Rules: docs/DESIGN_SYSTEM.md, sections 4 to 8.
 */

/** Milliseconds for an animation, or 0 when motion is off (user setting or system "Remove animations"). */
@Composable
fun motionMs(base: Int): Int = if (LocalAnimations.current) base else 0

/** Scale factor for a pressed control. Read it inside graphicsLayer so only the layer redraws. */
@Composable
fun rememberPressScale(source: InteractionSource, pressedScale: Float = 0.97f): State<Float> {
    val pressed by source.collectIsPressedAsState()
    val animate = LocalAnimations.current
    return animateFloatAsState(
        targetValue = if (pressed && animate) pressedScale else 1f,
        animationSpec = Motion.press,
        label = "pressScale",
    )
}

// ---- buttons ----------------------------------------------------------------

/** The one main action of a screen region. Accent gradient fill. */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val p = LocalPalette.current
    val haptic = LocalHaptic.current
    val source = remember { MutableInteractionSource() }
    val scale = rememberPressScale(source)
    Row(
        modifier
            .heightIn(min = Touch.min)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (enabled) 1f else Tint.disabled
            }
            .clip(OvShape.md)
            .background(p.accentBrush())
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptic()
                onClick()
            }
            .padding(horizontal = Space.xxl, vertical = Space.md),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(IconSize.md))
            Spacer(Modifier.width(Space.sm))
        }
        Text(label, color = p.onAccent, style = MaterialTheme.typography.labelLarge)
    }
}

/** Alternative action. Raised fill, visible border. */
@Composable
fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color = Ov.text,
) {
    val haptic = LocalHaptic.current
    val source = remember { MutableInteractionSource() }
    val scale = rememberPressScale(source)
    Row(
        modifier
            .heightIn(min = Touch.min)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (enabled) 1f else Tint.disabled
            }
            .clip(OvShape.md)
            .background(Ov.raised)
            .border(1.dp, Ov.faint.copy(alpha = 0.6f), OvShape.md)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptic()
                onClick()
            }
            .padding(horizontal = Space.xxl, vertical = Space.md),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(IconSize.md))
            Spacer(Modifier.width(Space.sm))
        }
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

// ---- chips and segmented control -------------------------------------------

/** Filter chip. 36 dp visual, 48 dp touch area. */
@Composable
fun OvChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHaptic.current
    val bg by animateColorAsState(
        if (selected) Ov.accent.copy(alpha = Tint.soft) else Ov.raised,
        tween(motionMs(Motion.fast)),
        label = "chipBg",
    )
    val edge by animateColorAsState(
        if (selected) Ov.accent.copy(alpha = Tint.border) else Ov.line,
        tween(motionMs(Motion.fast)),
        label = "chipEdge",
    )
    Box(
        modifier
            .heightIn(min = Touch.min)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button) {
                haptic()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(36.dp)
                .clip(OvShape.md)
                .background(bg)
                .border(1.dp, edge, OvShape.md)
                .padding(horizontal = Space.lg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (selected) Ov.accent else Ov.dim,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** Pill container with a selected pill that slides between options. */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHaptic.current
    val animate = LocalAnimations.current
    val pos by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (animate) Motion.settle else snap(),
        label = "segmentPos",
    )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(Touch.min)
            .clip(OvShape.pill)
            .background(Ov.raised)
            .border(1.dp, Ov.line, OvShape.pill)
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        Box(
            Modifier
                .offset { IntOffset((segment.toPx() * pos).toInt(), 0) }
                .width(segment)
                .fillMaxHeight()
                .clip(OvShape.pill)
                .background(Ov.accent.copy(alpha = Tint.medium))
                .border(1.dp, Ov.accent.copy(alpha = Tint.border), OvShape.pill),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                val on = index == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = on, role = Role.Tab) {
                            haptic()
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (on) Ov.accent else Ov.dim,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/**
 * Same look as [SegmentedControl] (pill container, sliding selected pill), but every segment keeps
 * its own content width like a chip, so the bar hugs its content instead of filling the row.
 */
@Composable
fun SegmentedChips(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHaptic.current
    val animate = LocalAnimations.current
    val density = LocalDensity.current
    val widths = remember(options.size) { mutableStateListOf<Int>().apply { repeat(options.size) { add(0) } } }
    val targetX = (0 until selectedIndex.coerceIn(0, options.lastIndex)).sumOf { widths[it] }.toFloat()
    val targetW = widths.getOrElse(selectedIndex) { 0 }.toFloat()
    val x by animateFloatAsState(
        targetValue = targetX,
        animationSpec = if (animate) Motion.settle else snap(),
        label = "chipsX",
    )
    val w by animateFloatAsState(
        targetValue = targetW,
        animationSpec = if (animate) Motion.settle else snap(),
        label = "chipsW",
    )
    Box(
        modifier
            .clip(OvShape.pill)
            .background(Ov.raised)
            .border(1.dp, Ov.line, OvShape.pill)
            .padding(4.dp),
    ) {
        if (targetW > 0f) {
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), 0) }
                    .width(with(density) { w.toDp() })
                    .height(36.dp)
                    .clip(OvShape.pill)
                    .background(Ov.accent.copy(alpha = Tint.medium))
                    .border(1.dp, Ov.accent.copy(alpha = Tint.border), OvShape.pill),
            )
        }
        Row {
            options.forEachIndexed { index, label ->
                val on = index == selectedIndex
                Box(
                    Modifier
                        .onSizeChanged { widths[index] = it.width }
                        .height(36.dp)
                        .clip(OvShape.pill)
                        .selectable(selected = on, role = Role.Tab) {
                            haptic()
                            onSelect(index)
                        }
                        .padding(horizontal = Space.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (on) Ov.accent else Ov.dim,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

// ---- stats and status ---------------------------------------------------------

/** Label, value, optional sub line. Value uses tabular figures. */
@Composable
fun StatBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    labelColor: Color = Ov.dim,
    sub: String? = null,
) {
    Column(modifier) {
        Text(label, color = labelColor, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(Space.xxs))
        Text(value, color = Ov.text, style = OvType.numericMedium)
        if (sub != null) {
            Text(sub, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Small rounded status label with a dot. */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(OvShape.pill)
            .background(color.copy(alpha = Tint.soft))
            .padding(horizontal = Space.md, vertical = Space.xs + Space.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(Space.sm))
        Text(text, color = color.onTint(), style = MaterialTheme.typography.labelMedium)
    }
}

/** Country flag in a fixed box. Emoji flag by product decision, always shown beside the country name. */
@Composable
fun FlagBox(flag: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier
            .size(size)
            .clip(OvShape.md)
            .background(Ov.raised)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(flag, fontSize = (size.value * 0.55f).sp)
    }
}

// ---- feedback ---------------------------------------------------------------

/** Error message with Dismiss and, when [onRetry] is given, Retry. */
@Composable
fun ErrorCard(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(OvShape.lg)
            .background(Ov.alert.copy(alpha = Tint.soft))
            .border(1.dp, Ov.alert.copy(alpha = Tint.border), OvShape.lg)
            .padding(start = Space.lg, end = Space.sm, top = Space.md, bottom = Space.xs),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = Ov.alert,
                modifier = Modifier.padding(top = 2.dp).size(IconSize.md),
            )
            Spacer(Modifier.width(Space.md))
            Text(message, color = Ov.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dismiss), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
            }
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.retry), color = Ov.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Empty screen that says what is missing and what to do. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.xxxl, vertical = Space.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Ov.accent.copy(alpha = Tint.soft)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Ov.accent, modifier = Modifier.size(IconSize.xl))
        }
        Spacer(Modifier.height(Space.lg))
        Text(title, color = Ov.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(body, color = Ov.dim, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Space.xl))
            SecondaryButton(actionLabel, onAction)
        }
    }
}

/** Loading placeholder block. Sweeps a highlight unless motion is off. */
@Composable
fun Skeleton(modifier: Modifier = Modifier) {
    val animate = LocalAnimations.current
    val shift = if (animate) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
            label = "skeletonShift",
        )
        value
    } else {
        0.5f
    }
    Box(
        modifier
            .clip(OvShape.md)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(Ov.raised, Ov.line, Ov.raised),
                    startX = 900f * shift - 300f,
                    endX = 900f * shift + 300f,
                ),
            ),
    )
}

/** Three placeholder server rows for the list while servers load. */
@Composable
fun SkeletonRows(count: Int = 6) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        repeat(count) { Skeleton(Modifier.fillMaxWidth().height(68.dp)) }
    }
}
