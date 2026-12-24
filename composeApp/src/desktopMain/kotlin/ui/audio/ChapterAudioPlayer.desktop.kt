package ui.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal actual class PlatformChapterAudioPlayer {
    private val _state = MutableStateFlow(ChapterAudioPlaybackState())
    actual val state: StateFlow<ChapterAudioPlaybackState> = _state.asStateFlow()
    internal var lastPlayedUrl: String? = null
        private set
    internal var lastMetadata: AudioPlaybackMetadata? = null
        private set

    actual fun play(url: String, metadata: AudioPlaybackMetadata?) {
        lastPlayedUrl = url
        lastMetadata = metadata
        _state.value = ChapterAudioPlaybackState(
            status = ChapterAudioStatus.PLAYING,
            positionMs = 0L,
            durationMs = 120_000L,
        )
    }

    actual fun pause() {
        if (_state.value.status == ChapterAudioStatus.PLAYING) {
            _state.value = _state.value.copy(status = ChapterAudioStatus.PAUSED)
        }
    }

    actual fun resume() {
        if (_state.value.status == ChapterAudioStatus.PAUSED && lastPlayedUrl != null) {
            _state.value = _state.value.copy(status = ChapterAudioStatus.PLAYING)
        }
    }

    actual fun seekTo(positionMs: Long) {
        val maxDuration = _state.value.durationMs.coerceAtLeast(0L)
        _state.value = _state.value.copy(positionMs = positionMs.coerceIn(0L, maxDuration))
    }

    actual fun stop() {
        lastPlayedUrl = null
        lastMetadata = null
        _state.value = ChapterAudioPlaybackState()
    }

    actual fun release() {
        stop()
    }
}

internal actual fun createPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer =
    PlatformChapterAudioPlayer()

@Composable
internal actual fun rememberPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer {
    return remember { PlatformChapterAudioPlayer() }
}
