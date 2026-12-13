package ui.parallel

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import data.bible.isRtlVersion
import data.notifications.findVerseCharacterOffset
import data.notifications.findVerseCharacterRange
import kotlin.math.abs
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

internal fun computeCenteredVerseScrollOffset(
    textLayout: TextLayoutResult,
    verseRanges: Map<Int, IntRange>,
    rawText: String?,
    version: String,
    targetVerseStart: Int,
    targetVerseEnd: Int,
    viewportHeightPx: Int,
    maxScroll: Int,
    contentInsetPx: Float,
): Int? {
    if (textLayout.lineCount == 0 || viewportHeightPx <= 0 || maxScroll == Int.MAX_VALUE) return null
    val safeStart = targetVerseStart.coerceAtLeast(1)
    val safeEnd = targetVerseEnd.coerceAtLeast(safeStart)
    val mappedRanges = (safeStart..safeEnd).mapNotNull { verseRanges[it] }
    val verseRange = when {
        mappedRanges.isNotEmpty() -> mappedRanges.first().first..mappedRanges.last().last
        verseRanges.isNotEmpty() -> verseRanges.entries.minByOrNull { abs(it.key - safeStart) }?.value
        else -> {
            val text = rawText?.takeIf { it.isNotBlank() } ?: textLayout.layoutInput.text.text
            findVerseCharacterRange(
                chapterText = text,
                verseStart = safeStart,
                verseEnd = safeEnd,
                version = version,
            ) ?: findVerseCharacterOffset(
                chapterText = text,
                verseNumber = safeStart,
                version = version,
            )?.let { it..it }
                ?: if (safeStart == 1) 0..0 else null
        }
    } ?: return null

    val maxIdx = (textLayout.layoutInput.text.length - 1).coerceAtLeast(0)
    val startIdx = verseRange.first.coerceIn(0, maxIdx)
    val endIdx = verseRange.last.coerceIn(startIdx, maxIdx)
    val startLine = textLayout.getLineForOffset(startIdx)
    val endLine = textLayout.getLineForOffset(endIdx)
    val verseMidY = (textLayout.getLineTop(startLine) + textLayout.getLineBottom(endLine)) / 2f + contentInsetPx
    return (verseMidY - viewportHeightPx / 2f)
        .roundToInt()
        .coerceIn(0, maxScroll.coerceAtLeast(0))
}

internal fun computeCenteredLazyItemOffset(
    viewportHeightPx: Int,
    itemHeightPx: Int,
): Int {
    if (viewportHeightPx <= 0 || itemHeightPx <= 0) return 0
    return -((viewportHeightPx - itemHeightPx) / 2).coerceAtLeast(0)
}

internal fun resolveTappedVerseNumber(
    tapOffset: Offset,
    textLayout: TextLayoutResult?,
    verseRanges: Map<Int, IntRange>,
): Int? {
    if (textLayout == null || verseRanges.isEmpty() || textLayout.lineCount == 0) return null
    val charOffset = textLayout.getOffsetForPosition(tapOffset)
    verseRanges.entries.firstOrNull { (_, range) -> charOffset in range }?.key?.let { return it }
    return verseRanges.entries.minByOrNull { (_, range) ->
        when {
            charOffset < range.first -> range.first - charOffset
            charOffset > range.last -> charOffset - range.last
            else -> 0
        }
    }?.key
}
