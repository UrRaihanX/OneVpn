package com.urraihanx.onevpn.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.MTU_MAX
import com.urraihanx.onevpn.data.MTU_MIN
import com.urraihanx.onevpn.data.PinLock
import kotlinx.coroutines.launch

@Composable
fun themedField(): androidx.compose.material3.TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ov.text,
    unfocusedTextColor = Ov.text,
    focusedBorderColor = Ov.accent,
    unfocusedBorderColor = Ov.faint,
    focusedLabelColor = Ov.accent,
    unfocusedLabelColor = Ov.dim,
    errorBorderColor = Ov.alert,
    errorLabelColor = Ov.alert,
    errorTextColor = Ov.text,
    cursorColor = Ov.accent,
)

@Composable
private fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = OvShape.xl,
        containerColor = Ov.surface,
        titleContentColor = Ov.text,
        textContentColor = Ov.dim,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { confirm?.invoke() },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = Ov.dim) }
        },
    )
}

/**
 * Bottom sheet shell. Slides up, and slides back down before [onDismiss] runs, so closing
 * after a pick never cuts the animation off. With motion off the sheet still works, it just
 * follows the platform's own timing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Ov.surface,
        contentColor = Ov.text,
        scrimColor = Ov.scrim,
        shape = OvShape.sheet,
    ) {
        Column(Modifier.padding(bottom = Space.lg)) {
            Text(
                title,
                color = Ov.text,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = Space.xxl, end = Space.xxl, bottom = Space.sm),
            )
            Column(Modifier.verticalScroll(rememberScrollState())) { content(close) }
        }
    }
}

/** Single choice from a short list, in a bottom sheet. Picking an option closes it. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<Triple<T, String, String?>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AppSheet(title, onDismiss) { close ->
        options.forEach { (value, label, description) ->
            ChoiceRow(label, description, value == selected) {
                onSelect(value)
                close()
            }
        }
    }
}

/** Read-only text in a bottom sheet, for the privacy policy and licenses. */
@Composable
fun InfoSheet(title: String, body: String, onDismiss: () -> Unit) {
    AppSheet(title, onDismiss) {
        Text(
            body,
            color = Ov.dim,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = Space.xxl, vertical = Space.xs),
        )
        Spacer(Modifier.height(Space.sm))
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        title,
        onDismiss,
        confirm = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) Ov.alert else Ov.accent)
            }
        },
    ) { Text(message, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AppDialog(
        title,
        onDismiss,
        confirm = {
            TextButton(onClick = { onSave(value.trim()); onDismiss() }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.save), color = Ov.accent)
            }
        },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            singleLine = true,
            label = { Text(label) },
            colors = themedField(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Auto, or a custom MTU inside the safe range. */
@Composable
fun MtuDialog(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf(current != 0) }
    var text by rememberSaveable { mutableStateOf(if (current != 0) current.toString() else "1420") }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in MTU_MIN..MTU_MAX
    AppDialog(
        stringResource(R.string.mtu_title),
        onDismiss,
        confirm = {
            TextButton(
                onClick = { onSave(if (custom) parsed ?: 0 else 0); onDismiss() },
                enabled = !custom || valid,
            ) { Text(stringResource(R.string.save), color = Ov.accent) }
        },
    ) {
        Column {
            ChoiceRow(stringResource(R.string.mtu_auto), stringResource(R.string.mtu_auto_desc), !custom) { custom = false }
            ChoiceRow(stringResource(R.string.mtu_custom), stringResource(R.string.mtu_custom_desc, MTU_MIN, MTU_MAX), custom) { custom = true }
            if (custom) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(4) },
                    singleLine = true,
                    isError = !valid,
                    label = { Text(stringResource(R.string.mtu_label)) },
                    supportingText = {
                        if (!valid) Text(stringResource(R.string.mtu_range_error, MTU_MIN, MTU_MAX), color = Ov.alert)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = themedField(),
                    modifier = Modifier.fillMaxWidth().padding(top = Space.sm),
                )
            }
        }
    }
}

/** Asks for the current PIN. [verify] returns true when the PIN is right. */
@Composable
fun PinPromptDialog(
    title: String,
    message: String,
    verify: (String) -> Boolean,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by rememberSaveable { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    AppDialog(
        title,
        onDismiss,
        confirm = {
            TextButton(
                onClick = {
                    if (verify(pin)) { onSuccess(); onDismiss() } else { wrong = true; pin = "" }
                },
                enabled = pin.length >= PinLock.MIN_LENGTH,
            ) { Text(stringResource(R.string.confirm), color = Ov.accent) }
        },
    ) {
        Column {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            PinField(pin, wrong, stringResource(R.string.pin_label)) { pin = it; wrong = false }
        }
    }
}

/** Two-step PIN entry: choose, then repeat. */
@Composable
fun PinSetupDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var first by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
    val matches = first == second
    val ok = PinLock.isValidPin(first) && matches
    AppDialog(
        title,
        onDismiss,
        confirm = {
            TextButton(onClick = { onSave(first); onDismiss() }, enabled = ok) {
                Text(stringResource(R.string.save), color = Ov.accent)
            }
        },
    ) {
        Column {
            Text(stringResource(R.string.pin_setup_body, PinLock.MIN_LENGTH, PinLock.MAX_LENGTH), style = MaterialTheme.typography.bodyMedium)
            PinField(first, false, stringResource(R.string.pin_new)) { first = it }
            PinField(second, second.isNotEmpty() && !matches, stringResource(R.string.pin_repeat)) { second = it }
            Text(
                stringResource(R.string.pin_forgot_warning),
                color = Ov.amber,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = Space.sm),
            )
        }
    }
}

@Composable
fun PinField(value: String, error: Boolean, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(PinLock.MAX_LENGTH)) },
        singleLine = true,
        isError = error,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        colors = themedField(),
        modifier = Modifier.fillMaxWidth().padding(top = Space.sm),
    )
}
