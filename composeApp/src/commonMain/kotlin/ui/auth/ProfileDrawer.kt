package ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import biblebible.composeapp.generated.resources.BibleBible_ico_iv
import biblebible.composeapp.generated.resources.Res
import data.auth.AuthRepository
import data.auth.AuthUser
import data.auth.userAvatarInitials
import data.config.CloudSessionManager
import data.sermon.SermonDebugOptions
import data.sermon.SermonRepository
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun ProfileDrawerOverlay(
    visible: Boolean,
    user: AuthUser?,
    onOpenSignIn: () -> Unit,
    onOpenSermons: () -> Unit,
    onSignedOut: () -> Unit,
    onAccountDeleted: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirmDelete by remember(user?.uid, visible) { mutableStateOf(false) }
    var busy by remember(user?.uid, visible) { mutableStateOf(false) }
    var statusMessage by remember(user?.uid, visible) { mutableStateOf<String?>(null) }

    LaunchedEffect(visible, user?.uid) {
        if (visible && user != null && CloudSessionManager.sermonCompanionEnabled) {
            SermonRepository.fetchQuota()
        }
    }

    val gold = Color(0xFFFBD38D)
    val emerald = Color(0xFF34D399)
    val coral = Color(0xFFF48B8B)
    val drawerBg = Color(0xFF0E1A2D)
    val cardBg = Color(0xFF13243B)

    AnimatedVisibility(
        visible = visible,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .animateEnterExit(
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(180)),
                    )
                    .background(Color(0xAA040914))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !busy,
                        onClick = onDismissRequest,
                    )
                    .testTag("profile_drawer_scrim"),
            )

            Surface(
                shape = RectangleShape,
                color = drawerBg,
                elevation = 16.dp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .animateEnterExit(
                        enter = slideInHorizontally(animationSpec = tween(220)) { -it },
                        exit = slideOutHorizontally(animationSpec = tween(180)) { -it },
                    )
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val targetWidth = minOf((constraints.maxWidth * 0.80f).roundToInt(), 310.dp.roundToPx())
                            .coerceIn(constraints.minWidth, constraints.maxWidth)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = targetWidth, maxWidth = targetWidth),
                        )
                        layout(placeable.width, placeable.height) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .testTag("profile_drawer"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "My Account",
                            color = gold,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(
                            enabled = !busy,
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("profile_drawer_close_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close drawer",
                                tint = Color(0xFFCBD5E1),
                            )
                        }
                    }

                    val savedCount = SermonRepository.savedSermons.size
                    if (user != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, Color(0x44FBD38D)),
                            elevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(modifier = Modifier.size(50.dp)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF1A2F4B),
                                            border = BorderStroke(1.5.dp, gold),
                                            elevation = 0.dp,
                                            modifier = Modifier.fillMaxSize(),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = userAvatarInitials(user),
                                                    color = gold,
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(emerald)
                                                .border(2.dp, cardBg, CircleShape),
                                        )
                                    }

                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = user.displayName?.takeIf { it.isNotBlank() } ?: "BibleBible Member",
                                            color = Color.White,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!user.email.isNullOrBlank()) {
                                            Text(
                                                text = user.email,
                                                color = Color(0xFFCBD5E1),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = emerald.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.5f)),
                                        elevation = 0.dp,
                                    ) {
                                        Text(
                                            text = "Signed In",
                                            color = emerald,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0x22FBD38D),
                                        border = BorderStroke(1.dp, Color(0x55FBD38D)),
                                        elevation = 0.dp,
                                    ) {
                                        Text(
                                            text = formatAuthProviderBadge(user.providers),
                                            color = gold,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (CloudSessionManager.sermonCompanionEnabled) {
                            val quota = SermonRepository.quotaStatus
                            val usedWeek = quota?.used?.thisWeek ?: 0
                            val maxWeek = (quota?.limits?.maxPerWeek ?: 3).coerceAtLeast(1)
                            val remWeek = quota?.remaining?.thisWeek ?: (maxWeek - usedWeek).coerceAtLeast(0)

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                                elevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "Weekly Sermon Quota",
                                            color = gold,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "$remWeek remaining",
                                            color = emerald,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = (usedWeek.toFloat() / maxWeek.toFloat()).coerceIn(0f, 1f),
                                        color = gold,
                                        backgroundColor = Color(0x26FFFFFF),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(50)),
                                    )
                                    Text(
                                        text = "$usedWeek of $maxWeek AI recaps used this week ($savedCount saved on device)",
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 11.5.sp,
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onDismissRequest()
                                            onOpenSermons()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0x44FBD38D)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("profile_drawer_sermons_btn"),
                                    ) {
                                        Text(
                                            text = "Open Saved Sermons >",
                                            color = gold,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }

                        if (DebugBuildFlag.isDebug) {
                            DrawerSermonDebugCard(gold = gold, cardBg = cardBg)
                        }

                        if (!statusMessage.isNullOrBlank()) {
                            Text(text = statusMessage!!, color = coral, fontSize = 12.sp)
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        if (confirmDelete) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0x28F48B8B),
                                border = BorderStroke(1.dp, coral),
                                elevation = 0.dp,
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
                                                            onAccountDeleted()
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
                                border = BorderStroke(1.dp, Color(0x66FBD38D)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("account_sign_out_btn"),
                            ) {
                                Text("Sign Out", color = gold, fontWeight = FontWeight.Bold)
                            }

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
                    } else {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, Color(0x33FBD38D)),
                            elevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF1A2F4B),
                                        border = BorderStroke(1.dp, Color(0x55FBD38D)),
                                        elevation = 0.dp,
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Image(
                                            painter = painterResource(Res.drawable.BibleBible_ico_iv),
                                            contentDescription = "BibleBible",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "Guest Mode",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "1 AI sermon recap/week on this device",
                                            color = gold,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Text(
                                    text = "Sign in to unlock 3 AI Sermon Companion recaps per week and cross-device sync.",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                )
                                Button(
                                    onClick = {
                                        onDismissRequest()
                                        onOpenSignIn()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        backgroundColor = gold,
                                        contentColor = Color(0xFF09111E),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("profile_drawer_sign_in_btn"),
                                ) {
                                    Text(
                                        text = "Sign In or Create Account",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }

                        if (CloudSessionManager.sermonCompanionEnabled) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                                elevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    Text(
                                        text = "$savedCount saved sermon${if (savedCount == 1) "" else "s"} on device",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onDismissRequest()
                                            onOpenSermons()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0x44FBD38D)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("profile_drawer_sermons_btn"),
                                    ) {
                                        Text(
                                            text = "Open Saved Sermons >",
                                            color = gold,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }

                        if (DebugBuildFlag.isDebug) {
                            DrawerSermonDebugCard(gold = gold, cardBg = cardBg)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(vertical = 12.dp)
                        .width(0.75.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.08f to Color(0x26FBD38D),
                                0.92f to Color(0x26FBD38D),
                                1f to Color.Transparent,
                            ),
                        )
                        .testTag("profile_drawer_edge_divider"),
                )
                }
            }
        }
    }
}

@Composable
private fun DrawerSermonDebugCard(
    gold: Color,
    cardBg: Color,
) {
    val debugOn = SermonDebugOptions.enabled
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = BorderStroke(1.dp, if (debugOn) Color(0x77FBD38D) else Color(0x28FFFFFF)),
        elevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x22FBD38D),
                elevation = 0.dp,
            ) {
                Text(
                    text = "V3 DEBUG ONLY",
                    color = gold,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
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
}

private fun formatAuthProviderBadge(providers: List<String>): String {
    val first = providers.firstOrNull()?.trim()?.lowercase().orEmpty()
    return when {
        "apple" in first -> "Apple"
        "google" in first -> "Google"
        first == "password" || "email" in first -> "Email"
        first.isNotEmpty() -> first.replaceFirstChar { it.uppercase() }
        else -> "Email"
    }
}
