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
    val returnSecureToken: Boolean = true,
)

@Serializable
internal data class FirebaseSignUpWithPasswordRequestDto(
    val email: String,
    val password: String,
    val returnSecureToken: Boolean = true,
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
    val requestUri: String = "http://localhost",
    val returnSecureToken: Boolean = true,
    val returnIdpCredential: Boolean = true,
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
