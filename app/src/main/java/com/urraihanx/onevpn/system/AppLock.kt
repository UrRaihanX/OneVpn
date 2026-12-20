package com.urraihanx.onevpn.system

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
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

    private const val BIOMETRIC_KEY_ALIAS = "onevpn_biometric_lock_v1"
    private const val MAX_LOCKOUT_MS = 300_000L

    private var failures = 0
    private var blockedUntilElapsedMs = 0L
    private var blockedUntilEpochMs = 0L
    private var lockPrefs: android.content.SharedPreferences? = null

    /** Call once from the first Activity start of a process. */
    fun init(context: Context, enabled: Boolean) {
        if (initialised) return
        initialised = true
        lockPrefs = context.applicationContext.getSharedPreferences("onevpn_lockout", Context.MODE_PRIVATE)
        failures = lockPrefs?.getInt("failures", 0) ?: 0
        blockedUntilEpochMs = lockPrefs?.getLong("blocked_until_epoch_ms", 0L) ?: 0L
        val savedDuration = lockPrefs?.getLong("blocked_duration_ms", MAX_LOCKOUT_MS) ?: MAX_LOCKOUT_MS
        val remaining = (blockedUntilEpochMs - System.currentTimeMillis()).coerceIn(0L, savedDuration.coerceAtMost(MAX_LOCKOUT_MS))
        blockedUntilElapsedMs = if (remaining > 0L) SystemClock.elapsedRealtime() + remaining else 0L
        _locked.value = enabled
    }

    private fun persistLockout(durationMs: Long = 0L) {
        lockPrefs?.edit()
            ?.putInt("failures", failures)
            ?.putLong("blocked_until_epoch_ms", blockedUntilEpochMs)
            ?.putLong("blocked_duration_ms", durationMs)
            ?.apply()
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
        blockedUntilElapsedMs = 0L
        blockedUntilEpochMs = 0L
        persistLockout(0L)
        _locked.value = false
    }

    /** Seconds left in the current lockout, or 0. Uses monotonic clock to prevent wall-clock bypass. */
    fun lockoutSeconds(): Int {
        val left = blockedUntilElapsedMs - SystemClock.elapsedRealtime()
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
        var duration = 0L
        if (failures >= 5) {
            val step = failures - 4
            duration = (30_000L * step).coerceAtMost(MAX_LOCKOUT_MS)
            blockedUntilElapsedMs = SystemClock.elapsedRealtime() + duration
            blockedUntilEpochMs = System.currentTimeMillis() + duration
            AppLog.i("AppLock", "Too many wrong PINs, locked out")
        }
        persistLockout(duration)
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
        val crypto = buildBiometricCryptoObject()
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (crypto != null) {
                        val cipher = result.cryptoObject?.cipher ?: return
                        runCatching { cipher.doFinal(byteArrayOf(1)) }.onFailure { return }
                    }
                    onSuccess()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_biometric_title))
            .setSubtitle(activity.getString(R.string.lock_biometric_subtitle))
            .setNegativeButtonText(activity.getString(R.string.lock_use_pin))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        expectReturn()
        if (crypto != null) {
            prompt.authenticate(info, crypto)
        } else {
            prompt.authenticate(info)
        }
    }

    private fun buildBiometricCryptoObject(): BiometricPrompt.CryptoObject? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, biometricKey(recreate = false))
        BiometricPrompt.CryptoObject(cipher)
    } catch (e: KeyPermanentlyInvalidatedException) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, biometricKey(recreate = true))
            BiometricPrompt.CryptoObject(cipher)
        } catch (ex: Exception) {
            AppLog.e("AppLock", "Biometric crypto fallback", ex)
            null
        }
    } catch (e: Exception) {
        null
    }

    private fun biometricKey(recreate: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (recreate && store.containsAlias(BIOMETRIC_KEY_ALIAS)) {
            store.deleteEntry(BIOMETRIC_KEY_ALIAS)
        }
        (store.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            BIOMETRIC_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        gen.init(builder.build())
        return gen.generateKey()
    }
}
