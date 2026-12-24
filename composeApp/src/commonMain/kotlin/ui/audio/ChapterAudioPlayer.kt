package ui.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.bible.BibleVersion
import data.bible.ChapterAudioResponse
import data.bible.currentTimeMillis
import data.bible.fetchChapterAudio
import data.sermon.SermonAudioPlaybackController
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ui.GoldSpinningProgressIndicator

internal data class AudioPlaybackMetadata(
    val title: String,
    val subtitle: String = "",
    val artist: String = "BibleBible",
)

internal enum class ChapterAudioStatus {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR,
}

internal data class ChapterAudioPlaybackState(
    val status: ChapterAudioStatus = ChapterAudioStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null,
)

internal expect class PlatformChapterAudioPlayer {
    val state: StateFlow<ChapterAudioPlaybackState>
    fun play(url: String, metadata: AudioPlaybackMetadata? = null)
    fun pause()
    fun resume()
    fun seekTo(positionMs: Long)
    fun stop()
    fun release()
}

internal expect fun createPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer

@Composable
internal expect fun rememberPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer

@Composable
internal fun ChapterAudioMiniBar(
    bookId: String,
    chapter: Int,
    version: BibleVersion,
    alternateAudioVersions: List<BibleVersion> = emptyList(),
    onSelectAudioVersion: (BibleVersion) -> Unit = {},
    fetchAudio: suspend (String, Int, String) -> Result<ChapterAudioResponse> = { b, c, v ->
        fetchChapterAudio(b, c, v)
    },
    player: PlatformChapterAudioPlayer? = null,
    modifier: Modifier = Modifier,
) {
    val resolvedPlayer = player ?: rememberPlatformChapterAudioPlayer()
    val playbackState by resolvedPlayer.state.collectAsState()
    val scope = rememberCoroutineScope()
    val versionAbbr = version.shortChipLabel
    var cachedResponse by remember(bookId, chapter, versionAbbr) { mutableStateOf<ChapterAudioResponse?>(null) }
    var isFetchingUrl by remember(bookId, chapter, versionAbbr) { mutableStateOf(false) }
    var fetchError by remember(bookId, chapter, versionAbbr) { mutableStateOf<String?>(null) }
    var scrubMs by remember(bookId, chapter, versionAbbr) { mutableStateOf<Long?>(null) }

    LaunchedEffect(bookId, chapter, versionAbbr) {
        resolvedPlayer.stop()
    }

    DisposableEffect(resolvedPlayer) {
        onDispose {
            resolvedPlayer.release()
        }
    }

    fun startOrTogglePlayback() {
        if (isFetchingUrl) return
        val existing = cachedResponse
        val isUrlExpired = existing?.expiresAt?.let { expiresSec ->
            currentTimeMillis() >= (expiresSec - 30L) * 1000L
        } == true

        when {
            playbackState.status == ChapterAudioStatus.PLAYING -> {
                resolvedPlayer.pause()
            }
            playbackState.status == ChapterAudioStatus.PAUSED && existing != null && !isUrlExpired -> {
                SermonAudioPlaybackController.pause()
                resolvedPlayer.resume()
            }
            existing != null && !isUrlExpired && playbackState.status != ChapterAudioStatus.ERROR -> {
                SermonAudioPlaybackController.pause()
                resolvedPlayer.play(existing.audioUrl)
            }
            else -> {
                isFetchingUrl = true
                fetchError = null
                scope.launch {
                    val result = fetchAudio(bookId, chapter, versionAbbr)
                    isFetchingUrl = false
                    result.onSuccess { audio ->
                        cachedResponse = audio
                        SermonAudioPlaybackController.pause()
                        resolvedPlayer.play(audio.audioUrl)
                    }.onFailure { err ->
                        fetchError = err.message ?: "Audio unavailable right now"
                    }
                }
            }
        }
    }

    val gold = Color(0xFFFBD38D)
    val isLoading = isFetchingUrl || playbackState.status == ChapterAudioStatus.LOADING
    val isPlaying = playbackState.status == ChapterAudioStatus.PLAYING
    val narratorLabel = cachedResponse?.narrator?.takeIf { it.isNotBlank() }
        ?: version.audioNarrator?.takeIf { it.isNotBlank() }
        ?: versionAbbr
    val durationMs = playbackState.durationMs.coerceAtLeast(0L)
    val displayPosMs = (scrubMs ?: playbackState.positionMs).coerceIn(0L, durationMs.coerceAtLeast(1L))
    val activeError = fetchError ?: playbackState.errorMessage?.takeIf {
        playbackState.status == ChapterAudioStatus.ERROR
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF131D2E),
        border = BorderStroke(1.dp, Color(0x33FBD38D)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("chapter_audio_mini_bar"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x28FBD38D))
                    .clickable(onClick = ::startOrTogglePlayback)
                    .testTag("chapter_audio_play_pause"),
            ) {
                when {
                    isLoading -> {
                        GoldSpinningProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = gold,
                            strokeWidth = 2.dp,
                        )
                    }
                    isPlaying -> {
                        Canvas(modifier = Modifier.size(12.dp)) {
                            val barWidth = size.width * 0.28f
                            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            drawRoundRect(
                                color = gold,
                                topLeft = Offset(size.width * 0.14f, 0f),
                                size = Size(barWidth, size.height),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                color = gold,
                                topLeft = Offset(size.width * 0.58f, 0f),
                                size = Size(barWidth, size.height),
                                cornerRadius = radius,
                            )
                        }
                    }
                    else -> {
                        Canvas(modifier = Modifier.size(13.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * 0.18f, size.height * 0.08f)
                                lineTo(size.width * 0.92f, size.height * 0.5f)
                                lineTo(size.width * 0.18f, size.height * 0.92f)
                                close()
                            }
                            drawPath(path = path, color = gold)
                        }
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Listen · $narratorLabel",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (alternateAudioVersions.size > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.testTag("chapter_audio_version_switcher"),
                        ) {
                            alternateAudioVersions.forEach { option ->
                                val abbr = option.shortChipLabel
                                val selected = abbr.equals(versionAbbr, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) Color(0x2EFBD38D) else Color(0x14FFFFFF),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) gold else Color(0x28FFFFFF),
                                    ),
                                    elevation = 0.dp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            if (!selected) {
                                                onSelectAudioVersion(option)
                                            }
                                        }
                                        .testTag("chapter_audio_version_chip_$abbr"),
                                ) {
                                    Text(
                                        text = abbr,
                                        color = if (selected) gold else Color.White.copy(alpha = 0.78f),
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (durationMs > 0L) {
                        Text(
                            text = "${formatDurationMs(displayPosMs)} / ${formatDurationMs(durationMs)}",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }

                if (activeError != null) {
                    Text(
                        text = "Audio unavailable right now. Tap to retry.",
                        color = Color(0xFFF48B8B),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable(onClick = ::startOrTogglePlayback)
                            .testTag("chapter_audio_error"),
                    )
                } else if (durationMs > 0L && playbackState.status != ChapterAudioStatus.IDLE) {
                    Slider(
                        value = (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { fraction ->
                            scrubMs = (fraction * durationMs).toLong()
                        },
                        onValueChangeFinished = {
                            val target = scrubMs
                            scrubMs = null
                            if (target != null) {
                                resolvedPlayer.seekTo(target)
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = gold,
                            activeTrackColor = gold,
                            inactiveTrackColor = Color(0x33FFFFFF),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                    )
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val minStr = if (minutes < 10) "0$minutes" else minutes.toString()
    val secStr = if (seconds < 10) "0$seconds" else seconds.toString()
    return "$minStr:$secStr"
}
