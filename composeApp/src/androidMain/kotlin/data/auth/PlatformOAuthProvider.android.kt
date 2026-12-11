package data.auth

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal object AndroidOAuthBridgeRegistry {
    var googleIdTokenProvider: ((webClientId: String, onResult: (String?, String?) -> Unit) -> Unit)? = null
}

internal actual object PlatformOAuthProvider {
    actual val isAppleSignInSupported: Boolean = false
    actual val isGoogleSignInSupported: Boolean = true

    actual suspend fun requestGoogleIdToken(webClientId: String): Result<String> {
        val provider = AndroidOAuthBridgeRegistry.googleIdTokenProvider
            ?: return Result.failure(
                IllegalStateException(
                    "Google Sign-In requires Credential Manager OAuth client setup in Android and Cloud Run (GOOGLE_WEB_CLIENT_ID). Email sign-in works now once FIREBASE_API_KEY is set."
                )
            )
        if (webClientId.isBlank()) {
            return Result.failure(
                IllegalStateException("GOOGLE_WEB_CLIENT_ID is not configured on the backend yet.")
            )
        }
        return suspendCancellableCoroutine { cont ->
            provider(webClientId) { token, error ->
                if (!cont.isActive) return@provider
                if (!token.isNullOrBlank()) {
                    cont.resume(Result.success(token))
                } else {
                    cont.resume(Result.failure(IllegalStateException(error ?: "Google Sign-In cancelled.")))
                }
            }
        }
    }

    actual suspend fun requestAppleIdToken(): Result<AppleSignInCredential> =
        Result.failure(IllegalStateException("Sign in with Apple is available on iOS devices."))
}
