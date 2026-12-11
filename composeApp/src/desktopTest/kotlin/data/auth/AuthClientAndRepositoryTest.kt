package data.auth

import data.AppHttpClientConfig
import data.bible.BibleState
import data.diagnostics.DebugLog
import data.config.CloudAuthConfigDto
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.createHttpClient
import email.kevinphillips.biblebible.DebugBuildFlag
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthClientAndRepositoryTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @AfterTest
    fun tearDown() = runTest {
        SecureTokenStore().clearRefreshToken()
        DebugBuildFlag.overrideForTesting = null
        AuthRepository.resetForTesting()
        CloudSessionManager.resetForTesting()
        BibleState.dismissToast()
        while (BibleState.toastChannel.tryReceive().isSuccess) { }
    }

    private fun configureTestGateway(userProviders: List<String> = listOf("email")): Pair<MockEngine, List<String>> {
        val seenRequests = mutableListOf<String>()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                schemaVersion = 6,
                auth = CloudAuthConfigDto(
                    enabled = true,
                    firebaseApiKey = "test-firebase-api-key",
                    providers = listOf("google", "apple", "email"),
                    emailPasswordEnabled = true,
                    googleWebClientId = "google-web-client-id",
                    appleServicesId = "email.kevinphillips.biblebible.signin",
                ),
            )
        )

        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            seenRequests += "${request.method.value} $path"
            when {
                path.endsWith(":signUp") -> {
                    respond(
                        Json.encodeToString(
                            FirebaseSignInResponseDto(
                                idToken = "fb-id-signup",
                                refreshToken = "fb-refresh-signup",
                                localId = "uid-email-1",
                                email = "member@church.org",
                                expiresIn = "3600",
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                path.endsWith(":update") -> {
                    respond(
                        Json.encodeToString(
                            FirebaseSignInResponseDto(
                                localId = "uid-email-1",
                                displayName = "Grace Member",
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                path.endsWith(":signInWithPassword") -> {
                    val bodyText = (request.body as? TextContent)?.text.orEmpty()
                    if ("\"wrong\"" in bodyText) {
                        respond(
                            """{"error":{"code":400,"message":"INVALID_LOGIN_CREDENTIALS"}}""",
                            HttpStatusCode.BadRequest,
                            jsonHeaders,
                        )
                    } else {
                        respond(
                            Json.encodeToString(
                                FirebaseSignInResponseDto(
                                    idToken = "fb-id-signin",
                                    refreshToken = "fb-refresh-signin",
                                    localId = "uid-email-1",
                                    email = "member@church.org",
                                    displayName = "Grace Member",
                                    expiresIn = "3600",
                                )
                            ),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    }
                }
                path.endsWith(":sendOobCode") -> {
                    respond("""{"email":"member@church.org"}""", HttpStatusCode.OK, jsonHeaders)
                }
                path.endsWith(":signInWithIdp") -> {
                    val bodyText = (request.body as? TextContent)?.text.orEmpty()
                    val isApple = "apple.com" in bodyText
                    respond(
                        Json.encodeToString(
                            FirebaseSignInResponseDto(
                                idToken = if (isApple) "fb-id-apple" else "fb-id-google",
                                refreshToken = if (isApple) "fb-refresh-apple" else "fb-refresh-google",
                                localId = if (isApple) "uid-apple-1" else "uid-google-1",
                                email = if (isApple) "apple@church.org" else "google@church.org",
                                displayName = if (isApple) "Apple Member" else "Google Member",
                                expiresIn = "3600",
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                path == ProtectedEndpoints.authSessionPath() -> {
                    val authHeader = request.headers[HttpHeaders.Authorization].orEmpty()
                    assertTrue(authHeader.startsWith("Bearer fb-id-"))
                    val uid = when {
                        authHeader.endsWith("apple") -> "uid-apple-1"
                        authHeader.endsWith("google") -> "uid-google-1"
                        else -> "uid-email-1"
                    }
                    respond(
                        Json.encodeToString(
                            GatewayAuthSessionResponseDto(
                                sessionToken = "gw-user-jwt-$uid",
                                tokenExpiresInSeconds = 3600L,
                                user = GatewayUserDto(
                                    uid = uid,
                                    email = "member@church.org",
                                    displayName = "Grace Member",
                                    providers = userProviders,
                                ),
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                path == ProtectedEndpoints.meProfilePath() && request.method == HttpMethod.Delete -> {
                    assertTrue(request.headers[HttpHeaders.Authorization].orEmpty().startsWith("Bearer gw-user-jwt-"))
                    respond("", HttpStatusCode.NoContent, jsonHeaders)
                }
                else -> error("Unexpected request: ${request.method.value} ${request.url}")
            }
        }
        return engine to seenRequests
    }

    @Test
    fun emailSignUpSignInResetAndDeleteAccountUpdateSessionAndTier() = runTest {
        val (engine, seenRequests) = configureTestGateway(listOf("password"))
        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        val restClient = FirebaseAuthRestClient(http) { CloudSessionManager.authConfig?.firebaseApiKey.orEmpty() }
        val tokenStore = SecureTokenStore()
        AuthRepository.configureForTesting(restClient, tokenStore, http)

        AuthRepository.signUpWithEmail("member@church.org", "StrongPass123!", "Grace Member")
        val signedUp = assertIs<AuthState.SignedIn>(AuthRepository.authState)
        assertEquals("uid-email-1", signedUp.user.uid)
        assertEquals("user", CloudSessionManager.currentSessionTier)
        assertEquals("gw-user-jwt-uid-email-1", CloudSessionManager.sessionToken)
        assertEquals("fb-refresh-signup", tokenStore.getRefreshToken())

        val resetResult = AuthRepository.sendPasswordReset("member@church.org")
        assertTrue(resetResult.isSuccess)
        assertTrue(seenRequests.any { it.endsWith(":sendOobCode") })

        AuthRepository.signInWithEmail("member@church.org", "wrong")
        val failedState = assertIs<AuthState.Error>(AuthRepository.authState)
        assertEquals("Incorrect email or password.", failedState.message)

        AuthRepository.signInWithEmail("member@church.org", "StrongPass123!")
        assertIs<AuthState.SignedIn>(AuthRepository.authState)
        assertEquals("fb-refresh-signin", tokenStore.getRefreshToken())

        val deleted = AuthRepository.deleteAccount()
        assertTrue(deleted.isSuccess)
        assertIs<AuthState.SignedOut>(AuthRepository.authState)
        assertEquals("anon", CloudSessionManager.currentSessionTier)
        assertEquals("", CloudSessionManager.sessionToken)
        assertNull(tokenStore.getRefreshToken())
        assertTrue(seenRequests.any { it == "DELETE ${ProtectedEndpoints.meProfilePath()}" })
    }

    @Test
    fun googleAndAppleSignInExchangeGatewaySessionAndPersistRefreshToken() = runTest {
        val (engine, seenRequests) = configureTestGateway(listOf("google.com", "apple.com"))
        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        val restClient = FirebaseAuthRestClient(http) { CloudSessionManager.authConfig?.firebaseApiKey.orEmpty() }
        val tokenStore = SecureTokenStore()
        AuthRepository.configureForTesting(restClient, tokenStore, http)

        AuthRepository.signInWithGoogle("mock-google-id-token")
        val googleSignedIn = assertIs<AuthState.SignedIn>(AuthRepository.authState)
        assertEquals("uid-google-1", googleSignedIn.user.uid)
        assertEquals("user", CloudSessionManager.currentSessionTier)
        assertEquals("fb-refresh-google", tokenStore.getRefreshToken())

        AuthRepository.signInWithApple("mock-apple-id-token", rawNonce = "raw-nonce-xyz")
        val appleSignedIn = assertIs<AuthState.SignedIn>(AuthRepository.authState)
        assertEquals("uid-apple-1", appleSignedIn.user.uid)
        assertEquals("user", CloudSessionManager.currentSessionTier)
        assertEquals("fb-refresh-apple", tokenStore.getRefreshToken())
        assertEquals(2, seenRequests.count { it == "POST ${ProtectedEndpoints.authSessionPath()}" })
    }

    @Test
    fun firebaseErrorMappingTranslatesCommonErrorCodesCleanly() {
        assertTrue(FirebaseAuthRestClient.friendlyFirebaseMessage("EMAIL_EXISTS").contains("already exists"))
        assertEquals("Incorrect email or password.", FirebaseAuthRestClient.friendlyFirebaseMessage("INVALID_LOGIN_CREDENTIALS"))
        assertEquals("Password should be at least 6 characters.", FirebaseAuthRestClient.friendlyFirebaseMessage("WEAK_PASSWORD"))
        assertTrue(FirebaseAuthRestClient.friendlyFirebaseMessage("TOO_MANY_ATTEMPTS_TRY_LATER").contains("Too many attempts"))
        assertFalse(FirebaseAuthRestClient.friendlyFirebaseMessage("UNKNOWN_CODE").contains("\u2014"))
    }

    @Test
    fun debugBypassIsGatedToDebugBuildsAndResetsCleanly() {
        DebugBuildFlag.overrideForTesting = false
        AuthRepository.enableDebugBypass()
        assertFalse(AuthRepository.debugAuthBypassEnabled)

        DebugBuildFlag.overrideForTesting = true
        AuthRepository.enableDebugBypass()
        assertTrue(AuthRepository.debugAuthBypassEnabled)

        AuthRepository.disableDebugBypass()
        assertFalse(AuthRepository.debugAuthBypassEnabled)
    }

    @Test
    fun sessionExchangeReplacesExistingAnonAuthorizationHeaderAndSendsBodyIdToken() = runTest {
        val capturedAuthHeaders = mutableListOf<List<String>>()
        val capturedSessionBodies = mutableListOf<GatewayAuthSessionRequestDto>()

        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                schemaVersion = 6,
                sessionToken = "existing-anon-jwt-123",
                auth = CloudAuthConfigDto(
                    enabled = true,
                    firebaseApiKey = "test-firebase-api-key",
                    providers = listOf("google", "apple", "email"),
                    emailPasswordEnabled = true,
                    googleWebClientId = "google-web-client-id",
                    appleServicesId = "email.kevinphillips.biblebible.signin",
                ),
            )
        )

        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith(":signUp") -> respond(
                    Json.encodeToString(
                        FirebaseSignInResponseDto(
                            idToken = "fb-id-signup-tok",
                            refreshToken = "fb-refresh-1",
                            localId = "uid-1",
                            email = "kp12@aol.com",
                        )
                    ),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                path.endsWith(":signInWithIdp") -> {
                    val bodyText = (request.body as? TextContent)?.text.orEmpty()
                    val isApple = "apple.com" in bodyText
                    respond(
                        Json.encodeToString(
                            FirebaseSignInResponseDto(
                                idToken = if (isApple) "fb-id-apple-tok" else "fb-id-google-tok",
                                refreshToken = "fb-refresh-oauth",
                                localId = if (isApple) "uid-apple-1" else "uid-google-1",
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                path == ProtectedEndpoints.authSessionPath() -> {
                    capturedAuthHeaders += request.headers.getAll(HttpHeaders.Authorization).orEmpty()
                    val rawBody = (request.body as? TextContent)?.text.orEmpty()
                    capturedSessionBodies += Json { ignoreUnknownKeys = true }
                        .decodeFromString<GatewayAuthSessionRequestDto>(rawBody)
                    respond(
                        Json.encodeToString(
                            GatewayAuthSessionResponseDto(
                                sessionToken = "gw-user-jwt-ok",
                                user = GatewayUserDto(uid = "uid-1", email = "kp12@aol.com"),
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                else -> error("Unexpected request: $path")
            }
        }

        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        val restClient = FirebaseAuthRestClient(http) { CloudSessionManager.authConfig?.firebaseApiKey.orEmpty() }
        AuthRepository.configureForTesting(restClient, SecureTokenStore(), http)

        AuthRepository.signUpWithEmail("kp12@aol.com", "Pass1234!")
        assertIs<AuthState.SignedIn>(AuthRepository.authState)

        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                schemaVersion = 6,
                sessionToken = "existing-anon-jwt-123",
                auth = CloudSessionManager.authConfig,
            )
        )
        AuthRepository.signInWithApple("apple/raw+id=token", "nonce/123+abc")
        assertIs<AuthState.SignedIn>(AuthRepository.authState)

        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                schemaVersion = 6,
                sessionToken = "existing-anon-jwt-123",
                auth = CloudSessionManager.authConfig,
            )
        )
        AuthRepository.signInWithGoogle("google/raw+id=token")
        assertIs<AuthState.SignedIn>(AuthRepository.authState)

        assertEquals(3, capturedAuthHeaders.size)
        assertEquals(listOf("Bearer fb-id-signup-tok"), capturedAuthHeaders[0])
        assertEquals(listOf("Bearer fb-id-apple-tok"), capturedAuthHeaders[1])
        assertEquals(listOf("Bearer fb-id-google-tok"), capturedAuthHeaders[2])
        assertEquals("fb-id-signup-tok", capturedSessionBodies[0].idToken)
        assertEquals("fb-id-apple-tok", capturedSessionBodies[1].idToken)
        assertEquals("fb-id-google-tok", capturedSessionBodies[2].idToken)
    }

    @Test
    fun firebaseRequestsSerializeMandatoryDefaultFieldsOnWire() = runTest {
        val rawPayloads = mutableMapOf<String, String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val action = path.substringAfterLast(":")
            rawPayloads[action] = (request.body as? TextContent)?.text.orEmpty()
            respond(
                Json.encodeToString(
                    FirebaseSignInResponseDto(
                        idToken = "fb-id-$action",
                        refreshToken = "fb-ref-$action",
                        localId = "uid-1",
                        email = "a@b.com",
                    )
                ),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val http = createHttpClient(AppHttpClientConfig(baseUrl = "identitytoolkit.googleapis.com"), engine = engine)
        val restClient = FirebaseAuthRestClient(http) { "test-firebase-api-key" }

        restClient.signInWithGoogleIdToken("google-id-tok")
        val googleJson = Json.parseToJsonElement(rawPayloads.getValue("signInWithIdp")).jsonObject
        assertEquals("http://localhost", googleJson["requestUri"]?.jsonPrimitive?.content)
        assertEquals(true, googleJson["returnSecureToken"]?.jsonPrimitive?.boolean)
        assertEquals(true, googleJson["returnIdpCredential"]?.jsonPrimitive?.boolean)
        assertTrue(googleJson["postBody"]?.jsonPrimitive?.content.orEmpty().contains("providerId=google.com"))

        restClient.signInWithAppleIdToken("apple-id-tok", rawNonce = "raw-nonce-123")
        val appleJson = Json.parseToJsonElement(rawPayloads.getValue("signInWithIdp")).jsonObject
        assertEquals("http://localhost", appleJson["requestUri"]?.jsonPrimitive?.content)
        assertEquals(true, appleJson["returnSecureToken"]?.jsonPrimitive?.boolean)
        assertEquals(true, appleJson["returnIdpCredential"]?.jsonPrimitive?.boolean)
        val applePostBody = appleJson["postBody"]?.jsonPrimitive?.content.orEmpty()
        assertTrue(applePostBody.contains("providerId=apple.com"))
        assertTrue(applePostBody.contains("nonce=raw-nonce-123"))

        restClient.signInWithEmailPassword("a@b.com", "Secret1!")
        val signInJson = Json.parseToJsonElement(rawPayloads.getValue("signInWithPassword")).jsonObject
        assertEquals(true, signInJson["returnSecureToken"]?.jsonPrimitive?.boolean)

        restClient.signUpWithEmailPassword("a@b.com", "Secret1!")
        val signUpJson = Json.parseToJsonElement(rawPayloads.getValue("signUp")).jsonObject
        assertEquals(true, signUpJson["returnSecureToken"]?.jsonPrimitive?.boolean)
    }

    @Test
    fun failedGatewaySessionExchangeDoesNotPersistRefreshToken() = runTest {
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                schemaVersion = 6,
                auth = CloudAuthConfigDto(
                    enabled = true,
                    firebaseApiKey = "test-firebase-api-key",
                    providers = listOf("google", "apple", "email"),
                ),
            )
        )
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith(":signUp") -> respond(
                    Json.encodeToString(
                        FirebaseSignInResponseDto(
                            idToken = "fb-id-ok",
                            refreshToken = "fb-refresh-never-save",
                            localId = "uid-1",
                            email = "kp12@aol.com",
                        )
                    ),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                path == ProtectedEndpoints.authSessionPath() -> respond(
                    """{"error":"Firebase idToken missing","code":"missing_id_token"}""",
                    HttpStatusCode.BadRequest,
                    jsonHeaders,
                )
                else -> error("Unexpected request: $path")
            }
        }
        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        val restClient = FirebaseAuthRestClient(http) { CloudSessionManager.authConfig?.firebaseApiKey.orEmpty() }
        val tokenStore = SecureTokenStore()
        tokenStore.clearRefreshToken()
        AuthRepository.configureForTesting(restClient, tokenStore, http)

        AuthRepository.signUpWithEmail("kp12@aol.com", "Pass1234!")
        assertIs<AuthState.Error>(AuthRepository.authState)
        assertNull(tokenStore.getRefreshToken())
    }

    @Test
    fun signOutExitsSermonCompanionAndResetsSignInGate() {
        try {
            CloudSessionManager.applyRuntimeConfig(
                CloudRuntimeConfigDto(
                    schemaVersion = 6,
                    features = CloudFeatureFlagsDto(userAccountsEnabled = true),
                    auth = CloudAuthConfigDto(enabled = true),
                )
            )
            BibleState.showSermonCompanion = true
            BibleState.showHomePage = false
            BibleState.hasDismissedSermonSignInGate = true
            BibleState.pendingSermonEntryStartRecorder = true

            BibleState.handleSignedOut()

            assertFalse(BibleState.showSermonCompanion)
            assertTrue(BibleState.showHomePage)
            assertFalse(BibleState.hasDismissedSermonSignInGate)
            assertNull(BibleState.pendingSermonEntryStartRecorder)

            BibleState.requestOpenSermonCompanion(startRecorder = false)
            assertTrue(BibleState.showSignInDialog)
        } finally {
            BibleState.closeSignIn()
            BibleState.handleSignedOut(toastMessage = null)
            BibleState.dismissToast()
        }
    }

    @Test
    fun debugLogRedactsIdentifiersAndFormatsSingleLine() {
        assertEquals("JrOtLu...", DebugLog.redactUid("JrOtLu8YRPdrLOLRNsFsQAwsYQm1"))
        assertEquals("none", DebugLog.redactUid("  "))
        assertEquals("m***@privaterelay.appleid.com", DebugLog.redactEmail("mt6t7p2s57@privaterelay.appleid.com"))
        assertEquals("k***@aol.com", DebugLog.redactEmail("kp12@aol.com"))
        assertEquals(
            "[BB][Auth] sign_in_ok provider=apple uid=JrOtLu...",
            DebugLog.format("Auth", "sign_in_ok", "provider" to "apple", "uid" to "JrOtLu..."),
        )
    }

    @Test
    fun userAvatarInitialsHandlesFullNameSingleNameAndEmailFallback() {
        assertEquals("KP", userAvatarInitials(AuthUser(uid = "1", displayName = "Kevin Phillips")))
        assertEquals("KE", userAvatarInitials(AuthUser(uid = "2", displayName = "Kevin")))
        assertEquals(
            "M",
            userAvatarInitials(AuthUser(uid = "3", email = "mt6t7p2s57@privaterelay.appleid.com")),
        )
        assertEquals("BB", userAvatarInitials(AuthUser(uid = "4")))
        assertEquals("BB", userAvatarInitials(null))
    }
}
