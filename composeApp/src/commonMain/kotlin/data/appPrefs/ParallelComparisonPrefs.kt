package data.appPrefs

import data.shorts.ShortsPrefsBacking
import data.shorts.platformShortsPrefsBacking
import kotlin.math.roundToInt

internal const val PARALLEL_SPLIT_RATIO_MIN = 0.25f
internal const val PARALLEL_SPLIT_RATIO_MAX = 0.75f
internal const val PARALLEL_SPLIT_RATIO_DEFAULT = 0.50f

internal data class ParallelComparisonSettings(
    val enabled: Boolean = false,
    val secondaryVersion: String = "",
    val splitRatio: Float = PARALLEL_SPLIT_RATIO_DEFAULT,
    val syncEnabled: Boolean = true,
)

internal object ParallelComparisonPrefs {
    private const val KEY_PARALLEL_ENABLED = "parallel_comparison_enabled_v1"
    private const val KEY_SECONDARY_VERSION = "parallel_comparison_secondary_version_v1"
    private const val KEY_SPLIT_RATIO_MILLI = "parallel_comparison_split_ratio_milli_v1"
    private const val KEY_SYNC_ENABLED = "parallel_comparison_sync_enabled_v1"

    fun clampSplitRatio(ratio: Float): Float =
        if (ratio.isFinite()) {
            ratio.coerceIn(PARALLEL_SPLIT_RATIO_MIN, PARALLEL_SPLIT_RATIO_MAX)
        } else {
            PARALLEL_SPLIT_RATIO_DEFAULT
        }

    fun load(
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ): ParallelComparisonSettings = runCatching {
        val enabled = backing.getInt(KEY_PARALLEL_ENABLED, 0) != 0
        val secondaryVersion = backing.getString(KEY_SECONDARY_VERSION)
            ?.trim()
            ?.uppercase()
            .orEmpty()
        val ratioMilli = backing.getInt(KEY_SPLIT_RATIO_MILLI, 500).coerceIn(250, 750)
        val splitRatio = clampSplitRatio(ratioMilli / 1000f)
        val syncEnabled = backing.getInt(KEY_SYNC_ENABLED, 1) != 0
        ParallelComparisonSettings(
            enabled = enabled,
            secondaryVersion = secondaryVersion,
            splitRatio = splitRatio,
            syncEnabled = syncEnabled,
        )
    }.getOrDefault(ParallelComparisonSettings())

    fun saveEnabled(
        enabled: Boolean,
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ) {
        runCatching {
            backing.putInt(KEY_PARALLEL_ENABLED, if (enabled) 1 else 0)
        }
    }

    fun saveSecondaryVersion(
        version: String,
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ) {
        runCatching {
            backing.putString(KEY_SECONDARY_VERSION, version.trim().uppercase())
        }
    }

    fun saveSplitRatio(
        ratio: Float,
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ) {
        runCatching {
            val clamped = clampSplitRatio(ratio)
            backing.putInt(KEY_SPLIT_RATIO_MILLI, (clamped * 1000f).roundToInt().coerceIn(250, 750))
        }
    }

    fun saveSyncEnabled(
        syncEnabled: Boolean,
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ) {
        runCatching {
            backing.putInt(KEY_SYNC_ENABLED, if (syncEnabled) 1 else 0)
        }
    }
}
