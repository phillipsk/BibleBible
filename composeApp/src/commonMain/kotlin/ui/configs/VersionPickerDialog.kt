package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import data.bible.BibleVersion
import data.config.CloudSessionManager
import ui.BibleTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VersionPickerDialog(
    versions: List<BibleVersion>,
    selectedVersion: String,
    isParallelActive: Boolean = false,
    secondaryVersion: String = "",
    parallelSyncEnabled: Boolean = true,
    onSelectPrimaryVersion: (String) -> Unit,
    onSelectSecondaryVersion: (String) -> Unit = {},
    onSwapParallelVersions: () -> Unit = {},
    onToggleParallelSync: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = BibleTheme.colors
    var editingComparison by remember { mutableStateOf(false) }
    val validVersions = remember(versions) {
        versions.filter { !it.abbreviation.isNullOrBlank() }
    }
    val activeTargetAbbr = if (isParallelActive && editingComparison) secondaryVersion else selectedVersion

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.dialogBg,
            border = BorderStroke(1.dp, colors.goldBorder),
            elevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag("version_picker_dialog"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isParallelActive) "Choose Translations" else "Choose Bible Version",
                        color = colors.gold,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.chipBg,
                        border = BorderStroke(1.dp, colors.chipBorder),
                        elevation = 0.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onDismiss)
                            .testTag("version_picker_close_btn"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "Close",
                                color = colors.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (isParallelActive) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        PickerRoleTab(
                            label = "Primary: ${selectedVersion.uppercase()}",
                            selected = !editingComparison,
                            onClick = { editingComparison = false },
                            testTag = "version_picker_tab_primary",
                            modifier = Modifier.weight(1f),
                        )
                        PickerRoleTab(
                            label = "Compare: ${secondaryVersion.uppercase()}",
                            selected = editingComparison,
                            onClick = { editingComparison = true },
                            testTag = "version_picker_tab_secondary",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.goldSoft,
                            border = BorderStroke(1.dp, colors.goldBorder),
                            elevation = 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSwapParallelVersions()
                                    onDismiss()
                                }
                                .testTag("parallel_pair_swap_action"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Swap ${selectedVersion.uppercase()} / ${secondaryVersion.uppercase()}",
                                    color = colors.gold,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (parallelSyncEnabled) colors.goldSoft else colors.chipBg,
                            border = BorderStroke(
                                1.dp,
                                if (parallelSyncEnabled) colors.gold else colors.chipBorder,
                            ),
                            elevation = 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onToggleParallelSync()
                                }
                                .testTag("parallel_picker_sync_toggle"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (parallelSyncEnabled) "Scroll Sync: On" else "Scroll Sync: Off",
                                    color = if (parallelSyncEnabled) colors.gold else colors.onSurface,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                Divider(color = colors.separator)

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("version_picker_list"),
                ) {
                    validVersions.forEach { version ->
                        val abbr = version.shortChipLabel
                        val isSelected = abbr.equals(activeTargetAbbr, ignoreCase = true)
                        val languageLabel = version.language
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.replaceFirstChar { it.uppercase() }
                            ?: "English"
                        val audioAllowed = CloudSessionManager.chapterAudioEnabled && version.hasAudio
                        val narratorLabel = version.audioNarrator?.trim()?.takeIf { it.isNotEmpty() }
                        val metaParts = buildList {
                            add(languageLabel)
                            if (audioAllowed) {
                                add(if (narratorLabel != null) "Audio: $narratorLabel" else "Audio available")
                            }
                            if (!version.aiTextAllowed) {
                                add("AI notes off (license)")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) colors.goldSoft else colors.cardBg,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) colors.gold else colors.borderSubtle,
                            ),
                            elevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (isParallelActive && editingComparison) {
                                        onSelectSecondaryVersion(abbr)
                                    } else {
                                        onSelectPrimaryVersion(abbr)
                                    }
                                    onDismiss()
                                }
                                .testTag("version_picker_row_$abbr"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) colors.gold else colors.chipBgStrong),
                                ) {
                                    Text(
                                        text = abbr,
                                        color = if (isSelected) colors.onAccent else colors.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = version.version?.takeIf { it.isNotBlank() } ?: abbr,
                                            color = if (isSelected) colors.gold else colors.onSurface,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (audioAllowed) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.gold)
                                                    .align(Alignment.CenterVertically),
                                            )
                                        }
                                    }
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        color = colors.onSurfaceMuted,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (version.isLicensed) colors.goldSoft else colors.chipBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (version.isLicensed) colors.goldBorder else colors.chipBorder,
                                        ),
                                        elevation = 0.dp,
                                    ) {
                                        Text(
                                            text = if (version.isLicensed) "Licensed" else "Public Domain",
                                            color = if (version.isLicensed) colors.gold else colors.onSurfaceMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = colors.gold,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRoleTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.gold else colors.chipBg,
        border = BorderStroke(1.dp, if (selected) colors.gold else colors.chipBorder),
        elevation = 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                color = if (selected) colors.onAccent else colors.onSurface,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
