package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class CredentialPresenceState(
    val hasOpenRouterApiKey: Boolean = false,
    val openRouterKeyHint: String = "",
    val hasGeniusApiToken: Boolean = false
)

/**
 * Hardware-backed Android Keystore (AES-256-GCM) credential vault for user-supplied API keys
 * (OpenRouter API key, optional Genius API token).
 *
 * Security invariants:
 * - Never embeds any secret in source code, BuildConfig, or APK resources.
 * - Never logs raw secrets or exposes them in exceptions.
 * - Exposes only masked hints (e.g. `sk-or-•••abcd`) to UI layers.
 */
object SecureCredentialStore {

    private const val PREFS_NAME = "sonance_secure_credentials"
    private const val KEYSTORE_ALIAS = "sonance_user_secrets_aes_v1"
    private const val ENC_PREFIX = "enc_gcm_v1:"

    private const val KEY_OPENROUTER_API_KEY = "openrouter_api_key"
    private const val KEY_GENIUS_TOKEN = "genius_api_token"

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val _state = MutableStateFlow(CredentialPresenceState())
    val state: StateFlow<CredentialPresenceState> = _state.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            publishStateLocked()
        }
    }

    fun setOpenRouterApiKey(rawKey: String) {
        val clean = rawKey.trim()
        synchronized(lock) {
            val editor = prefs?.edit() ?: return
            if (clean.isBlank()) {
                editor.remove(KEY_OPENROUTER_API_KEY)
            } else {
                editor.putString(KEY_OPENROUTER_API_KEY, encryptSecret(clean))
            }
            editor.apply()
            publishStateLocked()
        }
    }

    fun getOpenRouterApiKey(): String {
        synchronized(lock) {
            val stored = prefs?.getString(KEY_OPENROUTER_API_KEY, "").orEmpty()
            return decryptSecret(stored)
        }
    }

    fun clearOpenRouterApiKey() = setOpenRouterApiKey("")

    fun setGeniusApiToken(rawToken: String) {
        val clean = rawToken.trim()
        synchronized(lock) {
            val editor = prefs?.edit() ?: return
            if (clean.isBlank()) {
                editor.remove(KEY_GENIUS_TOKEN)
            } else {
                editor.putString(KEY_GENIUS_TOKEN, encryptSecret(clean))
            }
            editor.apply()
            publishStateLocked()
        }
    }

    fun getGeniusApiToken(): String {
        synchronized(lock) {
            val stored = prefs?.getString(KEY_GENIUS_TOKEN, "").orEmpty()
            return decryptSecret(stored)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            prefs?.edit()?.clear()?.apply()
            publishStateLocked()
        }
    }

    private fun publishStateLocked() {
        val orKey = decryptSecret(prefs?.getString(KEY_OPENROUTER_API_KEY, "").orEmpty())
        val genius = decryptSecret(prefs?.getString(KEY_GENIUS_TOKEN, "").orEmpty())
        _state.value = CredentialPresenceState(
            hasOpenRouterApiKey = orKey.isNotBlank(),
            openRouterKeyHint = maskSecret(orKey),
            hasGeniusApiToken = genius.isNotBlank()
        )
    }

    private fun maskSecret(secret: String): String {
        if (secret.isBlank()) return ""
        if (secret.length <= 8) return "••••"
        val prefix = secret.take(6)
        val suffix = secret.takeLast(4)
        return "$prefix••••$suffix"
    }

    private fun getOrCreateAesKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun encryptSecret(plainText: String): String {
        if (plainText.isBlank()) return ""
        val key = getOrCreateAesKey() ?: return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            ENC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun decryptSecret(stored: String): String {
        if (stored.isBlank() || !stored.startsWith(ENC_PREFIX)) return ""
        val key = getOrCreateAesKey() ?: return ""
        return try {
            val combined = Base64.decode(stored.removePrefix(ENC_PREFIX), Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen <= 0 || 1 + ivLen >= combined.size) return ""
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }
}
