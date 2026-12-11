package data.auth

import data.httpClientFirebaseAuth
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

internal class FirebaseAuthException(message: String, val code: String? = null) : Exception(message)

@Serializable
private data class FirebaseErrorResponseDto(
    val error: FirebaseErrorDetailDto? = null,
)

@Serializable
private data class FirebaseErrorDetailDto(
    val code: Int = 0,
    val message: String = "",
)

internal class FirebaseAuthRestClient(
    private val client: HttpClient = httpClientFirebaseAuth,
    private val apiKeyProvider: () -> String,
) {
    private val identityToolkitBase = "https://identitytoolkit.googleapis.com/v1/accounts"
    private val secureTokenUrl = "https://securetoken.googleapis.com/v1/token"

    private fun requireApiKey(): String {
        val key = apiKeyProvider().trim()
        if (key.isBlank()) {
            throw FirebaseAuthException(
                "Sign-in is not configured yet on this server. Add FIREBASE_API_KEY in Cloud Run to enable accounts.",
                "missing_api_key",
            )
        }
        return key
    }

    suspend fun signUpWithEmailPassword(
        email: String,
        password: String,
        displayName: String = "",
    ): FirebaseSignInResponseDto = withContext(Dispatchers.IO) {
        val key = requireApiKey()
        val endpoint = "$identityToolkitBase:signUp?key=$key"
        val response = client.post {
            expectSuccess = false
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(
                FirebaseSignUpWithPasswordRequestDto(
                    email = email.trim(),
                    password = password,
                    returnSecureToken = true,
                )
            )
        }
        if (!response.status.isSuccess()) {
            val raw = extractErrorMessage(response)
            throw FirebaseAuthException(friendlyFirebaseMessage(raw), raw)
        }
        val created = response.body<FirebaseSignInResponseDto>()
        val cleanName = displayName.trim()
        if (cleanName.isNotEmpty() && created.idToken.isNotBlank()) {
            runCatching {
                client.post {
                    expectSuccess = false
                    url("$identityToolkitBase:update?key=$key")
                    contentType(ContentType.Application.Json)
                    setBody(
                        FirebaseUpdateProfileRequestDto(
                            idToken = created.idToken,
                            displayName = cleanName,
                        )
                    )
                }
            }
        }
        created.copy(displayName = cleanName.ifEmpty { created.displayName })
    }

    suspend fun signInWithEmailPassword(
        email: String,
        password: String,
    ): FirebaseSignInResponseDto = withContext(Dispatchers.IO) {
        val key = requireApiKey()
        val endpoint = "$identityToolkitBase:signInWithPassword?key=$key"
        val response = client.post {
            expectSuccess = false
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(
                FirebaseSignInWithPasswordRequestDto(
                    email = email.trim(),
                    password = password,
                    returnSecureToken = true,
                )
            )
        }
        if (!response.status.isSuccess()) {
            val raw = extractErrorMessage(response)
            throw FirebaseAuthException(friendlyFirebaseMessage(raw), raw)
        }
        response.body<FirebaseSignInResponseDto>()
    }

    suspend fun sendPasswordResetEmail(email: String) = withContext(Dispatchers.IO) {
        val key = requireApiKey()
        val endpoint = "$identityToolkitBase:sendOobCode?key=$key"
        val response = client.post {
            expectSuccess = false
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(FirebaseSendOobCodeRequestDto(requestType = "PASSWORD_RESET", email = email.trim()))
        }
        if (!response.status.isSuccess()) {
            val raw = extractErrorMessage(response)
            throw FirebaseAuthException(friendlyFirebaseMessage(raw), raw)
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): FirebaseSignInResponseDto =
        withContext(Dispatchers.IO) {
            val key = requireApiKey()
            executeIdpSignIn(key, "id_token=${idToken.encodeURLParameter()}&providerId=google.com")
        }

    suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String? = null): FirebaseSignInResponseDto =
        withContext(Dispatchers.IO) {
            val key = requireApiKey()
            val nonceParam = if (!rawNonce.isNullOrBlank()) "&nonce=${rawNonce.encodeURLParameter()}" else ""
            executeIdpSignIn(key, "id_token=${idToken.encodeURLParameter()}&providerId=apple.com$nonceParam")
        }

    private suspend fun executeIdpSignIn(key: String, postBody: String): FirebaseSignInResponseDto {
        val endpoint = "$identityToolkitBase:signInWithIdp?key=$key"
        val response = client.post {
            expectSuccess = false
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(
                FirebaseSignInWithIdpRequestDto(
                    postBody = postBody,
                    requestUri = "http://localhost",
                    returnSecureToken = true,
                    returnIdpCredential = true,
                )
            )
        }
        if (!response.status.isSuccess()) {
            val raw = extractErrorMessage(response)
            Napier.e("Firebase signInWithIdp error: $raw", tag = "FirebaseAuth")
            throw FirebaseAuthException(friendlyFirebaseMessage(raw), raw)
        }
        return response.body<FirebaseSignInResponseDto>()
    }

    suspend fun refreshIdToken(refreshToken: String): FirebaseRefreshTokenResponseDto =
        withContext(Dispatchers.IO) {
            val key = requireApiKey()
            val endpoint = "$secureTokenUrl?key=$key"
            val response = client.submitForm(
                url = endpoint,
                formParameters = parameters {
                    append("grant_type", "refresh_token")
                    append("refresh_token", refreshToken)
                },
            ) {
                expectSuccess = false
            }
            if (!response.status.isSuccess()) {
                val raw = extractErrorMessage(response)
                throw FirebaseAuthException(friendlyFirebaseMessage(raw), raw)
            }
            response.body<FirebaseRefreshTokenResponseDto>()
        }

    private suspend fun extractErrorMessage(response: io.ktor.client.statement.HttpResponse): String {
        return runCatching {
            val errDto = response.body<FirebaseErrorResponseDto>()
            errDto.error?.message?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "HTTP_${response.status.value}"
    }

    internal companion object {
        fun friendlyFirebaseMessage(rawCode: String): String {
            val upper = rawCode.uppercase()
            return when {
                "EMAIL_EXISTS" in upper -> "An account with this email already exists. Try signing in instead."
                "INVALID_LOGIN_CREDENTIALS" in upper || "INVALID_PASSWORD" in upper || "EMAIL_NOT_FOUND" in upper ->
                    "Incorrect email or password."
                "INVALID_EMAIL" in upper -> "Please enter a valid email address."
                "WEAK_PASSWORD" in upper -> "Password should be at least 6 characters."
                "USER_DISABLED" in upper -> "This account has been disabled."
                "TOO_MANY_ATTEMPTS" in upper -> "Too many attempts. Please wait a moment and try again."
                "INVALID_IDP_RESPONSE" in upper -> "Could not verify identity provider response ($rawCode). Please try again."
                "OPERATION_NOT_ALLOWED" in upper -> "This sign-in provider is not enabled ($rawCode)."
                "MISSING_OR_INVALID_NONCE" in upper -> "Sign-in security nonce expired ($rawCode). Please try again."
                "MISSING_API_KEY" in upper -> rawCode
                else -> "Authentication failed ($rawCode). Please try again."
            }
        }
    }
}
