package ui.configs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.bible.BibleVersion
import data.config.CloudSessionManager
import ui.BibleTheme

@Composable
internal fun QuietChapterAttributionLine(
    versions: List<BibleVersion>,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    if (!CloudSessionManager.translationCreditsEnabled) return
    val distinct = remember(versions) { versions.distinctBy { it.shortChipLabel } }
    if (distinct.isEmpty()) return
    val colors = BibleTheme.colors
    var showCreditsDialog by remember { mutableStateOf(false) }
    val summaryText = remember(distinct) {
        if (distinct.size == 1) {
            quietAttributionSummaryFor(distinct.first())
        } else {
            distinct.joinToString(" · ") { ver ->
                quietAttributionSummaryFor(ver)
            }
        }
    }
    if (summaryText.isBlank()) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { showCreditsDialog = true }
            .padding(top = 8.dp, bottom = 4.dp)
            .testTag("${testTagPrefix}_quiet_attribution_line"),
    ) {
        Text(
            text = summaryText,
            color = colors.onSurfaceMuted,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        Text(
            text = "Licenses",
            color = colors.gold,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.testTag("${testTagPrefix}_quiet_attribution_licenses_link"),
        )
    }

    if (showCreditsDialog) {
        TranslationCreditsDialog(onDismiss = { showCreditsDialog = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VersionAttributionFooter(
    version: BibleVersion?,
    testTagPrefix: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (version == null) return
    val colors = BibleTheme.colors
    val uriHandler = LocalUriHandler.current
    val copyrightText = version.copyright?.trim().orEmpty()
    val publisherUrl = version.attributionUrl?.trim().orEmpty()
    val publisherLabel = version.attributionLabel?.trim().orEmpty()
    val showStarter = version.requiresStarterLink

    if (!CloudSessionManager.licenseAttributionNoticesEnabled) {
        if (!compact) {
            QuietChapterAttributionLine(
                versions = listOf(version),
                testTagPrefix = testTagPrefix,
                modifier = modifier,
            )
        }
        return
    }

    if (copyrightText.isEmpty() && !showStarter && publisherUrl.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (compact) 6.dp else 16.dp, bottom = if (compact) 4.dp else 8.dp)
            .testTag("${testTagPrefix}_attribution_footer"),
    ) {
        if (copyrightText.isNotEmpty()) {
            Text(
                text = copyrightText,
                color = colors.onSurfaceMuted,
                fontSize = if (compact) 11.sp else 12.sp,
                lineHeight = if (compact) 15.sp else 17.sp,
            )
        }
        if (publisherUrl.startsWith("https://") || showStarter) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (publisherUrl.startsWith("https://")) {
                    val label = publisherLabel.ifEmpty { "Publisher Rights" }
                    Text(
                        text = label,
                        color = colors.gold,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable {
                                runCatching { uriHandler.openUri(publisherUrl) }
                            }
                            .testTag("${testTagPrefix}_attribution_publisher_link"),
                    )
                }
                if (showStarter) {
                    Text(
                        text = "Powered by API.Bible",
                        color = colors.gold,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable {
                                runCatching { uriHandler.openUri(API_BIBLE_STARTER_URL) }
                            }
                            .testTag("${testTagPrefix}_attribution_apibible_link"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DualVersionAttributionFooter(
    primaryVersion: BibleVersion?,
    secondaryVersion: BibleVersion?,
    testTagPrefix: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val versions = buildList {
        if (primaryVersion != null) add(primaryVersion)
        if (secondaryVersion != null &&
            !primaryVersion?.abbreviation.equals(secondaryVersion.abbreviation, ignoreCase = true)
        ) {
            add(secondaryVersion)
        }
    }
    MultiVersionAttributionFooter(
        versions = versions,
        testTagPrefix = testTagPrefix,
        compact = compact,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MultiVersionAttributionFooter(
    versions: List<BibleVersion>,
    testTagPrefix: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val distinctVersions = versions.distinctBy { it.shortChipLabel }
    if (distinctVersions.isEmpty()) return

    if (!CloudSessionManager.licenseAttributionNoticesEnabled) {
        if (!compact) {
            QuietChapterAttributionLine(
                versions = distinctVersions,
                testTagPrefix = testTagPrefix,
                modifier = modifier,
            )
        }
        return
    }

    if (distinctVersions.size == 1) {
        VersionAttributionFooter(
            version = distinctVersions.first(),
            testTagPrefix = testTagPrefix,
            compact = compact,
            modifier = modifier,
        )
        return
    }

    val colors = BibleTheme.colors
    val copyrights = distinctVersions.mapNotNull { ver ->
        val text = ver.copyright?.trim().orEmpty()
        if (text.isEmpty()) null else ver.shortChipLabel to text
    }
    val publisherLinks = distinctVersions.mapNotNull { ver ->
        val url = ver.attributionUrl?.trim().orEmpty()
        if (!url.startsWith("https://")) return@mapNotNull null
        val label = ver.attributionLabel?.trim().orEmpty().ifEmpty { "${ver.shortChipLabel} Rights" }
        Triple(ver.shortChipLabel, label, url)
    }
    val showStarter = distinctVersions.any { it.requiresStarterLink }
    if (copyrights.isEmpty() && publisherLinks.isEmpty() && !showStarter) return

    val uriHandler = LocalUriHandler.current
    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (compact) 6.dp else 16.dp, bottom = if (compact) 4.dp else 8.dp)
            .testTag("${testTagPrefix}_attribution_footer"),
    ) {
        copyrights.forEach { (abbr, copyrightText) ->
            Text(
                text = "$abbr: $copyrightText",
                color = colors.onSurfaceMuted,
                fontSize = if (compact) 11.sp else 12.sp,
                lineHeight = if (compact) 15.sp else 17.sp,
            )
        }
        if (publisherLinks.isNotEmpty() || showStarter) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                publisherLinks.forEach { (abbr, label, url) ->
                    Text(
                        text = label,
                        color = colors.gold,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable {
                                runCatching { uriHandler.openUri(url) }
                            }
                            .testTag("${testTagPrefix}_attribution_publisher_link_$abbr"),
                    )
                }
                if (showStarter) {
                    Text(
                        text = "Powered by API.Bible",
                        color = colors.gold,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable {
                                runCatching { uriHandler.openUri(API_BIBLE_STARTER_URL) }
                            }
                            .testTag("${testTagPrefix}_attribution_apibible_link"),
                    )
                }
            }
        }
    }
}
