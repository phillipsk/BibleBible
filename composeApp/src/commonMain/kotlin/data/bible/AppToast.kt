package data.bible

internal enum class AppToastTone {
    SUCCESS,
    INFO,
    ERROR,
}

internal data class AppToastMessage(
    val id: Long,
    val message: String,
    val tone: AppToastTone = AppToastTone.INFO,
    val durationMs: Long = 2800L,
)
