package com.urraihanx.onevpn.system

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.PinLock
import com.urraihanx.onevpn.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide App Lock state. The app starts locked when the lock is on, locks again when it
 * goes to the background, and unlocks with the PIN or a fingerprint.
 *
 * Leaving the app on purpose (system dialogs, file pickers, Settings screens) must not relock it.
 * Call [expectReturn] right before launching one; the next return is let through.
 */
object AppLock {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var initialised = false
    private var expecting = false
    private var stoppedWhileExpecting = false

    private var failures = 0
    private var blockedUntilEpochMs = 0L
    private var lockPrefs: android.content.SharedPreferences? = null

    /** Call once from the first Activity start of a process. */
    fun init(context: Context, enabled: Boolean) {
        if (initialised) return
        initialised = true
        lockPrefs = context.applicationContext.getSharedPreferences("onevpn_lockout", Context.MODE_PRIVATE)
        failures = lockPrefs?.getInt("failures", 0) ?: 0
        blockedUntilEpochMs = lockPrefs?.getLong("blocked_until_epoch_ms", 0L) ?: 0L
        _locked.value = enabled
    }

    private fun persistLockout() {
        lockPrefs?.edit()?.putInt("failures", failures)
            ?.putLong("blocked_until_epoch_ms", blockedUntilEpochMs)?.apply()
    }

    fun expectReturn() {
        expecting = true
        stoppedWhileExpecting = false
    }

    fun onActivityStopped(enabled: Boolean) {
        if (expecting) {
            stoppedWhileExpecting = true
            return
        }
        if (enabled) _locked.value = true
    }

    fun onActivityStarted() {
        if (expecting && stoppedWhileExpecting) expecting = false
    }

    /** A dialog closed without the Activity ever stopping. */
    fun onActivityResumed() {
        if (expecting && !stoppedWhileExpecting) expecting = false
    }

    /** Applies a settings change: turning the lock off unlocks, turning it on does not lock the screen you are on. */
    fun onSettingChanged(enabled: Boolean) {
        if (!enabled) _locked.value = false
    }

    fun unlock() {
        failures = 0
        blockedUntilEpochMs = 0L
        persistLockout()
        _locked.value = false
    }

    /** Seconds left in the current lockout, or 0. */
    fun lockoutSeconds(): Int {
        val left = blockedUntilEpochMs - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    /** True when [pin] unlocked the app. Five wrong tries in a row start a growing lockout. */
    fun tryPin(pin: String, p: Prefs): Boolean {
        if (lockoutSeconds() > 0) return false
        if (PinLock.verify(pin, p.pinSalt, p.pinHash)) {
            unlock()
            return true
        }
        failures++
        if (failures >= 5) {
            val step = failures - 4
            blockedUntilEpochMs = System.currentTimeMillis() + (30_000L * step).coerceAtMost(300_000L)
            AppLog.i("AppLock", "Too many wrong PINs, locked out")
        }
        persistLockout()
        return false
    }

    /** Verifies a PIN without touching the lockout state, for confirmation dialogs inside the app. */
    fun checkPin(pin: String, p: Prefs): Boolean = PinLock.verify(pin, p.pinSalt, p.pinHash)

    // ---- biometrics -------------------------------------------------------

    fun biometricAvailable(context: Context): Boolean =
        BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Shows the system fingerprint dialog. [onSuccess] runs only on a real match. */
    fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_biometric_title))
            .setSubtitle(activity.getString(R.string.lock_biometric_subtitle))
            .setNegativeButtonText(activity.getString(R.string.lock_use_pin))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        expectReturn()
        prompt.authenticate(info)
    }
}
