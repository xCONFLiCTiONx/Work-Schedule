package com.xconflictionx.workschelule.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import com.xconflictionx.workschelule.data.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

object SpotifyPlaybackManager {
    private const val TAG = "SpotifyPlaybackManager"
    const val SPOTIFY_PACKAGE = "com.spotify.music"
    const val REDIRECT_URI = "workschedule://spotify-callback"
    private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
    private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
    private const val API_BASE = "https://api.spotify.com/v1"
    private const val SCOPES = "user-modify-playback-state user-read-playback-state user-read-private"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun isSpotifyInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SPOTIFY_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    suspend fun createAuthIntent(prefs: PreferencesManager, clientId: String): Intent {
        val trimmedId = clientId.trim()
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        prefs.setSpotifyClientId(trimmedId)
        prefs.setSpotifyPkceVerifier(verifier)

        val uri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", trimmedId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .build()

        return Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun handleAuthCallback(uri: Uri, prefs: PreferencesManager): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val error = uri.getQueryParameter("error")
                if (!error.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException("Spotify login cancelled or failed: $error"))
                }
                val code = uri.getQueryParameter("code")
                    ?: return@withContext Result.failure(IllegalStateException("Missing authorization code from Spotify"))

                val clientId = prefs.spotifyClientIdFlow.first().trim()
                val verifier = prefs.spotifyPkceVerifierFlow.first()
                if (clientId.isBlank() || verifier.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException("Spotify login session expired. Please try again."))
                }

                val formBody = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("redirect_uri", REDIRECT_URI)
                    .add("code_verifier", verifier)
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(formBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Spotify token exchange failed (HTTP ${response.code})")
                        )
                    }
                    val json = JSONObject(bodyStr)
                    val accessToken = json.getString("access_token")
                    val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
                    val expiresIn = json.optLong("expires_in", 3600L)
                    val expiresAt = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L

                    val displayName = fetchUserDisplayName(accessToken) ?: "Spotify Account"
                    prefs.saveSpotifyTokens(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = expiresAt,
                        userName = displayName
                    )
                    Result.success(displayName)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Spotify auth callback error", e)
                Result.failure(e)
            }
        }

    /**
     * Local-first smart Spotify resume:
     * 1. Sends targeted MEDIA_PLAY to the installed Spotify app in the background (no UI opened, works offline with downloaded songs).
     * 2. If not playing after 5s and Spotify Web API is connected, calls PUT /v1/me/player/play and waits up to 5s.
     * 3. Returns true if audio playback actually started, false so the caller can fall back to the alarm tone.
     */
    suspend fun resumePlaybackLocalFirst(context: Context, prefs: PreferencesManager): Boolean =
        withContext(Dispatchers.IO) {
            val audioManager = context.getSystemService(AudioManager::class.java)
            if (audioManager.isMusicActive) {
                Log.i(TAG, "Music is already active")
                return@withContext true
            }

            // Ensure media volume is audible for an alarm (at least 65% of max)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val minAlarmVol = (maxVol * 0.65f).toInt().coerceAtLeast(1)
            if (currentVol < minAlarmVol) {
                runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, minAlarmVol, 0)
                }
            }

            // Step 1: Local-first background resume via targeted media button to Spotify (no app UI opened)
            if (isSpotifyInstalled(context)) {
                Log.i(TAG, "Attempting local-first Spotify resume via media button")
                sendMediaKeyToSpotify(context, audioManager, KeyEvent.KEYCODE_MEDIA_PLAY)
                if (waitForMusicActive(audioManager, timeoutMs = 5000L)) {
                    Log.i(TAG, "Spotify resumed locally (background)")
                    return@withContext true
                }
            }

            // Step 2: Spotify Web API fallback (if logged in)
            val token = getValidAccessToken(prefs)
            if (!token.isNullOrBlank()) {
                Log.i(TAG, "Attempting Spotify Web API resume")
                val apiSuccess = playViaWebApi(token)
                if (apiSuccess && waitForMusicActive(audioManager, timeoutMs = 5000L)) {
                    Log.i(TAG, "Spotify resumed via Web API")
                    return@withContext true
                }
            }

            Log.w(TAG, "Spotify did not start playing; caller should fall back to alarm tone")
            false
        }

    suspend fun pausePlayback(context: Context, prefs: PreferencesManager) =
        withContext(Dispatchers.IO) {
            val audioManager = context.getSystemService(AudioManager::class.java)
            if (isSpotifyInstalled(context)) {
                sendMediaKeyToSpotify(context, audioManager, KeyEvent.KEYCODE_MEDIA_PAUSE)
            } else {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PAUSE)
            }

            val token = getValidAccessToken(prefs)
            if (!token.isNullOrBlank()) {
                runCatching {
                    val req = Request.Builder()
                        .url("$API_BASE/me/player/pause")
                        .header("Authorization", "Bearer $token")
                        .put("".toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().close()
                }
            }
        }

    private fun sendMediaKeyToSpotify(context: Context, audioManager: AudioManager, keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val upEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)

        runCatching {
            val downIntent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(SPOTIFY_PACKAGE)
                putExtra(Intent.EXTRA_KEY_EVENT, downEvent)
            }
            val upIntent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(SPOTIFY_PACKAGE)
                putExtra(Intent.EXTRA_KEY_EVENT, upEvent)
            }
            context.sendBroadcast(downIntent)
            context.sendBroadcast(upIntent)
        }.onFailure { e ->
            Log.w(TAG, "Targeted media broadcast failed", e)
        }

        // Also dispatch through AudioManager so active/last media session receives it
        dispatchMediaKey(audioManager, keyCode)
    }

    private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        runCatching {
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    private suspend fun waitForMusicActive(audioManager: AudioManager, timeoutMs: Long): Boolean {
        val step = 250L
        var elapsed = 0L
        while (elapsed < timeoutMs) {
            if (audioManager.isMusicActive) return true
            delay(step)
            elapsed += step
        }
        return audioManager.isMusicActive
    }

    private suspend fun getValidAccessToken(prefs: PreferencesManager): String? {
        val accessToken = prefs.spotifyAccessTokenFlow.first()
        val expiresAt = prefs.spotifyTokenExpiresAtFlow.first()
        if (!accessToken.isNullOrBlank() && System.currentTimeMillis() < expiresAt) {
            return accessToken
        }

        val refreshToken = prefs.spotifyRefreshTokenFlow.first()
        val clientId = prefs.spotifyClientIdFlow.first().trim()
        if (refreshToken.isNullOrBlank() || clientId.isBlank()) {
            return null
        }

        return try {
            val formBody = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .build()
            val req = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBody)
                .build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return null
                val json = JSONObject(response.body?.string().orEmpty())
                val newAccess = json.getString("access_token")
                val newRefresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
                val expiresIn = json.optLong("expires_in", 3600L)
                val newExpiresAt = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L
                prefs.saveSpotifyTokens(newAccess, newRefresh, newExpiresAt)
                newAccess
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to refresh Spotify access token", e)
            null
        }
    }

    private fun playViaWebApi(token: String): Boolean {
        val emptyJson = "{}".toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$API_BASE/me/player/play")
            .header("Authorization", "Bearer $token")
            .put(emptyJson)
            .build()

        client.newCall(req).execute().use { response ->
            if (response.isSuccessful || response.code == 204) return true
            if (response.code != 404) {
                Log.w(TAG, "Spotify Web API play failed: HTTP ${response.code}")
                return false
            }
        }

        // No active device: find a Smartphone device and target it
        val deviceId = findPhoneDeviceId(token) ?: return false
        val targetedReq = Request.Builder()
            .url("$API_BASE/me/player/play?device_id=$deviceId")
            .header("Authorization", "Bearer $token")
            .put(emptyJson)
            .build()

        return client.newCall(targetedReq).execute().use { response ->
            response.isSuccessful || response.code == 204
        }
    }

    private fun findPhoneDeviceId(token: String): String? {
        val req = Request.Builder()
            .url("$API_BASE/me/player/devices")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        return client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            val devices = json.optJSONArray("devices") ?: return null
            var fallbackId: String? = null
            for (i in 0 until devices.length()) {
                val dev = devices.getJSONObject(i)
                val id = dev.optString("id")
                val type = dev.optString("type")
                if (id.isNotBlank()) {
                    if (type.equals("Smartphone", ignoreCase = true)) return id
                    if (fallbackId == null) fallbackId = id
                }
            }
            fallbackId
        }
    }

    private fun fetchUserDisplayName(token: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("$API_BASE/me")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return null
                val json = JSONObject(response.body?.string().orEmpty())
                json.optString("display_name").takeIf { it.isNotBlank() }
                    ?: json.optString("id").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(64)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
