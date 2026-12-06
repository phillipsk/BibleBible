package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.analytics.AnalyticsTracker
import data.bible.currentTimeMillis
import data.config.CloudSessionManager
import data.httpClientCloudGateway
import email.kevinphillips.biblebible.DebugBuildFlag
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
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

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
        val dir = sermon.localOriginalPath.substringBeforeLast('/', missingDelimiterValue = "")
        return if (dir.isNotEmpty()) "$dir/${sidecarFileName(sermon.id)}" else null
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
        savedSermons = store().listAll().map { row ->
            val sidecar = sidecarPathFor(row)
                ?.let { rec.readLocalAudioBytes(it) }
                ?.let { bytes ->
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
            } else {
                row
            }
        }
    }

    fun deleteLocalSermon(sermon: SavedSermonRecord) {
        val rec = recorder()
        rec.deleteLocalFile(sermon.localOriginalPath)
        sermon.localRecapPath?.let { rec.deleteLocalFile(it) }
        sermon.localVoiceFocusPath?.let { rec.deleteLocalFile(it) }
        sidecarPathFor(sermon)?.let { rec.deleteLocalFile(it) }
        store().delete(sermon.id)
        loadLocalSermons()
    }

    suspend fun fetchQuota(): SermonQuotaStatusDto? {
        if (!CloudSessionManager.isGatewayConfigured) return null
        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.sermonQuotaPath()}"
        val token = CloudSessionManager.sessionToken.ifBlank {
            CloudSessionManager.refreshSessionToken(client()).orEmpty()
        }
        if (token.isBlank()) return null

        return try {
            val response = withContext(Dispatchers.IO) {
                client().get {
                    expectSuccess = false
                    url(endpoint)
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(ProtectedEndpoints.headerClientPlatform(), getPlatformName())
                    header(ProtectedEndpoints.headerClientDeviceId(), AnalyticsTracker.deviceId)
                }
            }
            if (response.status.isSuccess()) {
                response.body<SermonQuotaStatusDto>().also { quotaStatus = it }
            } else {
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
        if (!DebugBuildFlag.isDebug || !CloudSessionManager.featureFlags.sermonDebugCloudBackupEnabled) {
            return null
        }
        if (!CloudSessionManager.isGatewayConfigured) return null
        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.sermonBackupPath()}"
        val token = CloudSessionManager.sessionToken.ifBlank {
            CloudSessionManager.refreshSessionToken(client()).orEmpty()
        }
        if (token.isBlank()) return null

        return runCatching {
            val resp = withContext(Dispatchers.IO) {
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
            }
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
    ): SermonProcessOutcome {
        val existingRecord = existingRecordId?.let { id ->
            savedSermons.firstOrNull { it.id == id } ?: store().get(id)
        } ?: store().listAll().firstOrNull { it.localOriginalPath == recorded.filePath }
        val draftId = existingRecord?.id ?: "local_${recorded.fileName.substringBeforeLast('.')}_${currentTimeMillis()}"
        val baseDraft = SavedSermonRecord(
            id = draftId,
            title = existingRecord?.title ?: "Saved Church Recording (${recorded.durationSec}s)",
            createdAt = existingRecord?.createdAt ?: currentTimeMillis(),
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
            scriptureTimestamps = existingRecord?.scriptureTimestamps.orEmpty(),
            voiceFocusEngine = existingRecord?.voiceFocusEngine,
            cloudBackupUri = existingRecord?.cloudBackupUri,
            debugGatesRelaxed = existingRecord?.debugGatesRelaxed ?: false,
            gateDiagnostics = existingRecord?.gateDiagnostics.orEmpty(),
            pendingCloudSync = true,
            lastSyncError = null,
        )
        // Always persist locally BEFORE any network request so recordings are never lost
        saveDraftRecord(baseDraft)

        val audioBytes = recorder().readLocalAudioBytes(recorded.filePath)
            ?: return run {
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
        val token = CloudSessionManager.sessionToken.ifBlank {
            CloudSessionManager.refreshSessionToken(client()).orEmpty()
        }
        if (token.isBlank()) {
            val errMsg = "Session authentication unavailable. Saved safely on your phone; tap Retry when online."
            val saved = baseDraft.copy(lastSyncError = errMsg, summary = errMsg)
            saveDraftRecord(saved)
            return SermonProcessOutcome.SavedLocally(saved, errMsg)
        }

        val requestPayload = SermonProcessRequestDto(
            fileName = recorded.fileName,
            mimeType = recorded.mimeType,
            durationSec = recorded.durationSec,
            outputMode = outputMode.wireValue,
            audioBase64 = Base64.encode(audioBytes),
            deviceId = AnalyticsTracker.deviceId,
            debugMode = DebugBuildFlag.isDebug,
        )

        suspend fun persistFallback(
            errMsg: String,
            code: String = "",
        ): SavedSermonRecord {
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

        return try {
            val response = withContext(Dispatchers.IO) {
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
                    contentType(ContentType.Application.Json)
                    setBody(requestPayload)
                }
            }

            if (!response.status.isSuccess()) {
                val errDto = runCatching { response.body<SermonGatewayErrorDto>() }.getOrNull()
                val code = errDto?.code.orEmpty()
                val msg = errDto?.error?.takeIf { it.isNotBlank() } ?: "Processing failed (HTTP ${response.status.value})."
                val fallback = persistFallback(msg, code)
                val needsUpgrade = code == "anon_quota_exceeded" || code == "attestation_or_auth_required"
                return if (DebugBuildFlag.isDebug) {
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

            val dto = response.body<SermonProcessResponseDto>()
            val rec = recorder()
            val recapPath = dto.aiRecapAudioBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                rec.writeLocalAudioBytes("${dto.sermonId}_recap.mp3", Base64.decode(b64))
            }
            val voiceFocusPath = dto.voiceFocusAudioBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                rec.writeLocalAudioBytes("${dto.sermonId}_voice_focus.mp3", Base64.decode(b64))
            }
            val saved = SavedSermonRecord(
                id = dto.sermonId,
                title = dto.title,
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
                scriptureTimestamps = dto.scriptureTimestamps,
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
            val fallback = persistFallback(msg)
            SermonProcessOutcome.SavedLocally(fallback, msg)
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
        )
    }
}
