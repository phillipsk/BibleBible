package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.analytics.AnalyticsTracker
import data.bible.currentTimeMillis
import data.config.CloudSessionManager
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
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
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

    private fun store(): SermonStore = overrideStore ?: defaultStore
    private fun client(): HttpClient = overrideClient ?: httpClientCloudGateway
    internal fun recorder(): PlatformSermonRecorder = overrideRecorder ?: PlatformSermonRecorder().also {
        overrideRecorder = it
    }

    internal fun configureForTesting(
        store: SermonStore? = null,
        httpClient: HttpClient? = null,
        recorder: PlatformSermonRecorder? = null,
    ) {
        overrideStore = store
        overrideClient = httpClient
        overrideRecorder = recorder
        savedSermons = store?.listAll().orEmpty()
    }

    fun loadLocalSermons() {
        savedSermons = store().listAll()
    }

    fun deleteLocalSermon(sermon: SavedSermonRecord) {
        val rec = recorder()
        rec.deleteLocalFile(sermon.localOriginalPath)
        sermon.localRecapPath?.let { rec.deleteLocalFile(it) }
        sermon.localVoiceFocusPath?.let { rec.deleteLocalFile(it) }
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

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun processRecordedSermon(
        recorded: RecordedSermonFile,
        outputMode: SermonOutputMode,
    ): SermonProcessOutcome {
        val audioBytes = recorder().readLocalAudioBytes(recorded.filePath)
            ?: return SermonProcessOutcome.Error("Unable to read local sermon recording.")

        if (!CloudSessionManager.isGatewayConfigured) {
            return SermonProcessOutcome.Error("Cloud gateway URL is not configured.")
        }

        val baseUrl = CloudSessionManager.configuredGatewayUrl
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.sermonProcessPath()}"
        val token = CloudSessionManager.sessionToken.ifBlank {
            CloudSessionManager.refreshSessionToken(client()).orEmpty()
        }
        if (token.isBlank()) {
            return SermonProcessOutcome.Error("Session authentication unavailable. Please check your connection.")
        }

        val requestPayload = SermonProcessRequestDto(
            fileName = recorded.fileName,
            mimeType = recorded.mimeType,
            durationSec = recorded.durationSec,
            outputMode = outputMode.wireValue,
            audioBase64 = Base64.encode(audioBytes),
            deviceId = AnalyticsTracker.deviceId,
        )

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
                return when {
                    response.status.value == 422 || code == "non_sermon_rejected" -> {
                        AnalyticsTracker.track("sermon_rejected_non_sermon", "sermons")
                        SermonProcessOutcome.NonSermonRejected(msg)
                    }
                    response.status.value == 429 || "quota" in code || "limit" in code -> {
                        AnalyticsTracker.track("sermon_quota_exceeded", "sermons", mapOf("code" to code))
                        SermonProcessOutcome.QuotaExceeded(
                            code = code,
                            message = msg,
                            requiresSignInUpgrade = code == "anon_quota_exceeded" || code == "attestation_or_auth_required",
                        )
                    }
                    response.status.value == 403 && "attestation" in code -> {
                        SermonProcessOutcome.QuotaExceeded(
                            code = code,
                            message = msg,
                            requiresSignInUpgrade = true,
                        )
                    }
                    else -> SermonProcessOutcome.Error(msg)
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
                createdAt = currentTimeMillis(),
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
            )
            store().save(saved)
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
            SermonProcessOutcome.Error(e.message ?: "Unable to process sermon recording.")
        }
    }
}
