package data.auth

internal actual object PlatformOAuthProvider {
    actual val isAppleSignInSupported: Boolean = false
    actual val isGoogleSignInSupported: Boolean = false

    actual suspend fun requestGoogleIdToken(webClientId: String): Result<String> =
        Result.failure(IllegalStateException("Use Email sign-in on Desktop."))

    actual suspend fun requestAppleIdToken(): Result<AppleSignInCredential> =
        Result.failure(IllegalStateException("Sign in with Apple is available on iOS devices."))
}
