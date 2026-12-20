package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R

/** Plays the tap haptic when the user setting allows it. Provided once in MainActivity. */
val LocalHaptic = staticCompositionLocalOf<() -> Unit> { {} }

/** Milliseconds for a Settings animation, or 0 when motion is off (user setting or system "Remove animations"). */
@Composable
private fun ms(base: Int): Int = motionMs(base)

private val CardShape = RoundedCornerShape(Corner.lg)

// ---- page chrome ------------------------------------------------------------

/** Page title row. [onBack] is null on the Settings hub itself. */
@Composable
fun PageHeader(title: String, onBack: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (onBack == null) 20.dp else 8.dp, end = Space.lg, top = Space.md, bottom = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = Ov.text)
            }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Ov.text)
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        color = Ov.accent,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = Space.xl, top = Space.xl, bottom = Space.sm),
    )
}

/** Card that groups related rows. Rows separate themselves with [RowDivider]. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val top = Ov.surface
    val bottom = lerp(Ov.surface, Ov.raised, 0.45f)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg)
            .clip(CardShape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(BorderStroke(1.dp, Ov.line), CardShape),
    ) { content() }
}

@Composable
fun RowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = Space.lg)
            .height(1.dp)
            .background(Ov.line.copy(alpha = 0.7f)),
    )
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Ov.faint,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.padding(horizontal = Space.xl, vertical = Space.sm),
    )
}

/** Fades and grows content in and out. Plain show and hide when motion is off. */
@Composable
fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    val animate = LocalAnimations.current
    AnimatedVisibility(
        visible = visible,
        enter = if (animate) expandVertically(tween(ms(Motion.base))) + fadeIn(tween(ms(Motion.base))) else EnterTransition.None,
        exit = if (animate) shrinkVertically(tween(ms(Motion.fast))) + fadeOut(tween(ms(Motion.fast))) else ExitTransition.None,
    ) { content() }
}

// ---- icon tile --------------------------------------------------------------

/** Rounded gradient tile that holds a category icon. */
@Composable
fun IconTile(icon: ImageVector, size: Int = 42) {
    val accent = Ov.accent
    Box(
        Modifier
            .size(size.dp)
            .clip(OvShape.md)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.10f))))
            .border(1.dp, accent.copy(alpha = 0.28f), OvShape.md),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size((size * 0.52f).dp))
    }
}

/** A big hub entry: its own card, gentle press scale, live summary underneath the title. */
@Composable
fun CategoryCard(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, tween(ms(Motion.fast)), label = "press")
    Row(
        Modifier
            .padding(horizontal = Space.lg, vertical = Space.xs)
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CardShape)
            .background(Brush.verticalGradient(listOf(Ov.surface, lerp(Ov.surface, Ov.raised, 0.45f))))
            .border(BorderStroke(1.dp, Ov.line), CardShape)
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.size(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(summary, color = Ov.dim, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

@Composable
fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, size = 38)
        Spacer(Modifier.size(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = Ov.dim, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

// ---- switch -----------------------------------------------------------------

/** Decorative switch. The row around it carries the toggle semantics. */
@Composable
fun PremiumSwitch(checked: Boolean, enabled: Boolean = true) {
    val progress by animateFloatAsState(if (checked) 1f else 0f, tween(ms(Motion.fast)), label = "switch")
    val track = lerp(Ov.raised, Ov.accent, progress).copy(alpha = if (enabled) 1f else 0.45f)
    val edge = lerp(Ov.line, Ov.accent, progress)
    val thumb = lerp(Ov.dim, Ov.onAccent, progress)
    Box(
        Modifier
            .width(50.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.dp, edge, CircleShape)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset { IntOffset((20.dp.toPx() * progress).toInt(), 0) }
                .size(24.dp)
                .background(thumb.copy(alpha = if (enabled) 1f else 0.6f), CircleShape),
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val haptic = LocalHaptic.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { haptic(); onChange(it) },
            )
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Ov.text else Ov.faint, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.size(Space.md))
        PremiumSwitch(checked, enabled)
    }
}

// ---- choices ----------------------------------------------------------------

@Composable
fun ChoiceRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val haptic = LocalHaptic.current
    val tint by animateColorAsState(
        if (selected) Ov.accent.copy(alpha = 0.10f) else Color.Transparent,
        tween(ms(Motion.fast)),
        label = "choice",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(tint)
            .selectable(selected = selected, role = Role.RadioButton, onClick = { haptic(); onClick() })
            .padding(start = Space.sm, end = Space.lg, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.padding(Space.md),
            colors = RadioButtonDefaults.colors(selectedColor = Ov.accent, unselectedColor = Ov.dim),
        )
        Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
            Text(title, color = if (selected) Ov.text else Ov.dim, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(subtitle, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A row that shows the current value and opens a chooser when tapped. */
@Composable
fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(value, color = Ov.accent, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

/** Title on the left, a read-only figure on the right. */
@Composable
fun StatRow(title: String, subtitle: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(Space.md))
        Text(value, color = Ov.accent, style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * A row with a status line and one pill button on the right.
 * [busy] swaps the button for a spinner, [done] for a check mark, so the result is visible in place.
 */
@Composable
fun ActionRow(
    title: String,
    status: String,
    actionLabel: String,
    statusColor: Color = Ov.dim,
    enabled: Boolean = true,
    busy: Boolean = false,
    done: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(status, color = statusColor, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(Space.md))
        val mode = when {
            busy -> 1
            done -> 2
            else -> 0
        }
        Crossfade(targetState = mode, animationSpec = tween(ms(Motion.fast)), label = "action") { m ->
            when (m) {
                1 -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Ov.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
                2 -> Box(
                    Modifier
                        .size(40.dp)
                        .background(Ov.emerald.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Ov.emerald, modifier = Modifier.size(22.dp))
                }
                else -> PillButton(actionLabel, enabled, onClick)
            }
        }
    }
}

@Composable
fun PillButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val haptic = LocalHaptic.current
    Text(
        label,
        color = if (enabled) Ov.accent.onTint() else Ov.faint,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(OvShape.md)
            .background(if (enabled) Ov.accent.copy(alpha = 0.14f) else Ov.raised)
            .clickable(enabled = enabled, role = Role.Button) { haptic(); onClick() }
            .padding(horizontal = Space.lg, vertical = Space.md + Space.xs),
    )
}

// ---- collapsible group --------------------------------------------------------

/** A card whose body folds away. Used for rarely needed options so the page stays calm. */
@Composable
fun CollapsibleSection(
    title: String,
    modifier: Modifier = Modifier,
    startExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(startExpanded) }
    val haptic = LocalHaptic.current
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(ms(Motion.base)), label = "chevron")
    val stateText = stringResource(if (expanded) R.string.cd_expanded else R.string.cd_collapsed)
    Panel(modifier.padding(top = Space.lg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { stateDescription = stateText }
                .clickable(role = Role.Button) { haptic(); expanded = !expanded }
                .padding(horizontal = Space.lg, vertical = Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = Ov.faint,
                modifier = Modifier.rotate(rotation),
            )
        }
        val animate = LocalAnimations.current
        AnimatedVisibility(
            visible = expanded,
            enter = if (animate) expandVertically(tween(ms(Motion.base))) + fadeIn(tween(ms(Motion.base))) else EnterTransition.None,
            exit = if (animate) shrinkVertically(tween(ms(Motion.fast))) + fadeOut(tween(ms(Motion.fast))) else ExitTransition.None,
        ) {
            Column {
                RowDivider()
                content()
            }
        }
    }
}

// ---- reconnect banner ---------------------------------------------------------

/** Shown on settings pages while a tunnel is up and a connect-time setting changed. */
@Composable
fun ReconnectBanner(visible: Boolean, onReconnect: () -> Unit) {
    Reveal(visible) {
        val shape = OvShape.lg
        Row(
            Modifier
                .padding(horizontal = Space.lg, vertical = Space.sm)
                .fillMaxWidth()
                .clip(shape)
                .background(Ov.amber.copy(alpha = 0.14f))
                .border(1.dp, Ov.amber.copy(alpha = 0.55f), shape)
                .padding(Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.reconnect_to_apply), color = Ov.text, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.reconnect_to_apply_body),
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.size(Space.sm))
            Text(
                stringResource(R.string.reconnect),
                color = Ov.onAccent,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(OvShape.md)
                    .background(Ov.amber)
                    .clickable(role = Role.Button, onClick = onReconnect)
                    .padding(horizontal = Space.lg, vertical = Space.md + Space.xs),
            )
        }
    }
}
