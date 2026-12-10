package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ui.audio.AudioPlaybackMetadata
import ui.audio.ChapterAudioPlaybackState
import ui.audio.ChapterAudioStatus
import ui.audio.PlatformChapterAudioPlayer
import ui.audio.createPlatformChapterAudioPlayer

internal enum class SermonTrackSelection(val label: String) {
    AI_RECAP("AI Studio Recap"),
    VOICE_FOCUS("DeepFilterNet3"),
    ORIGINAL("Local Recording"),
}

/**
 * Process-scoped audio playback controller for Sermon Companion so playing a sermon
 * persists across Home, Reader, and Plans screens and updates lock screen transport controls.
 */
internal object SermonAudioPlaybackController {
    private var scope: CoroutineScope? = null
    private var overridePlayer: PlatformChapterAudioPlayer? = null
    private var defaultPlayer: PlatformChapterAudioPlayer? = null
    private var pendingSeekMs: Long? = null
    private var stateObserverJob: Job? = null
    private var sawNonIdleState: Boolean = false

    var activeSermon by mutableStateOf<SavedSermonRecord?>(null)
        private set

    var activeTrack by mutableStateOf(SermonTrackSelection.AI_RECAP)
        private set

    var activeTimestampSec by mutableStateOf<Int?>(null)
        private set

    val hasActiveSession: Boolean
        get() = activeSermon != null

    val playbackState: StateFlow<ChapterAudioPlaybackState>
        get() = currentPlayer().state

    private fun currentScope(): CoroutineScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default).also {
        scope = it
    }

    private fun currentPlayer(): PlatformChapterAudioPlayer =
        overridePlayer ?: defaultPlayer ?: createPlatformChapterAudioPlayer().also { created ->
            defaultPlayer = created
        }

    fun preferredTrackFor(sermon: SavedSermonRecord): SermonTrackSelection = when {
        !sermon.localRecapPath.isNullOrBlank() -> SermonTrackSelection.AI_RECAP
        !sermon.localVoiceFocusPath.isNullOrBlank() -> SermonTrackSelection.VOICE_FOCUS
        else -> SermonTrackSelection.ORIGINAL
    }

    fun resolveTrackPath(sermon: SavedSermonRecord, choice: SermonTrackSelection): String? = when (choice) {
        SermonTrackSelection.AI_RECAP -> sermon.localRecapPath
            ?: sermon.localVoiceFocusPath
            ?: sermon.localOriginalPath.takeIf { it.isNotBlank() }
        SermonTrackSelection.VOICE_FOCUS -> sermon.localVoiceFocusPath
            ?: sermon.localOriginalPath.takeIf { it.isNotBlank() }
        SermonTrackSelection.ORIGINAL -> sermon.localOriginalPath.takeIf { it.isNotBlank() }
    }

    fun playTrack(
        sermon: SavedSermonRecord,
        choice: SermonTrackSelection = preferredTrackFor(sermon),
        seekSeconds: Int? = null,
    ) {
        val path = resolveTrackPath(sermon, choice) ?: return
        activeSermon = sermon
        activeTrack = choice
        sawNonIdleState = false
        if (seekSeconds != null && seekSeconds > 0) {
            activeTimestampSec = seekSeconds
            pendingSeekMs = seekSeconds * 1000L
        } else {
            activeTimestampSec = null
            pendingSeekMs = null
        }

        val player = currentPlayer()
        val metadata = AudioPlaybackMetadata(
            title = sermon.title.ifBlank { "Sunday Sermon Notes" },
            subtitle = choice.label,
            artist = "BibleBible",
        )
        ensureObservingPlayer(player)
        player.play(path, metadata)
        applyPendingSeekIfReady(player, player.state.value)
    }

    fun togglePlayPause() {
        val sermon = activeSermon ?: return
        when (playbackState.value.status) {
            ChapterAudioStatus.PLAYING -> pause()
            ChapterAudioStatus.PAUSED -> resume()
            ChapterAudioStatus.ENDED, ChapterAudioStatus.IDLE, ChapterAudioStatus.ERROR -> playTrack(sermon, activeTrack)
            ChapterAudioStatus.LOADING -> Unit
        }
    }

    fun pause() {
        if (!hasActiveSession) return
        currentPlayer().pause()
    }

    fun resume() {
        val sermon = activeSermon ?: return
        if (playbackState.value.status == ChapterAudioStatus.ENDED ||
            playbackState.value.status == ChapterAudioStatus.IDLE
        ) {
            playTrack(sermon, activeTrack)
        } else {
            currentPlayer().resume()
        }
    }

    fun seekTo(positionMs: Long) {
        if (!hasActiveSession) return
        pendingSeekMs = null
        currentPlayer().seekTo(positionMs)
    }

    fun skipBy(deltaMs: Long) {
        if (!hasActiveSession) return
        val cur = playbackState.value
        val dur = cur.durationMs.coerceAtLeast(cur.positionMs).coerceAtLeast(1L)
        val target = (cur.positionMs + deltaMs).coerceIn(0L, dur)
        seekTo(target)
    }

    fun stop() {
        pendingSeekMs = null
        sawNonIdleState = false
        activeTimestampSec = null
        activeSermon = null
        stateObserverJob?.cancel()
        stateObserverJob = null
        val p = overridePlayer ?: defaultPlayer
        p?.stop()
    }

    fun clearIfDeleted(sermonId: String) {
        if (activeSermon?.id == sermonId) {
            stop()
        }
    }

    fun syncUpdatedSermon(updated: SavedSermonRecord) {
        val current = activeSermon ?: return
        if (current.id == updated.id ||
            (updated.localOriginalPath.isNotBlank() && updated.localOriginalPath == current.localOriginalPath)
        ) {
            activeSermon = updated
        }
    }

    private fun ensureObservingPlayer(player: PlatformChapterAudioPlayer) {
        stateObserverJob?.cancel()
        stateObserverJob = currentScope().launch {
            player.state.collect { st ->
                if (st.status != ChapterAudioStatus.IDLE) {
                    sawNonIdleState = true
                    applyPendingSeekIfReady(player, st)
                } else if (sawNonIdleState && activeSermon != null) {
                    sawNonIdleState = false
                    pendingSeekMs = null
                    activeTimestampSec = null
                    activeSermon = null
                }
            }
        }
    }

    private fun applyPendingSeekIfReady(
        player: PlatformChapterAudioPlayer,
        state: ChapterAudioPlaybackState,
    ) {
        val targetMs = pendingSeekMs ?: return
        if (state.status == ChapterAudioStatus.PLAYING || state.durationMs > 0L) {
            pendingSeekMs = null
            player.seekTo(targetMs)
        }
    }

    internal fun configureForTesting(player: PlatformChapterAudioPlayer? = null) {
        stateObserverJob?.cancel()
        stateObserverJob = null
        overridePlayer = player
    }

    internal fun resetForTesting() {
        stop()
        stateObserverJob?.cancel()
        stateObserverJob = null
        overridePlayer?.release()
        overridePlayer = null
        defaultPlayer?.release()
        defaultPlayer = null
        activeTrack = SermonTrackSelection.AI_RECAP
    }
}
