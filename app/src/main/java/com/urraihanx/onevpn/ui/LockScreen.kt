package com.urraihanx.onevpn.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.PinLock
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.system.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen App Lock. Replaces the app content until the PIN or fingerprint is accepted. */
@Composable
fun LockScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHaptic.current
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lockout by remember { mutableIntStateOf(AppLock.lockoutSeconds()) }
    val animate = LocalAnimations.current
    val shake = remember { Animatable(0f) }
    var wrongCount by remember { mutableIntStateOf(0) }

    // Short side-to-side shake of the PIN dots on a wrong PIN. Skipped when motion is off.
    LaunchedEffect(wrongCount) {
        if (wrongCount > 0 && animate) {
            for (x in floatArrayOf(-12f, 10f, -7f, 4f, 0f)) shake.animateTo(x, tween(Motion.instant / 2 + 20))
        }
    }

    val bioReady = prefs.appLockBiometric && AppLock.biometricAvailable(ctx)
    val showBio = { ctx.asFragmentActivity()?.let { AppLock.promptBiometric(it) { AppLock.unlock() } }; Unit }

    // Offer the fingerprint right away, once per time the lock appears.
    LaunchedEffect(Unit) { if (bioReady) showBio() }

    LaunchedEffect(lockout) {
        while (lockout > 0) {
            delay(1000)
            lockout = AppLock.lockoutSeconds()
        }
    }

    val canSubmit = !busy && lockout == 0 && pin.length >= PinLock.MIN_LENGTH
    val submit = {
        if (canSubmit) {
            busy = true
            val attempt = pin
            scope.launch {
                val ok = withContext(Dispatchers.Default) { AppLock.tryPin(attempt, prefs) }
                busy = false
                if (!ok) {
                    wrong = true
                    wrongCount++
                    pin = ""
                    lockout = AppLock.lockoutSeconds()
                }
            }
        }
        Unit
    }
    val addDigit: (Char) -> Unit = { d ->
        if (lockout == 0 && pin.length < PinLock.MAX_LENGTH) {
            pin += d
            wrong = false
        }
    }
    val deleteDigit = {
        if (pin.isNotEmpty()) pin = pin.dropLast(1)
        wrong = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Ov.bg)
            .background(LocalPalette.current.backdrop())
            .windowInsetsPadding(WindowInsets.systemBars),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.xxl, vertical = Space.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(Space.md))
            Text(stringResource(R.string.lock_title), color = Ov.text, style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.lock_subtitle),
                color = Ov.dim,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.xl))

            val enteredDesc = stringResource(R.string.pin_entered, pin.length)
            Row(
                Modifier
                    .heightIn(min = 20.dp)
                    .graphicsLayer { translationX = shake.value.dp.toPx() }
                    .semantics { contentDescription = enteredDesc },
                horizontalArrangement = Arrangement.spacedBy(Space.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(maxOf(PinLock.MIN_LENGTH, pin.length)) { index ->
                    val filled = index < pin.length
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    wrong -> Ov.alert
                                    filled -> Ov.accent
                                    else -> Ov.faint.copy(alpha = 0.45f)
                                },
                            ),
                    )
                }
            }
            Spacer(Modifier.height(Space.md))
            Text(
                when {
                    lockout > 0 -> stringResource(R.string.lock_try_again, lockout)
                    wrong -> stringResource(R.string.lock_wrong_pin)
                    else -> ""
                },
                color = if (lockout > 0) Ov.amber else Ov.alert,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.heightIn(min = Space.xxl),
            )
            Spacer(Modifier.height(Space.sm))

            val rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
                        row.forEach { d -> PinKey(d.toString()) { haptic(); addDigit(d) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
                    if (bioReady) {
                        PinKey(
                            label = null,
                            icon = Icons.Filled.Fingerprint,
                            description = stringResource(R.string.lock_use_fingerprint),
                        ) { showBio() }
                    } else {
                        Spacer(Modifier.size(PinKeySize))
                    }
                    PinKey("0") { haptic(); addDigit('0') }
                    PinKey(
                        label = null,
                        icon = Icons.AutoMirrored.Filled.Backspace,
                        description = stringResource(R.string.pin_delete),
                    ) { deleteDigit() }
                }
            }

            Spacer(Modifier.height(Space.xl))
            PrimaryButton(
                label = stringResource(R.string.lock_unlock),
                onClick = { submit() },
                enabled = canSubmit,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private val PinKeySize = 68.dp

@Composable
private fun PinKey(
    label: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    description: String? = null,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(PinKeySize)
            .clip(CircleShape)
            .background(Ov.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (label != null) {
            Text(label, color = Ov.text, style = MaterialTheme.typography.headlineSmall)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = Ov.dim)
        }
    }
}
