package data.auth

internal data class AppleSignInCredential(
    val idToken: String,
    val rawNonce: String,
)

internal expect object PlatformOAuthProvider {
    val isAppleSignInSupported: Boolean
    val isGoogleSignInSupported: Boolean
    suspend fun requestGoogleIdToken(webClientId: String): Result<String>
    suspend fun requestAppleIdToken(): Result<AppleSignInCredential>
}
