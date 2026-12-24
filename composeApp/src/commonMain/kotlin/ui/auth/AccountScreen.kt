package ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import data.auth.AuthRepository
import data.auth.AuthUser
import data.sermon.SermonDebugOptions
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.launch

@Composable
internal fun AccountDialog(
    user: AuthUser,
    onSignedOut: () -> Unit = {},
    onDismissRequest: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val gold = Color(0xFFFBD38D)
    val coral = Color(0xFFF48B8B)

    Dialog(onDismissRequest = { if (!busy) onDismissRequest() }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF132238),
            border = BorderStroke(1.5.dp, Color(0x55FBD38D)),
            elevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("account_dialog"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Your Account",
                        color = gold,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(
                        onClick = { if (!busy) onDismissRequest() },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color(0xFFCBD5E1),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0E1A2C),
                    border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Text(
                            text = user.displayName?.takeIf { it.isNotBlank() } ?: "BibleBible Member",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!user.email.isNullOrBlank()) {
                            Text(
                                text = user.email,
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp,
                            )
                        }
                        Text(
                            text = "Sermon Companion Tier: Signed In (1/day, up to 3/week)",
                            color = gold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                if (DebugBuildFlag.isDebug) {
                    val debugOn = SermonDebugOptions.enabled
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0E1A2C),
                        border = BorderStroke(1.dp, if (debugOn) Color(0x77FBD38D) else Color(0x28FFFFFF)),
                        modifier = Modifier.fillMaxWidth(),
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
                                        "Real-world production mode (strict checks)"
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
                                modifier = Modifier.testTag("account_sermon_debug_toggle"),
                            )
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(text = statusMessage!!, color = coral, fontSize = 12.sp)
                }

                if (confirmDelete) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x28F48B8B),
                        border = BorderStroke(1.dp, coral),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = "Delete your cloud account permanently? Local device sermons stay on your phone.",
                                color = Color.White,
                                fontSize = 12.sp,
                            )
                            Row(
                                horizontalArrangement = Arrangement.End,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                TextButton(enabled = !busy, onClick = { confirmDelete = false }) {
                                    Text("Cancel", color = Color(0xFFCBD5E1))
                                }
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            AuthRepository.deleteAccount()
                                                .onSuccess {
                                                    busy = false
                                                    onSignedOut()
                                                    onDismissRequest()
                                                }
                                                .onFailure { err ->
                                                    busy = false
                                                    statusMessage = err.message ?: "Account deletion failed."
                                                }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        backgroundColor = coral,
                                        contentColor = Color(0xFF09111E),
                                    ),
                                ) {
                                    Text("Confirm Delete", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                AuthRepository.signOut()
                                busy = false
                                onSignedOut()
                                onDismissRequest()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x55FBD38D)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("account_sign_out_btn"),
                    ) {
                        Text("Sign Out", color = gold, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    TextButton(
                        enabled = !busy,
                        onClick = { confirmDelete = true },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("account_delete_btn"),
                    ) {
                        Text("Delete Account", color = coral, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
