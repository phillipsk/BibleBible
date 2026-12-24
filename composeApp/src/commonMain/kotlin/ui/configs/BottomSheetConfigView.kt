package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.BottomSheetState
import androidx.compose.material.ChipDefaults
import androidx.compose.material.Divider
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.FilterChip
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.analytics.AnalyticsTracker
import data.appPrefs.AppThemeMode
import data.appPrefs.updateUserPrefsBibleVersion
import data.bible.BibleState
import data.bible.BibleVersions
import data.bible.BookData
import data.bible.Chapter
import data.bible.ReadingHistoryUIState
import data.bible.bibleBooksFull
import data.bible.fetchReadingHistory
import data.config.CloudSessionManager
import data.notifications.NotificationPermissionStatus
import data.notifications.VotdNotificationController
import data.notifications.usfmForBookNumber
import data.plans.ReadingPlanRepository
import email.kevinphillips.biblebible.isDesktopPlatform
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.BibleTheme

internal const val DRAWER_AUTO_DISMISS_MS = 20_000L

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun BottomSheetConfigView(
    bibleVersionsList: BibleVersions,
    showAISummary: Boolean,
    bottomSheetState: BottomSheetState,
    autoDismissDelayMs: Long = DRAWER_AUTO_DISMISS_MS,
    onInitialLoad: suspend () -> Unit = {
        fetchReadingHistory()
        VotdNotificationController.refresh()
    },
) {
    val colors = BibleTheme.colors
    val scope = rememberCoroutineScope()
    var interactionNonce by remember { mutableIntStateOf(0) }
    var highlightedHistoryIndex by remember { mutableStateOf<Int?>(null) }
    var showCreditsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(true) {
        onInitialLoad()
    }

    LaunchedEffect(bottomSheetState.isExpanded) {
        if (bottomSheetState.isExpanded) {
            VotdNotificationController.refresh()
        } else {
            highlightedHistoryIndex = null
        }
    }

    LaunchedEffect(bottomSheetState.isExpanded, interactionNonce, autoDismissDelayMs) {
        if (bottomSheetState.isExpanded && autoDismissDelayMs > 0L) {
            delay(autoDismissDelayMs)
            if (bottomSheetState.isExpanded) {
                bottomSheetState.collapse()
            }
        }
    }

    val readingHistory = BibleState.readingHistory
    Napier.v("LaunchedEffect :: count :: ${readingHistory?.size}", tag = "RH1283")
    val isParallelActive = CloudSessionManager.parallelComparisonEnabled &&
        bibleVersionsList.data.size >= 2 &&
        BibleState.isParallelModeActive
    val bottomSheetHeight = when {
        isDesktopPlatform() && isParallelActive -> 480.dp
        isDesktopPlatform() -> 400.dp
        isParallelActive -> 650.dp
        else -> 600.dp
    }
    Column(
        modifier = Modifier
            .background(colors.sheetBg)
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .height(bottomSheetHeight),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.gold),
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("bottom_sheet_scroll_container"),
        ) {
            if (!showAISummary) {
                item(key = "bible_menu") {
                    BibleMenu(
                        bibleVersionsList = bibleVersionsList,
                        selectedVersion = BibleState.selectedVersion,
                        bottomSheetState = bottomSheetState,
                        onInteraction = { interactionNonce++ },
                    )
                }
                if (CloudSessionManager.parallelComparisonEnabled && bibleVersionsList.data.size >= 2) {
                    item(key = "parallel_section") {
                        ParallelComparisonSheetSection(
                            bibleVersionsList = bibleVersionsList,
                            onInteraction = { interactionNonce++ },
                            onOpenQuickPeek = {
                                interactionNonce++
                                scope.launch { bottomSheetState.collapse() }
                                BibleState.openQuickPeekForCurrentChapter(source = "settings")
                            },
                            onSwapOrAutoSwapPrimary = { newPrimary ->
                                scope.launch {
                                    updateUserPrefsBibleVersion(newPrimary)
                                }
                            },
                        )
                    }
                }
                if (CloudSessionManager.licenseAttributionNoticesEnabled) {
                    item(key = "attribution_footer") {
                        DualVersionAttributionFooter(
                            primaryVersion = BibleState.versionMetadata(BibleState.selectedVersion),
                            secondaryVersion = if (isParallelActive) {
                                BibleState.versionMetadata(BibleState.resolvedSecondaryVersion())
                            } else {
                                null
                            },
                            testTagPrefix = "bottom_sheet",
                            compact = true,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            item(key = "font_size_slider") {
                FontSizeSlider(
                    bottomSheetState = bottomSheetState,
                    onInteraction = { interactionNonce++ },
                )
            }
            if (CloudSessionManager.themeSelectorEnabled && CloudSessionManager.warmLightThemeEnabled) {
                item(key = "theme_mode_selector") {
                    ThemeModeSelectorRow(
                        selectedMode = BibleState.themeMode,
                        onSelectMode = { mode ->
                            interactionNonce++
                            BibleState.updateThemeMode(mode)
                        },
                    )
                }
            }
            if (VotdNotificationController.isSupported) {
                item(key = "votd_notifications") {
                    Column {
                        DailyVerseNotificationToggleRow(
                            onInteraction = { interactionNonce++ },
                        )
                        DailyReminderTimePickerRow(
                            selectedHour = VotdNotificationController.reminderHour,
                            selectedMinute = VotdNotificationController.reminderMinute,
                            onTimeSelected = { hour, minute ->
                                interactionNonce++
                                VotdNotificationController.updateReminderTime(hour, minute)
                            },
                            labelColor = colors.gold,
                            onMenuOpened = { interactionNonce++ },
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Divider(
                            color = colors.goldBorder.copy(alpha = 0.4f),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (CloudSessionManager.readingPlansEnabled) {
                item(key = "reading_plans") {
                    val activePlan = ReadingPlanRepository.activeOrDefaultPlan()
                    val planProgress = ReadingPlanRepository.progressFor(activePlan)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, colors.goldBorder),
                        elevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                interactionNonce++
                                scope.launch { bottomSheetState.collapse() }
                                BibleState.openReadingPlans()
                            }
                            .testTag("bottom_sheet_reading_plans_row"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Bible Reading Plans",
                                    color = colors.gold,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${activePlan.title} (${planProgress.percentComplete}% complete)",
                                    color = colors.onSurfaceSoft,
                                    fontSize = 12.5.sp,
                                )
                            }
                            Text(
                                text = "Open >",
                                color = colors.gold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            if (!readingHistory.isNullOrEmpty()) {
                item(key = "reading_history_header") {
                    Text(
                        text = "Reading History",
                        fontFamily = MaterialTheme.typography.h1.fontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = colors.gold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
                itemsIndexed(
                    items = readingHistory,
                    key = { index, item -> "history_${index}_$item" },
                ) { index, historyItem ->
                    val isHighlighted = highlightedHistoryIndex == index
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isHighlighted) {
                            colors.goldSoft
                        } else {
                            colors.chipBg
                        },
                        border = BorderStroke(
                            width = if (isHighlighted) 1.5.dp else 1.dp,
                            color = if (isHighlighted) {
                                colors.gold
                            } else {
                                colors.goldBorder.copy(alpha = 0.55f)
                            },
                        ),
                        elevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("reading_history_item_$index")
                            .clickable {
                                interactionNonce++
                                highlightedHistoryIndex = index
                                scope.launch {
                                    delay(180L)
                                    openHistoryChapter(historyItem)
                                    bottomSheetState.collapse()
                                    highlightedHistoryIndex = null
                                }
                            },
                    ) {
                        Text(
                            text = historyItem.toString(),
                            color = if (isHighlighted) {
                                colors.gold
                            } else {
                                colors.onSurface
                            },
                            fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            if (CloudSessionManager.translationCreditsEnabled) {
                item(key = "translation_credits_row") {
                    Divider(
                        color = colors.separator,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.chipBg,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        elevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                interactionNonce++
                                showCreditsDialog = true
                            }
                            .testTag("bottom_sheet_translation_credits_row"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "Translation Credits & Licenses",
                                color = colors.onSurfaceSoft,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = ">",
                                color = colors.gold,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreditsDialog && CloudSessionManager.translationCreditsEnabled) {
        TranslationCreditsDialog(onDismiss = { showCreditsDialog = false })
    }
}

@Composable
private fun ThemeModeSelectorRow(
    selectedMode: AppThemeMode,
    onSelectMode: (AppThemeMode) -> Unit,
) {
    val colors = BibleTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("theme_mode_selector"),
    ) {
        Text(
            text = "Appearance",
            fontFamily = MaterialTheme.typography.h1.fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = colors.gold,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AppThemeMode.entries.forEach { mode ->
                val isSelected = selectedMode == mode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) colors.goldSoft else colors.chipBg,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) colors.gold else colors.chipBorder,
                    ),
                    elevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectMode(mode) }
                        .testTag("theme_mode_${mode.storageKey}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text(
                            text = mode.label,
                            color = if (isSelected) colors.gold else colors.onSurfaceSoft,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun openHistoryChapter(historyItem: ReadingHistoryUIState) {
    val books = BibleState.bibleBooks.data.orEmpty()
    val targetBook = historyItem.bookOrdinal?.let { ordinal ->
        books.getOrNull(ordinal - 1)
    } ?: books.find {
        !historyItem.bookName.isNullOrBlank() &&
            it.name.equals(historyItem.bookName, ignoreCase = true)
    } ?: run {
        val ordinal = historyItem.bookOrdinal
            ?: bibleBooksFull.indexOfFirst {
                it.equals(historyItem.bookName, ignoreCase = true)
            }.takeIf { it >= 0 }?.plus(1)
        val usfm = usfmForBookNumber(ordinal) ?: return
        val chapterCount = (historyItem.chapterId ?: 1).coerceAtLeast(1)
        BookData(
            id = usfm,
            name = historyItem.bookName ?: bibleBooksFull.getOrNull((ordinal ?: 1) - 1) ?: usfm,
            chapters = listOf(Chapter(bookId = "$usfm.intro")) +
                (1..chapterCount).map { ch ->
                    Chapter(
                        name = "$usfm.$ch",
                        bookId = usfm,
                        number = ch.toString(),
                        position = ch,
                    )
                },
        )
    }

    val chapterNum = (historyItem.chapterId ?: 1).coerceAtLeast(1)
    AnalyticsTracker.trackBookSelected(
        bookId = targetBook.bookId,
        bookName = targetBook.name ?: targetBook.bookId,
        source = "reading_history",
    )
    BibleState.returnToShortsOnBack = false
    BibleState.clearHighlightedVerse()
    BibleState.clearPendingTargetVerse()
    BibleState.restoreReadingLocation(targetBook, chapterNum)
}

@Composable
private fun DailyVerseNotificationToggleRow(
    onInteraction: () -> Unit,
) {
    val isEnabled = VotdNotificationController.effectivelyEnabled
    val status = VotdNotificationController.permissionStatus
    val timeLabel = VotdNotificationController.formattedReminderTime
    val subtitle = when {
        status == NotificationPermissionStatus.DENIED -> "Blocked in device settings. Tap to open"
        isEnabled -> "$timeLabel daily scripture reminder"
        else -> "Off. Tap to enable $timeLabel reminder"
    }
    val onToggle: (Boolean) -> Unit = { checked ->
        onInteraction()
        if (checked) {
            VotdNotificationController.onEnableRequested()
        } else {
            VotdNotificationController.onDisableRequested()
        }
    }

    val colors = BibleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!isEnabled) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = "Daily Verse Notifications",
                fontFamily = MaterialTheme.typography.h1.fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = colors.gold,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.onSurfaceMuted,
            )
        }
        Switch(
            checked = isEnabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.gold,
                checkedTrackColor = colors.goldBorder,
                uncheckedThumbColor = colors.unselectedThumb,
                uncheckedTrackColor = colors.inactiveTrack,
            ),
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun ParallelComparisonSheetSection(
    bibleVersionsList: BibleVersions,
    onInteraction: () -> Unit,
    onOpenQuickPeek: () -> Unit,
    onSwapOrAutoSwapPrimary: (String) -> Unit,
) {
    val colors = BibleTheme.colors
    val gold = colors.gold
    val isParallelActive = BibleState.isParallelModeActive
    val primaryAbbr = BibleState.selectedVersion
    val secondaryAbbr = BibleState.resolvedSecondaryVersion()
    val validVersions = remember(bibleVersionsList.data) {
        bibleVersionsList.data.filter { !it.abbreviation.isNullOrBlank() }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag("bottom_sheet_parallel_section"),
    ) {
        if (CloudSessionManager.parallelQuickPeekEnabled &&
            !BibleState.showHomePage &&
            BibleState.selectedBook.bookId.isNotBlank()
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.goldSoft,
                border = BorderStroke(1.dp, colors.goldBorder),
                elevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenQuickPeek)
                    .testTag("bottom_sheet_quick_peek_btn"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                    ) {
                        Text(
                            text = "Quick-Peek Compare Verse",
                            color = gold,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Compare a verse across translations",
                            color = colors.onSurfaceMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Text(
                        text = "Open >",
                        color = gold,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    onInteraction()
                    BibleState.setParallelEnabled(!isParallelActive)
                }
                .padding(vertical = 2.dp),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "Parallel Comparison",
                    fontFamily = MaterialTheme.typography.h1.fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = gold,
                )
                Text(
                    text = if (isParallelActive) {
                        "$primaryAbbr and $secondaryAbbr active"
                    } else {
                        "Compare two translations together"
                    },
                    fontSize = 12.sp,
                    color = colors.onSurfaceMuted,
                )
            }
            Switch(
                checked = isParallelActive,
                onCheckedChange = { checked ->
                    onInteraction()
                    BibleState.setParallelEnabled(checked)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = gold,
                    checkedTrackColor = colors.goldBorder,
                    uncheckedThumbColor = colors.unselectedThumb,
                    uncheckedTrackColor = colors.inactiveTrack,
                ),
                modifier = Modifier.testTag("bottom_sheet_parallel_switch"),
            )
        }

        if (isParallelActive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Comparison",
                    color = colors.onSurfaceSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, gold),
                        elevation = 0.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                onInteraction()
                                val (newPrimary, _) = BibleState.swapParallelVersions()
                                onSwapOrAutoSwapPrimary(newPrimary)
                            }
                            .testTag("bottom_sheet_parallel_swap_btn"),
                    ) {
                        Text(
                            text = "Swap ⇄",
                            color = gold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    val syncEnabled = BibleState.parallelSyncEnabled
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (syncEnabled) colors.goldSoft else colors.chipBg,
                        border = BorderStroke(1.dp, if (syncEnabled) gold else colors.chipBorder),
                        elevation = 0.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                onInteraction()
                                BibleState.setParallelSyncEnabled(!syncEnabled)
                            }
                            .testTag("bottom_sheet_parallel_sync_toggle"),
                    ) {
                        Text(
                            text = if (syncEnabled) "Sync: On" else "Sync: Off",
                            color = if (syncEnabled) gold else colors.onSurfaceSoft,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bottom_sheet_secondary_version_row"),
            ) {
                items(validVersions, key = { it.abbreviation ?: it.uiAbbreviation }) { version ->
                    val abbr = version.shortChipLabel
                    val selected = secondaryAbbr.equals(abbr, ignoreCase = true)
                    FilterChip(
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) gold else colors.borderSubtle,
                        ),
                        colors = ChipDefaults.filterChipColors(
                            backgroundColor = colors.chipBg,
                            selectedBackgroundColor = colors.goldSoft,
                            contentColor = colors.onSurfaceSoft,
                            selectedContentColor = gold,
                            leadingIconColor = gold,
                            selectedLeadingIconColor = gold,
                        ),
                        onClick = {
                            onInteraction()
                            if (!selected) {
                                val primaryChanged = BibleState.updateSecondaryVersion(abbr)
                                if (primaryChanged) {
                                    onSwapOrAutoSwapPrimary(BibleState.selectedVersion)
                                }
                            }
                        },
                        selected = selected,
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Done,
                                    contentDescription = "Selected comparison version",
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.testTag("bottom_sheet_secondary_version_$abbr"),
                    ) {
                        Text(version.uiAbbreviation, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}