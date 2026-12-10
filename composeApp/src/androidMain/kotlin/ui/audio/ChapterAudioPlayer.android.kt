package ui.audio

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import data.sermon.SermonPlaybackForegroundService
import email.kevinphillips.biblebible.cache.DriverFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

internal actual class PlatformChapterAudioPlayer(
    private val context: Context? = DriverFactory.context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ChapterAudioPlaybackState())
    actual val state: StateFlow<ChapterAudioPlaybackState> = _state.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var pollJob: Job? = null
    private var activeMetadata: AudioPlaybackMetadata? = null
    private var lastNotifiedStatus: ChapterAudioStatus? = null
    private var lastNotifiedDurationMs: Long = -1L

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val appContext = context?.applicationContext
            ?: throw IllegalStateException("Android application context is not initialized yet.")
        return ExoPlayer.Builder(appContext)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                    true,
                )
                setHandleAudioBecomingNoisy(true)
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        syncState(this@apply, playbackState)
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        syncState(this@apply, playbackState)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        pollJob?.cancel()
                        _state.value = _state.value.copy(
                            status = ChapterAudioStatus.ERROR,
                            errorMessage = error.localizedMessage ?: "Audio playback failed",
                        )
                        stopNotificationIfOwned()
                    }
                })
                exoPlayer = this
            }
    }

    private fun syncState(player: ExoPlayer, playbackState: Int, forceServiceSync: Boolean = false) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _state.value.durationMs
        val pos = player.currentPosition.coerceAtLeast(0L)
        val status = when {
            player.playerError != null -> ChapterAudioStatus.ERROR
            playbackState == Player.STATE_ENDED -> ChapterAudioStatus.ENDED
            playbackState == Player.STATE_BUFFERING -> ChapterAudioStatus.LOADING
            player.isPlaying -> ChapterAudioStatus.PLAYING
            playbackState == Player.STATE_READY && !player.playWhenReady -> ChapterAudioStatus.PAUSED
            playbackState == Player.STATE_READY -> ChapterAudioStatus.LOADING
            else -> ChapterAudioStatus.IDLE
        }
        _state.value = ChapterAudioPlaybackState(
            status = status,
            positionMs = if (status == ChapterAudioStatus.ENDED && duration > 0L) duration else pos,
            durationMs = duration,
            errorMessage = player.playerError?.localizedMessage,
        )
        if (status == ChapterAudioStatus.PLAYING) {
            startPositionPolling()
        } else {
            pollJob?.cancel()
        }

        if (status == ChapterAudioStatus.IDLE || status == ChapterAudioStatus.ERROR) {
            stopNotificationIfOwned()
        } else if (forceServiceSync || status != lastNotifiedStatus || (duration > 0L && duration != lastNotifiedDurationMs)) {
            pushForegroundNotification(
                isPlaying = status == ChapterAudioStatus.PLAYING || status == ChapterAudioStatus.LOADING,
                positionMs = _state.value.positionMs,
                durationMs = duration,
            )
            lastNotifiedStatus = status
            lastNotifiedDurationMs = duration
        }
    }

    private fun startPositionPolling() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                val player = exoPlayer ?: break
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _state.value.durationMs
                val pos = player.currentPosition.coerceAtLeast(0L)
                _state.value = _state.value.copy(
                    positionMs = pos,
                    durationMs = duration,
                )
                if (activeMetadata != null && duration > 0L && duration != lastNotifiedDurationMs) {
                    pushForegroundNotification(isPlaying = player.isPlaying, positionMs = pos, durationMs = duration)
                    lastNotifiedDurationMs = duration
                }
                delay(400L)
            }
        }
    }

    actual fun play(url: String, metadata: AudioPlaybackMetadata?) {
        scope.launch {
            activeMetadata = metadata
            lastNotifiedStatus = null
            lastNotifiedDurationMs = -1L
            _state.value = ChapterAudioPlaybackState(status = ChapterAudioStatus.LOADING)
            if (metadata != null) {
                registerServiceCallbacks()
                pushForegroundNotification(isPlaying = true, positionMs = 0L, durationMs = 0L)
            }
            runCatching {
                val player = ensurePlayer()
                val uri = if (url.startsWith("/")) Uri.fromFile(File(url)) else Uri.parse(url)
                player.setMediaItem(MediaItem.fromUri(uri))
                player.prepare()
                player.playWhenReady = true
                player.play()
            }.onFailure { err ->
                _state.value = ChapterAudioPlaybackState(
                    status = ChapterAudioStatus.ERROR,
                    errorMessage = err.message ?: "Unable to start audio playback",
                )
                stopNotificationIfOwned()
            }
        }
    }

    actual fun pause() {
        scope.launch {
            exoPlayer?.let { player ->
                player.playWhenReady = false
                player.pause()
                syncState(player, player.playbackState, forceServiceSync = true)
            }
        }
    }

    actual fun resume() {
        scope.launch {
            exoPlayer?.let { player ->
                player.playWhenReady = true
                player.play()
                syncState(player, player.playbackState, forceServiceSync = true)
            }
        }
    }

    actual fun seekTo(positionMs: Long) {
        scope.launch {
            exoPlayer?.let { player ->
                val target = positionMs.coerceAtLeast(0L)
                player.seekTo(target)
                _state.value = _state.value.copy(positionMs = target)
                pushForegroundNotification(
                    isPlaying = player.isPlaying,
                    positionMs = target,
                    durationMs = _state.value.durationMs,
                )
            }
        }
    }

    actual fun stop() {
        scope.launch {
            pollJob?.cancel()
            exoPlayer?.let { player ->
                player.stop()
                player.clearMediaItems()
            }
            stopNotificationIfOwned()
            activeMetadata = null
            lastNotifiedStatus = null
            lastNotifiedDurationMs = -1L
            _state.value = ChapterAudioPlaybackState()
        }
    }

    actual fun release() {
        pollJob?.cancel()
        exoPlayer?.let { player ->
            runCatching {
                player.stop()
                player.release()
            }
        }
        exoPlayer = null
        stopNotificationIfOwned()
        activeMetadata = null
        lastNotifiedStatus = null
        lastNotifiedDurationMs = -1L
        scope.cancel()
        _state.value = ChapterAudioPlaybackState()
    }

    private fun registerServiceCallbacks() {
        SermonPlaybackForegroundService.onPlayCallback = { resume() }
        SermonPlaybackForegroundService.onPauseCallback = { pause() }
        SermonPlaybackForegroundService.onSeekToCallback = { target -> seekTo(target) }
        SermonPlaybackForegroundService.onSkipByCallback = { delta ->
            val cur = _state.value
            val dur = cur.durationMs.coerceAtLeast(cur.positionMs).coerceAtLeast(1L)
            seekTo((cur.positionMs + delta).coerceIn(0L, dur))
        }
        SermonPlaybackForegroundService.onStopCallback = { stop() }
    }

    private fun pushForegroundNotification(
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
    ) {
        val meta = activeMetadata ?: return
        val appContext = context?.applicationContext ?: return
        SermonPlaybackForegroundService.updatePlayback(
            context = appContext,
            title = meta.title,
            subtitle = meta.subtitle,
            artist = meta.artist,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
        )
    }

    private fun stopNotificationIfOwned() {
        if (activeMetadata == null) return
        val appContext = context?.applicationContext ?: return
        SermonPlaybackForegroundService.onPlayCallback = null
        SermonPlaybackForegroundService.onPauseCallback = null
        SermonPlaybackForegroundService.onSeekToCallback = null
        SermonPlaybackForegroundService.onSkipByCallback = null
        SermonPlaybackForegroundService.onStopCallback = null
        SermonPlaybackForegroundService.stop(appContext)
    }
}

internal actual fun createPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer =
    PlatformChapterAudioPlayer(DriverFactory.context)

@Composable
internal actual fun rememberPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer {
    val context = LocalContext.current.applicationContext
    return remember(context) { PlatformChapterAudioPlayer(context) }
}
