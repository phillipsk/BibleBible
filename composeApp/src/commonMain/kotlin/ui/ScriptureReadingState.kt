package ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.abs
import kotlin.math.roundToInt

/** A location in the text, independent of screen width, density, and font size. */
internal data class ScriptureAnchor(val character: Int = 0, val lineFraction: Float = 0f)

internal data class CenteredReadingAnchor(
    val verseNumber: Int? = null,
    val verseFraction: Float = 0.5f,
    val characterOffset: Int = 0,
    val lineFraction: Float = 0.5f,
    val scrollProgress: Float = 0f,
    val atTop: Boolean = false,
)

internal data class PendingVersionScrollRestore(
    val id: Long,
    val bookId: Int,
    val chapterId: Int,
    val targetVersion: String,
    val anchor: CenteredReadingAnchor,
)

@Stable
internal class ScriptureReadingState(initialAnchor: ScriptureAnchor = ScriptureAnchor()) {
    var anchor by mutableStateOf(initialAnchor)
        private set

    internal var layout: TextLayoutResult? = null
    internal var restoring = true
    internal var contentInset = 0
    internal var restoredScrollOffset: Int? = null
    internal var zooming = false
    internal var awaitingZoomRestore = false
    internal var zoomReleaseGeneration by mutableIntStateOf(0)
        private set
    internal var pendingCenteredRestore: CenteredReadingAnchor? = null
    internal var restorationGeneration by mutableIntStateOf(0)
        private set

    internal fun beginZoom(scrollOffset: Int) {
        if (zooming) return
        capture(scrollOffset)
        zooming = true
    }

    internal fun endZoom() {
        if (!zooming) return
        zooming = false
        awaitingZoomRestore = true
        restoring = true
        zoomReleaseGeneration += 1
    }

    internal fun beginCenteredFontChange(centeredAnchor: CenteredReadingAnchor?) {
        if (centeredAnchor != null && pendingCenteredRestore == null) {
            pendingCenteredRestore = centeredAnchor
            restoring = true
            restoredScrollOffset = null
        }
    }

    internal fun syncTopAnchorAfterCenteredRestore(scrollOffset: Int, textLayout: TextLayoutResult) {
        if (textLayout.lineCount > 0) {
            val textOffset = (scrollOffset - contentInset).coerceAtLeast(0)
            val line = textLayout.getLineForVerticalPosition(textOffset.toFloat())
            val top = textLayout.getLineTop(line)
            val height = textLayout.getLineBottom(line) - top
            anchor = ScriptureAnchor(
                character = textLayout.getLineStart(line),
                lineFraction = if (height > 0) ((textOffset - top) / height).coerceIn(0f, 1f) else 0f,
            )
        }
        restoredScrollOffset = scrollOffset
        restoring = false
        restorationGeneration += 1
    }

    internal fun markRestoreFinished() {
        restoring = false
        restorationGeneration += 1
    }

    internal fun beginScrollInteraction() {
        if (!restoring && !zooming && !awaitingZoomRestore) {
            restoredScrollOffset = null
        }
    }

    internal fun jumpToOffset(characterOffset: Int) {
        restoring = true
        zooming = false
        awaitingZoomRestore = false
        restoredScrollOffset = null
        anchor = ScriptureAnchor(character = characterOffset.coerceAtLeast(0), lineFraction = 0f)
    }

    fun capture(scrollOffset: Int) {
        val textLayout = layout ?: return
        if (restoring || zooming || awaitingZoomRestore || restoredScrollOffset != null || textLayout.lineCount == 0) return
        val textOffset = (scrollOffset - contentInset).coerceAtLeast(0)
        val line = textLayout.getLineForVerticalPosition(textOffset.toFloat())
        val top = textLayout.getLineTop(line)
        val height = textLayout.getLineBottom(line) - top
        anchor = ScriptureAnchor(
            character = textLayout.getLineStart(line),
            lineFraction = if (height > 0) ((textOffset - top) / height).coerceIn(0f, 1f) else 0f
        )
    }

    fun scrollOffset(textLayout: TextLayoutResult): Int {
        if (textLayout.lineCount == 0) return 0
        if (anchor.character == 0 && anchor.lineFraction == 0f) return 0
        val character = anchor.character.coerceIn(0, textLayout.layoutInput.text.length)
        val line = textLayout.getLineForOffset(character)
        val top = textLayout.getLineTop(line)
        val height = textLayout.getLineBottom(line) - top
        return (top + height * anchor.lineFraction.coerceIn(0f, 1f)).roundToInt().coerceAtLeast(0) + contentInset
    }

    companion object {
        val Saver = listSaver<ScriptureReadingState, Any>(
            save = { listOf(it.anchor.character, it.anchor.lineFraction) },
            restore = { ScriptureReadingState(ScriptureAnchor(it[0] as Int, it[1] as Float)) }
        )
    }
}

@Composable
internal fun rememberScriptureReadingState(initialAnchor: ScriptureAnchor = ScriptureAnchor()): ScriptureReadingState =
    rememberSaveable(saver = ScriptureReadingState.Saver) { ScriptureReadingState(initialAnchor) }

internal fun captureCenteredReadingAnchor(
    scrollOffset: Int,
    maxScroll: Int,
    viewportHeight: Int,
    contentInset: Int,
    textLayout: TextLayoutResult,
    verseRanges: Map<Int, IntRange>,
): CenteredReadingAnchor? {
    if (viewportHeight <= 0 || textLayout.lineCount == 0) return null
    if (scrollOffset <= 0) {
        return CenteredReadingAnchor(
            verseNumber = verseRanges.keys.minOrNull(),
            verseFraction = 0f,
            characterOffset = 0,
            lineFraction = 0f,
            scrollProgress = 0f,
            atTop = true,
        )
    }

    val maxY = textLayout.size.height.toFloat().coerceAtLeast(0f)
    val centerTextY = (scrollOffset + viewportHeight / 2f - contentInset).coerceIn(0f, maxY)
    val centerLine = textLayout.getLineForVerticalPosition(centerTextY)
    val lineTop = textLayout.getLineTop(centerLine)
    val lineHeight = textLayout.getLineBottom(centerLine) - lineTop
    val lineFraction = if (lineHeight > 0f) ((centerTextY - lineTop) / lineHeight).coerceIn(0f, 1f) else 0f

    val centerX = (textLayout.getLineLeft(centerLine) + textLayout.getLineRight(centerLine)) / 2f
    val maxCharIdx = (textLayout.layoutInput.text.length - 1).coerceAtLeast(0)
    val characterOffset = textLayout.getOffsetForPosition(Offset(centerX, centerTextY)).coerceIn(0, maxCharIdx)

    val verseNumber = resolveVerseAtCenter(
        textLayout = textLayout,
        verseRanges = verseRanges,
        characterOffset = characterOffset,
        centerTextY = centerTextY,
    )
    val verseFraction = verseNumber?.let { vNum ->
        verseRanges[vNum]?.let { range ->
            val (vTop, vBottom) = verseVerticalSpan(textLayout, range)
            val span = (vBottom - vTop).coerceAtLeast(1f)
            ((centerTextY - vTop) / span).coerceIn(0f, 1f)
        }
    } ?: 0.5f

    val scrollProgress = if (maxScroll > 0 && maxScroll != Int.MAX_VALUE) {
        (scrollOffset.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    return CenteredReadingAnchor(
        verseNumber = verseNumber,
        verseFraction = verseFraction,
        characterOffset = characterOffset,
        lineFraction = lineFraction,
        scrollProgress = scrollProgress,
        atTop = false,
    )
}

internal fun resolveCenteredScrollOffset(
    anchor: CenteredReadingAnchor,
    textLayout: TextLayoutResult,
    verseRanges: Map<Int, IntRange>,
    viewportHeight: Int,
    contentInset: Int,
    maxScroll: Int,
    preferVerse: Boolean,
): Int {
    if (anchor.atTop || textLayout.lineCount == 0 || viewportHeight <= 0) return 0
    val clampedMax = if (maxScroll == Int.MAX_VALUE) Int.MAX_VALUE else maxScroll.coerceAtLeast(0)

    if (preferVerse) {
        if (anchor.verseNumber != null && verseRanges.isNotEmpty()) {
            val targetRange = verseRanges[anchor.verseNumber]
                ?: verseRanges.keys.minByOrNull { abs(it - anchor.verseNumber) }?.let { verseRanges[it] }
            if (targetRange != null) {
                val (vTop, vBottom) = verseVerticalSpan(textLayout, targetRange)
                val targetTextY = vTop + (vBottom - vTop) * anchor.verseFraction.coerceIn(0f, 1f)
                return (targetTextY + contentInset - viewportHeight / 2f)
                    .roundToInt()
                    .coerceIn(0, clampedMax)
            }
        }
        return if (clampedMax != Int.MAX_VALUE) {
            (clampedMax * anchor.scrollProgress.coerceIn(0f, 1f)).roundToInt().coerceIn(0, clampedMax)
        } else {
            0
        }
    }

    val charOffset = anchor.characterOffset.coerceIn(0, textLayout.layoutInput.text.length)
    val line = textLayout.getLineForOffset(charOffset)
    val lineTop = textLayout.getLineTop(line)
    val lineHeight = textLayout.getLineBottom(line) - lineTop
    val targetTextY = lineTop + lineHeight * anchor.lineFraction.coerceIn(0f, 1f)
    return (targetTextY + contentInset - viewportHeight / 2f)
        .roundToInt()
        .coerceIn(0, clampedMax)
}

private fun resolveVerseAtCenter(
    textLayout: TextLayoutResult,
    verseRanges: Map<Int, IntRange>,
    characterOffset: Int,
    centerTextY: Float,
): Int? {
    if (verseRanges.isEmpty()) return null
    for ((verseNum, range) in verseRanges) {
        if (characterOffset in range) return verseNum
    }
    var bestVerse: Int? = null
    var bestDistance = Float.MAX_VALUE
    var bestMidDistance = Float.MAX_VALUE
    for ((verseNum, range) in verseRanges) {
        val (vTop, vBottom) = verseVerticalSpan(textLayout, range)
        val distance = when {
            centerTextY < vTop -> vTop - centerTextY
            centerTextY > vBottom -> centerTextY - vBottom
            else -> 0f
        }
        val midDistance = abs(centerTextY - (vTop + vBottom) / 2f)
        if (distance < bestDistance || (distance == bestDistance && midDistance < bestMidDistance)) {
            bestDistance = distance
            bestMidDistance = midDistance
            bestVerse = verseNum
        }
    }
    return bestVerse
}

private fun verseVerticalSpan(textLayout: TextLayoutResult, range: IntRange): Pair<Float, Float> {
    val maxIdx = (textLayout.layoutInput.text.length - 1).coerceAtLeast(0)
    val startIdx = range.first.coerceIn(0, maxIdx)
    val endIdx = range.last.coerceIn(startIdx, maxIdx)
    val startLine = textLayout.getLineForOffset(startIdx)
    val endLine = textLayout.getLineForOffset(endIdx)
    return textLayout.getLineTop(startLine) to textLayout.getLineBottom(endLine)
}
