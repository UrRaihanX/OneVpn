package com.urraihanx.onevpn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.urraihanx.onevpn.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Plays the tap haptic when the user setting allows it. Provided once in MainActivity. */
val LocalHaptic = staticCompositionLocalOf<() -> Unit> { {} }

/** Page title row. [onBack] is null on the Settings hub itself. */
@Composable
fun PageHeader(title: String, onBack: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (onBack == null) 20.dp else 8.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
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
        text.uppercase(),
        color = Ov.accent,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
    )
}

/** Rounded card that groups related rows. Rows separate themselves with [RowDivider]. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.surface),
        border = BorderStroke(1.dp, Ov.line),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column { content() }
    }
}

@Composable
fun RowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(Ov.line),
    )
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Ov.faint,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(Ov.accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Ov.accent)
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = Ov.dim, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val haptic = LocalHaptic.current
    val change = { v: Boolean -> haptic(); onChange(v) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { change(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Ov.text else Ov.faint, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = change,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Ov.accent,
                checkedThumbColor = Ov.onAccent,
                uncheckedTrackColor = Ov.raised,
                uncheckedThumbColor = Ov.dim,
                uncheckedBorderColor = Ov.line,
            ),
        )
    }
}

@Composable
fun ChoiceRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val haptic = LocalHaptic.current
    val click = { haptic(); onClick() }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = click)
            .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = click,
            colors = RadioButtonDefaults.colors(selectedColor = Ov.accent, unselectedColor = Ov.dim),
        )
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) Ov.text else Ov.dim, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(subtitle, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Shown on every settings page while a tunnel is up and a connect-time setting changed. */
@Composable
fun ReconnectBanner(visible: Boolean, onReconnect: () -> Unit) {
    if (!visible) return
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.amber.copy(alpha = 0.14f)),
        border = BorderStroke(1.dp, Ov.amber.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.reconnect_to_apply), color = Ov.text, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.reconnect_to_apply_body),
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.size(10.dp))
            Button(
                onClick = onReconnect,
                colors = ButtonDefaults.buttonColors(containerColor = Ov.amber, contentColor = Ov.onAccent),
            ) {
                Text(stringResource(R.string.reconnect), style = MaterialTheme.typography.labelLarge)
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
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(value, color = Ov.accent, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

/** A row with a status line and one button on the right, for system shortcuts. */
@Composable
fun ActionRow(
    title: String,
    status: String,
    actionLabel: String,
    statusColor: androidx.compose.ui.graphics.Color = Ov.dim,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(status, color = statusColor, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
        ) { Text(actionLabel, style = MaterialTheme.typography.labelLarge) }
    }
}
