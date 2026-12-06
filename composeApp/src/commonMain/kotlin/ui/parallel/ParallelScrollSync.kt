package ui.parallel

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import data.bible.isRtlVersion
import data.notifications.findVerseCharacterOffset
import kotlin.math.roundToInt

internal const val PARALLEL_WIDE_BREAKPOINT_DP = 600

internal fun isParallelWideLayout(maxWidth: Dp): Boolean =
    maxWidth >= PARALLEL_WIDE_BREAKPOINT_DP.dp

internal enum class ParallelPaneId {
    PRIMARY,
    SECONDARY,
}

@Stable
internal class ParallelScrollSyncCoordinator {
    var activeLeader: ParallelPaneId? = null
        private set

    var programmaticScrollTarget: ParallelPaneId? = null
        private set

    private val expectedProgrammaticValues = mutableMapOf<ParallelPaneId, Int>()

    fun onUserScrollStateChanged(pane: ParallelPaneId, isScrollInProgress: Boolean) {
        if (isScrollInProgress) {
            if (programmaticScrollTarget != pane) {
                activeLeader = pane
            }
        } else if (activeLeader == pane) {
            activeLeader = null
        }
    }

    fun consumeExpectedProgrammaticValue(pane: ParallelPaneId, currentValue: Int): Boolean {
        if (programmaticScrollTarget == pane) return true
        val expected = expectedProgrammaticValues[pane]
        if (expected != null && expected == currentValue) {
            expectedProgrammaticValues.remove(pane)
            return true
        }
        return false
    }

    fun shouldSyncFrom(source: ParallelPaneId, targetIsScrolling: Boolean = false): Boolean {
        if (programmaticScrollTarget != null) return false
        if (targetIsScrolling && activeLeader != source) return false
        return activeLeader == null || activeLeader == source
    }

    suspend fun runProgrammaticScroll(
        target: ParallelPaneId,
        targetOffset: Int,
        scrollToOffset: suspend (Int) -> Int,
    ) {
        programmaticScrollTarget = target
        expectedProgrammaticValues[target] = targetOffset
        try {
            val actual = scrollToOffset(targetOffset)
            expectedProgrammaticValues[target] = actual
        } finally {
            if (programmaticScrollTarget == target) {
                programmaticScrollTarget = null
            }
        }
    }

    fun reset() {
        activeLeader = null
        programmaticScrollTarget = null
        expectedProgrammaticValues.clear()
    }
}

internal fun extractVerseLineTops(
    textLayout: TextLayoutResult?,
    verseRanges: Map<Int, IntRange>,
    rawText: String? = null,
    version: String = "",
): Map<Int, Float> {
    if (textLayout == null || textLayout.lineCount == 0) return emptyMap()
    val maxIdx = (textLayout.layoutInput.text.length - 1).coerceAtLeast(0)
    if (verseRanges.isNotEmpty()) {
        val tops = LinkedHashMap<Int, Float>(verseRanges.size)
        verseRanges.forEach { (verseNum, range) ->
            val startIdx = range.first.coerceIn(0, maxIdx)
            val line = textLayout.getLineForOffset(startIdx)
            tops[verseNum] = textLayout.getLineTop(line)
        }
        return tops
    }
    val text = rawText?.takeIf { it.isNotBlank() } ?: textLayout.layoutInput.text.text
    if (text.isBlank()) return emptyMap()
    val pattern = if (isRtlVersion(version)) Regex("(?:^|\\n)(\\d+)\\s") else Regex("\\[(\\d+)]")
    val tops = LinkedHashMap<Int, Float>()
    pattern.findAll(text).forEach { match ->
        val verseNum = match.groupValues[1].toIntOrNull() ?: return@forEach
        val offset = findVerseCharacterOffset(text, verseNum, version)
            ?: if (verseNum == 1) 0 else match.range.first
        val clamped = offset.coerceIn(0, maxIdx)
        val line = textLayout.getLineForOffset(clamped)
        if (!tops.containsKey(verseNum)) {
            tops[verseNum] = textLayout.getLineTop(line)
        }
    }
    return tops
}

internal fun computeSyncedScrollOffset(
    sourceScroll: Int,
    sourceMaxScroll: Int,
    targetMaxScroll: Int,
    sourceVerseTops: Map<Int, Float>,
    targetVerseTops: Map<Int, Float>,
    contentInsetPx: Float = 0f,
): Int {
    if (targetMaxScroll <= 0 || targetMaxScroll == Int.MAX_VALUE) return 0
    if (sourceScroll <= 0) return 0
    if (sourceMaxScroll in 1 until Int.MAX_VALUE && sourceScroll >= sourceMaxScroll) {
        return targetMaxScroll
    }

    if (sourceVerseTops.isNotEmpty() && targetVerseTops.isNotEmpty()) {
        val sourceEntries = sourceVerseTops.entries.sortedBy { it.key }
        val sourceTextY = (sourceScroll - contentInsetPx).coerceAtLeast(0f)

        var anchorIndex = 0
        for (i in sourceEntries.indices) {
            if (sourceEntries[i].value <= sourceTextY) {
                anchorIndex = i
            } else {
                break
            }
        }
        val currentSource = sourceEntries[anchorIndex]
        val nextSource = sourceEntries.getOrNull(anchorIndex + 1)
        val fractionInVerse = if (nextSource != null && nextSource.value > currentSource.value) {
            ((sourceTextY - currentSource.value) / (nextSource.value - currentSource.value)).coerceIn(0f, 1f)
        } else {
            0f
        }

        val targetSorted = targetVerseTops.entries.sortedBy { it.key }
        val targetStartEntry = targetVerseTops[currentSource.key]?.let { currentSource.key to it }
            ?: targetSorted.lastOrNull { it.key <= currentSource.key }?.let { it.key to it.value }
            ?: targetSorted.firstOrNull()?.let { it.key to it.value }

        if (targetStartEntry != null) {
            val targetNextTop = nextSource?.let { targetVerseTops[it.key] }
                ?: targetSorted.firstOrNull { it.key > targetStartEntry.first }?.value
            val interpolatedY = if (targetNextTop != null && targetNextTop > targetStartEntry.second) {
                targetStartEntry.second + (targetNextTop - targetStartEntry.second) * fractionInVerse
            } else {
                targetStartEntry.second
            }
            return (interpolatedY + contentInsetPx).roundToInt().coerceIn(0, targetMaxScroll)
        }
    }

    if (sourceMaxScroll <= 0 || sourceMaxScroll == Int.MAX_VALUE) return 0
    val ratio = (sourceScroll.toFloat() / sourceMaxScroll.toFloat()).coerceIn(0f, 1f)
    return (ratio * targetMaxScroll.toFloat()).roundToInt().coerceIn(0, targetMaxScroll)
}
