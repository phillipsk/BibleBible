package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.analytics.AnalyticsTracker
import data.auth.AuthRepository
import data.bible.currentTimeMillis
import data.config.CloudSessionManager
import data.diagnostics.DebugLog
import data.httpClientCloudGateway
import email.kevinphillips.biblebible.cache.DriverFactory
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import email.kevinphillips.biblebible.getPlatformName
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

internal interface SermonStore {
    fun listAll(): List<SavedSermonRecord>
    fun get(id: String): SavedSermonRecord?
    fun save(record: SavedSermonRecord)
    fun delete(id: String)
    fun clearAll()
}

internal class InMemorySermonStore(
    initial: List<SavedSermonRecord> = emptyList(),
) : SermonStore {
    private val map = linkedMapOf<String, SavedSermonRecord>().apply {
        initial.forEach { put(it.id, it) }
    }

    override fun listAll(): List<SavedSermonRecord> =
        map.values.sortedByDescending { it.createdAt }

    override fun get(id: String): SavedSermonRecord? = map[id]

    override fun save(record: SavedSermonRecord) {
        if (record.id.isNotBlank()) map[record.id] = record
    }

    override fun delete(id: String) {
        map.remove(id)
    }

    override fun clearAll() {
        map.clear()
    }
}

internal class SqlDelightSermonStore : SermonStore {
    private val database: BibleBibleDatabase? by lazy {
        runCatching {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(it) }
        }.getOrNull()
    }

    override fun listAll(): List<SavedSermonRecord> = runCatching {
        val queries = database?.bibleBibleDatabaseQueries ?: return emptyList()
        queries.selectAllSavedSermons().executeAsList().map { row ->
            val timestamps = queries.selectTimestampsBySermonId(row.id).executeAsList().map { ts ->
                SermonScriptureTimestampDto(
                    reference = ts.reference,
                    bookUsfm = ts.book_usfm,
                    chapter = ts.chapter.toInt(),
                    verseStart = ts.verse_start.toInt(),
                    verseEnd = ts.verse_end.toInt(),
                    timestampSeconds = ts.timestamp_seconds.toInt(),
                    contextSnippet = ts.context_snippet,
                )
            }
            SavedSermonRecord(
                id = row.id,
                title = row.title,
                createdAt = row.created_at,
                localOriginalPath = row.local_original_path,
                localRecapPath = row.local_recap_path,
                localVoiceFocusPath = row.local_voice_focus_path,
                outputMode = SermonOutputMode.fromWire(row.output_mode),
                originalDurationSec = row.original_duration_sec.toInt(),
                spokenDurationSec = row.spoken_duration_sec.toInt(),
                musicSkippedSec = row.music_skipped_sec.toInt(),
                summary = row.summary,
                keyTakeaway = row.key_takeaway,
                recapScript = row.recap_script,
                scriptureTimestamps = timestamps,
            )
        }
    }.getOrDefault(emptyList())

    override fun get(id: String): SavedSermonRecord? = listAll().firstOrNull { it.id == id }

    override fun save(record: SavedSermonRecord) {
        val queries = database?.bibleBibleDatabaseQueries ?: return
        runCatching {
            queries.transaction {
                queries.upsertSavedSermon(
                    id = record.id,
                    title = record.title,
                    created_at = record.createdAt,
                    local_original_path = record.localOriginalPath,
                    local_recap_path = record.localRecapPath,
                    local_voice_focus_path = record.localVoiceFocusPath,
                    output_mode = record.outputMode.wireValue,
                    original_duration_sec = record.originalDurationSec.toLong(),
                    spoken_duration_sec = record.spokenDurationSec.toLong(),
                    music_skipped_sec = record.musicSkippedSec.toLong(),
                    summary = record.summary,
                    key_takeaway = record.keyTakeaway,
                    recap_script = record.recapScript,
                )
                queries.deleteTimestampsBySermonId(record.id)
                record.scriptureTimestamps.forEachIndexed { idx, ts ->
                    queries.insertSermonScriptureTimestamp(
                        id = "${record.id}:ts:$idx",
                        sermon_id = record.id,
                        reference = ts.reference,
                        book_usfm = ts.bookUsfm,
                        chapter = ts.chapter.toLong(),
                        verse_start = ts.verseStart.toLong(),
                        verse_end = ts.verseEnd.toLong(),
                        timestamp_seconds = ts.timestampSeconds.toLong(),
                        context_snippet = ts.contextSnippet,
                    )
                }
            }
        }
    }

    override fun delete(id: String) {
        val queries = database?.bibleBibleDatabaseQueries ?: return
        runCatching {
            queries.transaction {
                queries.deleteTimestampsBySermonId(id)
                queries.deleteSavedSermon(id)
            }
        }
    }

    override fun clearAll() {
        listAll().forEach { delete(it.id) }
    }
}

internal object SermonRepository {
    private val defaultStore: SermonStore by lazy { SqlDelightSermonStore() }
    private var overrideStore: SermonStore? = null
    private var overrideClient: HttpClient? = null
    private var overrideRecorder: PlatformSermonRecorder? = null

    var savedSermons by mutableStateOf<List<SavedSermonRecord>>(emptyList())
        private set

    var quotaStatus by mutableStateOf<SermonQuotaStatusDto?>(null)
        private set

    var activeProcessingSermonId by mutableStateOf<String?>(null)
        private set

    var processingStage by mutableStateOf<SermonProcessingStage?>(null)
        private set

    private val sidecarJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun store(): SermonStore = overrideStore ?: defaultStore
    private fun client(): HttpClient = overrideClient ?: httpClientCloudGateway
    internal fun recorder(): PlatformSermonRecorder = overrideRecorder ?: PlatformSermonRecorder().also {
        overrideRecorder = it
    }

    private fun sidecarFileName(sermonId: String): String =
        "${sermonId.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_diag.json"

    private fun sidecarPathFor(sermon: SavedSermonRecord): String? {
        val primary = sermon.localOriginalPath.takeIf { it.isNotBlank() }
            ?: sermon.localRecapPath
            ?: sermon.localVoiceFocusPath
            ?: return null
        val dir = primary.substringBeforeLast('/', missingDelimiterValue = "")
        return if (dir.isNotEmpty()) "$dir/${sidecarFileName(sermon.id)}" else null
    }

    internal fun mergeScriptureTimestamps(
        aiTimestamps: List<SermonScriptureTimestampDto>,
        browsed: List<SermonScriptureTimestampDto>,
    ): List<SermonScriptureTimestampDto> {
        if (browsed.isEmpty()) return aiTimestamps.sortedBy { it.timestampSeconds }
        if (aiTimestamps.isEmpty()) return browsed.sortedBy { it.timestampSeconds }
        val merged = aiTimestamps.toMutableList()
        browsed.forEach { opened ->
            val duplicate = merged.any { existing ->
                existing.bookUsfm.equals(opened.bookUsfm, ignoreCase = true) &&
                    existing.chapter == opened.chapter &&
                    abs(existing.timestampSeconds - opened.timestampSeconds) <= 60
            }
            if (!duplicate) {
                merged += opened
            }
        }
        return merged.sortedBy { it.timestampSeconds }
    }

    private suspend fun refreshGatewayToken(previousToken: String = ""): String {
        if (AuthRepository.isSignedIn) {
            runCatching { AuthRepository.restoreSession() }
            val userToken = CloudSessionManager.sessionToken
            if (userToken.isNotBlank() && userToken != previousToken) return userToken
        }
        return CloudSessionManager.refreshSessionToken(client()).orEmpty()
    }

    private suspend fun requestWithAutoRefresh(
        perform: suspend (token: String) -> HttpResponse,
    ): HttpResponse? {
        val initialToken = CloudSessionManager.sessionToken.ifBlank { refreshGatewayToken() }
        if (initialToken.isBlank()) return null
        val first = withContext(Dispatchers.IO) { perform(initialToken) }
        if (first.status != HttpStatusCode.Unauthorized) return first
        val refreshedToken = refreshGatewayToken(previousToken = initialToken)
        if (refreshedToken.isBlank() || refreshedToken == initialToken) return first
        return withContext(Dispatchers.IO) { perform(refreshedToken) }
    }

    private fun saveSidecar(sermon: SavedSermonRecord) {
        val dto = SermonLocalSidecarDto(
            voiceFocusEngine = sermon.voiceFocusEngine,
            cloudBackupUri = sermon.cloudBackupUri,
            debugGatesRelaxed = sermon.debugGatesRelaxed,
            gateDiagnostics = sermon.gateDiagnostics,
            pendingCloudSync = sermon.pendingCloudSync,
            lastSyncError = sermon.lastSyncError,
        )
        runCatching {
            val payload = sidecarJson.encodeToString(dto).encodeToByteArray()
            recorder().writeLocalAudioBytes(sidecarFileName(sermon.id), payload)
        }
    }

    internal fun configureForTesting(
        store: SermonStore? = null,
        httpClient: HttpClient? = null,
        recorder: PlatformSermonRecorder? = null,
    ) {
        overrideStore = store
        overrideClient = httpClient
        overrideRecorder = recorder
        loadLocalSermons()
    }

    fun loadLocalSermons() {
        val rec = recorder()
        val filesOnDisk = rec.listLocalSermonFiles()
        val filesByName = filesOnDisk.associateBy { it.fileName }

        fun reanchorPath(path: String?): String? {
            val clean = path?.trim()?.takeIf { it.isNotBlank() } ?: return null
            if (rec.fileByteCount(clean) > 0L) return clean
            val fileName = clean.substringAfterLast('/', missingDelimiterValue = "")
            return fileName.takeIf { it.isNotBlank() }?.let { filesByName[it]?.filePath } ?: clean
        }

        val loadedRows = store().listAll().map { rawRow ->
            val healedOriginal = reanchorPath(rawRow.localOriginalPath).orEmpty()
            val healedRecap = reanchorPath(rawRow.localRecapPath)
            val healedFocus = reanchorPath(rawRow.localVoiceFocusPath)
            val startMs = inferRecordingStartEpochMs(
                filePath = healedOriginal,
                fallbackEpochMs = rawRow.createdAt,
                durationSec = rawRow.originalDurationSec.toLong(),
            )
            val shouldNormalizeTitle = isPlaceholderRecordingTitle(rawRow.title)
            val healedTitle = if (shouldNormalizeTitle) formatLocalRecordingStartTitle(startMs) else rawRow.title
            val healedCreatedAt = if (shouldNormalizeTitle) startMs else rawRow.createdAt
            val row = if (healedOriginal != rawRow.localOriginalPath ||
                healedRecap != rawRow.localRecapPath ||
                healedFocus != rawRow.localVoiceFocusPath ||
                healedTitle != rawRow.title ||
                healedCreatedAt != rawRow.createdAt
            ) {
                rawRow.copy(
                    title = healedTitle,
                    createdAt = healedCreatedAt,
                    localOriginalPath = healedOriginal,
                    localRecapPath = healedRecap,
                    localVoiceFocusPath = healedFocus,
                ).also { store().save(it) }
            } else {
                rawRow
            }

            val sidecarBytes = sidecarPathFor(row)?.let { rec.readLocalAudioBytes(it) }
                ?: filesByName[sidecarFileName(row.id)]?.filePath?.let { rec.readLocalAudioBytes(it) }
            val sidecar = sidecarBytes?.let { bytes ->
                runCatching { sidecarJson.decodeFromString<SermonLocalSidecarDto>(bytes.decodeToString()) }.getOrNull()
            }
            if (sidecar != null) {
                row.copy(
                    voiceFocusEngine = sidecar.voiceFocusEngine ?: row.voiceFocusEngine,
                    cloudBackupUri = sidecar.cloudBackupUri ?: row.cloudBackupUri,
                    debugGatesRelaxed = sidecar.debugGatesRelaxed,
                    gateDiagnostics = sidecar.gateDiagnostics,
                    pendingCloudSync = sidecar.pendingCloudSync,
                    lastSyncError = sidecar.lastSyncError ?: row.lastSyncError,
                )
            } else if ((row.id.startsWith("local_") || row.id.startsWith("recovered_")) && !row.hasCompletedAiRecap()) {
                row.copy(pendingCloudSync = true)
            } else {
                row
            }
        }

        val primaryOriginalNames = loadedRows
            .filterNot { it.id.startsWith("recovered_") }
            .mapNotNull { row -> row.localOriginalPath.substringAfterLast('/', "").takeIf { it.isNotBlank() } }
            .toSet()

        val storedRows = loadedRows.filter { row ->
            val origName = row.localOriginalPath.substringAfterLast('/', "")
            val isDuplicateRecovered = row.id.startsWith("recovered_") &&
                origName.isNotBlank() &&
                origName in primaryOriginalNames
            if (isDuplicateRecovered) {
                store().delete(row.id)
                filesByName[sidecarFileName(row.id)]?.filePath?.let { rec.deleteLocalFile(it) }
                false
            } else {
                true
            }
        }.toMutableList()

        // Recover any orphaned sermon_*.m4a files left on disk after an OS interruption or kill.
        val knownOriginalFileNames = storedRows
            .mapNotNull { it.localOriginalPath.substringAfterLast('/', "").takeIf { name -> name.isNotBlank() } }
            .toSet()
        val activePath = SermonRecordingController.activeFilePath
        filesOnDisk.forEach { info ->
            val isSermonRawM4a = info.fileName.startsWith("sermon_") &&
                info.fileName.endsWith(".m4a", ignoreCase = true) &&
                !info.fileName.contains("_recap") &&
                !info.fileName.contains("_voice_focus")
            if (isSermonRawM4a &&
                info.byteCount > 1024L &&
                info.filePath != activePath &&
                info.fileName !in knownOriginalFileNames
            ) {
                val baseId = info.fileName.substringBeforeLast('.')
                val recoveredId = "recovered_$baseId"
                if (storedRows.none { it.id == recoveredId || it.localOriginalPath == info.filePath }) {
                    val estDurationSec = (info.byteCount / 6000L).toInt().coerceAtLeast(1)
                    val startMs = inferRecordingStartEpochMs(
                        filePath = info.filePath,
                        fallbackEpochMs = info.lastModifiedMs.takeIf { it > 0L } ?: currentTimeMillis(),
                        durationSec = estDurationSec.toLong(),
                    )
                    val recovered = SavedSermonRecord(
                        id = recoveredId,
                        title = formatLocalRecordingStartTitle(startMs),
                        createdAt = startMs,
                        localOriginalPath = info.filePath,
                        localRecapPath = null,
                        localVoiceFocusPath = null,
                        outputMode = SermonOutputMode.BOTH,
                        originalDurationSec = estDurationSec,
                        spokenDurationSec = estDurationSec,
                        musicSkippedSec = 0,
                        summary = "Recovered from device storage after an interruption. Tap Generate AI Recap to sync and process.",
                        keyTakeaway = "",
                        recapScript = "",
                        scriptureTimestamps = emptyList(),
                        pendingCloudSync = true,
                        lastSyncError = "Recovered from device storage after interruption.",
                    )
                    store().save(recovered)
                    saveSidecar(recovered)
                    storedRows += recovered
                }
            }
        }

        savedSermons = storedRows.sortedByDescending { it.createdAt }
    }

    fun clearStaleSessionTokenErrors() {
        var changed = false
        store().listAll().forEach { row ->
            val err = row.lastSyncError.orEmpty()
            val isStaleTokenErr = err.contains("session token", ignoreCase = true) ||
                err.contains("expired_token", ignoreCase = true) ||
                err.contains("invalid_token", ignoreCase = true)
            if (isStaleTokenErr) {
                val cleanedSummary = if (row.summary.contains("session token", ignoreCase = true)) {
                    "Saved safely on this device. Tap Generate AI Recap to process."
                } else {
                    row.summary
                }
                val cleaned = row.copy(
                    lastSyncError = null,
                    summary = cleanedSummary,
                )
                store().save(cleaned)
                saveSidecar(cleaned)
                changed = true
            }
        }
        if (changed) {
            loadLocalSermons()
        }
    }

    fun deleteShortClipsUnderSeconds(thresholdSec: Int = 300): Int {
        val activePath = SermonRecordingController.activeFilePath
        val targets = savedSermons.filter {
            it.originalDurationSec < thresholdSec &&
                (activePath.isNullOrBlank() || it.localOriginalPath != activePath)
        }
        targets.forEach { deleteLocalSermon(it) }
        return targets.size
    }

    fun sermonStorageBytes(sermon: SavedSermonRecord): Long {
        val rec = recorder()
        var total = 0L
        if (sermon.localOriginalPath.isNotBlank()) {
            total += rec.fileByteCount(sermon.localOriginalPath)
        }
        sermon.localRecapPath?.takeIf { it.isNotBlank() }?.let { total += rec.fileByteCount(it) }
        sermon.localVoiceFocusPath?.takeIf { it.isNotBlank() }?.let { total += rec.fileByteCount(it) }
        return total
    }

    fun totalLocalStorageBytes(): Long = savedSermons.sumOf { sermonStorageBytes(it) }

    fun deleteRawAudioOnly(sermon: SavedSermonRecord) {
        if (sermon.localOriginalPath.isBlank()) return
        val hasProcessedOutput = !sermon.localRecapPath.isNullOrBlank() ||
            !sermon.localVoiceFocusPath.isNullOrBlank() ||
            (sermon.summary.isNotBlank() && !sermon.pendingCloudSync)
        if (!hasProcessedOutput) return
        recorder().deleteLocalFile(sermon.localOriginalPath)
        val updated = sermon.copy(localOriginalPath = "")
        store().save(updated)
        saveSidecar(updated)
        loadLocalSermons()
    }

    fun deleteLocalSermon(sermon: SavedSermonRecord) {
        val rec = recorder()
        if (sermon.localOriginalPath.isNotBlank()) rec.deleteLocalFile(sermon.localOriginalPath)
        sermon.localRecapPath?.let { rec.deleteLocalFile(it) }
        sermon.localVoiceFocusPath?.let { rec.deleteLocalFile(it) }
        sidecarPathFor(sermon)?.let { rec.deleteLocalFile(it) }
        store().delete(sermon.id)
        DebugLog.d("Sermon", "delete_local", "id" to sermon.id)
        loadLocalSermons()
    }

    suspend fun fetchQuota(): SermonQuotaStatusDto? {
        if (!CloudSessionManager.isGatewayConfigured) return null
        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.sermonQuotaPath()}"

        return try {
            val response = requestWithAutoRefresh { token ->
                client().get {
                    expectSuccess = false
                    url(endpoint)
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                    header(ProtectedEndpoints.headerClientDeviceId(), AnalyticsTracker.deviceId)
                }
            } ?: return null
            if (response.status.isSuccess()) {
                response.body<SermonQuotaStatusDto>().also {
                    quotaStatus = it
                    DebugLog.d(
                        "Sermon",
                        "quota_loaded",
                        "tier" to it.tier,
                        "usedWeek" to it.used.thisWeek,
                        "maxWeek" to it.limits.maxPerWeek,
                    )
                }
            } else {
                DebugLog.w("Sermon", "quota_http_error", "http" to response.status.value)
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun backupRawSermonAudioIfDebug(
        recorded: RecordedSermonFile,
        audioBytes: ByteArray,
    ): String? {
        if (!SermonDebugOptions.isEffectiveDebugMode || !CloudSessionManager.featureFlags.sermonDebugCloudBackupEnabled) {
            return null
        }
        if (!CloudSessionManager.isGatewayConfigured) return null
        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.sermonBackupPath()}"

        return runCatching {
            val resp = requestWithAutoRefresh { token ->
                client().post {
                    expectSuccess = false
                    url(endpoint)
                    timeout {
                        requestTimeoutMillis = 180_000L
                        socketTimeoutMillis = 180_000L
                        connectTimeoutMillis = 30_000L
                    }
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                    header(ProtectedEndpoints.headerClientDeviceId(), AnalyticsTracker.deviceId)
                    header("X-Sermon-Debug-Mode", "true")
                    header("X-Sermon-File-Name", recorded.fileName)
                    header("X-Sermon-Duration-Sec", recorded.durationSec.toString())
                    contentType(runCatching { ContentType.parse(recorded.mimeType) }.getOrDefault(ContentType("audio", "mp4")))
                    setBody(audioBytes)
                }
            } ?: return@runCatching null
            if (resp.status.isSuccess()) {
                resp.body<SermonBackupResponseDto>().gcsUri
            } else {
                null
            }
        }.getOrNull()
    }

    private fun saveDraftRecord(record: SavedSermonRecord) {
        store().save(record)
        saveSidecar(record)
        loadLocalSermons()
    }

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun processRecordedSermon(
        recorded: RecordedSermonFile,
        outputMode: SermonOutputMode,
        existingRecordId: String? = null,
        browsedScriptures: List<SermonScriptureTimestampDto> = emptyList(),
    ): SermonProcessOutcome {
        val existingRecord = existingRecordId?.let { id ->
            savedSermons.firstOrNull { it.id == id } ?: store().get(id)
        } ?: store().listAll().firstOrNull { it.localOriginalPath == recorded.filePath }
        val preservedBrowsed = if (browsedScriptures.isNotEmpty()) {
            browsedScriptures
        } else {
            existingRecord?.scriptureTimestamps.orEmpty()
                .filter { it.contextSnippet.startsWith("Opened while listening", ignoreCase = true) }
        }
        val mergedDraftTimestamps = mergeScriptureTimestamps(
            existingRecord?.scriptureTimestamps.orEmpty(),
            preservedBrowsed,
        )
        val draftId = existingRecord?.id ?: "local_${recorded.fileName.substringBeforeLast('.')}_${currentTimeMillis()}"
        val resolvedStartMs = inferRecordingStartEpochMs(
            filePath = recorded.filePath,
            fallbackEpochMs = existingRecord?.createdAt?.takeIf { it > 0L } ?: currentTimeMillis(),
            durationSec = recorded.durationSec,
        )
        val draftTitle = existingRecord?.title?.takeUnless { isPlaceholderRecordingTitle(it) }
            ?: formatLocalRecordingStartTitle(resolvedStartMs)
        val baseDraft = SavedSermonRecord(
            id = draftId,
            title = draftTitle,
            createdAt = if (existingRecord != null && !isPlaceholderRecordingTitle(existingRecord.title) && existingRecord.createdAt > 0L) {
                existingRecord.createdAt
            } else {
                resolvedStartMs
            },
            localOriginalPath = recorded.filePath,
            localRecapPath = existingRecord?.localRecapPath,
            localVoiceFocusPath = existingRecord?.localVoiceFocusPath,
            outputMode = outputMode,
            originalDurationSec = recorded.durationSec.toInt(),
            spokenDurationSec = existingRecord?.spokenDurationSec ?: recorded.durationSec.toInt(),
            musicSkippedSec = existingRecord?.musicSkippedSec ?: 0,
            summary = existingRecord?.summary ?: "Recording saved locally on this device. Uploading for AI recap and cloud backup...",
            keyTakeaway = existingRecord?.keyTakeaway.orEmpty(),
            recapScript = existingRecord?.recapScript.orEmpty(),
            scriptureTimestamps = mergedDraftTimestamps,
            voiceFocusEngine = existingRecord?.voiceFocusEngine,
            cloudBackupUri = existingRecord?.cloudBackupUri,
            debugGatesRelaxed = existingRecord?.debugGatesRelaxed ?: false,
            gateDiagnostics = existingRecord?.gateDiagnostics.orEmpty(),
            pendingCloudSync = true,
            lastSyncError = null,
        )
        // Always persist locally BEFORE any network request so recordings are never lost
        saveDraftRecord(baseDraft)
        activeProcessingSermonId = draftId
        processingStage = SermonProcessingStage.PREPARING_AUDIO
        DebugLog.d(
            "Sermon",
            "process_start",
            "id" to draftId,
            "durationSec" to recorded.durationSec,
            "bytes" to recorded.byteCount,
            "mode" to outputMode.wireValue,
        )

        return try {
            val audioBytes = withContext(Dispatchers.IO) {
                recorder().readLocalAudioBytes(recorded.filePath)
            } ?: return run {
                val errMsg = "Saved record metadata only; audio file could not be read."
                val failed = baseDraft.copy(lastSyncError = errMsg, summary = errMsg)
                saveDraftRecord(failed)
                SermonProcessOutcome.SavedLocally(failed, errMsg)
            }

            if (!CloudSessionManager.isGatewayConfigured) {
                val errMsg = "Cloud gateway URL is not configured."
                val saved = baseDraft.copy(lastSyncError = errMsg, summary = "Saved safely on this device. $errMsg")
                saveDraftRecord(saved)
                return SermonProcessOutcome.SavedLocally(saved, errMsg)
            }

            val baseUrl = CloudSessionManager.configuredGatewayUrl
            val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
            val endpoint = "$prefix${ProtectedEndpoints.sermonProcessPath()}"
            val encodedBrowsedHeader = if (preservedBrowsed.isNotEmpty()) {
                Base64.encode(sidecarJson.encodeToString(preservedBrowsed).encodeToByteArray())
            } else {
                null
            }

            suspend fun persistFallback(
                errMsg: String,
                code: String = "",
            ): SavedSermonRecord {
                processingStage = SermonProcessingStage.SYNCING_CLOUD
                val backupUri = baseDraft.cloudBackupUri ?: backupRawSermonAudioIfDebug(recorded, audioBytes)
                val updated = baseDraft.copy(
                    cloudBackupUri = backupUri,
                    pendingCloudSync = true,
                    lastSyncError = errMsg,
                    summary = if (!backupUri.isNullOrBlank()) {
                        "Saved on this device and backed up to Cloud GCS. $errMsg"
                    } else {
                        "Saved safely on this device. $errMsg"
                    },
                    gateDiagnostics = listOfNotNull(
                        backupUri?.let {
                            SermonGateDiagnosticDto(
                                gate = "cloud_backup",
                                label = "Cloud GCS Backup",
                                status = "PASS",
                                detail = "Raw recording safely archived to $it",
                                wouldBlockInProd = false,
                            )
                        },
                        code.takeIf { it.isNotBlank() }?.let {
                            SermonGateDiagnosticDto(
                                gate = "server_error",
                                label = "Server Check",
                                status = "BLOCKED",
                                detail = "$it: $errMsg",
                                wouldBlockInProd = true,
                            )
                        },
                    ),
                )
                saveDraftRecord(updated)
                return updated
            }

            try {
                processingStage = SermonProcessingStage.SYNCING_CLOUD
                val response = coroutineScope {
                    val stageHintJob = launch {
                        delay(2500L)
                        processingStage = SermonProcessingStage.PROCESSING_AI
                    }
                    try {
                        requestWithAutoRefresh { token ->
                            client().post {
                                expectSuccess = false
                                url(endpoint)
                                timeout {
                                    requestTimeoutMillis = 240_000L
                                    socketTimeoutMillis = 240_000L
                                    connectTimeoutMillis = 30_000L
                                }
                                header(HttpHeaders.Authorization, "Bearer $token")
                                header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                                header(ProtectedEndpoints.headerClientDeviceId(), AnalyticsTracker.deviceId)
                                header("X-Sermon-File-Name", recorded.fileName)
                                header("X-Sermon-Duration-Sec", recorded.durationSec.toString())
                                header("X-Sermon-Output-Mode", outputMode.wireValue)
                                if (SermonDebugOptions.isEffectiveDebugMode) {
                                    header("X-Sermon-Debug-Mode", "true")
                                }
                                encodedBrowsedHeader?.let { header("X-Sermon-Browsed-Scriptures", it) }
                                contentType(runCatching { ContentType.parse(recorded.mimeType) }.getOrDefault(ContentType("audio", "mp4")))
                                setBody(audioBytes)
                            }
                        }
                    } finally {
                        stageHintJob.cancel()
                    }
                } ?: run {
                    val errMsg = "Session authentication unavailable. Saved safely on your phone; tap Retry when online."
                    val saved = persistFallback(errMsg, code = "session_unavailable")
                    return SermonProcessOutcome.SavedLocally(saved, errMsg)
                }

                if (!response.status.isSuccess()) {
                    val errDto = runCatching { response.body<SermonGatewayErrorDto>() }.getOrNull()
                    val code = errDto?.code.orEmpty()
                    val msg = errDto?.error?.takeIf { it.isNotBlank() } ?: "Processing failed (HTTP ${response.status.value})."
                    DebugLog.w(
                        "Sermon",
                        "process_http_error",
                        "id" to draftId,
                        "http" to response.status.value,
                        "code" to code.ifEmpty { "none" },
                    )
                    val fallback = persistFallback(msg, code)
                    val needsUpgrade = code == "anon_quota_exceeded" || code == "attestation_or_auth_required"
                    return if (SermonDebugOptions.isEffectiveDebugMode) {
                        SermonProcessOutcome.SavedLocally(fallback, msg, requiresSignInUpgrade = needsUpgrade)
                    } else {
                        when {
                            response.status.value == 422 || code == "non_sermon_rejected" -> {
                                AnalyticsTracker.track("sermon_rejected_non_sermon", "sermons")
                                SermonProcessOutcome.NonSermonRejected(msg, savedSermon = fallback)
                            }
                            response.status.value == 429 || "quota" in code || "limit" in code -> {
                                AnalyticsTracker.track("sermon_quota_exceeded", "sermons", mapOf("code" to code))
                                SermonProcessOutcome.QuotaExceeded(
                                    code = code,
                                    message = msg,
                                    requiresSignInUpgrade = needsUpgrade,
                                    savedSermon = fallback,
                                )
                            }
                            response.status.value == 403 && "attestation" in code -> {
                                SermonProcessOutcome.QuotaExceeded(
                                    code = code,
                                    message = msg,
                                    requiresSignInUpgrade = true,
                                    savedSermon = fallback,
                                )
                            }
                            else -> SermonProcessOutcome.SavedLocally(fallback, msg)
                        }
                    }
                }

                processingStage = SermonProcessingStage.SAVING_RESULT
                val dto = response.body<SermonProcessResponseDto>()
                val rec = recorder()
                val recapPath = dto.aiRecapAudioBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                    withContext(Dispatchers.IO) {
                        rec.writeLocalAudioBytes("${dto.sermonId}_recap.mp3", Base64.decode(b64))
                    }
                }
                val voiceFocusPath = dto.voiceFocusAudioBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                    withContext(Dispatchers.IO) {
                        rec.writeLocalAudioBytes("${dto.sermonId}_voice_focus.mp3", Base64.decode(b64))
                    }
                }
                val resolvedTitle = dto.title.takeUnless { isPlaceholderRecordingTitle(it) }
                    ?: formatLocalRecordingStartTitle(baseDraft.createdAt)
                val saved = SavedSermonRecord(
                    id = dto.sermonId,
                    title = resolvedTitle,
                    createdAt = baseDraft.createdAt,
                    localOriginalPath = recorded.filePath,
                    localRecapPath = recapPath,
                    localVoiceFocusPath = voiceFocusPath,
                    outputMode = SermonOutputMode.fromWire(dto.outputMode),
                    originalDurationSec = dto.originalDurationSec,
                    spokenDurationSec = dto.spokenDurationSec,
                    musicSkippedSec = dto.musicSkippedSec,
                    summary = dto.summary,
                    keyTakeaway = dto.keyTakeaway,
                    recapScript = dto.recapScript,
                    scriptureTimestamps = mergeScriptureTimestamps(dto.scriptureTimestamps, preservedBrowsed),
                    voiceFocusEngine = dto.voiceFocusEngine,
                    cloudBackupUri = dto.cloudBackupUri ?: baseDraft.cloudBackupUri,
                    debugGatesRelaxed = dto.debugGatesRelaxed,
                    gateDiagnostics = dto.gateDiagnostics,
                    pendingCloudSync = false,
                    lastSyncError = null,
                )
                if (draftId != saved.id) {
                    store().delete(draftId)
                    sidecarPathFor(baseDraft)?.let { rec.deleteLocalFile(it) }
                }
                store().save(saved)
                saveSidecar(saved)
                loadLocalSermons()
                dto.quota?.let { quotaStatus = it }
                DebugLog.d(
                    "Sermon",
                    "process_ok",
                    "id" to saved.id,
                    "scriptureLinks" to saved.scriptureTimestamps.size,
                    "hasRecapAudio" to (saved.localRecapPath != null),
                )
                AnalyticsTracker.track(
                    "sermon_processed",
                    "sermons",
                    mapOf(
                        "outputMode" to saved.outputMode.wireValue,
                        "scriptureLinks" to saved.scriptureTimestamps.size.toString(),
                    ),
                )
                SermonProcessOutcome.Success(saved, dto.quota)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to reach cloud gateway. Recording saved safely on this device."
                DebugLog.w("Sermon", "process_exception", "id" to draftId, "reason" to (e.message ?: e::class.simpleName))
                val fallback = persistFallback(msg)
                SermonProcessOutcome.SavedLocally(fallback, msg)
            }
        } finally {
            activeProcessingSermonId = null
            processingStage = null
        }
    }

    suspend fun retrySavedSermon(sermon: SavedSermonRecord): SermonProcessOutcome {
        val bytes = recorder().readLocalAudioBytes(sermon.localOriginalPath)
        val recorded = RecordedSermonFile(
            filePath = sermon.localOriginalPath,
            fileName = sermon.localOriginalPath.substringAfterLast('/', "sermon.m4a"),
            mimeType = if (sermon.localOriginalPath.endsWith(".mp3", ignoreCase = true)) "audio/mpeg" else "audio/mp4",
            durationSec = sermon.originalDurationSec.toLong().coerceAtLeast(1L),
            byteCount = bytes?.size?.toLong() ?: 0L,
        )
        return processRecordedSermon(
            recorded = recorded,
            outputMode = sermon.outputMode,
            existingRecordId = sermon.id,
            browsedScriptures = sermon.scriptureTimestamps
                .filter { it.contextSnippet.startsWith("Opened while listening", ignoreCase = true) },
        )
    }
}
