package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.material.ChipDefaults
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.FilterChip
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.GeminiModel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch
import ui.BibleTheme

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun AISummaryButton(
    generateAISummary: () -> Unit,
    isAISummarySuccessful: Boolean,
    showSummary: Boolean,
) {
    val scope = rememberCoroutineScope()

    val colors = BibleTheme.colors
    val goldAccent = colors.gold
    val enabled = GeminiModel.isAvailable && (!GeminiModel.isLoading || showSummary)
    val isLoadedActive = isAISummarySuccessful
    val contentTint = when {
        !enabled -> colors.onTopBar.copy(alpha = 0.45f)
        isLoadedActive -> goldAccent
        else -> colors.onTopBar
    }
    val borderColor = when {
        !enabled -> colors.chipBorder.copy(alpha = 0.4f)
        isLoadedActive -> goldAccent
        else -> colors.chipBorder
    }
    Napier.d("GeminiModel.showSummary ${GeminiModel.showSummary}", tag = "Gemini")
    FilterChip(
        enabled = enabled,
        border = BorderStroke(
            width = 1.5.dp,
            color = borderColor,
        ),
        colors = ChipDefaults.filterChipColors(
            backgroundColor = colors.chipBg,
            selectedBackgroundColor = if (isLoadedActive) colors.goldSoft else colors.chipBgStrong,
            contentColor = contentTint,
            selectedContentColor = contentTint,
            leadingIconColor = contentTint,
            selectedLeadingIconColor = contentTint,
            disabledBackgroundColor = colors.chipBg.copy(alpha = 0.5f),
            disabledContentColor = colors.onTopBar.copy(alpha = 0.45f),
        ),
        onClick = {
            scope.launch {
                generateAISummary()
            }
        },
        selected = showSummary,
        leadingIcon = if (isAISummarySuccessful) {
            {
                Icon(
                    imageVector = Icons.Filled.Done,
                    contentDescription = "Done icon",
                    tint = contentTint,
                    modifier = Modifier.size(12.dp)
                )
            }
        } else {
            null
        },
    ) {
        Text(
            text = "AI",
            style = MaterialTheme.typography.subtitle1.copy(
                fontSize = 12.sp,
                color = contentTint,
            )
        )
    }
}
