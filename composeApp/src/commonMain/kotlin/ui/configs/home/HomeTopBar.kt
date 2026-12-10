package ui.configs.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.analytics.AnalyticsTracker
import data.auth.AuthRepository
import data.bible.BibleState
import data.config.CloudSessionManager

@Composable
internal fun HomeTopBar(
    onClick: () -> Unit = {},
    dockSortInTopBar: Boolean = false,
) {
    var showSubtitle by mutableStateOf(false)
    var animationCounter by mutableStateOf(0)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 370.dp
        val isSignedIn = AuthRepository.isSignedIn
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            HomeTitle(
                onClick = onClick,
                onAccountClick = {
                    if (CloudSessionManager.userAccountsEnabled) {
                        BibleState.showAccountDialog = true
                    } else {
                        onClick()
                    }
                },
                compact = isCompact,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (showSubtitle) {
                AnimatedSubtitle(showSubtitle, animationCounter)
            } else {
                AnimatedContent(
                    targetState = dockSortInTopBar,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 })
                            .togetherWith(fadeOut(tween(170)) + slideOutVertically(tween(170)) { -it / 2 })
                    },
                    label = "home_top_right_slot",
                ) { showDockedSort ->
                    if (showDockedSort) {
                        Box(modifier = Modifier.testTag("home_top_docked_sort_slot")) {
                            SortBibleBooksToggle(
                                compact = isCompact,
                                testTagValue = "book_sort_segmented_toggle",
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 5.dp else 7.dp),
                        ) {
                            if (CloudSessionManager.sermonCompanionEnabled) {
                                TopBarRecordPill(
                                    compact = isCompact,
                                    onClick = { BibleState.requestOpenSermonCompanion(startRecorder = true) },
                                )
                            }
                            if (CloudSessionManager.userAccountsEnabled && !isSignedIn) {
                                TopBarSignInPill(
                                    compact = isCompact,
                                    onClick = { BibleState.openSignIn() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarRecordPill(
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val gold = Color(0xFFFBD38D)
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0x28FBD38D),
        border = BorderStroke(1.dp, Color(0x77FBD38D)),
        elevation = 0.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("home_top_rec_btn"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 5.dp else 6.dp,
            ),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF48B8B))
            )
            Text(
                text = "Rec",
                color = gold,
                fontSize = if (compact) 11.sp else 11.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TopBarSignInPill(
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val gold = Color(0xFFFBD38D)
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0x660F1E33),
        border = BorderStroke(1.dp, Color(0x88FBD38D)),
        elevation = 0.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("home_top_sign_in_btn"),
    ) {
        Text(
            text = "Sign In",
            color = gold,
            fontSize = if (compact) 11.sp else 11.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 5.dp else 6.dp,
            ),
        )
    }
}

@Composable
internal fun SortBibleBooksToggle(
    compact: Boolean = false,
    enabled: Boolean = true,
    testTagValue: String = "book_sort_segmented_toggle",
) {
    val isSortAZ = BibleState.sortAZ
    val otNtBg by animateColorAsState(
        targetValue = if (!isSortAZ) Color(0xFFFBD38D) else Color.Transparent,
        animationSpec = tween(220),
        label = "ot_nt_bg",
    )
    val azBg by animateColorAsState(
        targetValue = if (isSortAZ) Color(0xFFFBD38D) else Color.Transparent,
        animationSpec = tween(220),
        label = "az_bg",
    )
    val otNtText by animateColorAsState(
        targetValue = if (!isSortAZ) Color(0xFF0F172A) else Color(0xFFE2E8F0),
        animationSpec = tween(220),
        label = "ot_nt_text",
    )
    val azText by animateColorAsState(
        targetValue = if (isSortAZ) Color(0xFF0F172A) else Color(0xFFE2E8F0),
        animationSpec = tween(220),
        label = "az_text",
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0x550F1E33),
        border = BorderStroke(1.dp, Color(0x66FBD38D)),
        elevation = 0.dp,
        modifier = if (testTagValue.isNotBlank()) Modifier.testTag(testTagValue) else Modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(2.dp),
        ) {
            Text(
                text = "OT-NT",
                style = MaterialTheme.typography.subtitle2.copy(
                    fontSize = if (compact) 9.5.sp else 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = otNtText,
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(otNtBg)
                    .clickable(enabled = enabled) {
                        if (BibleState.sortAZ) {
                            BibleState.sortAZ = false
                            AnalyticsTracker.track(
                                "book_sort_toggled",
                                "preferences",
                                mapOf("sortType" to BibleState.selectedSortType),
                            )
                        }
                    }
                    .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 4.dp else 5.dp),
            )
            Text(
                text = "A-Z",
                style = MaterialTheme.typography.subtitle2.copy(
                    fontSize = if (compact) 9.5.sp else 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = azText,
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(azBg)
                    .clickable(enabled = enabled) {
                        if (!BibleState.sortAZ) {
                            BibleState.sortAZ = true
                            AnalyticsTracker.track(
                                "book_sort_toggled",
                                "preferences",
                                mapOf("sortType" to BibleState.selectedSortType),
                            )
                        }
                    }
                    .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 4.dp else 5.dp),
            )
        }
    }
}
