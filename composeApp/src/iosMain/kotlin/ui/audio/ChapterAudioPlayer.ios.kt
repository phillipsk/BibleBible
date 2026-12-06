@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ui.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.darwin.NSObjectProtocol

internal actual class PlatformChapterAudioPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(ChapterAudioPlaybackState())
    actual val state: StateFlow<ChapterAudioPlaybackState> = _state.asStateFlow()

    private var player: AVPlayer? = null
    private var endObserver: NSObjectProtocol? = null
    private var pollJob: Job? = null
    private var wantedPlaying: Boolean = false

    actual fun play(url: String) {
        scope.launch {
            clearPlayer()
            val trimmed = url.trim()
            val nsUrl = if (trimmed.startsWith("/")) {
                NSURL.fileURLWithPath(trimmed)
            } else {
                NSURL.URLWithString(trimmed)
            }
            if (nsUrl == null) {
                _state.value = ChapterAudioPlaybackState(
                    status = ChapterAudioStatus.ERROR,
                    errorMessage = "Invalid audio URL",
                )
                return@launch
            }
            activateAudioSession()
            val item = AVPlayerItem.playerItemWithURL(nsUrl)
            val avPlayer = AVPlayer.playerWithPlayerItem(item)
            player = avPlayer
            wantedPlaying = true
            _state.value = ChapterAudioPlaybackState(status = ChapterAudioStatus.LOADING)

            endObserver = NSNotificationCenter.defaultCenter.addObserverForName(
                name = AVPlayerItemDidPlayToEndTimeNotification,
                `object` = item,
                queue = NSOperationQueue.mainQueue,
            ) { _ ->
                wantedPlaying = false
                pollJob?.cancel()
                val durationMs = readItemDurationMs(item)
                _state.value = ChapterAudioPlaybackState(
                    status = ChapterAudioStatus.ENDED,
                    positionMs = durationMs,
                    durationMs = durationMs,
                )
            }

            avPlayer.play()
            startPolling()
        }
    }

    actual fun pause() {
        scope.launch {
            wantedPlaying = false
            player?.pause()
            val durationMs = readItemDurationMs(player?.currentItem)
            val posMs = readPlayerPositionMs(player)
            _state.value = _state.value.copy(
                status = ChapterAudioStatus.PAUSED,
                positionMs = posMs,
                durationMs = durationMs,
            )
        }
    }

    actual fun resume() {
        scope.launch {
            val avPlayer = player ?: return@launch
            activateAudioSession()
            wantedPlaying = true
            if (_state.value.status == ChapterAudioStatus.ENDED) {
                avPlayer.seekToTime(CMTimeMake(value = 0L, timescale = 1))
            }
            avPlayer.play()
            startPolling()
        }
    }

    actual fun seekTo(positionMs: Long) {
        scope.launch {
            val target = positionMs.coerceAtLeast(0L)
            player?.seekToTime(CMTimeMake(value = target, timescale = 1000))
            _state.value = _state.value.copy(positionMs = target)
        }
    }

    actual fun stop() {
        scope.launch {
            clearPlayer()
            _state.value = ChapterAudioPlaybackState()
        }
    }

    actual fun release() {
        clearPlayer()
        scope.cancel()
        _state.value = ChapterAudioPlaybackState()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val avPlayer = player ?: break
                val item = avPlayer.currentItem
                if (item?.status == AVPlayerItemStatusFailed) {
                    wantedPlaying = false
                    _state.value = ChapterAudioPlaybackState(
                        status = ChapterAudioStatus.ERROR,
                        errorMessage = item.error?.localizedDescription ?: "Audio playback failed",
                    )
                    break
                }
                val durationMs = readItemDurationMs(item)
                val posMs = readPlayerPositionMs(avPlayer)
                val nextStatus = when {
                    !wantedPlaying && _state.value.status == ChapterAudioStatus.ENDED -> ChapterAudioStatus.ENDED
                    !wantedPlaying -> ChapterAudioStatus.PAUSED
                    avPlayer.timeControlStatus == AVPlayerTimeControlStatusPlaying -> ChapterAudioStatus.PLAYING
                    item?.status == AVPlayerItemStatusReadyToPlay && avPlayer.timeControlStatus == AVPlayerTimeControlStatusPlaying ->
                        ChapterAudioStatus.PLAYING
                    else -> ChapterAudioStatus.LOADING
                }
                _state.value = ChapterAudioPlaybackState(
                    status = nextStatus,
                    positionMs = posMs,
                    durationMs = durationMs,
                )
                delay(400L)
            }
        }
    }

    private fun clearPlayer() {
        wantedPlaying = false
        pollJob?.cancel()
        pollJob = null
        endObserver?.let { observer ->
            NSNotificationCenter.defaultCenter.removeObserver(observer)
        }
        endObserver = null
        player?.pause()
        player?.replaceCurrentItemWithPlayerItem(null)
        player = null
    }

    private fun activateAudioSession() {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)
        }
    }

    private fun readPlayerPositionMs(avPlayer: AVPlayer?): Long {
        val p = avPlayer ?: return _state.value.positionMs
        val seconds = CMTimeGetSeconds(p.currentTime())
        return if (!seconds.isNaN() && !seconds.isInfinite() && seconds >= 0.0) {
            (seconds * 1000.0).toLong()
        } else {
            _state.value.positionMs
        }
    }

    private fun readItemDurationMs(item: AVPlayerItem?): Long {
        val currentItem = item ?: return _state.value.durationMs
        val seconds = CMTimeGetSeconds(currentItem.duration)
        return if (!seconds.isNaN() && !seconds.isInfinite() && seconds > 0.0) {
            (seconds * 1000.0).toLong()
        } else {
            _state.value.durationMs
        }
    }
}

@Composable
internal actual fun rememberPlatformChapterAudioPlayer(): PlatformChapterAudioPlayer {
    return remember { PlatformChapterAudioPlayer() }
}
