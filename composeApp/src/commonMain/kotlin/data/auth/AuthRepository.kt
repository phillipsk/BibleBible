package data.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.analytics.AnalyticsTracker
import data.config.CloudSessionManager
import data.diagnostics.DebugLog
import data.httpClientCloudGateway
import data.httpClientFirebaseAuth
import email.kevinphillips.biblebible.DebugBuildFlag
import email.kevinphillips.biblebible.getPlatformName
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal object AuthRepository {
    private var restClient: FirebaseAuthRestClient? = null
    private var tokenStore: SecureTokenStore = SecureTokenStore()
    private var gatewayHttpClient: HttpClient? = null

    var authState: AuthState by mutableStateOf(AuthState.SignedOut)
        private set

    var debugAuthBypassEnabled: Boolean by mutableStateOf(false)
        private set

    val currentUser: AuthUser?
        get() = (authState as? AuthState.SignedIn)?.user

    val isSignedIn: Boolean
        get() = currentUser != null

    fun enableDebugBypass() {
        if (!DebugBuildFlag.isDebug) return
        debugAuthBypassEnabled = true
        authState = AuthState.SignedOut
        DebugLog.d("Auth", "debug_bypass_enabled")
    }

    fun disableDebugBypass() {
        debugAuthBypassEnabled = false
    }

    private fun getRestClient(): FirebaseAuthRestClient {
        restClient?.let { return it }
        val client = gatewayHttpClient ?: httpClientFirebaseAuth
        return FirebaseAuthRestClient(client) {
            CloudSessionManager.authConfig?.firebaseApiKey.orEmpty()
        }.also { restClient = it }
    }

    private suspend fun ensureAuthConfigLoaded() {
        val existing = CloudSessionManager.authConfig
        if (existing == null || existing.firebaseApiKey.isBlank()) {
            runCatching {
                CloudSessionManager.initializeStartupConfig(gatewayHttpClient ?: httpClientCloudGateway)
            }
        }
    }

    internal fun configureForTesting(
        client: FirebaseAuthRestClient,
        store: SecureTokenStore,
        httpClient: HttpClient? = null,
    ) {
        restClient = client
        tokenStore = store
        gatewayHttpClient = httpClient
    }

    internal fun resetForTesting() {
        restClient = null
        gatewayHttpClient = null
        debugAuthBypassEnabled = false
        authState = AuthState.SignedOut
    }

    fun clearError() {
        if (authState is AuthState.Error) {
            authState = AuthState.SignedOut
        }
    }

    suspend fun restoreSession() {
        if (!CloudSessionManager.isGatewayConfigured) return
        val storedRefresh = runCatching { tokenStore.getRefreshToken() }.getOrNull() ?: return
        DebugLog.d("Auth", "restore_start")
        authState = AuthState.Loading
        try {
            ensureAuthConfigLoaded()
            val refreshed = getRestClient().refreshIdToken(storedRefresh)
            if (refreshed.idToken.isNotBlank()) {
                if (refreshed.refreshToken.isNotBlank() && refreshed.refreshToken != storedRefresh) {
                    tokenStore.saveRefreshToken(refreshed.refreshToken)
                }
                exchangeAndApplySession(refreshed.idToken)
                DebugLog.d(
                    "Auth",
                    "restore_ok",
                    "uid" to DebugLog.redactUid(currentUser?.uid),
                    "providers" to currentUser?.providers?.joinToString(",").orEmpty(),
                )
            } else {
                DebugLog.w("Auth", "restore_failed", "reason" to "blank_id_token")
                signOut()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.w("Auth session restore failed: ${e.message}", tag = "AuthRepository")
            DebugLog.w("Auth", "restore_failed", "reason" to (e.message ?: e::class.simpleName))
            signOut()
        }
    }

    suspend fun signUpWithEmail(email: String, password: String, displayName: String = "") {
        AnalyticsTracker.track("auth_sign_up_started", "auth", mapOf("provider" to "email"))
        DebugLog.d("Auth", "sign_up_start", "provider" to "email", "email" to DebugLog.redactEmail(email))
        authState = AuthState.Loading
        try {
            ensureAuthConfigLoaded()
            val resp = getRestClient().signUpWithEmailPassword(email, password, displayName)
            exchangeAndApplySession(resp.idToken)
            if (resp.refreshToken.isNotBlank()) {
                tokenStore.saveRefreshToken(resp.refreshToken)
            }
            DebugLog.d("Auth", "sign_in_ok", "provider" to "email", "mode" to "signup", "uid" to DebugLog.redactUid(currentUser?.uid))
            AnalyticsTracker.track("auth_sign_in_succeeded", "auth", mapOf("provider" to "email"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Account creation failed."
            DebugLog.w("Auth", "sign_in_error", "provider" to "email", "mode" to "signup", "error" to msg.take(120))
            AnalyticsTracker.track(
                "auth_sign_in_failed",
                "auth",
                mapOf("provider" to "email", "mode" to "signup", "reason" to msg.take(120)),
            )
            authState = AuthState.Error(msg)
        }
    }

    suspend fun signInWithEmail(email: String, password: String) {
        AnalyticsTracker.track("auth_sign_in_started", "auth", mapOf("provider" to "email"))
        DebugLog.d("Auth", "sign_in_start", "provider" to "email", "email" to DebugLog.redactEmail(email))
        authState = AuthState.Loading
        try {
            ensureAuthConfigLoaded()
            val resp = getRestClient().signInWithEmailPassword(email, password)
            exchangeAndApplySession(resp.idToken)
            if (resp.refreshToken.isNotBlank()) {
                tokenStore.saveRefreshToken(resp.refreshToken)
            }
            DebugLog.d("Auth", "sign_in_ok", "provider" to "email", "uid" to DebugLog.redactUid(currentUser?.uid))
            AnalyticsTracker.track("auth_sign_in_succeeded", "auth", mapOf("provider" to "email"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Email sign-in failed."
            DebugLog.w("Auth", "sign_in_error", "provider" to "email", "error" to msg.take(120))
            AnalyticsTracker.track(
                "auth_sign_in_failed",
                "auth",
                mapOf("provider" to "email", "mode" to "signin", "reason" to msg.take(120)),
            )
            authState = AuthState.Error(msg)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> = try {
        ensureAuthConfigLoaded()
        getRestClient().sendPasswordResetEmail(email)
        DebugLog.d("Auth", "password_reset_sent", "email" to DebugLog.redactEmail(email))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DebugLog.w("Auth", "password_reset_error", "error" to (e.message ?: e::class.simpleName))
        Result.failure(e)
    }

    suspend fun signInWithGoogle(googleIdToken: String) {
        AnalyticsTracker.track("auth_sign_in_started", "auth", mapOf("provider" to "google"))
        DebugLog.d("Auth", "sign_in_start", "provider" to "google")
        authState = AuthState.Loading
        try {
            ensureAuthConfigLoaded()
            val resp = getRestClient().signInWithGoogleIdToken(googleIdToken)
            exchangeAndApplySession(resp.idToken)
            if (resp.refreshToken.isNotBlank()) {
                tokenStore.saveRefreshToken(resp.refreshToken)
            }
            DebugLog.d("Auth", "sign_in_ok", "provider" to "google", "uid" to DebugLog.redactUid(currentUser?.uid))
            AnalyticsTracker.track("auth_sign_in_succeeded", "auth", mapOf("provider" to "google"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Google sign-in failed."
            DebugLog.w("Auth", "sign_in_error", "provider" to "google", "error" to msg.take(120))
            AnalyticsTracker.track(
                "auth_sign_in_failed",
                "auth",
                mapOf("provider" to "google", "reason" to msg.take(120)),
            )
            authState = AuthState.Error(msg)
        }
    }

    suspend fun signInWithApple(appleIdToken: String, rawNonce: String? = null) {
        AnalyticsTracker.track("auth_sign_in_started", "auth", mapOf("provider" to "apple"))
        DebugLog.d("Auth", "sign_in_start", "provider" to "apple")
        authState = AuthState.Loading
        try {
            ensureAuthConfigLoaded()
            val resp = getRestClient().signInWithAppleIdToken(appleIdToken, rawNonce)
            exchangeAndApplySession(resp.idToken)
            if (resp.refreshToken.isNotBlank()) {
                tokenStore.saveRefreshToken(resp.refreshToken)
            }
            DebugLog.d("Auth", "sign_in_ok", "provider" to "apple", "uid" to DebugLog.redactUid(currentUser?.uid))
            AnalyticsTracker.track("auth_sign_in_succeeded", "auth", mapOf("provider" to "apple"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Sign in with Apple failed."
            DebugLog.w("Auth", "sign_in_error", "provider" to "apple", "error" to msg.take(120))
            AnalyticsTracker.track(
                "auth_sign_in_failed",
                "auth",
                mapOf("provider" to "apple", "reason" to msg.take(120)),
            )
            authState = AuthState.Error(msg)
        }
    }

    internal suspend fun exchangeAndApplySession(firebaseIdToken: String) {
        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.authSessionPath()}"
        val http = gatewayHttpClient ?: httpClientCloudGateway
        val response = withContext(Dispatchers.IO) {
            http.post {
                expectSuccess = false
                url(endpoint)
                headers.remove(HttpHeaders.Authorization)
                header(HttpHeaders.Authorization, "Bearer $firebaseIdToken")
                header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                contentType(ContentType.Application.Json)
                setBody(
                    GatewayAuthSessionRequestDto(
                        platform = getPlatformName(),
                        idToken = firebaseIdToken,
                    )
                )
            }
        }
        if (!response.status.isSuccess()) {
            val errDetail = runCatching { response.body<GatewayAuthErrorDto>() }.getOrNull()
                ?.error
                ?.takeIf { it.isNotBlank() }
            val detailSuffix = errDetail?.let { ": $it" }.orEmpty()
            throw FirebaseAuthException(
                "Gateway session exchange failed (HTTP ${response.status.value})$detailSuffix",
                errDetail,
            )
        }
        val sessionDto = response.body<GatewayAuthSessionResponseDto>()
        if (sessionDto.sessionToken.isNotBlank()) {
            CloudSessionManager.applyUserSessionToken(sessionDto.sessionToken)
        }
        debugAuthBypassEnabled = false
        authState = AuthState.SignedIn(
            AuthUser(
                uid = sessionDto.user.uid,
                email = sessionDto.user.email,
                displayName = sessionDto.user.displayName,
                photoUrl = sessionDto.user.photoUrl,
                providers = sessionDto.user.providers,
            )
        )
    }

    suspend fun signOut() {
        val prevUid = currentUser?.uid
        runCatching { tokenStore.clearRefreshToken() }
        debugAuthBypassEnabled = false
        CloudSessionManager.clearUserSessionToAnonymous()
        authState = AuthState.SignedOut
        DebugLog.d("Auth", "sign_out", "prevUid" to DebugLog.redactUid(prevUid))
        runCatching { CloudSessionManager.refreshSessionToken() }
        AnalyticsTracker.track("auth_signed_out", "auth")
    }

    suspend fun deleteAccount(): Result<Unit> {
        val token = CloudSessionManager.sessionToken
        if (token.isBlank()) {
            return Result.failure(IllegalStateException("Sign in before deleting your account."))
        }
        val targetUid = currentUser?.uid
        return try {
            val baseUrl = CloudSessionManager.configuredGatewayUrl
            val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
            val endpoint = "$prefix${ProtectedEndpoints.meProfilePath()}"
            val http = gatewayHttpClient ?: httpClientCloudGateway
            val response = withContext(Dispatchers.IO) {
                http.delete {
                    expectSuccess = false
                    url(endpoint)
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                }
            }
            if (!response.status.isSuccess() && response.status.value != 204) {
                DebugLog.w("Auth", "delete_account_error", "http" to response.status.value)
                return Result.failure(IllegalStateException("Account deletion failed (HTTP ${response.status.value})."))
            }
            DebugLog.d("Auth", "delete_account_ok", "uid" to DebugLog.redactUid(targetUid))
            AnalyticsTracker.track("auth_account_deleted", "auth")
            signOut()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.w("Auth", "delete_account_error", "error" to (e.message ?: e::class.simpleName))
            Result.failure(e)
        }
    }
}
