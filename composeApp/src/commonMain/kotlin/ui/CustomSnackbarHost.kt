package ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Snackbar
import androidx.compose.material.SnackbarHost
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.bible.AppToastMessage
import data.bible.AppToastTone

@Composable
internal fun CustomSnackbarHost(snackbarHostState: SnackbarHostState) {
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
    ) { data ->
        Snackbar(
            modifier = Modifier.padding(16.dp),
            shape = RoundedCornerShape(12.dp),
            backgroundColor = MaterialTheme.colors.secondary,
            content = {
                Text(
                    text = data.message,
                    fontSize = 14.sp,
                    color = Color.White
                )
            }
        )
    }
}

@Composable
internal fun AppToastOverlay(
    toast: AppToastMessage?,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = bottomPadding),
    ) {
        val current = toast ?: return@AnimatedVisibility
        val accent = when (current.tone) {
            AppToastTone.SUCCESS -> Color(0xFF34D399)
            AppToastTone.INFO -> Color(0xFFFBD38D)
            AppToastTone.ERROR -> Color(0xFFF48B8B)
        }
        val icon = when (current.tone) {
            AppToastTone.SUCCESS -> Icons.Default.Check
            AppToastTone.INFO -> Icons.Default.Info
            AppToastTone.ERROR -> Icons.Default.Warning
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xF20D1B2E),
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
            elevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = current.message }
                .testTag("app_toast_banner"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.22f)),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = current.message,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
