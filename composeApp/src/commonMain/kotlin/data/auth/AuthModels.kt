package data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class AuthUser(
    val uid: String,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val providers: List<String> = emptyList(),
)

internal fun userAvatarInitials(user: AuthUser?): String {
    val name = user?.displayName?.trim().orEmpty()
    if (name.isNotEmpty()) {
        val parts = name.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.size >= 2) {
            val first = parts.first().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
            val second = parts.last().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
            if (first != null && second != null) return "$first$second"
        }
        val single = parts.firstOrNull().orEmpty().filter { it.isLetterOrDigit() }
        if (single.length >= 2) return single.take(2).uppercase()
        if (single.length == 1) return single.uppercase()
    }
    val emailLocal = user?.email?.trim()?.substringBefore('@').orEmpty()
    val emailChar = emailLocal.firstOrNull { it.isLetterOrDigit() }
    return emailChar?.uppercaseChar()?.toString() ?: "BB"
}

internal sealed interface AuthState {
    data object SignedOut : AuthState
    data object Loading : AuthState
    data class SignedIn(val user: AuthUser) : AuthState
    data class Error(val message: String, val code: String? = null) : AuthState
}

@Serializable
internal data class FirebaseSignInWithPasswordRequestDto(
    val email: String,
    val password: String,
    val returnSecureToken: Boolean,
)

@Serializable
internal data class FirebaseSignUpWithPasswordRequestDto(
    val email: String,
    val password: String,
    val returnSecureToken: Boolean,
)

@Serializable
internal data class FirebaseUpdateProfileRequestDto(
    val idToken: String,
    val displayName: String,
    val returnSecureToken: Boolean = false,
)

@Serializable
internal data class FirebaseSignInWithIdpRequestDto(
    val postBody: String,
    val requestUri: String,
    val returnSecureToken: Boolean,
    val returnIdpCredential: Boolean,
)

@Serializable
internal data class FirebaseSignInResponseDto(
    val idToken: String = "",
    val refreshToken: String = "",
    val localId: String = "",
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val expiresIn: String? = null,
)

@Serializable
internal data class FirebaseSendOobCodeRequestDto(
    val requestType: String,
    val email: String,
    val continueUrl: String? = null,
    val canHandleCodeInApp: Boolean? = null,
)

@Serializable
internal data class FirebaseRefreshTokenResponseDto(
    @SerialName("id_token") val idToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: String = "",
    @SerialName("user_id") val userId: String = "",
)

@Serializable
internal data class GatewayAuthSessionRequestDto(
    val platform: String = "kmp",
    val idToken: String = "",
)

@Serializable
internal data class GatewayAuthErrorDto(
    val error: String = "",
    val code: String = "",
)

@Serializable
internal data class GatewayUserDto(
    val uid: String,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val providers: List<String> = emptyList(),
    val createdAt: String? = null,
)

@Serializable
internal data class GatewayAuthSessionResponseDto(
    val sessionToken: String = "",
    val tokenExpiresInSeconds: Long = 3600L,
    val user: GatewayUserDto,
)
