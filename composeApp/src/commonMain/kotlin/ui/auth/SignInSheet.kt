package ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import data.analytics.AnalyticsTracker
import data.auth.AuthRepository
import data.auth.AuthState
import data.auth.PlatformOAuthProvider
import data.bible.BibleState
import data.config.CloudSessionManager
import data.sermon.SermonDebugOptions
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.launch
import ui.GoldSpinningProgressIndicator

@Composable
internal fun SignInDialog(
    reasonMessage: String? = null,
    onContinueAsGuest: (() -> Unit)? = null,
    onDismissRequest: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var isCreateAccount by remember { mutableStateOf(false) }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var localNotice by remember { mutableStateOf<String?>(null) }
    val wasSignedInOnOpen = remember { AuthRepository.isSignedIn }
    var submittedCreateAccount by remember { mutableStateOf(false) }

    val authState = AuthRepository.authState
    val isLoading = authState is AuthState.Loading
    val authError = (authState as? AuthState.Error)?.message

    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) {
            if (!wasSignedInOnOpen) {
                val user = authState.user
                val label = user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.takeIf { it.isNotBlank() }
                val message = when {
                    submittedCreateAccount -> "Account created. Welcome to BibleBible."
                    label != null -> "Signed in as $label."
                    else -> "Signed in successfully."
                }
                BibleState.showSuccessToast(message)
            }
            onDismissRequest()
        }
    }

    val gold = Color(0xFFFBD38D)
    val cardBg = Color(0xFF132238)
    val fieldColors = TextFieldDefaults.outlinedTextFieldColors(
        textColor = Color.White,
        cursorColor = gold,
        focusedBorderColor = gold,
        unfocusedBorderColor = Color(0x44FFFFFF),
        focusedLabelColor = gold,
        unfocusedLabelColor = Color(0xFFCBD5E1),
    )

    Dialog(onDismissRequest = { if (!isLoading) onDismissRequest() }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(1.5.dp, Color(0x55FBD38D)),
            elevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("sign_in_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isCreateAccount) "Create Account" else "Sign In",
                        color = gold,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(
                        onClick = { if (!isLoading) onDismissRequest() },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color(0xFFCBD5E1),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0x22FBD38D), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = gold,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = reasonMessage
                        ?: "Sign in to unlock 3 AI Sermon Companion recaps per week and cross-device sync.",
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (isCreateAccount) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Name (optional)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        localNotice = null
                        AuthRepository.clearError()
                    },
                    label = { Text("Email address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sign_in_email_input"),
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        localNotice = null
                        AuthRepository.clearError()
                    },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("sign_in_password_visibility_toggle"),
                        ) {
                            Text(
                                text = if (passwordVisible) "Hide" else "Show",
                                color = gold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    },
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sign_in_password_input"),
                )

                if (!isCreateAccount) {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TextButton(
                            enabled = !isLoading,
                            onClick = {
                                val target = email.trim()
                                if (target.isBlank() || "@" !in target) {
                                    localNotice = "Enter your email above to send a password reset link."
                                } else {
                                    scope.launch {
                                        AuthRepository.sendPasswordReset(target)
                                            .onSuccess {
                                                val msg = "Password reset link sent to $target."
                                                localNotice = msg
                                                BibleState.showInfoToast(msg)
                                            }
                                            .onFailure { err ->
                                                localNotice = err.message ?: "Unable to send reset email."
                                            }
                                    }
                                }
                            },
                        ) {
                            Text("Forgot password?", color = gold, fontSize = 12.sp)
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    enabled = !isLoading,
                    onClick = {
                        val cleanEmail = email.trim()
                        if (cleanEmail.isBlank() || "@" !in cleanEmail) {
                            localNotice = "Please enter a valid email address."
                            return@Button
                        }
                        if (password.length < 6) {
                            localNotice = "Password must be at least 6 characters."
                            return@Button
                        }
                        localNotice = null
                        submittedCreateAccount = isCreateAccount
                        scope.launch {
                            if (isCreateAccount) {
                                AuthRepository.signUpWithEmail(cleanEmail, password, displayName)
                            } else {
                                AuthRepository.signInWithEmail(cleanEmail, password)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = gold,
                        contentColor = Color(0xFF09111E),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("sign_in_submit_btn"),
                ) {
                    if (isLoading) {
                        GoldSpinningProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color(0xFF09111E),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = if (isCreateAccount) "Create Account" else "Sign In with Email",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isCreateAccount) "Already have an account? " else "New to BibleBible? ",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                    )
                    Text(
                        text = if (isCreateAccount) "Sign in" else "Create account",
                        color = gold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(enabled = !isLoading) {
                                isCreateAccount = !isCreateAccount
                                localNotice = null
                                AuthRepository.clearError()
                            }
                            .testTag("sign_in_mode_toggle"),
                    )
                }

                if (PlatformOAuthProvider.isGoogleSignInSupported || PlatformOAuthProvider.isAppleSignInSupported) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("or continue with", color = Color(0x99CBD5E1), fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (PlatformOAuthProvider.isAppleSignInSupported) {
                        OutlinedButton(
                            enabled = !isLoading,
                            onClick = {
                                localNotice = null
                                submittedCreateAccount = false
                                AuthRepository.clearError()
                                scope.launch {
                                    PlatformOAuthProvider.requestAppleIdToken()
                                        .onSuccess { cred ->
                                            AuthRepository.signInWithApple(cred.idToken, cred.rawNonce)
                                        }
                                        .onFailure { err ->
                                            val errMsg = err.message ?: "Apple sign-in cancelled."
                                            localNotice = errMsg
                                            AnalyticsTracker.track(
                                                "auth_oauth_provider_failed",
                                                "auth",
                                                mapOf("provider" to "apple", "reason" to errMsg.take(120)),
                                            )
                                        }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .testTag("sign_in_apple_btn"),
                        ) {
                            Text("Continue with Apple", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (PlatformOAuthProvider.isGoogleSignInSupported) {
                        OutlinedButton(
                            enabled = !isLoading,
                            onClick = {
                                localNotice = null
                                submittedCreateAccount = false
                                AuthRepository.clearError()
                                scope.launch {
                                    var resolvedClientId = CloudSessionManager.authConfig?.googleWebClientId.orEmpty()
                                    if (resolvedClientId.isBlank()) {
                                        runCatching { CloudSessionManager.initializeStartupConfig() }
                                        resolvedClientId = CloudSessionManager.authConfig?.googleWebClientId.orEmpty()
                                    }
                                    PlatformOAuthProvider.requestGoogleIdToken(resolvedClientId)
                                        .onSuccess { idToken ->
                                            AuthRepository.signInWithGoogle(idToken)
                                        }
                                        .onFailure { err ->
                                            val errMsg = err.message ?: "Google sign-in unavailable."
                                            localNotice = errMsg
                                            AnalyticsTracker.track(
                                                "auth_oauth_provider_failed",
                                                "auth",
                                                mapOf("provider" to "google", "reason" to errMsg.take(120)),
                                            )
                                        }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .testTag("sign_in_google_btn"),
                        ) {
                            Text("Continue with Google", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }

                if (DebugBuildFlag.isDebug) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val debugOn = SermonDebugOptions.enabled
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0E1A2C),
                        border = BorderStroke(1.dp, if (debugOn) Color(0x77FBD38D) else Color(0x33FFFFFF)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_in_sermon_debug_card"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            ) {
                                Text(
                                    text = "Sermon Debug Options",
                                    color = if (debugOn) gold else Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (debugOn) {
                                        "Relaxed gates, live monitor, and GCS backup ON"
                                    } else {
                                        "Real-world production mode (strict 2m+ checks)"
                                    },
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                            Switch(
                                checked = debugOn,
                                onCheckedChange = { SermonDebugOptions.setEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = gold,
                                    checkedTrackColor = gold.copy(alpha = 0.45f),
                                ),
                                modifier = Modifier.testTag("sign_in_sermon_debug_toggle"),
                            )
                        }
                    }
                }

                if (onContinueAsGuest != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = !isLoading,
                        onClick = onContinueAsGuest,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x44FFFFFF)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("sign_in_continue_guest_btn"),
                    ) {
                        Text(
                            text = "Continue as Guest",
                            color = Color(0xFFE2E8F0),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (DebugBuildFlag.isDebug) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        enabled = !isLoading,
                        onClick = {
                            AuthRepository.enableDebugBypass()
                            BibleState.showInfoToast("V3 Debug: Sign-in bypassed for testing.")
                            onDismissRequest()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_in_debug_skip_btn"),
                    ) {
                        Text(
                            text = "Skip Sign-In (V3 Debug Test)",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            val feedback = authError ?: localNotice
            if (!feedback.isNullOrBlank()) {
                Surface(
                    color = if (authError != null) Color(0x2AF48B8B) else Color(0x1FFBD38D),
                    border = BorderStroke(1.dp, if (authError != null) Color(0x66F48B8B) else Color(0x55FBD38D)),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = feedback,
                        color = if (authError != null) Color(0xFFFFB4B4) else gold,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("sign_in_feedback_text"),
                    )
                }
            }
            }
        }
    }
}
