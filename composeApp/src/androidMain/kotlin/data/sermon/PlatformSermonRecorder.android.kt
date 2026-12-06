package data.sermon

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat
import data.bible.currentTimeMillis
import email.kevinphillips.biblebible.cache.DriverFactory
import java.io.File
import java.lang.ref.WeakReference

internal object AndroidAudioPermissionHost {
    private var activityRef: WeakReference<ComponentActivity>? = null
    private var launcher: ActivityResultLauncher<String>? = null
    private var pendingCallback: ((Boolean) -> Unit)? = null

    fun attach(activity: ComponentActivity, permissionLauncher: ActivityResultLauncher<String>) {
        activityRef = WeakReference(activity)
        launcher = permissionLauncher
    }

    fun detach(activity: ComponentActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            launcher = null
            pendingCallback = null
        }
    }

    fun request(onResult: (Boolean) -> Unit) {
        val ctx = activityRef?.get() ?: run {
            onResult(false)
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
            return
        }
        pendingCallback = onResult
        launcher?.launch(Manifest.permission.RECORD_AUDIO) ?: run {
            pendingCallback = null
            onResult(false)
        }
    }

    fun onPermissionResult(granted: Boolean) {
        val cb = pendingCallback
        pendingCallback = null
        cb?.invoke(granted)
    }
}

internal actual class PlatformSermonRecorder actual constructor() {
    private var mediaRecorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAtMs: Long = 0L

    private fun sermonsDir(): File {
        val dir = File(DriverFactory.context.filesDir, "sermons")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    actual fun hasPermission(): Boolean = runCatching {
        ContextCompat.checkSelfPermission(
            DriverFactory.context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    actual fun requestPermission(onResult: (Boolean) -> Unit) {
        AndroidAudioPermissionHost.request(onResult)
    }

    actual fun startRecording(sermonId: String): Result<String> = runCatching {
        cancelRecording()
        val outFile = File(sermonsDir(), "$sermonId.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(DriverFactory.context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        recorder.apply {
            // VOICE_RECOGNITION engages directional speech focus and hardware wind/rumble filtering
            setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(48_000)
            setAudioChannels(1)
            setAudioEncodingBitRate(48_000)
            setOutputFile(outFile.absolutePath)
            prepare()
            start()
        }
        mediaRecorder = recorder
        currentFile = outFile
        startedAtMs = currentTimeMillis()
        outFile.absolutePath
    }

    actual fun stopRecording(): Result<RecordedSermonFile> = runCatching {
        val recorder = mediaRecorder ?: throw IllegalStateException("No active recording.")
        val file = currentFile ?: throw IllegalStateException("Missing recording output file.")
        val elapsedSec = ((currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
        mediaRecorder = null
        currentFile = null
        RecordedSermonFile(
            filePath = file.absolutePath,
            fileName = file.name,
            mimeType = "audio/mp4",
            durationSec = elapsedSec,
            byteCount = file.length(),
        )
    }

    actual fun cancelRecording() {
        mediaRecorder?.let { rec ->
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        mediaRecorder = null
        currentFile?.let { runCatching { it.delete() } }
        currentFile = null
    }

    actual fun currentAmplitude(): Float {
        val raw = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (raw.toFloat() / 32767f).coerceIn(0f, 1f)
    }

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
}
