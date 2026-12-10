package ui.configs.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import biblebible.composeapp.generated.resources.BibleBible_ico_iv
import biblebible.composeapp.generated.resources.Res
import data.auth.AuthRepository
import data.auth.AuthUser
import data.auth.userAvatarInitials
import data.bible.BibleState
import data.config.CloudSessionManager
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun HomeTitle(
    onClick: () -> Unit = {},
    onAccountClick: () -> Unit = {
        if (CloudSessionManager.userAccountsEnabled) {
            BibleState.showAccountDialog = true
        } else {
            onClick()
        }
    },
    compact: Boolean = false,
) {
    val currentUser = AuthRepository.currentUser
    val isSignedIn = currentUser != null && CloudSessionManager.userAccountsEnabled
    val shimmerEnabled = CloudSessionManager.bookShimmerStyle != "none" &&
        CloudSessionManager.bookShimmerIntensity > 0.01f

    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeBrandCoin(
            isSignedIn = isSignedIn,
            user = currentUser,
            shimmerEnabled = shimmerEnabled,
            compact = compact,
            onClick = onAccountClick,
        )
        Text(
            modifier = Modifier
                .padding(start = if (compact) 6.dp else 8.dp, top = 2.dp)
                .clickable(onClick = onClick),
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) {
                    append("Bible")
                }
                withStyle(SpanStyle(color = Color(0xFFFBD38D))) {
                    append("Bible")
                }
            },
            style = TextStyle(
                fontFamily = MaterialTheme.typography.h1.fontFamily,
                letterSpacing = if (compact) 2.2.sp else 3.0.sp,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 21.sp else 23.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
private fun HomeBrandCoin(
    isSignedIn: Boolean,
    user: AuthUser?,
    shimmerEnabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val gold = Color(0xFFFBD38D)
    val emerald = Color(0xFF34D399)
    val coinSize = if (compact) 32.dp else 34.dp
    val angle = remember {
        Animatable(
            if (isSignedIn && (BibleState.signedInCoinIntroCompleted || !shimmerEnabled)) 180f else 0f
        )
    }
    val sheenProgress = remember { Animatable(0f) }

    LaunchedEffect(isSignedIn, user?.uid, shimmerEnabled) {
        if (isSignedIn) {
            if (!shimmerEnabled || BibleState.signedInCoinIntroCompleted) {
                angle.snapTo(180f)
                sheenProgress.snapTo(0f)
            } else {
                angle.snapTo(0f)
                sheenProgress.snapTo(0f)
                // 2 deliberate coin-flip cycles with brief holds before settling on the gold-ringed initials face
                val steps = listOf(
                    180f to 620L,
                    360f to 500L,
                    540f to 620L,
                    720f to 500L,
                    900f to 0L,
                )
                steps.forEach { (targetDeg, holdMs) ->
                    angle.animateTo(
                        targetValue = targetDeg,
                        animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
                    )
                    if (holdMs > 0L) delay(holdMs)
                }
                sheenProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 850, easing = LinearEasing),
                )
                angle.snapTo(180f)
                sheenProgress.snapTo(0f)
                BibleState.signedInCoinIntroCompleted = true
            }
        } else {
            angle.snapTo(0f)
            if (shimmerEnabled && !BibleState.guestCoinShimmerCompleted) {
                sheenProgress.snapTo(0f)
                sheenProgress.animateTo(
                    targetValue = 2f,
                    animationSpec = tween(durationMillis = 2400, easing = LinearEasing),
                )
                sheenProgress.snapTo(0f)
                BibleState.guestCoinShimmerCompleted = true
            } else {
                sheenProgress.snapTo(0f)
            }
        }
    }

    val normalizedMod = ((angle.value % 360f) + 360f) % 360f
    val showBackFace = isSignedIn && normalizedMod >= 90f && normalizedMod < 270f
    val sweepFraction = if (isSignedIn && angle.value > 0f && !BibleState.signedInCoinIntroCompleted) {
        ((angle.value / 360f) % 1f)
    } else {
        (sheenProgress.value % 1f)
    }
    val drawSheen = shimmerEnabled && (
        (isSignedIn && (!BibleState.signedInCoinIntroCompleted || sheenProgress.value > 0f)) ||
            (!isSignedIn && sheenProgress.value > 0f && sheenProgress.value < 2f)
        )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(coinSize)
            .semantics {
                contentDescription = if (isSignedIn) "My Account" else "Account and Sign In"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home_top_account_btn"),
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFF15253C),
            border = BorderStroke(
                width = if (isSignedIn) 1.5.dp else 1.dp,
                color = if (isSignedIn) gold else Color(0x55FBD38D),
            ),
            elevation = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = if (showBackFace) angle.value - 180f else angle.value
                    cameraDistance = 10f * density
                }
                .clip(CircleShape)
                .drawWithContent {
                    drawContent()
                    if (drawSheen) {
                        val env = sin(sweepFraction * PI).toFloat().coerceIn(0f, 1f)
                        val alpha = 0.34f * env
                        val cx = (sweepFraction * 1.8f - 0.4f) * size.width
                        val band = 14.dp.toPx()
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    gold.copy(alpha = alpha),
                                    Color.Transparent,
                                ),
                                start = Offset(cx - band, 0f),
                                end = Offset(cx + band, size.height),
                            )
                        )
                    }
                },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (showBackFace && user != null) {
                    Text(
                        text = userAvatarInitials(user),
                        color = gold,
                        fontSize = if (compact) 11.5.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                    )
                } else {
                    Image(
                        painter = painterResource(Res.drawable.BibleBible_ico_iv),
                        contentDescription = "BibleBible",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                }
            }
        }

        if (isSignedIn) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(emerald)
                    .border(1.5.dp, Color(0xFF0E1A2B), CircleShape)
                    .testTag("home_top_signed_in_dot"),
            )
        }
    }
}
