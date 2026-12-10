package data.sermon

import email.kevinphillips.biblebible.cache.getUserTimeZone
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private val SERMON_FILENAME_EPOCH_REGEX = Regex("""sermon_(\d{13})\b""")
private val LEGACY_PLACEHOLDER_TITLE_REGEX = Regex(
    """^(?:recovered local recording|saved church recording(?:\s*\(\d+s\))?|debug recording(?:\s*\(\d+s\))?)$""",
    RegexOption.IGNORE_CASE,
)

internal fun isPlaceholderRecordingTitle(title: String): Boolean {
    val clean = title.trim()
    return clean.isEmpty() || LEGACY_PLACEHOLDER_TITLE_REGEX.matches(clean)
}

internal fun inferRecordingStartEpochMs(
    filePath: String,
    fallbackEpochMs: Long,
    durationSec: Long = 0L,
): Long {
    val fileName = filePath.substringAfterLast('/', filePath)
    val match = SERMON_FILENAME_EPOCH_REGEX.find(fileName)
    val parsed = match?.groupValues?.getOrNull(1)?.toLongOrNull()
    if (parsed != null && parsed > 1_000_000_000_000L) {
        return parsed
    }
    if (fallbackEpochMs > 0L && durationSec > 0L) {
        val shifted = fallbackEpochMs - durationSec * 1000L
        if (shifted > 0L) return shifted
    }
    return fallbackEpochMs.coerceAtLeast(1L)
}

internal fun formatLocalRecordingStartTitle(
    startEpochMs: Long,
    timeZone: TimeZone = getUserTimeZone(),
): String {
    val dt = Instant.fromEpochMilliseconds(startEpochMs.coerceAtLeast(0L)).toLocalDateTime(timeZone)
    val dayShort = when (dt.dayOfWeek) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
    }
    val monthShort = when (dt.month) {
        Month.JANUARY -> "Jan"
        Month.FEBRUARY -> "Feb"
        Month.MARCH -> "Mar"
        Month.APRIL -> "Apr"
        Month.MAY -> "May"
        Month.JUNE -> "Jun"
        Month.JULY -> "Jul"
        Month.AUGUST -> "Aug"
        Month.SEPTEMBER -> "Sep"
        Month.OCTOBER -> "Oct"
        Month.NOVEMBER -> "Nov"
        Month.DECEMBER -> "Dec"
    }
    val hour24 = dt.hour
    val amPm = if (hour24 < 12) "AM" else "PM"
    val hour12 = when (val mod = hour24 % 12) {
        0 -> 12
        else -> mod
    }
    val minPadded = dt.minute.toString().padStart(2, '0')
    return "$dayShort, $monthShort ${dt.date.day} · $hour12:$minPadded $amPm"
}

internal enum class SermonOutputMode(val wireValue: String, val label: String) {
    BOTH("both", "Both (AI Recap + DeepFilterNet3)"),
    AI_STUDIO_RECAP("ai_recap", "AI Studio Recap (Max 2m)"),
    VOICE_FOCUS("voice_focus", "DeepFilterNet3 Voice Focus"),
    ;

    companion object {
        fun fromWire(value: String): SermonOutputMode =
            entries.firstOrNull { it.wireValue.equals(value.trim(), ignoreCase = true) } ?: BOTH
    }
}

@Serializable
internal data class SermonScriptureTimestampDto(
    @SerialName("reference") val reference: String = "",
    @SerialName("bookUsfm") val bookUsfm: String = "PSA",
    @SerialName("chapter") val chapter: Int = 1,
    @SerialName("verseStart") val verseStart: Int = 1,
    @SerialName("verseEnd") val verseEnd: Int = 1,
    @SerialName("timestampSeconds") val timestampSeconds: Int = 0,
    @SerialName("contextSnippet") val contextSnippet: String = "",
)

@Serializable
internal data class SermonQuotaLimitsDto(
    @SerialName("maxPerDay") val maxPerDay: Int = 1,
    @SerialName("maxPerWeek") val maxPerWeek: Int = 1,
    @SerialName("maxPerMonth") val maxPerMonth: Int = 2,
    @SerialName("maxDurationSec") val maxDurationSec: Int = 3600,
)

@Serializable
internal data class SermonQuotaCountsDto(
    @SerialName("today") val today: Int = 0,
    @SerialName("thisWeek") val thisWeek: Int = 0,
    @SerialName("thisMonth") val thisMonth: Int = 0,
)

@Serializable
internal data class SermonQuotaStatusDto(
    @SerialName("tier") val tier: String = "anon",
    @SerialName("isSignedIn") val isSignedIn: Boolean = false,
    @SerialName("limits") val limits: SermonQuotaLimitsDto = SermonQuotaLimitsDto(),
    @SerialName("used") val used: SermonQuotaCountsDto = SermonQuotaCountsDto(),
    @SerialName("remaining") val remaining: SermonQuotaCountsDto = SermonQuotaCountsDto(),
    @SerialName("globalRemainingToday") val globalRemainingToday: Int = 100,
)

@Serializable
internal data class SermonGateDiagnosticDto(
    @SerialName("gate") val gate: String = "",
    @SerialName("label") val label: String = "",
    @SerialName("status") val status: String = "PASS",
    @SerialName("detail") val detail: String = "",
    @SerialName("wouldBlockInProd") val wouldBlockInProd: Boolean = false,
)

@Serializable
internal data class SermonBackupResponseDto(
    @SerialName("backedUp") val backedUp: Boolean = false,
    @SerialName("gcsUri") val gcsUri: String? = null,
    @SerialName("sermonId") val sermonId: String = "",
    @SerialName("bytes") val bytes: Long = 0L,
)

@Serializable
internal data class SermonProcessRequestDto(
    @SerialName("fileName") val fileName: String = "sermon.m4a",
    @SerialName("mimeType") val mimeType: String = "audio/mp4",
    @SerialName("durationSec") val durationSec: Long = 0L,
    @SerialName("outputMode") val outputMode: String = "both",
    @SerialName("audioBase64") val audioBase64: String = "",
    @SerialName("deviceId") val deviceId: String = "",
    @SerialName("debugMode") val debugMode: Boolean = false,
    @SerialName("browsedScriptures") val browsedScriptures: List<SermonScriptureTimestampDto> = emptyList(),
)

@Serializable
internal data class SermonProcessResponseDto(
    @SerialName("sermonId") val sermonId: String = "",
    @SerialName("title") val title: String = "Sunday Sermon Notes",
    @SerialName("classification") val classification: String = "sermon",
    @SerialName("confidence") val confidence: Double = 0.0,
    @SerialName("outputMode") val outputMode: String = "both",
    @SerialName("targetLufs") val targetLufs: Int = -19,
    @SerialName("originalDurationSec") val originalDurationSec: Int = 0,
    @SerialName("spokenDurationSec") val spokenDurationSec: Int = 0,
    @SerialName("musicSkippedSec") val musicSkippedSec: Int = 0,
    @SerialName("targetRecapDurationSec") val targetRecapDurationSec: Int = 90,
    @SerialName("summary") val summary: String = "",
    @SerialName("keyTakeaway") val keyTakeaway: String = "",
    @SerialName("recapScript") val recapScript: String = "",
    @SerialName("scriptureTimestamps") val scriptureTimestamps: List<SermonScriptureTimestampDto> = emptyList(),
    @SerialName("voiceFocusEngine") val voiceFocusEngine: String? = null,
    @SerialName("cloudBackupUri") val cloudBackupUri: String? = null,
    @SerialName("debugGatesRelaxed") val debugGatesRelaxed: Boolean = false,
    @SerialName("gateDiagnostics") val gateDiagnostics: List<SermonGateDiagnosticDto> = emptyList(),
    @SerialName("aiRecapAudioBase64") val aiRecapAudioBase64: String? = null,
    @SerialName("voiceFocusAudioBase64") val voiceFocusAudioBase64: String? = null,
    @SerialName("quota") val quota: SermonQuotaStatusDto? = null,
)

@Serializable
internal data class SermonGatewayErrorDto(
    @SerialName("error") val error: String = "",
    @SerialName("code") val code: String = "",
)

@Serializable
internal data class SermonLocalSidecarDto(
    val voiceFocusEngine: String? = null,
    val cloudBackupUri: String? = null,
    val debugGatesRelaxed: Boolean = false,
    val gateDiagnostics: List<SermonGateDiagnosticDto> = emptyList(),
    val pendingCloudSync: Boolean = false,
    val lastSyncError: String? = null,
)

internal enum class SermonProcessingStage(val label: String) {
    PREPARING_AUDIO("Preparing audio on device"),
    SYNCING_CLOUD("Uploading & backing up audio"),
    PROCESSING_AI("Cleaning pew audio & building AI recap"),
    SAVING_RESULT("Saving audio tracks & verse links"),
}

internal data class SavedSermonRecord(
    val id: String,
    val title: String,
    val createdAt: Long,
    val localOriginalPath: String,
    val localRecapPath: String?,
    val localVoiceFocusPath: String?,
    val outputMode: SermonOutputMode,
    val originalDurationSec: Int,
    val spokenDurationSec: Int,
    val musicSkippedSec: Int,
    val summary: String,
    val keyTakeaway: String,
    val recapScript: String,
    val scriptureTimestamps: List<SermonScriptureTimestampDto> = emptyList(),
    val voiceFocusEngine: String? = null,
    val cloudBackupUri: String? = null,
    val debugGatesRelaxed: Boolean = false,
    val gateDiagnostics: List<SermonGateDiagnosticDto> = emptyList(),
    val pendingCloudSync: Boolean = false,
    val lastSyncError: String? = null,
) {
    fun hasCompletedAiRecap(): Boolean =
        !pendingCloudSync &&
            lastSyncError.isNullOrBlank() &&
            !id.startsWith("local_") &&
            !id.startsWith("recovered_") &&
            (!localRecapPath.isNullOrBlank() ||
                !localVoiceFocusPath.isNullOrBlank() ||
                keyTakeaway.isNotBlank() ||
                scriptureTimestamps.isNotEmpty())
}

internal sealed interface SermonProcessOutcome {
    data class Success(val sermon: SavedSermonRecord, val quota: SermonQuotaStatusDto?) : SermonProcessOutcome
    data class SavedLocally(
        val sermon: SavedSermonRecord,
        val message: String,
        val requiresSignInUpgrade: Boolean = false,
    ) : SermonProcessOutcome
    data class QuotaExceeded(
        val code: String,
        val message: String,
        val requiresSignInUpgrade: Boolean,
        val savedSermon: SavedSermonRecord? = null,
    ) : SermonProcessOutcome
    data class NonSermonRejected(
        val message: String,
        val savedSermon: SavedSermonRecord? = null,
    ) : SermonProcessOutcome
    data class Error(
        val message: String,
        val savedSermon: SavedSermonRecord? = null,
    ) : SermonProcessOutcome
}
