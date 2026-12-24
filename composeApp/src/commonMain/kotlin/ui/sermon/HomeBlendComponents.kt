package ui.sermon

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import data.sermon.SermonAudioPlaybackController
import data.sermon.SermonRecordingController
import kotlinx.coroutines.delay
import ui.audio.ChapterAudioStatus

@Composable
internal fun ActiveSermonRecordingBar(
    onOpenRecorder: () -> Unit,
    onStopNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!SermonRecordingController.isRecording) return

    var elapsedSec by remember { mutableStateOf(SermonRecordingController.currentElapsedSec()) }
    LaunchedEffect(SermonRecordingController.isRecording, SermonRecordingController.startedAtMs) {
        while (SermonRecordingController.isRecording) {
            elapsedSec = SermonRecordingController.currentElapsedSec()
            delay(500L)
        }
    }

    val gold = Color(0xFFFBD38D)
    val coral = Color(0xFFF48B8B)
    val verseCount = SermonRecordingController.browsedScriptures.size

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xF0101D30),
        border = BorderStroke(1.2.dp, coral.copy(alpha = 0.72f)),
        elevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenRecorder)
            .testTag("active_sermon_recording_bar"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(coral),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "REC ${formatMinSec(elapsedSec)}" +
                            if (verseCount > 0) " · $verseCount scripture${if (verseCount == 1) "" else "s"} synced" else "",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Tap to return to Sanctuary Recorder",
                        color = gold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = coral,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onStopNow)
                    .testTag("active_sermon_stop_btn"),
            ) {
                Text(
                    text = "Stop",
                    color = Color(0xFF09111E),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun ActiveSermonPlaybackBar(
    onOpenSermon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSermon = SermonAudioPlaybackController.activeSermon ?: return
    val playbackState by SermonAudioPlaybackController.playbackState.collectAsState()
    val trackLabel = SermonAudioPlaybackController.activeTrack.label
    val gold = Color(0xFFFBD38D)

    val durMs = playbackState.durationMs.coerceAtLeast(1L)
    val posMs = playbackState.positionMs.coerceIn(0L, durMs)
    val progress = if (playbackState.durationMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
    val toggleLabel = when (playbackState.status) {
        ChapterAudioStatus.PLAYING -> "Pause"
        ChapterAudioStatus.LOADING -> "..."
        else -> "Play"
    }
    val timeText = if (playbackState.durationMs > 0L) {
        "${formatMinSec((posMs / 1000L).toInt())} / ${formatMinSec((durMs / 1000L).toInt())}"
    } else {
        "Tap Play to listen"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xF0101D30),
        border = BorderStroke(1.2.dp, Color(0x70FBD38D)),
        elevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpenSermon(activeSermon.id) }
            .testTag("active_sermon_playback_bar"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x22FFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(gold),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                ) {
                    Text(
                        text = activeSermon.title.ifBlank { "Sunday Sermon Notes" },
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$trackLabel · $timeText",
                        color = gold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = gold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { SermonAudioPlaybackController.togglePlayPause() }
                            .testTag("active_sermon_playback_toggle_btn"),
                    ) {
                        Text(
                            text = toggleLabel,
                            color = Color(0xFF09111E),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0x1EFFFFFF),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { SermonAudioPlaybackController.stop() }
                            .testTag("active_sermon_playback_close_btn"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Stop sermon playback",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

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
    savedSermonCount: Int = 0,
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
                badgeCount = savedSermonCount,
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
    badgeCount: Int = 0,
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
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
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
            if (badgeCount > 0) {
                Spacer(modifier = Modifier.width(5.dp))
                Surface(
                    shape = CircleShape,
                    color = gold,
                    elevation = 0.dp,
                ) {
                    Text(
                        text = badgeCount.toString(),
                        color = Color(0xFF09111E),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}
