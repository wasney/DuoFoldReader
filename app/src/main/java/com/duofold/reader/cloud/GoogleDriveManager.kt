package com.duofold.reader.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long = 0L,
    val modifiedTime: String = "",
    val iconLink: String? = null
) {
    val isFolder: Boolean
        get() = mimeType == "application/vnd.google-apps.folder"
}

@Serializable
private data class DriveListResponse(
    val files: List<DriveRawFile> = emptyList()
)

@Serializable
private data class DriveRawFile(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val size: String? = null,
    val modifiedTime: String = ""
)

@Serializable
private data class TokenResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expires_in: Long? = null,
    val error: String? = null,
    val error_description: String? = null
)

@Serializable
private data class UserInfoResponse(
    val email: String? = null,
    val name: String? = null
)

data class DriveAuthState(
    val isSignedIn: Boolean = false,
    val userEmail: String? = null,
    val userName: String? = null,
    val clientId: String = "",
    val error: String? = null
)

/**
 * Google Drive OAuth 2.0 PKCE + REST API v3 client.
 * Supports browsing folders, searching EPUB/CBZ/CBR/PDF files, and downloading into the local library.
 */
class GoogleDriveManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("duofold_drive_auth", Context.MODE_PRIVATE)
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    private val _authState = MutableStateFlow(loadInitialAuthState())
    val authState: StateFlow<DriveAuthState> = _authState.asStateFlow()

    private fun loadInitialAuthState(): DriveAuthState {
        val token = prefs.getString("access_token", null)
        val email = prefs.getString("user_email", null)
        val name = prefs.getString("user_name", null)
        val clientId = prefs.getString("oauth_client_id", "") ?: ""
        return DriveAuthState(
            isSignedIn = !token.isNullOrBlank(),
            userEmail = email,
            userName = name,
            clientId = clientId
        )
    }

    fun saveClientId(clientId: String) {
        val trimmed = clientId.trim()
        prefs.edit().putString("oauth_client_id", trimmed).apply()
        _authState.value = _authState.value.copy(clientId = trimmed, error = null)
    }

    fun signInWithPkce(clientId: String) {
        val cleanId = clientId.trim()
        if (cleanId.isEmpty()) {
            _authState.value = _authState.value.copy(
                error = "Enter your Google Cloud OAuth Client ID (Android/Installed app) first."
            )
            return
        }
        saveClientId(cleanId)

        val verifierBytes = ByteArray(32)
        SecureRandom().nextBytes(verifierBytes)
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        prefs.edit().putString("pkce_verifier", codeVerifier).apply()

        val redirectUri = "com.duofold.reader:/oauth2redirect"
        val authUrl = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", cleanId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "https://www.googleapis.com/auth/drive.readonly email profile")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .build()

        val customTabs = CustomTabsIntent.Builder().build()
        customTabs.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        customTabs.launchUrl(context, authUrl)
    }

    suspend fun handleAuthRedirect(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (uri.scheme != "com.duofold.reader") return@withContext false
        val code = uri.getQueryParameter("code")
        val error = uri.getQueryParameter("error")
        if (error != null) {
            _authState.value = _authState.value.copy(error = "Sign-in cancelled or failed: $error")
            return@withContext true
        }
        if (code.isNullOrBlank()) return@withContext false

        val verifier = prefs.getString("pkce_verifier", null) ?: return@withContext false
        val clientId = prefs.getString("oauth_client_id", null) ?: return@withContext false

        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", "com.duofold.reader:/oauth2redirect")
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(body)
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<TokenResponse>(raw)
                val accessToken = parsed.access_token
                if (!accessToken.isNullOrBlank()) {
                    prefs.edit()
                        .putString("access_token", accessToken)
                        .putString("refresh_token", parsed.refresh_token)
                        .apply()
                    fetchUserProfile(accessToken)
                } else {
                    _authState.value = _authState.value.copy(
                        error = parsed.error_description ?: parsed.error ?: "Failed to exchange OAuth token"
                    )
                }
            }
        }.onFailure {
            _authState.value = _authState.value.copy(error = it.localizedMessage)
        }
        true
    }

    suspend fun setManualAccessToken(token: String) = withContext(Dispatchers.IO) {
        val clean = token.trim()
        if (clean.isEmpty()) return@withContext
        prefs.edit().putString("access_token", clean).apply()
        fetchUserProfile(clean)
    }

    private fun fetchUserProfile(accessToken: String) {
        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v2/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val info = json.decodeFromString<UserInfoResponse>(resp.body?.string().orEmpty())
                    prefs.edit()
                        .putString("user_email", info.email)
                        .putString("user_name", info.name)
                        .apply()
                    _authState.value = _authState.value.copy(
                        isSignedIn = true,
                        userEmail = info.email,
                        userName = info.name,
                        error = null
                    )
                } else {
                    _authState.value = _authState.value.copy(
                        isSignedIn = true,
                        userEmail = "Google Drive Connected",
                        error = null
                    )
                }
            }
        }.onFailure {
            _authState.value = _authState.value.copy(
                isSignedIn = true,
                userEmail = "Google Drive Connected",
                error = null
            )
        }
    }

    fun signOut() {
        prefs.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("user_email")
            .remove("user_name")
            .apply()
        _authState.value = _authState.value.copy(
            isSignedIn = false,
            userEmail = null,
            userName = null,
            error = null
        )
    }

    suspend fun listBookFiles(
        folderId: String = "root",
        searchQuery: String = ""
    ): Result<List<DriveFileItem>> = withContext(Dispatchers.IO) {
        val token = prefs.getString("access_token", null)
            ?: return@withContext Result.failure(IllegalStateException("Not signed in to Google Drive"))

        val q = if (searchQuery.isNotBlank()) {
            val escaped = searchQuery.replace("'", "\\'")
            "trashed = false and name contains '$escaped' and (" +
                "mimeType = 'application/vnd.google-apps.folder' or " +
                "name contains '.epub' or name contains '.cbz' or name contains '.cbr' or name contains '.pdf')"
        } else {
            "'$folderId' in parents and trashed = false and (" +
                "mimeType = 'application/vnd.google-apps.folder' or " +
                "name contains '.epub' or name contains '.cbz' or name contains '.cbr' or name contains '.pdf')"
        }

        val url = Uri.parse("https://www.googleapis.com/drive/v3/files").buildUpon()
            .appendQueryParameter("q", q)
            .appendQueryParameter("fields", "files(id,name,mimeType,size,modifiedTime)")
            .appendQueryParameter("orderBy", "folder,name")
            .appendQueryParameter("pageSize", "100")
            .build()
            .toString()

        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    signOut()
                    throw IllegalStateException("Session expired. Please sign in to Google Drive again.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Drive API error (${resp.code})")
                }
                val parsed = json.decodeFromString<DriveListResponse>(resp.body?.string().orEmpty())
                parsed.files.map {
                    DriveFileItem(
                        id = it.id,
                        name = it.name,
                        mimeType = it.mimeType,
                        size = it.size?.toLongOrNull() ?: 0L,
                        modifiedTime = it.modifiedTime
                    )
                }
            }
        }
    }

    suspend fun downloadFile(
        fileId: String,
        destinationFile: File,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        val token = prefs.getString("access_token", null)
            ?: return@withContext Result.failure(IllegalStateException("Not signed in to Google Drive"))

        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $token")
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Failed to download file (${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("Empty response body")
                val total = body.contentLength()
                destinationFile.parentFile?.mkdirs()

                body.byteStream().use { input ->
                    destinationFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) {
                                onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                onProgress(1f)
                destinationFile
            }
        }
    }
}
