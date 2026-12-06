package data.sermon

internal data class RecordedSermonFile(
    val filePath: String,
    val fileName: String,
    val mimeType: String,
    val durationSec: Long,
    val byteCount: Long,
)

internal expect class PlatformSermonRecorder() {
    fun hasPermission(): Boolean
    fun requestPermission(onResult: (Boolean) -> Unit)
    fun startRecording(sermonId: String): Result<String>
    fun stopRecording(): Result<RecordedSermonFile>
    fun cancelRecording()
    fun currentAmplitude(): Float
    fun writeLocalAudioBytes(fileName: String, bytes: ByteArray): String?
    fun readLocalAudioBytes(path: String): ByteArray?
    fun deleteLocalFile(path: String)
}
