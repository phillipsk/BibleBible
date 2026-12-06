package ui.configs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.bible.BibleVersion

private const val API_BIBLE_STARTER_URL = "https://api.bible"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VersionAttributionFooter(
    version: BibleVersion?,
    testTagPrefix: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (version == null) return
    val copyrightText = version.copyright?.trim().orEmpty()
    val publisherUrl = version.attributionUrl?.trim().orEmpty()
    val publisherLabel = version.attributionLabel?.trim().orEmpty()
    val showStarter = version.requiresStarterLink
    if (copyrightText.isEmpty() && !showStarter && publisherUrl.isEmpty()) return

    val uriHandler = LocalUriHandler.current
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
                color = Color(0x99F1F5F9),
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
                        color = Color(0xFFFBD38D),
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
                        color = Color(0xFFFBD38D),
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
    if (secondaryVersion == null ||
        primaryVersion?.abbreviation.equals(secondaryVersion.abbreviation, ignoreCase = true)
    ) {
        VersionAttributionFooter(
            version = primaryVersion ?: secondaryVersion,
            testTagPrefix = testTagPrefix,
            compact = compact,
            modifier = modifier,
        )
        return
    }
    val versions = listOfNotNull(primaryVersion, secondaryVersion)
    if (versions.isEmpty()) return

    val copyrights = versions.mapNotNull { ver ->
        val text = ver.copyright?.trim().orEmpty()
        if (text.isEmpty()) null else ver.shortChipLabel to text
    }
    val publisherLinks = versions.mapNotNull { ver ->
        val url = ver.attributionUrl?.trim().orEmpty()
        if (!url.startsWith("https://")) return@mapNotNull null
        val label = ver.attributionLabel?.trim().orEmpty().ifEmpty { "${ver.shortChipLabel} Rights" }
        Triple(ver.shortChipLabel, label, url)
    }
    val showStarter = versions.any { it.requiresStarterLink }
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
                color = Color(0x99F1F5F9),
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
                        color = Color(0xFFFBD38D),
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
                        color = Color(0xFFFBD38D),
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
