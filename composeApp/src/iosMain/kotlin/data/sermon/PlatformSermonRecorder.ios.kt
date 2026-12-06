@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package data.sermon

import data.bible.currentTimeMillis
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioQualityHigh
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetooth
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionModeDefault
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVEncoderAudioQualityKey
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

internal actual class PlatformSermonRecorder actual constructor() {
    private var recorder: AVAudioRecorder? = null
    private var currentPath: String? = null
    private var startedAtMs: Long = 0L

    private fun sermonsDirPath(): String {
        val fm = NSFileManager.defaultManager
        val docs = fm.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).firstOrNull() as? NSURL
        val base = docs?.path ?: "/tmp"
        val dir = "$base/sermons"
        if (!fm.fileExistsAtPath(dir)) {
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        }
        return dir
    }

    actual fun hasPermission(): Boolean =
        AVAudioSession.sharedInstance().recordPermission() == AVAudioSessionRecordPermissionGranted

    actual fun requestPermission(onResult: (Boolean) -> Unit) {
        AVAudioSession.sharedInstance().requestRecordPermission { granted ->
            onResult(granted)
        }
    }

    actual fun startRecording(sermonId: String): Result<String> = runCatching {
        cancelRecording()
        val session = AVAudioSession.sharedInstance()
        session.setCategory(
            AVAudioSessionCategoryPlayAndRecord,
            mode = AVAudioSessionModeDefault,
            options = AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetooth,
            error = null,
        )
        session.setActive(true, error = null)

        val outPath = "${sermonsDirPath()}/$sermonId.m4a"
        val outUrl = NSURL.fileURLWithPath(outPath)
        val settings: Map<Any?, Any?> = mapOf(
            AVFormatIDKey to 1633772320, // 'aac ' kAudioFormatMPEG4AAC
            AVSampleRateKey to 48000.0,
            AVNumberOfChannelsKey to 1,
            AVEncoderBitRateKey to 48000,
            AVEncoderAudioQualityKey to AVAudioQualityHigh,
        )
        val avRecorder = AVAudioRecorder(uRL = outUrl, settings = settings, error = null)
        avRecorder.meteringEnabled = true
        if (!avRecorder.prepareToRecord() || !avRecorder.record()) {
            throw IllegalStateException("Unable to start iOS sermon audio recording.")
        }
        recorder = avRecorder
        currentPath = outPath
        startedAtMs = currentTimeMillis()
        outPath
    }

    actual fun stopRecording(): Result<RecordedSermonFile> = runCatching {
        val avRecorder = recorder ?: throw IllegalStateException("No active recording.")
        val path = currentPath ?: throw IllegalStateException("Missing recording path.")
        val elapsedSec = ((currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        avRecorder.stop()
        recorder = null
        currentPath = null
        val byteLen = readLocalAudioBytes(path)?.size?.toLong() ?: 0L
        RecordedSermonFile(
            filePath = path,
            fileName = path.substringAfterLast('/'),
            mimeType = "audio/mp4",
            durationSec = elapsedSec,
            byteCount = byteLen,
        )
    }

    actual fun cancelRecording() {
        recorder?.stop()
        recorder = null
        currentPath?.let { deleteLocalFile(it) }
        currentPath = null
    }

    actual fun currentAmplitude(): Float {
        val rec = recorder ?: return 0f
        rec.updateMeters()
        val db = rec.averagePowerForChannel(0u)
        return ((db + 50f) / 50f).coerceIn(0f, 1f)
    }

    actual fun writeLocalAudioBytes(fileName: String, bytes: ByteArray): String? = runCatching {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val path = "${sermonsDirPath()}/$safeName"
        val nsData = if (bytes.isEmpty()) {
            NSData()
        } else {
            bytes.usePinned { pinned ->
                NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
        }
        if (nsData.writeToFile(path, atomically = true)) path else null
    }.getOrNull()

    actual fun readLocalAudioBytes(path: String): ByteArray? = runCatching {
        val nsData = NSData.dataWithContentsOfFile(path) ?: return null
        val len = nsData.length.toInt()
        if (len <= 0) return ByteArray(0)
        ByteArray(len).apply {
            usePinned { pinned ->
                memcpy(pinned.addressOf(0), nsData.bytes, nsData.length)
            }
        }
    }.getOrNull()

    actual fun deleteLocalFile(path: String) {
        runCatching {
            val fm = NSFileManager.defaultManager
            if (fm.fileExistsAtPath(path)) {
                fm.removeItemAtPath(path, error = null)
            }
        }
    }
}
