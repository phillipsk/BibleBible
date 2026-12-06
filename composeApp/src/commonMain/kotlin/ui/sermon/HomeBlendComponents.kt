package ui.sermon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SundayServiceCompanionBanner(
    onStartRecording: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gold = Color(0xFFFBD38D)
    val bannerShape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(bannerShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(Color(0xFF3A2E17), Color(0xFF1A2B40)),
                )
            )
            .clickable(onClick = onStartRecording)
            .testTag("sunday_service_companion_banner"),
    ) {
        Surface(
            shape = bannerShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, Color(0x77FBD38D)),
            elevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                ) {
                    Text(
                        text = "Sunday Service Companion",
                        color = gold,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Record sermon, get 2m AI recap and verse links",
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = gold,
                    elevation = 0.dp,
                ) {
                    Text(
                        text = "Start",
                        color = Color(0xFF09111E),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomeBlendActionStrip(
    showPlans: Boolean,
    showWords: Boolean,
    showSermons: Boolean,
    onOpenPlans: () -> Unit,
    onOpenWords: () -> Unit,
    onOpenSermons: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showPlans && !showWords && !showSermons) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("home_blend_action_strip"),
    ) {
        if (showPlans) {
            BlendActionPill(
                label = "Plans",
                accent = false,
                onClick = onOpenPlans,
                tag = "home_blend_plans_pill",
                modifier = Modifier.weight(1f),
            )
        }
        if (showWords) {
            BlendActionPill(
                label = "Words",
                accent = false,
                onClick = onOpenWords,
                tag = "home_blend_words_pill",
                modifier = Modifier.weight(1f),
            )
        }
        if (showSermons) {
            BlendActionPill(
                label = "Sermons",
                accent = true,
                onClick = onOpenSermons,
                tag = "home_blend_sermons_pill",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BlendActionPill(
    label: String,
    accent: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val gold = Color(0xFFFBD38D)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (accent) Color(0x20FBD38D) else Color(0xCC132238),
        border = BorderStroke(1.dp, if (accent) Color(0x70FBD38D) else Color(0x33FFFFFF)),
        elevation = 0.dp,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
        ) {
            Text(
                text = label,
                color = if (accent) gold else Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
