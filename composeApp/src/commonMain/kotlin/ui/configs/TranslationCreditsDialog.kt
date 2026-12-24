package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import data.bible.BibleState
import data.bible.BibleVersion
import ui.BibleTheme

internal const val API_BIBLE_STARTER_URL = "https://api.bible"

internal data class TranslationCreditEntry(
    val abbreviation: String,
    val fullName: String,
    val licenseBadge: String,
    val isLicensed: Boolean,
    val noticeText: String,
    val publisherLabel: String? = null,
    val publisherUrl: String? = null,
    val showApiBibleLink: Boolean = false,
)

private val bundledTranslationCredits = listOf(
    TranslationCreditEntry(
        abbreviation = "NIV",
        fullName = "New International Version",
        licenseBadge = "Licensed",
        isLicensed = true,
        noticeText = "The Holy Bible, New International Version (NIV) Copyright 1973, 1978, 1984, 2011 by Biblica, Inc. Used by permission. All rights reserved worldwide.",
        publisherLabel = "Biblica",
        publisherUrl = "https://www.Biblica.com",
        showApiBibleLink = true,
    ),
    TranslationCreditEntry(
        abbreviation = "NKJV",
        fullName = "New King James Version",
        licenseBadge = "Licensed",
        isLicensed = true,
        noticeText = "Scripture taken from the New King James Version. Copyright 1982 by Thomas Nelson. Used by permission. All rights reserved.",
        publisherLabel = "Thomas Nelson",
        publisherUrl = "https://www.thomasnelsonbibles.com",
        showApiBibleLink = true,
    ),
    TranslationCreditEntry(
        abbreviation = "BSB",
        fullName = "Berean Standard Bible",
        licenseBadge = "Public Domain",
        isLicensed = false,
        noticeText = "The Holy Bible, Berean Standard Bible, BSB. Public Domain (CC0 1.0).",
        publisherLabel = "Berean Bible",
        publisherUrl = "https://berean.bible",
        showApiBibleLink = false,
    ),
    TranslationCreditEntry(
        abbreviation = "KJV",
        fullName = "King James Version",
        licenseBadge = "Public Domain",
        isLicensed = false,
        noticeText = "King James Version (1769). Public Domain.",
    ),
    TranslationCreditEntry(
        abbreviation = "BBE",
        fullName = "Bible in Basic English",
        licenseBadge = "Public Domain",
        isLicensed = false,
        noticeText = "Bible in Basic English. Public Domain.",
    ),
    TranslationCreditEntry(
        abbreviation = "RV1909",
        fullName = "Reina-Valera 1909",
        licenseBadge = "Public Domain",
        isLicensed = false,
        noticeText = "Reina-Valera 1909. Public Domain.",
    ),
    TranslationCreditEntry(
        abbreviation = "SVD",
        fullName = "Smith-Van Dyke Arabic Bible",
        licenseBadge = "Public Domain",
        isLicensed = false,
        noticeText = "Smith-Van Dyke Arabic Bible. Public Domain.",
    ),
)

internal fun resolveTranslationCredits(
    catalogVersions: List<BibleVersion> = BibleState.bibleVersions.data,
): List<TranslationCreditEntry> {
    val byAbbr = LinkedHashMap<String, TranslationCreditEntry>()
    bundledTranslationCredits.forEach { byAbbr[it.abbreviation.uppercase()] = it }

    catalogVersions.forEach { ver ->
        val abbr = ver.abbreviation?.trim()?.uppercase().orEmpty()
        if (abbr.isEmpty()) return@forEach
        val fallback = byAbbr[abbr]
        val copyright = ver.copyright?.trim().orEmpty()
        val noticeText = copyright.ifEmpty { fallback?.noticeText.orEmpty() }
        if (noticeText.isEmpty()) return@forEach
        byAbbr[abbr] = TranslationCreditEntry(
            abbreviation = abbr,
            fullName = ver.version?.trim().takeUnless { it.isNullOrEmpty() }
                ?: fallback?.fullName
                ?: abbr,
            licenseBadge = if (ver.isLicensed) "Licensed" else "Public Domain",
            isLicensed = ver.isLicensed,
            noticeText = noticeText,
            publisherLabel = ver.attributionLabel?.trim().takeUnless { it.isNullOrEmpty() }
                ?: fallback?.publisherLabel,
            publisherUrl = ver.attributionUrl?.trim().takeUnless { it.isNullOrEmpty() }
                ?: fallback?.publisherUrl,
            showApiBibleLink = ver.requiresStarterLink || fallback?.showApiBibleLink == true,
        )
    }
    return byAbbr.values.toList()
}

internal fun quietAttributionSummaryFor(version: BibleVersion?): String {
    val abbr = version?.shortChipLabel ?: return ""
    val fallback = bundledTranslationCredits.firstOrNull { it.abbreviation.equals(abbr, ignoreCase = true) }
    val publisher = version.attributionLabel?.trim().takeUnless { it.isNullOrEmpty() }
        ?: fallback?.publisherLabel
    val needsApiBible = version.requiresStarterLink || fallback?.showApiBibleLink == true
    val parts = buildList {
        add(abbr)
        if (!publisher.isNullOrEmpty()) add(publisher)
        if (needsApiBible) add("API.Bible")
        if (publisher.isNullOrEmpty() && !needsApiBible && !version.isLicensed) add("Public Domain")
    }
    return parts.joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslationCreditsDialog(
    onDismiss: () -> Unit,
    catalogVersions: List<BibleVersion> = BibleState.bibleVersions.data,
) {
    val colors = BibleTheme.colors
    val uriHandler = LocalUriHandler.current
    val entries = remember(catalogVersions) { resolveTranslationCredits(catalogVersions) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.dialogBg,
            border = BorderStroke(1.dp, colors.goldBorder),
            elevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("translation_credits_dialog"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Translation Credits & Licenses",
                        color = colors.gold,
                        fontSize = 17.sp,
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
                            .testTag("translation_credits_close_btn"),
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

                Divider(color = colors.separator)

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("translation_credits_list"),
                ) {
                    entries.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.cardBg,
                            border = BorderStroke(1.dp, colors.borderSubtle),
                            elevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("credit_entry_${entry.abbreviation}"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "${entry.abbreviation} · ${entry.fullName}",
                                        color = colors.onSurface,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (entry.isLicensed) colors.goldSoft else colors.chipBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (entry.isLicensed) colors.goldBorder else colors.chipBorder,
                                        ),
                                        elevation = 0.dp,
                                    ) {
                                        Text(
                                            text = entry.licenseBadge,
                                            color = if (entry.isLicensed) colors.gold else colors.onSurfaceMuted,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                Text(
                                    text = entry.noticeText,
                                    color = colors.onSurfaceSoft,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )

                                val hasPublisherLink = entry.publisherUrl?.startsWith("https://") == true
                                if (hasPublisherLink || entry.showApiBibleLink) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (hasPublisherLink) {
                                            val url = entry.publisherUrl
                                            Text(
                                                text = entry.publisherLabel ?: "Publisher Website",
                                                color = colors.gold,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textDecoration = TextDecoration.Underline,
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .clickable {
                                                        runCatching { uriHandler.openUri(url) }
                                                    }
                                                    .padding(vertical = 6.dp)
                                                    .testTag("credit_link_${entry.abbreviation}"),
                                            )
                                        }
                                        if (entry.showApiBibleLink) {
                                            Text(
                                                text = "https://api.bible",
                                                color = colors.gold,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textDecoration = TextDecoration.Underline,
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .clickable {
                                                        runCatching { uriHandler.openUri(API_BIBLE_STARTER_URL) }
                                                    }
                                                    .padding(vertical = 6.dp)
                                                    .testTag("credit_apibible_${entry.abbreviation}"),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, colors.goldBorder),
                        elevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = "Powered by API.Bible",
                                color = colors.gold,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Licensed Bible texts and audio chapters are served through API.Bible in accordance with publisher terms.",
                                color = colors.onSurfaceSoft,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                            Text(
                                text = API_BIBLE_STARTER_URL,
                                color = colors.gold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline,
                                modifier = Modifier
                                    .clickable {
                                        runCatching { uriHandler.openUri(API_BIBLE_STARTER_URL) }
                                    }
                                    .padding(vertical = 4.dp)
                                    .testTag("translation_credits_apibible_link"),
                            )
                        }
                    }
                }
            }
        }
    }
}
