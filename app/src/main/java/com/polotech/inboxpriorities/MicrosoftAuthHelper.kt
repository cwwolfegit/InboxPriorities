package com.polotech.inboxpriorities

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

object MicrosoftAuthHelper {
    private const val CLIENT_ID = "6c306dd0-6ac1-4811-8af8-578861b2c5bb"
    private const val REDIRECT_URI = "msauth://com.polotech.inboxpriorities/T0f9SJ%2B5NRYcNFUbDsBC%2Fv0fUEk%3D"
    private const val TOKEN_ENDPOINT = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
    private const val SCOPE = "https://graph.microsoft.com/Mail.Read offline_access"

    private val httpClient = OkHttpClient()
    private val gson = Gson()

    private var currentCodeVerifier: String? = null

    // Generate a cryptographically secure random string for PKCE verifier
    fun generateCodeVerifier(): String {
        val secureRandom = SecureRandom()
        val code = ByteArray(32)
        secureRandom.nextBytes(code)
        val verifier = Base64.encodeToString(code, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        currentCodeVerifier = verifier
        return verifier
    }

    // Hash the verifier with SHA-256 and encode it in Base64 URL-safe format for the challenge
    fun generateCodeChallenge(codeVerifier: String): String {
        val bytes = codeVerifier.toByteArray(Charsets.US_ASCII)
        val messageDigest = MessageDigest.getInstance("SHA-256")
        messageDigest.update(bytes, 0, bytes.size)
        val digest = messageDigest.digest()
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    // Build the full authorization URL for Microsoft Entra ID
    fun createAuthorizationUrl(codeChallenge: String): String {
        val tenant = "common"
        return "https://login.microsoftonline.com/$tenant/oauth2/v2.0/authorize?" +
                "client_id=$CLIENT_ID" +
                "&response_type=code" +
                "&redirect_uri=${URLEncoder.encode(REDIRECT_URI, "UTF-8")}" +
                "&response_mode=query" +
                "&scope=${URLEncoder.encode(SCOPE, "UTF-8")}" +
                "&code_challenge=$codeChallenge" +
                "&code_challenge_method=S256"
    }

    // Convenience method to initiate the Chrome Custom Tabs login flow
    fun startLogin(context: Context) {
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(codeVerifier = verifier)

        // Save the verifier so the token exchange step can retrieve it
        val prefs = context.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
        prefs.edit().putString("code_verifier", verifier).apply()

        val authUrlString = createAuthorizationUrl(codeChallenge = challenge)

        val uri = Uri.parse(authUrlString)
        val customTabsIntent = CustomTabsIntent.Builder().build()
        customTabsIntent.launchUrl(context, uri)
    }

    // Retrieve the active verifier needed during the token exchange step
    fun getSavedVerifier(): String? = currentCodeVerifier

    // Silently refresh Outlook access token using stored offline_access refresh token
    suspend fun refreshTokenSilently(context: Context, emailAddress: String = "OUTLOOK"): String? =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
            val refreshToken = prefs.getString("microsoft_refresh_token", null)
            if (refreshToken.isNullOrBlank()) {
                Log.d("OAuth", "No microsoft_refresh_token stored for silent Outlook refresh")
                DiagnosticLogger.record(
                    account = emailAddress,
                    operation = "refreshTokenSilently",
                    errorType = "MISSING_REFRESH_TOKEN",
                    message = "No microsoft_refresh_token found in AuthPrefs (likely signed in prior to build 44)"
                )
                return@withContext null
            }

            try {
                val requestBody = FormBody.Builder()
                    .add("client_id", CLIENT_ID)
                    .add("scope", SCOPE)
                    .add("refresh_token", refreshToken)
                    .add("grant_type", "refresh_token")
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(requestBody)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorBody = response.body?.string().orEmpty()
                        Log.w("OAuth", "Silent Outlook refresh failed (${response.code}): $errorBody")
                        DiagnosticLogger.record(
                            account = emailAddress,
                            operation = "refreshTokenSilently",
                            errorType = "HTTP_${response.code}",
                            message = "Microsoft token refresh rejected (${response.code}): ${errorBody.take(300)}"
                        )
                        return@withContext null
                    }

                    val responseString = response.body?.string() ?: return@withContext null
                    val jsonObject = gson.fromJson(responseString, JsonObject::class.java)
                    val newAccessToken = jsonObject.get("access_token")?.asString
                    val rotatedRefreshToken = jsonObject.get("refresh_token")?.asString

                    if (!newAccessToken.isNullOrBlank()) {
                        prefs.edit().apply {
                            putString("microsoft_access_token", newAccessToken)
                            if (!rotatedRefreshToken.isNullOrBlank()) {
                                putString("microsoft_refresh_token", rotatedRefreshToken)
                            }
                            apply()
                        }
                        Log.d("OAuth", "Successfully refreshed microsoft_access_token silently")
                        DiagnosticLogger.record(
                            account = emailAddress,
                            operation = "refreshTokenSilently",
                            errorType = "INFO",
                            message = "Silent Outlook refresh succeeded (rotatedRefreshToken=${!rotatedRefreshToken.isNullOrBlank()})"
                        )
                    } else {
                        DiagnosticLogger.record(
                            account = emailAddress,
                            operation = "refreshTokenSilently",
                            errorType = "EMPTY_ACCESS_TOKEN",
                            message = "Microsoft returned HTTP 200 but access_token was blank"
                        )
                    }

                    newAccessToken
                }
            } catch (e: Exception) {
                Log.e("OAuth", "Exception during silent Outlook token refresh", e)
                DiagnosticLogger.record(
                    account = emailAddress,
                    operation = "refreshTokenSilently",
                    errorType = DiagnosticLogger.formatErrorType(e),
                    message = e.localizedMessage ?: e.toString()
                )
                null
            }
        }
}