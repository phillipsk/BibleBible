package email.kevinphillips.biblebible

import App
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import data.auth.AndroidOAuthBridgeRegistry
import data.bible.BibleState
import data.notifications.AndroidNotificationPermissionHost
import data.notifications.VotdNotificationController
import data.notifications.parseVotdNotificationPayload
import data.sermon.AndroidAudioPermissionHost
import data.sermon.SermonAudioPlaybackController
import data.sermon.SermonPlaybackForegroundService
import data.sermon.SermonRecordingForegroundService
import email.kevinphillips.biblebible.cache.DriverFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var skipNextResumeRefresh = false
    private val oauthScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            AndroidNotificationPermissionHost.onPermissionResult(granted)
        }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            AndroidAudioPermissionHost.onPermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        DriverFactory.context = applicationContext
        AndroidNotificationPermissionHost.attach(this, notificationPermissionLauncher)
        AndroidAudioPermissionHost.attach(this, audioPermissionLauncher)
        AndroidOAuthBridgeRegistry.googleIdTokenProvider = { webClientId, onResult ->
            val credentialManager = CredentialManager.create(this@MainActivity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            oauthScope.launch {
                try {
                    val result = credentialManager.getCredential(this@MainActivity, request)
                    val credential = result.credential
                    if (credential is CustomCredential &&
                        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                        onResult(googleCred.idToken, null)
                    } else {
                        onResult(null, "Unexpected Google credential type.")
                    }
                } catch (_: GetCredentialCancellationException) {
                    onResult(null, "Google Sign-In cancelled.")
                } catch (_: NoCredentialException) {
                    onResult(
                        null,
                        "No Google account available on this device. Add one in Settings or sign in with Email.",
                    )
                } catch (e: GetCredentialException) {
                    onResult(null, e.errorMessage?.toString() ?: e.message ?: "Google Sign-In failed.")
                } catch (e: Exception) {
                    onResult(null, e.message ?: "Google Sign-In failed.")
                }
            }
        }
        VotdNotificationController.refresh()
        skipNextResumeRefresh = true
        applyLaunchIntent(intent)

        setContent {
            App(modifier = Modifier)
        }
    }

    override fun onResume() {
        super.onResume()
        if (skipNextResumeRefresh) {
            skipNextResumeRefresh = false
        } else {
            VotdNotificationController.refresh()
        }
    }

    override fun onDestroy() {
        AndroidOAuthBridgeRegistry.googleIdTokenProvider = null
        oauthScope.cancel()
        AndroidNotificationPermissionHost.detach(this)
        AndroidAudioPermissionHost.detach(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLaunchIntent(intent)
    }

    private fun applyLaunchIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra(SermonRecordingForegroundService.EXTRA_OPEN_SERMON_RECORDER, false) == true) {
            BibleState.openSermonCompanion(startRecorder = true)
            return
        }
        if (launchIntent?.getBooleanExtra(SermonPlaybackForegroundService.EXTRA_OPEN_SERMON_PLAYBACK, false) == true) {
            BibleState.openSermonCompanion(
                startRecorder = false,
                sermonId = SermonAudioPlaybackController.activeSermon?.id,
            )
            return
        }
        if (launchIntent?.getBooleanExtra("auto_demo", false) == true) {
            BibleState.showBiblicalShorts = false
            BibleState.showHomePage = true
            BibleState.autoDemoTourEnabled = true
            return
        }
        parseVotdNotificationPayload(extractNotificationExtras(launchIntent))?.let { deepLink ->
            BibleState.enqueueDeepLink(deepLink)
        }
    }

    companion object {
        internal fun extractNotificationExtras(intent: Intent?): Map<String, String?> {
            val extras = intent?.extras ?: return emptyMap()
            val mapped = mutableMapOf<String, String?>()
            for (key in extras.keySet()) {
                @Suppress("DEPRECATION")
                mapped[key] = extras.get(key)?.toString()
            }
            return mapped
        }
    }
}

@Preview
@Composable
internal fun AppAndroidPreview() {
    App()
}
