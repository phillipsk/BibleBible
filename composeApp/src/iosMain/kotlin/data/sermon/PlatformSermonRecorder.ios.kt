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
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeEnded
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionModeDefault
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVEncoderAudioQualityKey
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.darwin.NSObjectProtocol
import platform.posix.memcpy

internal actual class PlatformSermonRecorder actual constructor() {
    private var recorder: AVAudioRecorder? = null
    private var currentPath: String? = null
    private var startedAtMs: Long = 0L
    private var interruptionObserver: NSObjectProtocol? = null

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

    private fun clearInterruptionObserver() {
        interruptionObserver?.let { observer ->
            NSNotificationCenter.defaultCenter.removeObserver(observer)
        }
        interruptionObserver = null
    }

    private fun registerInterruptionObserver() {
        clearInterruptionObserver()
        interruptionObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            name = AVAudioSessionInterruptionNotification,
            `object` = AVAudioSession.sharedInstance(),
            queue = NSOperationQueue.mainQueue,
        ) { notification ->
            val info = notification?.userInfo ?: return@addObserverForName
            val rawType = (info[AVAudioSessionInterruptionTypeKey] as? NSNumber)?.unsignedLongValue ?: return@addObserverForName
            when (rawType) {
                AVAudioSessionInterruptionTypeBegan -> recorder?.pause()
                AVAudioSessionInterruptionTypeEnded -> {
                    AVAudioSession.sharedInstance().setActive(true, error = null)
                    recorder?.record()
                }
            }
        }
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
        registerInterruptionObserver()
        outPath
    }

    actual fun stopRecording(): Result<RecordedSermonFile> = runCatching {
        val avRecorder = recorder ?: throw IllegalStateException("No active recording.")
        val path = currentPath ?: throw IllegalStateException("Missing recording path.")
        val elapsedSec = ((currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        clearInterruptionObserver()
        avRecorder.stop()
        recorder = null
        currentPath = null
        val byteLen = fileByteCount(path)
        RecordedSermonFile(
            filePath = path,
            fileName = path.substringAfterLast('/'),
            mimeType = "audio/mp4",
            durationSec = elapsedSec,
            byteCount = byteLen,
        )
    }

    actual fun cancelRecording() {
        clearInterruptionObserver()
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

    actual fun listLocalSermonFiles(): List<LocalSermonFileInfo> = runCatching {
        val dir = sermonsDirPath()
        val fm = NSFileManager.defaultManager
        val names = fm.contentsOfDirectoryAtPath(dir, error = null) ?: return emptyList()
        names.mapNotNull { entry ->
            val fileName = entry?.toString() ?: return@mapNotNull null
            val fullPath = "$dir/$fileName"
            val attrs = fm.attributesOfItemAtPath(fullPath, error = null) ?: return@mapNotNull null
            val size = (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
            val modDate = attrs[NSFileModificationDate] as? NSDate
            val modMs = modDate?.let { (it.timeIntervalSince1970 * 1000.0).toLong() } ?: 0L
            LocalSermonFileInfo(
                filePath = fullPath,
                fileName = fileName,
                byteCount = size,
                lastModifiedMs = modMs,
            )
        }.sortedByDescending { it.lastModifiedMs }
    }.getOrDefault(emptyList())

    actual fun fileByteCount(path: String): Long = runCatching {
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(path)) return 0L
        val attrs = fm.attributesOfItemAtPath(path, error = null) ?: return 0L
        (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
    }.getOrDefault(0L)
}
