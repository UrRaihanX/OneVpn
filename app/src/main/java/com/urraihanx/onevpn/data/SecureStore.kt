package com.urraihanx.onevpn.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Hardware-backed (when supported by the device) AES-256-GCM storage for local secrets. */
object SecureStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "onevpn_secure_store_v1"
    private const val PREFIX = "enc:v1:"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    @Synchronized
    fun encrypt(value: String): String {
        if (value.isEmpty() || value.startsWith(PREFIX)) return value
        return try {
            encryptInternal(value)
        } catch (first: Exception) {
            if (isPermanentKeyFailure(first)) {
                AppLog.e("SecureStore", "Keystore key permanently invalidated; rotating key", first)
                resetKey()
            } else {
                // Never delete the master key on a transient keystore error — doing so would
                // permanently destroy all existing encrypted profiles and credentials on disk.
                AppLog.e("SecureStore", "Transient encrypt failure; retrying without deleting key", first)
            }
            try {
                encryptInternal(value)
            } catch (second: Exception) {
                AppLog.e("SecureStore", "Encrypt failed on retry", second)
                throw IllegalStateException("Secure storage is unavailable on this device.", second)
            }
        }
    }

    /** Returns null when an encrypted payload cannot be decrypted (e.g., keystore unavailable). */
    @Synchronized
    fun decryptOrNull(value: String): String? {
        if (!value.startsWith(PREFIX)) return value // Legacy plaintext migration.
        return try {
            val payload = Base64.decode(value.removePrefix(PREFIX), Base64.NO_WRAP)
            require(payload.size > IV_BYTES)
            val iv = payload.copyOfRange(0, IV_BYTES)
            val ciphertext = payload.copyOfRange(IV_BYTES, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            AppLog.e("SecureStore", "Could not decrypt stored secret", e)
            null
        }
    }

    @Synchronized
    fun decrypt(value: String): String = decryptOrNull(value).orEmpty()

    internal fun isPermanentKeyFailure(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            if (cur is KeyPermanentlyInvalidatedException || cur is UnrecoverableKeyException) return true
            cur = cur.cause
        }
        return false
    }

    private fun encryptInternal(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + encrypted
        return PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun resetKey() {
        runCatching {
            val store = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = runCatching { store.getKey(KEY_ALIAS, null) as? SecretKey }.getOrNull()
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
