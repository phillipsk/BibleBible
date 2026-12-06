package data.auth

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.native.concurrent.ThreadLocal

@ThreadLocal
internal object IosOAuthBridgeRegistry {
    var appleSignInHandler: (((idToken: String?, rawNonce: String?, error: String?) -> Unit) -> Unit)? = null
    var googleSignInHandler: ((clientId: String, onResult: (idToken: String?, error: String?) -> Unit) -> Unit)? = null
}

internal actual object PlatformOAuthProvider {
    actual val isAppleSignInSupported: Boolean = true
    actual val isGoogleSignInSupported: Boolean = true

    actual suspend fun requestGoogleIdToken(webClientId: String): Result<String> {
        val handler = IosOAuthBridgeRegistry.googleSignInHandler
            ?: return Result.failure(
                IllegalStateException(
                    "Google Sign-In on iOS requires GOOGLE_IOS_CLIENT_ID and ASWebAuthenticationSession PKCE config. Use Sign in with Apple or Email sign-in."
                )
            )
        if (webClientId.isBlank()) {
            return Result.failure(IllegalStateException("GOOGLE_IOS_CLIENT_ID is not configured on the backend yet."))
        }
        return suspendCancellableCoroutine { cont ->
            handler(webClientId) { token, error ->
                if (!cont.isActive) return@handler
                if (!token.isNullOrBlank()) {
                    cont.resume(Result.success(token))
                } else {
                    cont.resume(Result.failure(IllegalStateException(error ?: "Google Sign-In cancelled.")))
                }
            }
        }
    }

    actual suspend fun requestAppleIdToken(): Result<AppleSignInCredential> {
        val handler = IosOAuthBridgeRegistry.appleSignInHandler
            ?: return Result.failure(IllegalStateException("Apple Sign-In bridge is not registered."))
        return suspendCancellableCoroutine { cont ->
            handler { idToken, rawNonce, error ->
                if (!cont.isActive) return@handler
                if (!idToken.isNullOrBlank() && !rawNonce.isNullOrBlank()) {
                    cont.resume(Result.success(AppleSignInCredential(idToken = idToken, rawNonce = rawNonce)))
                } else {
                    cont.resume(Result.failure(IllegalStateException(error ?: "Sign in with Apple cancelled.")))
                }
            }
        }
    }
}
