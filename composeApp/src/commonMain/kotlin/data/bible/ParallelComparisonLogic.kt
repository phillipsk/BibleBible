package data.bible

private val LICENSED_VERSION_ABBRS = setOf("NIV", "NKJV", "NLT", "ESV")
private val QUICK_PEEK_PUBLIC_DOMAIN_ORDER = listOf("BSB", "KJV", "BBE", "RV1909", "SVD")

internal data class AlignedParallelVerseRow(
    val verseNumber: Int,
    val verseLabel: String,
    val primaryVerse: BibleChapter?,
    val secondaryVerse: BibleChapter?,
)

internal data class LabeledFootnote(
    val versionAbbr: String,
    val verseNumber: String,
    val text: String,
) {
    val formatted: String
        get() = if (verseNumber.isNotBlank()) {
            "$versionAbbr v$verseNumber: $text"
        } else {
            "$versionAbbr: $text"
        }
}

internal data class ParallelAudioSelection(
    val activeVersion: BibleVersion?,
    val availableAudioVersions: List<BibleVersion>,
)

internal fun isRtlVersion(versionAbbr: String?): Boolean =
    versionAbbr?.trim().equals("SVD", ignoreCase = true)

internal fun defaultSecondaryVersionFor(
    primaryVersion: String,
    availableVersions: List<BibleVersion> = BibleState.bibleVersions.data,
): String {
    val primary = primaryVersion.trim().uppercase().ifEmpty { "KJV" }
    val activeAbbrs = availableVersions
        .mapNotNull { it.abbreviation?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }
    val catalog = if (activeAbbrs.isNotEmpty()) {
        activeAbbrs
    } else {
        listOf("NIV", "NKJV", "BSB", "KJV", "BBE", "RV1909", "SVD")
    }
    val primaryMeta = availableVersions.firstOrNull {
        it.abbreviation.equals(primary, ignoreCase = true)
    }
    val primaryIsLicensed = primaryMeta?.isLicensed == true || primary in LICENSED_VERSION_ABBRS
    val preferenceOrder = when {
        primaryIsLicensed -> listOf("KJV", "BSB", "BBE")
        primary == "KJV" -> listOf("BSB", "NIV", "BBE")
        else -> listOf("KJV", "BSB", "NIV")
    }
    return preferenceOrder.firstOrNull { candidate ->
        candidate in catalog && !candidate.equals(primary, ignoreCase = true)
    } ?: catalog.firstOrNull { !it.equals(primary, ignoreCase = true) }
        ?: if (primary == "KJV") "BSB" else "KJV"
}

internal fun alignParallelVerses(
    primaryChapter: BibleChapterUIState?,
    secondaryChapter: BibleChapterUIState?,
): List<AlignedParallelVerseRow> {
    val primaryMap = extractOrdinalVerseMap(primaryChapter)
    val secondaryMap = extractOrdinalVerseMap(secondaryChapter)
    val allOrdinals = (primaryMap.keys + secondaryMap.keys).distinct().sorted()
    return allOrdinals.map { verseNum ->
        val pVerse = primaryMap[verseNum]
        val sVerse = secondaryMap[verseNum]
        val label = pVerse?.v?.trim()?.takeIf(String::isNotEmpty)
            ?: sVerse?.v?.trim()?.takeIf(String::isNotEmpty)
            ?: verseNum.toString()
        AlignedParallelVerseRow(
            verseNumber = verseNum,
            verseLabel = label,
            primaryVerse = pVerse,
            secondaryVerse = sVerse,
        )
    }
}

internal fun combineParallelFootnotes(
    primaryVersion: String,
    primaryVerses: List<BibleChapter>,
    secondaryVersion: String,
    secondaryVerses: List<BibleChapter>,
): List<LabeledFootnote> {
    data class IndexedFootnote(
        val footnote: LabeledFootnote,
        val verseOrdinal: Int,
        val paneOrder: Int,
        val originalOrder: Int,
    )

    val collected = mutableListOf<IndexedFootnote>()
    var counter = 0

    fun collect(versionAbbr: String, verses: List<BibleChapter>, paneOrder: Int) {
        val cleanAbbr = versionAbbr.trim().uppercase().ifEmpty { "KJV" }
        verses.forEach { verse ->
            val vLabel = verse.v?.trim().orEmpty()
            val ordinal = parseVerseOrdinal(vLabel) ?: Int.MAX_VALUE
            verse.f.forEach { rawNote ->
                val cleanNote = rawNote.trim()
                if (cleanNote.isNotEmpty()) {
                    collected += IndexedFootnote(
                        footnote = LabeledFootnote(
                            versionAbbr = cleanAbbr,
                            verseNumber = vLabel,
                            text = cleanNote,
                        ),
                        verseOrdinal = ordinal,
                        paneOrder = paneOrder,
                        originalOrder = counter++,
                    )
                }
            }
        }
    }

    collect(primaryVersion, primaryVerses, paneOrder = 0)
    collect(secondaryVersion, secondaryVerses, paneOrder = 1)

    return collected
        .sortedWith(
            compareBy<IndexedFootnote>(
                { it.verseOrdinal },
                { it.paneOrder },
                { it.originalOrder },
            )
        )
        .map { it.footnote }
}

internal fun resolveParallelAudioSelection(
    primary: BibleVersion?,
    secondary: BibleVersion?,
    parallelActive: Boolean,
    preferredAudioVersion: String?,
): ParallelAudioSelection {
    val candidates = buildList {
        if (primary?.hasAudio == true) add(primary)
        if (parallelActive && secondary?.hasAudio == true) add(secondary)
    }.distinctBy { it.shortChipLabel }

    val active = candidates.firstOrNull {
        it.shortChipLabel.equals(preferredAudioVersion?.trim(), ignoreCase = true)
    } ?: candidates.firstOrNull()

    return ParallelAudioSelection(
        activeVersion = active,
        availableAudioVersions = candidates,
    )
}

private fun parseVerseOrdinal(rawVerse: String?): Int? {
    val clean = rawVerse?.trim().orEmpty()
    if (clean.isEmpty()) return null
    return clean.toIntOrNull() ?: clean.takeWhile { it.isDigit() }.toIntOrNull()
}

internal fun resolveQuickPeekVersions(
    primaryVersion: String,
    secondaryVersion: String,
    extraVersion: String = "",
    availableVersions: List<BibleVersion> = BibleState.bibleVersions.data,
): List<String> {
    val primary = primaryVersion.trim().uppercase().ifEmpty { "KJV" }
    val catalogAbbrs = availableVersions
        .mapNotNull { it.abbreviation?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }
    val catalogSet = catalogAbbrs.toSet()

    val normalizedSecondary = secondaryVersion.trim().uppercase()
    val resolvedSecondary = if (
        normalizedSecondary.isNotEmpty() &&
        !normalizedSecondary.equals(primary, ignoreCase = true) &&
        (catalogSet.isEmpty() || normalizedSecondary in catalogSet)
    ) {
        normalizedSecondary
    } else {
        defaultSecondaryVersionFor(primary, availableVersions)
    }

    val chosen = linkedSetOf(primary)
    if (!resolvedSecondary.equals(primary, ignoreCase = true)) {
        chosen += resolvedSecondary
    }

    val normalizedExtra = extraVersion.trim().uppercase()
    if (
        normalizedExtra.isNotEmpty() &&
        normalizedExtra !in chosen &&
        (catalogSet.isEmpty() || normalizedExtra in catalogSet)
    ) {
        chosen += normalizedExtra
        return chosen.toList()
    }

    val publicDomainCandidates = QUICK_PEEK_PUBLIC_DOMAIN_ORDER.filter { candidate ->
        candidate !in chosen &&
            (catalogSet.isEmpty() || candidate in catalogSet) &&
            availableVersions.firstOrNull { it.abbreviation.equals(candidate, ignoreCase = true) }?.isLicensed != true
    }
    val fallbackExtra = publicDomainCandidates.firstOrNull()
        ?: availableVersions
            .filter { version ->
                val abbr = version.abbreviation?.trim()?.uppercase().orEmpty()
                abbr.isNotEmpty() && abbr !in chosen && !version.isLicensed && abbr !in LICENSED_VERSION_ABBRS
            }
            .mapNotNull { it.abbreviation?.trim()?.uppercase() }
            .firstOrNull()
        ?: catalogAbbrs.firstOrNull { it !in chosen }

    if (!fallbackExtra.isNullOrBlank()) {
        chosen += fallbackExtra
    }
    return chosen.toList()
}

internal fun extractVerseFromChapter(
    chapter: BibleChapterUIState?,
    verseNumber: Int,
): BibleChapter? {
    if (verseNumber < 1) return null
    return extractOrdinalVerseMap(chapter)[verseNumber]
}

internal fun resolveQuickPeekTargetVerse(
    highlightedRange: IntRange?,
    centeredVerse: Int?,
    availableVerses: List<BibleChapter>,
): Int {
    highlightedRange?.first?.takeIf { it >= 1 }?.let { return it }
    centeredVerse?.takeIf { it >= 1 }?.let { return it }
    availableVerses.forEach { verse ->
        val cleanText = verse.t?.trim().orEmpty()
        if (cleanText.isNotEmpty() && cleanText != "[]") {
            parseVerseOrdinal(verse.v)?.takeIf { it >= 1 }?.let { return it }
        }
    }
    return 1
}

internal fun adjacentQuickPeekVerse(
    currentVerse: Int,
    delta: Int,
    availableVerses: List<BibleChapter>,
): Int? {
    if (delta == 0) return currentVerse.takeIf { it >= 1 }
    val ordinals = availableVerses
        .asSequence()
        .filter { verse ->
            val cleanText = verse.t?.trim().orEmpty()
            cleanText.isNotEmpty() && cleanText != "[]"
        }
        .mapNotNull { parseVerseOrdinal(it.v)?.takeIf { ord -> ord >= 1 } }
        .distinct()
        .sorted()
        .toList()
    if (ordinals.isEmpty()) {
        return (currentVerse + delta).takeIf { it >= 1 }
    }
    return if (delta < 0) {
        ordinals.lastOrNull { it < currentVerse }
    } else {
        ordinals.firstOrNull { it > currentVerse }
    }
}

private fun extractOrdinalVerseMap(chapter: BibleChapterUIState?): Map<Int, BibleChapter> {
    if (chapter == null) return emptyMap()
    val cleanVerses = chapter.verses.filter { verse ->
        val cleanText = verse.t?.trim().orEmpty()
        cleanText.isNotEmpty() && cleanText != "[]"
    }
    if (cleanVerses.isNotEmpty()) {
        val map = LinkedHashMap<Int, BibleChapter>(cleanVerses.size)
        cleanVerses.forEach { verse ->
            val ordinal = parseVerseOrdinal(verse.v) ?: return@forEach
            if (!map.containsKey(ordinal)) {
                map[ordinal] = verse
            }
        }
        return map
    }
    val rawText = chapter.text?.trim().orEmpty()
    if (rawText.isEmpty()) return emptyMap()

    val isSvd = isRtlVersion(chapter.version)
    val pattern = if (isSvd) Regex("(?:^|\\n)(\\d+)\\s") else Regex("\\[(\\d+)]\\s*")
    val matches = pattern.findAll(rawText).toList()
    if (matches.isEmpty()) return emptyMap()

    val map = LinkedHashMap<Int, BibleChapter>(matches.size)
    matches.forEachIndexed { idx, match ->
        val verseNum = match.groupValues[1].toIntOrNull() ?: return@forEachIndexed
        val bodyStart = match.range.last + 1
        val nextStart = if (idx + 1 < matches.size) matches[idx + 1].range.first else rawText.length
        if (bodyStart <= nextStart) {
            val body = rawText.substring(bodyStart, nextStart).trim()
            if (body.isNotEmpty() && body != "[]" && !map.containsKey(verseNum)) {
                map[verseNum] = BibleChapter(
                    b = chapter.bookId?.toString(),
                    c = chapter.chapterId?.toString(),
                    v = verseNum.toString(),
                    t = body,
                )
            }
        }
    }
    return map
}
