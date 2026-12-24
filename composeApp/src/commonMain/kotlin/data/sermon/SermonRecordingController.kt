package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.analytics.AnalyticsTracker
import data.bible.currentTimeMillis
import data.diagnostics.DebugLog

internal data class StoppedSermonCapture(
    val file: RecordedSermonFile,
    val outputMode: SermonOutputMode,
    val bookmarks: List<Int>,
    val browsedScriptures: List<SermonScriptureTimestampDto>,
)

/**
 * Process-scoped state holder for an active sermon recording so minimizing to the Bible Reader,
 * rotating the screen, or backgrounding the app never cancels or loses an ongoing capture.
 */
internal object SermonRecordingController {
    var isRecording by mutableStateOf(false)
    var isProcessing by mutableStateOf(false)
    var pendingStopFromFloatingBar by mutableStateOf(false)
    var activeSermonId by mutableStateOf<String?>(null)
    var activeFilePath by mutableStateOf<String?>(null)
    var startedAtMs by mutableStateOf(0L)
    var selectedMode by mutableStateOf(SermonOutputMode.BOTH)
    var errorMessage by mutableStateOf<String?>(null)
    val userBookmarks = mutableStateListOf<Int>()
    val browsedScriptures = mutableStateListOf<SermonScriptureTimestampDto>()

    fun currentElapsedSec(nowMs: Long = currentTimeMillis()): Int {
        if (!isRecording || startedAtMs <= 0L) return 0
        return ((nowMs - startedAtMs) / 1000L).toInt().coerceAtLeast(0)
    }

    fun startRecording(
        recorder: PlatformSermonRecorder = SermonRepository.recorder(),
        nowMs: Long = currentTimeMillis(),
    ): Result<String> {
        val existingPath = activeFilePath
        if (isRecording && !existingPath.isNullOrBlank()) {
            return Result.success(existingPath)
        }
        SermonAudioPlaybackController.stop()
        val sermonId = "sermon_$nowMs"
        userBookmarks.clear()
        browsedScriptures.clear()
        return recorder.startRecording(sermonId)
            .onSuccess { path ->
                isRecording = true
                pendingStopFromFloatingBar = false
                activeSermonId = sermonId
                activeFilePath = path
                startedAtMs = nowMs
                errorMessage = null
                DebugLog.d("Sermon", "record_start", "sermonId" to sermonId, "mode" to selectedMode.wireValue)
                AnalyticsTracker.track("sermon_recording_started", "sermons")
            }
            .onFailure { err ->
                isRecording = false
                activeSermonId = null
                activeFilePath = null
                startedAtMs = 0L
                errorMessage = err.message ?: "Unable to access microphone."
                DebugLog.w("Sermon", "record_start_error", "reason" to errorMessage)
            }
    }

    fun addBookmark(nowMs: Long = currentTimeMillis()) {
        if (!isRecording) return
        userBookmarks.add(currentElapsedSec(nowMs))
    }

    /**
     * Records a Bible book/chapter opened while a recording is running, tagged with elapsed seconds.
     * Avoids duplicate spam if the reader emits repeated updates within 30 seconds for the same chapter.
     */
    fun recordBrowsedScripture(
        bookUsfm: String,
        bookName: String,
        chapter: Int,
        verseStart: Int = 1,
        nowMs: Long = currentTimeMillis(),
    ) {
        if (!isRecording) return
        val cleanUsfm = bookUsfm.trim().uppercase()
        if (cleanUsfm.isEmpty() || chapter < 1) return
        val elapsed = currentElapsedSec(nowMs)
        val last = browsedScriptures.lastOrNull()
        if (last != null &&
            last.bookUsfm.equals(cleanUsfm, ignoreCase = true) &&
            last.chapter == chapter &&
            (elapsed - last.timestampSeconds) < 30
        ) {
            return
        }
        val cleanName = bookName.trim().ifEmpty { cleanUsfm }
        val safeVerse = verseStart.coerceAtLeast(1)
        browsedScriptures.add(
            SermonScriptureTimestampDto(
                reference = if (safeVerse > 1) "$cleanName $chapter:$safeVerse" else "$cleanName $chapter",
                bookUsfm = cleanUsfm,
                chapter = chapter,
                verseStart = safeVerse,
                verseEnd = safeVerse,
                timestampSeconds = elapsed,
                contextSnippet = "Opened while listening",
            )
        )
    }

    fun stopRecording(
        recorder: PlatformSermonRecorder = SermonRepository.recorder(),
    ): Result<StoppedSermonCapture> {
        val result = recorder.stopRecording()
        if (result.isSuccess) {
            val file = result.getOrThrow()
            val capture = StoppedSermonCapture(
                file = file,
                outputMode = selectedMode,
                bookmarks = userBookmarks.toList(),
                browsedScriptures = browsedScriptures.toList(),
            )
            DebugLog.d(
                "Sermon",
                "record_stop",
                "durationSec" to file.durationSec,
                "bytes" to file.byteCount,
                "bookmarks" to capture.bookmarks.size,
                "browsedScriptures" to capture.browsedScriptures.size,
            )
            clearActiveSessionState()
            return Result.success(capture)
        }
        errorMessage = result.exceptionOrNull()?.message ?: "Unable to stop active recording."
        DebugLog.w("Sermon", "record_stop_error", "reason" to errorMessage)
        return Result.failure(result.exceptionOrNull() ?: IllegalStateException("Unable to stop active recording."))
    }

    fun discardRecording(recorder: PlatformSermonRecorder = SermonRepository.recorder()) {
        runCatching { recorder.cancelRecording() }
        clearActiveSessionState()
    }

    private fun clearActiveSessionState() {
        isRecording = false
        pendingStopFromFloatingBar = false
        activeSermonId = null
        activeFilePath = null
        startedAtMs = 0L
        userBookmarks.clear()
        browsedScriptures.clear()
    }

    internal fun resetForTesting() {
        clearActiveSessionState()
        isProcessing = false
        selectedMode = SermonOutputMode.BOTH
        errorMessage = null
    }
}
