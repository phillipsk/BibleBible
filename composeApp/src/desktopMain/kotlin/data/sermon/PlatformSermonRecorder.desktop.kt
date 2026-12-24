package data.sermon

import data.bible.currentTimeMillis
import java.io.File

internal actual class PlatformSermonRecorder actual constructor() {
    private var activePath: String? = null
    private var startedAtMs: Long = 0L

    private fun sermonsDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "biblebible_sermons")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    actual fun hasPermission(): Boolean = true

    actual fun requestPermission(onResult: (Boolean) -> Unit) {
        onResult(true)
    }

    actual fun startRecording(sermonId: String): Result<String> = runCatching {
        val file = File(sermonsDir(), "$sermonId.m4a")
        // Minimal valid M4A ftyp header stub for desktop sandbox/UI testing
        val stub = byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte()) + ByteArray(20)
        file.writeBytes(stub)
        activePath = file.absolutePath
        startedAtMs = currentTimeMillis()
        file.absolutePath
    }

    actual fun stopRecording(): Result<RecordedSermonFile> = runCatching {
        val path = activePath ?: throw IllegalStateException("No active desktop recording.")
        val file = File(path)
        val elapsedSec = ((currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        activePath = null
        RecordedSermonFile(
            filePath = file.absolutePath,
            fileName = file.name,
            mimeType = "audio/mp4",
            durationSec = elapsedSec,
            byteCount = file.length(),
        )
    }

    actual fun cancelRecording() {
        activePath?.let { deleteLocalFile(it) }
        activePath = null
    }

    actual fun currentAmplitude(): Float = 0.25f

    actual fun writeLocalAudioBytes(fileName: String, bytes: ByteArray): String? = runCatching {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(sermonsDir(), safeName)
        file.writeBytes(bytes)
        file.absolutePath
    }.getOrNull()

    actual fun readLocalAudioBytes(path: String): ByteArray? = runCatching {
        File(path).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    actual fun deleteLocalFile(path: String) {
        runCatching { File(path).takeIf { it.isFile }?.delete() }
    }

    actual fun listLocalSermonFiles(): List<LocalSermonFileInfo> = runCatching {
        sermonsDir().listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                LocalSermonFileInfo(
                    filePath = f.absolutePath,
                    fileName = f.name,
                    byteCount = f.length(),
                    lastModifiedMs = f.lastModified(),
                )
            }.orEmpty()
    }.getOrDefault(emptyList())

    actual fun fileByteCount(path: String): Long =
        runCatching { File(path).takeIf { it.isFile }?.length() ?: 0L }.getOrDefault(0L)
}
