package com.pocketdev.sonance2.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SpotifyAuthState(
    val isConnected: Boolean = false,
    val displayName: String = "",
    val hasClientId: Boolean = false,
    val lastError: String? = null
)

/**
 * Implements legitimate Spotify OAuth 2.0 Authorization Code Flow with PKCE
 * (no client secret needed in the Android app). Supports private/collaborative
 * playlist imports and authorized recently-played history sync for Sound Capsule.
 */
object SpotifyAuthManager {

    const val REDIRECT_URI = "sonance2://spotify-callback"
    private const val SCOPES =
        "playlist-read-private playlist-read-collaborative user-read-recently-played user-top-read"

    private const val PREFS_NAME = "sonance_spotify_auth"
    private const val KEYSTORE_ALIAS = "sonance_spotify_token_key"
    private const val ENC_PREFIX = "enc_v1:"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_EXPIRES_AT = "expires_at_ms"
    private const val KEY_DISPLAY_NAME = "display_name"
    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_PENDING_VERIFIER = "pending_verifier"
    private const val KEY_PENDING_STATE = "pending_state"
    private const val KEY_PENDING_CLIENT_ID = "pending_client_id"

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val _authState = MutableStateFlow(SpotifyAuthState())
    val authState: StateFlow<SpotifyAuthState> = _authState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            publishStateLocked()
        }
    }

    fun isCallbackUri(uri: Uri?): Boolean {
        return uri != null && uri.scheme == "sonance2" && uri.host == "spotify-callback"
    }

    fun isValidClientId(clientId: String): Boolean {
        val clean = clientId.trim()
        return clean.matches(Regex("^[A-Za-z0-9]{16,64}$"))
    }

    fun buildAuthorizeIntent(clientId: String): Intent? {
        val cleanId = clientId.trim()
        if (!isValidClientId(cleanId)) {
            _authState.value = _authState.value.copy(
                lastError = "Enter a valid Spotify App Client ID (32-character alphanumeric ID from Spotify Developer Dashboard)."
            )
            return null
        }

        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        val state = generateCodeVerifier().take(24)

        synchronized(lock) {
            prefs?.edit()
                ?.putString(KEY_PENDING_VERIFIER, verifier)
                ?.putString(KEY_PENDING_STATE, state)
                ?.putString(KEY_PENDING_CLIENT_ID, cleanId)
                ?.apply()
        }

        val url = "https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", cleanId)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("state", state)
            .addQueryParameter("scope", SCOPES)
            .build()

        return Intent(Intent.ACTION_VIEW, Uri.parse(url.toString()))
    }

    suspend fun handleCallbackUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val msg = if (error.equals("access_denied", ignoreCase = true)) {
                "Spotify authorization was cancelled."
            } else {
                "Spotify authorization failed ($error)."
            }
            _authState.value = _authState.value.copy(lastError = msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val code = uri.getQueryParameter("code").orEmpty()
        val returnedState = uri.getQueryParameter("state").orEmpty()
        if (code.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing Spotify authorization code"))
        }

        val (verifier, expectedState, clientId) = synchronized(lock) {
            val sp = prefs
            Triple(
                sp?.getString(KEY_PENDING_VERIFIER, "").orEmpty(),
                sp?.getString(KEY_PENDING_STATE, "").orEmpty(),
                sp?.getString(KEY_PENDING_CLIENT_ID, "").orEmpty()
            )
        }

        if (verifier.isBlank() || clientId.isBlank() || returnedState != expectedState) {
            val msg = "Invalid or expired Spotify OAuth state. Please try connecting again."
            _authState.value = _authState.value.copy(lastError = msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()

            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()

            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = "Spotify token exchange failed (${resp.code})"
                    _authState.value = _authState.value.copy(lastError = msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val json = JSONObject(raw)
                val access = json.getString("access_token")
                val refresh = json.optString("refresh_token", "")
                val expiresInSec = json.optLong("expires_in", 3600L)
                val expiresAt = System.currentTimeMillis() + expiresInSec * 1000L

                val profileName = fetchProfileName(access).ifBlank { "Spotify Account" }
                synchronized(lock) {
                    prefs?.edit()
                        ?.putString(KEY_ACCESS_TOKEN, encryptSecret(access))
                        ?.putString(KEY_REFRESH_TOKEN, encryptSecret(refresh))
                        ?.putLong(KEY_EXPIRES_AT, expiresAt)
                        ?.putString(KEY_DISPLAY_NAME, profileName)
                        ?.putString(KEY_CLIENT_ID, clientId)
                        ?.remove(KEY_PENDING_VERIFIER)
                        ?.remove(KEY_PENDING_STATE)
                        ?.remove(KEY_PENDING_CLIENT_ID)
                        ?.apply()
                    SettingsRepository.setSpotifyClientId(clientId)
                    publishStateLocked(clearError = true)
                }
                Result.success(profileName)
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Spotify token exchange failed"
            _authState.value = _authState.value.copy(lastError = msg)
            Result.failure(e)
        }
    }

    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val (access, refresh, expiresAt, clientId) = synchronized(lock) {
            val sp = prefs ?: return@withContext null
            Quad(
                decryptSecret(sp.getString(KEY_ACCESS_TOKEN, "").orEmpty()),
                decryptSecret(sp.getString(KEY_REFRESH_TOKEN, "").orEmpty()),
                sp.getLong(KEY_EXPIRES_AT, 0L),
                sp.getString(KEY_CLIENT_ID, "").orEmpty()
            )
        }
        if (access.isBlank()) return@withContext null
        if (System.currentTimeMillis() < expiresAt - 45_000L) {
            return@withContext access
        }
        if (refresh.isBlank() || clientId.isBlank()) {
            disconnect()
            return@withContext null
        }

        return@withContext try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()
            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    disconnect()
                    return@withContext null
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val newAccess = json.getString("access_token")
                val newRefresh = json.optString("refresh_token", refresh)
                val newExpiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L
                synchronized(lock) {
                    prefs?.edit()
                        ?.putString(KEY_ACCESS_TOKEN, encryptSecret(newAccess))
                        ?.putString(KEY_REFRESH_TOKEN, encryptSecret(newRefresh))
                        ?.putLong(KEY_EXPIRES_AT, newExpiresAt)
                        ?.apply()
                    publishStateLocked(clearError = true)
                }
                newAccess
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun syncRecentlyPlayedToSoundCapsule(): Result<Int> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken()
            ?: return@withContext Result.failure(IllegalStateException("Connect your Spotify account first."))
        try {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/player/recently-played?limit=50")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Spotify history request failed (HTTP ${resp.code})")
                    )
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val items = root.optJSONArray("items") ?: return@withContext Result.success(0)
                val events = buildList {
                    for (i in 0 until items.length()) {
                        val entry = items.optJSONObject(i) ?: continue
                        val track = entry.optJSONObject("track") ?: continue
                        val playedAt = entry.optString("played_at", "")
                        val tsMs = runCatching { Instant.parse(playedAt).toEpochMilli() }
                            .getOrDefault(System.currentTimeMillis())
                        val trackId = track.optString("id", "")
                        val title = track.optString("name", "").trim()
                        if (title.isBlank()) continue
                        val artistsArr = track.optJSONArray("artists")
                        val artist = buildList {
                            if (artistsArr != null) {
                                for (j in 0 until artistsArr.length()) {
                                    artistsArr.optJSONObject(j)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                                }
                            }
                        }.joinToString(", ").ifBlank { "Unknown Artist" }
                        val albumObj = track.optJSONObject("album")
                        val albumName = albumObj?.optString("name", "").orEmpty()
                        val artUrl = albumObj?.optJSONArray("images")?.optJSONObject(0)?.optString("url", "").orEmpty()
                        val durationMs = track.optLong("duration_ms", 0L)
                        add(
                            ListeningEvent(
                                id = "spotify_${trackId}_$tsMs",
                                videoId = "spotify_$trackId",
                                title = title,
                                artist = artist,
                                album = albumName,
                                thumbnailUrl = artUrl,
                                listenedMs = durationMs.takeIf { it > 0L } ?: 180_000L,
                                timestampMs = tsMs,
                                source = ListeningSource.SPOTIFY_SYNCED
                            )
                        )
                    }
                }
                val added = SoundCapsuleRepository.mergeSpotifyHistory(events)
                Result.success(added)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearError() {
        _authState.value = _authState.value.copy(lastError = null)
    }

    fun disconnect() {
        synchronized(lock) {
            prefs?.edit()
                ?.remove(KEY_ACCESS_TOKEN)
                ?.remove(KEY_REFRESH_TOKEN)
                ?.remove(KEY_EXPIRES_AT)
                ?.remove(KEY_DISPLAY_NAME)
                ?.remove(KEY_PENDING_VERIFIER)
                ?.remove(KEY_PENDING_STATE)
                ?.remove(KEY_PENDING_CLIENT_ID)
                ?.apply()
            publishStateLocked(clearError = true)
        }
    }

    private fun fetchProfileName(accessToken: String): String {
        return try {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                JSONObject(resp.body?.string().orEmpty()).optString("display_name", "").trim()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun publishStateLocked(clearError: Boolean = false) {
        val sp = prefs ?: return
        val hasToken = decryptSecret(sp.getString(KEY_ACCESS_TOKEN, "").orEmpty()).isNotBlank()
        val displayName = sp.getString(KEY_DISPLAY_NAME, "").orEmpty()
        val savedClientId = sp.getString(KEY_CLIENT_ID, "").orEmpty()
        _authState.value = SpotifyAuthState(
            isConnected = hasToken,
            displayName = displayName,
            hasClientId = savedClientId.isNotBlank() || SettingsRepository.settings.value.spotifyClientId.isNotBlank(),
            lastError = if (clearError) null else _authState.value.lastError
        )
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
        val key = getOrCreateAesKey() ?: return plainText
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
            plainText
        }
    }

    private fun decryptSecret(stored: String): String {
        if (stored.isBlank()) return ""
        if (!stored.startsWith(ENC_PREFIX)) return stored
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

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
