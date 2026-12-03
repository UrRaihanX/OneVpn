package com.urraihanx.onevpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lockout by remember { mutableIntStateOf(AppLock.lockoutSeconds()) }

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

    val submit = {
        if (!busy && lockout == 0 && pin.length >= PinLock.MIN_LENGTH) {
            busy = true
            val attempt = pin
            scope.launch {
                val ok = withContext(Dispatchers.Default) { AppLock.tryPin(attempt, prefs) }
                busy = false
                if (!ok) {
                    wrong = true
                    pin = ""
                    lockout = AppLock.lockoutSeconds()
                }
            }
        }
        Unit
    }

    Column(
        Modifier.fillMaxSize().background(Ov.bg).padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = Ov.accent, modifier = Modifier.padding(bottom = 12.dp))
        Text(stringResource(R.string.lock_title), color = Ov.text, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.lock_subtitle), color = Ov.dim, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter(Char::isDigit).take(PinLock.MAX_LENGTH); wrong = false },
            singleLine = true,
            isError = wrong,
            enabled = lockout == 0,
            label = { Text(stringResource(R.string.pin_label)) },
            supportingText = {
                when {
                    lockout > 0 -> Text(stringResource(R.string.lock_try_again, lockout), color = Ov.amber)
                    wrong -> Text(stringResource(R.string.lock_wrong_pin), color = Ov.alert)
                }
            },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            colors = themedField(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { submit() },
            enabled = !busy && lockout == 0 && pin.length >= PinLock.MIN_LENGTH,
            colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.lock_unlock), style = MaterialTheme.typography.labelLarge) }
        if (bioReady) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { showBio() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = Ov.text)
                Text("  " + stringResource(R.string.lock_use_fingerprint), color = Ov.text)
            }
        }
    }
}
