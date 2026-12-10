package data.sermon

import data.AppHttpClientConfig
import data.bible.isLocalSunday
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.config.CloudTokenResponseDto
import data.createHttpClient
import email.kevinphillips.biblebible.DebugBuildFlag
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ui.audio.ChapterAudioStatus
import ui.audio.PlatformChapterAudioPlayer
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalEncodingApi::class)
class SermonCompanionTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val cleanupPaths = mutableListOf<String>()

    @AfterTest
    fun tearDown() {
        cleanupPaths.forEach { path -> runCatching { File(path).delete() } }
        cleanupPaths.clear()
        DebugBuildFlag.overrideForTesting = null
        SermonDebugOptions.resetForTesting()
        SermonAudioPlaybackController.resetForTesting()
        SermonRecordingController.resetForTesting()
        SermonRepository.configureForTesting(store = InMemorySermonStore(), httpClient = null, recorder = null)
        CloudSessionManager.resetForTesting()
    }

    private fun writeStubRecording(): RecordedSermonFile {
        val recorder = PlatformSermonRecorder()
        val stubM4a = byteArrayOf(
            0, 0, 0, 24,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte(),
        ) + ByteArray(24)
        val path = assertNotNull(recorder.writeLocalAudioBytes("test_pew_sermon.m4a", stubM4a))
        cleanupPaths += path
        return RecordedSermonFile(
            filePath = path,
            fileName = "test_pew_sermon.m4a",
            mimeType = "audio/mp4",
            durationSec = 1800L,
            byteCount = stubM4a.size.toLong(),
        )
    }

    @Test
    fun isLocalSundayRespectsUserLocalTimezoneBoundaries() {
        val sundayUtcMorning = Instant.parse("2026-12-06T03:00:00Z").toEpochMilliseconds()
        assertFalse(isLocalSunday(sundayUtcMorning, TimeZone.of("America/New_York")))
        assertFalse(isLocalSunday(sundayUtcMorning, TimeZone.of("America/Los_Angeles")))
        assertTrue(isLocalSunday(sundayUtcMorning, TimeZone.of("Pacific/Auckland")))

        val sundayUsMorning = Instant.parse("2026-12-06T14:00:00Z").toEpochMilliseconds()
        assertTrue(isLocalSunday(sundayUsMorning, TimeZone.of("America/New_York")))
        assertTrue(isLocalSunday(sundayUsMorning, TimeZone.of("America/Los_Angeles")))
        assertFalse(isLocalSunday(sundayUsMorning, TimeZone.of("Pacific/Auckland")))
    }

    @Test
    fun processRecordedSermonSavesDualLocalTracksAndScriptureTimestamps() = runTest {
        val store = InMemorySermonStore()
        val recorder = PlatformSermonRecorder()
        val recorded = writeStubRecording()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyUserSessionToken("gw-user-jwt-123")

        val recapBytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 1, 2, 3)
        val voiceBytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 5, 6)

        val engine = MockEngine { request ->
            assertEquals(ProtectedEndpoints.sermonProcessPath(), request.url.encodedPath)
            val binaryBody = assertIs<OutgoingContent.ByteArrayContent>(request.body)
            assertEquals("audio/mp4", binaryBody.contentType?.withoutParameters()?.toString())
            assertEquals(recorded.byteCount.toInt(), binaryBody.bytes().size)
            assertEquals("test_pew_sermon.m4a", request.headers["X-Sermon-File-Name"])
            assertEquals("1800", request.headers["X-Sermon-Duration-Sec"])
            assertEquals("both", request.headers["X-Sermon-Output-Mode"])
            val encodedBrowsed = assertNotNull(request.headers["X-Sermon-Browsed-Scriptures"])
            val decodedBrowsed = Json.decodeFromString<List<SermonScriptureTimestampDto>>(
                Base64.decode(encodedBrowsed).decodeToString()
            )
            assertEquals("PSA", decodedBrowsed.single().bookUsfm)
            respond(
                Json.encodeToString(
                    SermonProcessResponseDto(
                        sermonId = "sermon-sunday-01",
                        title = "Walking in Peace",
                        classification = "sermon",
                        confidence = 0.96,
                        outputMode = "both",
                        targetLufs = -19,
                        originalDurationSec = 1800,
                        spokenDurationSec = 1420,
                        musicSkippedSec = 380,
                        targetRecapDurationSec = 115,
                        summary = "Pastor emphasized anxiety relief through prayer.",
                        keyTakeaway = "Pray with thanksgiving before reacting.",
                        recapScript = "Today's message focused on Philippians 4.",
                        scriptureTimestamps = listOf(
                            SermonScriptureTimestampDto(
                                reference = "Philippians 4:6-7",
                                bookUsfm = "PHP",
                                chapter = 4,
                                verseStart = 6,
                                verseEnd = 7,
                                timestampSeconds = 612,
                                contextSnippet = "Do not be anxious about anything.",
                            )
                        ),
                        aiRecapAudioBase64 = Base64.encode(recapBytes),
                        voiceFocusAudioBase64 = Base64.encode(voiceBytes),
                        quota = SermonQuotaStatusDto(
                            tier = "user",
                            isSignedIn = true,
                            limits = SermonQuotaLimitsDto(maxPerDay = 1, maxPerWeek = 3, maxPerMonth = 12),
                            used = SermonQuotaCountsDto(today = 1, thisWeek = 1, thisMonth = 1),
                            remaining = SermonQuotaCountsDto(today = 0, thisWeek = 2, thisMonth = 11),
                        ),
                    )
                ),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        SermonRepository.configureForTesting(store = store, httpClient = http, recorder = recorder)

        val browsedOpening = listOf(
            SermonScriptureTimestampDto(
                reference = "Psalm 23",
                bookUsfm = "PSA",
                chapter = 23,
                verseStart = 1,
                verseEnd = 6,
                timestampSeconds = 120,
                contextSnippet = "Opened while listening",
            )
        )
        val outcome = SermonRepository.processRecordedSermon(
            recorded = recorded,
            outputMode = SermonOutputMode.BOTH,
            browsedScriptures = browsedOpening,
        )
        val success = assertIs<SermonProcessOutcome.Success>(outcome)
        assertEquals("sermon-sunday-01", success.sermon.id)
        assertEquals(2, success.sermon.scriptureTimestamps.size)
        assertEquals(120, success.sermon.scriptureTimestamps.first().timestampSeconds)
        assertEquals(612, success.sermon.scriptureTimestamps.last().timestampSeconds)
        val recapPath = assertNotNull(success.sermon.localRecapPath)
        val voicePath = assertNotNull(success.sermon.localVoiceFocusPath)
        cleanupPaths += recapPath
        cleanupPaths += voicePath
        assertTrue(File(recapPath).exists())
        assertTrue(File(voicePath).exists())
        assertEquals(1, SermonRepository.savedSermons.size)

        SermonRepository.deleteLocalSermon(success.sermon)
        assertEquals(0, SermonRepository.savedSermons.size)
        assertFalse(File(recapPath).exists())
        assertFalse(File(voicePath).exists())
    }

    @Test
    fun processRecordedSermonHandles429QuotaUpgradeAnd422NonSermonRejection() = runTest {
        val recorded = writeStubRecording()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            data.config.CloudRuntimeConfigDto(sessionToken = "anon-token-1")
        )

        var nextStatus = HttpStatusCode.TooManyRequests
        var nextBody = Json.encodeToString(
            SermonGatewayErrorDto(
                error = "Anonymous limit reached (1 per week). Sign in for up to 3 sermons/week.",
                code = "anon_quota_exceeded",
            )
        )

        val engine = MockEngine { _ ->
            respond(nextBody, nextStatus, jsonHeaders)
        }
        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        SermonRepository.configureForTesting(InMemorySermonStore(), http, PlatformSermonRecorder())

        val quotaOutcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.AI_STUDIO_RECAP)
        val quotaExceeded = assertIs<SermonProcessOutcome.QuotaExceeded>(quotaOutcome)
        assertTrue(quotaExceeded.requiresSignInUpgrade)
        assertEquals("anon_quota_exceeded", quotaExceeded.code)

        nextStatus = HttpStatusCode.UnprocessableEntity
        nextBody = Json.encodeToString(
            SermonGatewayErrorDto(
                error = "Only music or non-sermon ambient audio was detected.",
                code = "non_sermon_rejected",
            )
        )
        val rejectedOutcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.BOTH)
        val rejected = assertIs<SermonProcessOutcome.NonSermonRejected>(rejectedOutcome)
        assertTrue(rejected.message.contains("non-sermon"))
        // Even on rejection, local recording is preserved safely in local store
        assertEquals(1, SermonRepository.savedSermons.size)
    }

    @Test
    fun processRecordedSermonPersistsLocallyAndBacksUpInDebugOnGatewayFailure() = runTest {
        DebugBuildFlag.overrideForTesting = true
        SermonDebugOptions.setEnabled(true)
        val recorded = writeStubRecording()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                sessionToken = "debug-token-1",
                features = CloudFeatureFlagsDto(
                    sermonCompanionEnabled = true,
                    sermonDebugRelaxGatesEnabled = true,
                    sermonDebugCloudBackupEnabled = true,
                    sermonDebugDiagnosticsEnabled = true,
                ),
            )
        )

        val seenPaths = mutableListOf<String>()
        val engine = MockEngine { request ->
            seenPaths += request.url.encodedPath
            when (request.url.encodedPath) {
                ProtectedEndpoints.sermonProcessPath() ->
                    respond(
                        Json.encodeToString(
                            SermonGatewayErrorDto(
                                error = "Simulated transient server error",
                                code = "upstream_timeout",
                            )
                        ),
                        HttpStatusCode.BadGateway,
                        jsonHeaders,
                    )
                ProtectedEndpoints.sermonBackupPath() ->
                    respond(
                        Json.encodeToString(
                            SermonBackupResponseDto(
                                backedUp = true,
                                gcsUri = "gs://church-lake/raw/sermon-app-recordings/2026-12-06/test_pew_sermon.m4a",
                                sermonId = "sermon-backup-1",
                                bytes = recorded.byteCount,
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        val store = InMemorySermonStore()
        SermonRepository.configureForTesting(store = store, httpClient = http, recorder = PlatformSermonRecorder())

        val outcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.BOTH)
        val savedLocally = assertIs<SermonProcessOutcome.SavedLocally>(outcome)
        assertTrue(savedLocally.sermon.pendingCloudSync)
        assertEquals(
            "gs://church-lake/raw/sermon-app-recordings/2026-12-06/test_pew_sermon.m4a",
            savedLocally.sermon.cloudBackupUri,
        )
        assertEquals(1, SermonRepository.savedSermons.size)
        assertTrue(seenPaths.contains(ProtectedEndpoints.sermonProcessPath()))
        assertTrue(seenPaths.contains(ProtectedEndpoints.sermonBackupPath()))
        assertEquals("Cloud GCS Backup", savedLocally.sermon.gateDiagnostics.first().label)
    }

    @Test
    fun expiredTokenRefreshesAutomaticallyAndRetriesSermonRequests() = runTest {
        val recorded = writeStubRecording()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                attestationRequired = false,
                sessionToken = "stale-expired-token",
            )
        )

        val authHeadersSeen = mutableListOf<String>()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                ProtectedEndpoints.authTokenPath() ->
                    respond(
                        Json.encodeToString(
                            CloudTokenResponseDto(
                                sessionToken = "fresh-token-456",
                                tier = "anon",
                            )
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                ProtectedEndpoints.sermonQuotaPath() -> {
                    val auth = request.headers[HttpHeaders.Authorization].orEmpty()
                    authHeadersSeen += auth
                    if (auth == "Bearer stale-expired-token") {
                        respond(
                            Json.encodeToString(
                                SermonGatewayErrorDto(
                                    error = "Valid session token is required.",
                                    code = "expired_token",
                                )
                            ),
                            HttpStatusCode.Unauthorized,
                            jsonHeaders,
                        )
                    } else {
                        respond(
                            Json.encodeToString(SermonQuotaStatusDto(tier = "anon", isSignedIn = false)),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    }
                }
                ProtectedEndpoints.sermonProcessPath() -> {
                    val auth = request.headers[HttpHeaders.Authorization].orEmpty()
                    authHeadersSeen += auth
                    if (auth == "Bearer stale-expired-token") {
                        respond(
                            Json.encodeToString(
                                SermonGatewayErrorDto(
                                    error = "Valid session token is required.",
                                    code = "expired_token",
                                )
                            ),
                            HttpStatusCode.Unauthorized,
                            jsonHeaders,
                        )
                    } else {
                        respond(
                            Json.encodeToString(
                                SermonProcessResponseDto(
                                    sermonId = "sermon-refreshed-1",
                                    title = "Renewed Hope",
                                    originalDurationSec = 1800,
                                    spokenDurationSec = 1500,
                                    summary = "Processed after automatic 401 refresh.",
                                )
                            ),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    }
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        SermonRepository.configureForTesting(InMemorySermonStore(), http, PlatformSermonRecorder())

        val quota = SermonRepository.fetchQuota()
        assertNotNull(quota)
        assertEquals("fresh-token-456", CloudSessionManager.sessionToken)

        // Reset back to stale token to also verify processRecordedSermon 401 retry independently
        CloudSessionManager.applyRuntimeConfig(CloudRuntimeConfigDto(attestationRequired = false, sessionToken = "stale-expired-token"))
        val outcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.BOTH)
        val success = assertIs<SermonProcessOutcome.Success>(outcome)
        assertEquals("sermon-refreshed-1", success.sermon.id)
        assertEquals(listOf("Bearer stale-expired-token", "Bearer fresh-token-456", "Bearer stale-expired-token", "Bearer fresh-token-456"), authHeadersSeen)
    }

    @Test
    fun browsedScripturesRecordedWhileListeningMergeWithAiTimestamps() {
        SermonRecordingController.isRecording = true
        SermonRecordingController.startedAtMs = 1_000_000L

        SermonRecordingController.recordBrowsedScripture("PSA", "Psalms", 23, nowMs = 1_060_000L)
        // Duplicate within 30s of same chapter is ignored
        SermonRecordingController.recordBrowsedScripture("PSA", "Psalms", 23, nowMs = 1_075_000L)
        // Switching to a new book records immediately
        SermonRecordingController.recordBrowsedScripture("ROM", "Romans", 8, nowMs = 1_080_000L)

        assertEquals(2, SermonRecordingController.browsedScriptures.size)

        val aiTimestamps = listOf(
            SermonScriptureTimestampDto(
                reference = "Romans 8:28",
                bookUsfm = "ROM",
                chapter = 8,
                verseStart = 28,
                verseEnd = 28,
                timestampSeconds = 95,
                contextSnippet = "All things work together for good.",
            ),
            SermonScriptureTimestampDto(
                reference = "John 3:16",
                bookUsfm = "JHN",
                chapter = 3,
                verseStart = 16,
                verseEnd = 16,
                timestampSeconds = 210,
                contextSnippet = "For God so loved the world.",
            ),
        )

        val merged = SermonRepository.mergeScriptureTimestamps(
            aiTimestamps = aiTimestamps,
            browsed = SermonRecordingController.browsedScriptures.toList(),
        )
        // Psalms 23 kept alongside John 3:16; Romans 8 at 80s deduplicated against AI Romans 8:28 at 95s
        assertEquals(listOf("PSA", "ROM", "JHN"), merged.map { it.bookUsfm })
        assertEquals(60, merged.first().timestampSeconds)
    }

    @Test
    fun orphanedLocalAudioFilesAreRecoveredAutomaticallyOnLoad() {
        val recorder = PlatformSermonRecorder()
        val largeStub = byteArrayOf(
            0, 0, 0, 24,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte(),
        ) + ByteArray(6400)
        val orphanPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_orphan_recovery_test.m4a", largeStub))
        cleanupPaths += orphanPath

        val store = InMemorySermonStore()
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = recorder)

        val recovered = SermonRepository.savedSermons.firstOrNull { it.localOriginalPath == orphanPath }
        assertNotNull(recovered)
        assertTrue(recovered.title.contains(" · "))
        assertFalse(isPlaceholderRecordingTitle(recovered.title))
        assertTrue(recovered.pendingCloudSync)
    }

    @Test
    fun deleteRawAudioOnlyPreservesRecapAndSummary() {
        val recorder = PlatformSermonRecorder()
        val rawPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_hygiene_raw.m4a", ByteArray(2048)))
        val recapPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_hygiene_recap.mp3", ByteArray(512)))
        cleanupPaths += rawPath
        cleanupPaths += recapPath

        val record = SavedSermonRecord(
            id = "sermon-hygiene-1",
            title = "Grace Upon Grace",
            createdAt = 1_700_000_000_000L,
            localOriginalPath = rawPath,
            localRecapPath = recapPath,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 1800,
            spokenDurationSec = 1500,
            musicSkippedSec = 300,
            summary = "Key summary remains available after freeing raw audio.",
            keyTakeaway = "Walk in grace.",
            recapScript = "Script...",
            pendingCloudSync = false,
        )
        val store = InMemorySermonStore(listOf(record))
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = recorder)

        SermonRepository.deleteRawAudioOnly(record)
        val updated = assertNotNull(SermonRepository.savedSermons.firstOrNull { it.id == "sermon-hygiene-1" })
        assertEquals("", updated.localOriginalPath)
        assertEquals(recapPath, updated.localRecapPath)
        assertEquals("Key summary remains available after freeing raw audio.", updated.summary)
        assertFalse(File(rawPath).exists())
        assertTrue(File(recapPath).exists())
    }

    @Test
    fun loadLocalSermonsReanchorsMovedPathsAndDeduplicatesRecoveredRows() {
        val recorder = PlatformSermonRecorder()
        val rawPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_uuid_shift_test.m4a", ByteArray(4096)))
        val recapPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_uuid_shift_recap.mp3", ByteArray(512)))
        cleanupPaths += rawPath
        cleanupPaths += recapPath

        // Simulate a prior iOS app container UUID path whose filename still exists in the new container
        val staleRow = SavedSermonRecord(
            id = "sermon-reanchor-1",
            title = "Sunday Sermon Reanchored",
            createdAt = 1_700_000_050_000L,
            localOriginalPath = "/var/mobile/Containers/Data/Application/OLD-UUID-1234/Documents/sermons/sermon_uuid_shift_test.m4a",
            localRecapPath = "/var/mobile/Containers/Data/Application/OLD-UUID-1234/Documents/sermons/sermon_uuid_shift_recap.mp3",
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 900,
            spokenDurationSec = 700,
            musicSkippedSec = 200,
            summary = "Processed sermon summary.",
            keyTakeaway = "Takeaway",
            recapScript = "Script",
            pendingCloudSync = false,
        )
        val duplicateRecovered = SavedSermonRecord(
            id = "recovered_sermon_uuid_shift_test",
            title = "Recovered Local Recording",
            createdAt = 1_700_000_060_000L,
            localOriginalPath = rawPath,
            localRecapPath = null,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 900,
            spokenDurationSec = 900,
            musicSkippedSec = 0,
            summary = "Duplicate recovered row",
            keyTakeaway = "",
            recapScript = "",
            pendingCloudSync = true,
        )
        val store = InMemorySermonStore(listOf(staleRow, duplicateRecovered))
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = recorder)

        assertEquals(1, SermonRepository.savedSermons.size)
        val healed = SermonRepository.savedSermons.single()
        assertEquals("sermon-reanchor-1", healed.id)
        assertEquals(rawPath, healed.localOriginalPath)
        assertEquals(recapPath, healed.localRecapPath)
        assertTrue(healed.hasCompletedAiRecap())
    }

    @Test
    fun hasCompletedAiRecapReturnsFalseForLocalOrFailedRows() {
        val unfinishedLocal = SavedSermonRecord(
            id = "local_sermon_123",
            title = "Saved Church Recording",
            createdAt = 1L,
            localOriginalPath = "/tmp/a.m4a",
            localRecapPath = null,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 600,
            spokenDurationSec = 600,
            musicSkippedSec = 0,
            summary = "Saved safely on this device.",
            keyTakeaway = "",
            recapScript = "",
            pendingCloudSync = false,
            lastSyncError = null,
        )
        val failedServer = unfinishedLocal.copy(
            id = "sermon-server-err",
            pendingCloudSync = false,
            lastSyncError = "Processing failed (HTTP 503).",
        )
        val completed = unfinishedLocal.copy(
            id = "sermon-done-1",
            localRecapPath = "/tmp/recap.mp3",
            pendingCloudSync = false,
            lastSyncError = null,
        )

        assertFalse(unfinishedLocal.hasCompletedAiRecap())
        assertFalse(failedServer.hasCompletedAiRecap())
        assertTrue(completed.hasCompletedAiRecap())
    }

    @Test
    fun deleteShortClipsUnderSecondsRemovesShortTrialsOnly() {
        val recorder = PlatformSermonRecorder()
        val shortPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_short_trial_del.m4a", ByteArray(2048)))
        val longPath = assertNotNull(recorder.writeLocalAudioBytes("sermon_long_service_keep.m4a", ByteArray(4096)))
        cleanupPaths += shortPath
        cleanupPaths += longPath

        val shortRecord = SavedSermonRecord(
            id = "short-1",
            title = "Short Check",
            createdAt = 10L,
            localOriginalPath = shortPath,
            localRecapPath = null,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 45,
            spokenDurationSec = 45,
            musicSkippedSec = 0,
            summary = "Short",
            keyTakeaway = "",
            recapScript = "",
            pendingCloudSync = true,
        )
        val longRecord = shortRecord.copy(
            id = "long-1",
            title = "Sunday Worship",
            createdAt = 20L,
            localOriginalPath = longPath,
            originalDurationSec = 1800,
        )
        val store = InMemorySermonStore(listOf(shortRecord, longRecord))
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = recorder)

        val deletedCount = SermonRepository.deleteShortClipsUnderSeconds(300)
        assertEquals(1, deletedCount)
        assertEquals(listOf("long-1"), SermonRepository.savedSermons.map { it.id })
        assertFalse(File(shortPath).exists())
        assertTrue(File(longPath).exists())
    }

    @Test
    fun inferRecordingStartEpochMsAndFormatTitleUseLocalDeviceStartTime() {
        // Sunday Dec 6, 2026 12:44 PM America/New_York (EST = UTC-5 -> 17:44:00Z)
        val dec6Est1244Pm = Instant.parse("2026-12-06T17:44:00Z").toEpochMilliseconds()
        val inferredFromFile = inferRecordingStartEpochMs(
            filePath = "/var/mobile/sermons/sermon_${dec6Est1244Pm}.m4a",
            fallbackEpochMs = dec6Est1244Pm + 2_086_000L,
            durationSec = 2086L,
        )
        assertEquals(dec6Est1244Pm, inferredFromFile)
        assertEquals(
            "Sun, Dec 6 · 12:44 PM",
            formatLocalRecordingStartTitle(inferredFromFile, TimeZone.of("America/New_York")),
        )

        // Falls back to shifting completion time backwards by duration when filename has no epoch
        val shiftedFallback = inferRecordingStartEpochMs(
            filePath = "/var/mobile/sermons/custom_pew_note.m4a",
            fallbackEpochMs = dec6Est1244Pm + 120_000L,
            durationSec = 120L,
        )
        assertEquals(dec6Est1244Pm, shiftedFallback)
    }

    @Test
    fun loadLocalSermonsMigratesLegacyDurationAndPlaceholderTitles() {
        val startMs = Instant.parse("2026-12-06T17:44:00Z").toEpochMilliseconds()
        val legacyDurationTitleRow = SavedSermonRecord(
            id = "local_legacy_1",
            title = "Saved Church Recording (2086s)",
            createdAt = startMs + 2_086_000L,
            localOriginalPath = "/tmp/sermon_${startMs}.m4a",
            localRecapPath = null,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 2086,
            spokenDurationSec = 2086,
            musicSkippedSec = 0,
            summary = "Saved on this device.",
            keyTakeaway = "",
            recapScript = "",
            pendingCloudSync = true,
        )
        val legacyDebugRow = legacyDurationTitleRow.copy(
            id = "debug_legacy_2",
            title = "Debug Recording (45s)",
            localOriginalPath = "/tmp/other_clip.m4a",
            createdAt = startMs + 45_000L,
            originalDurationSec = 45,
        )
        val store = InMemorySermonStore(listOf(legacyDurationTitleRow, legacyDebugRow))
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = PlatformSermonRecorder())

        val migrated1 = assertNotNull(SermonRepository.savedSermons.firstOrNull { it.id == "local_legacy_1" })
        val migrated2 = assertNotNull(SermonRepository.savedSermons.firstOrNull { it.id == "debug_legacy_2" })
        assertFalse(isPlaceholderRecordingTitle(migrated1.title))
        assertFalse(isPlaceholderRecordingTitle(migrated2.title))
        assertTrue(migrated1.title.contains(" · "))
        assertTrue(migrated2.title.contains(" · "))
        assertEquals(startMs, migrated1.createdAt)
        assertEquals(startMs, migrated2.createdAt)
    }

    @Test
    fun defaultDebugBuildRunsInRealWorldModeWhenSermonDebugToggleIsOff() = runTest {
        DebugBuildFlag.overrideForTesting = true
        SermonDebugOptions.setEnabled(false)
        val recorded = writeStubRecording()
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                sessionToken = "real-world-token-1",
                features = CloudFeatureFlagsDto(
                    sermonCompanionEnabled = true,
                    sermonDebugRelaxGatesEnabled = true,
                    sermonDebugCloudBackupEnabled = true,
                    sermonDebugDiagnosticsEnabled = true,
                ),
            )
        )

        val seenPaths = mutableListOf<String>()
        var sawDebugHeader = false
        val engine = MockEngine { request ->
            seenPaths += request.url.encodedPath
            if (request.headers["X-Sermon-Debug-Mode"] == "true") {
                sawDebugHeader = true
            }
            respond(
                Json.encodeToString(
                    SermonGatewayErrorDto(
                        error = "No spoken Bible teaching detected.",
                        code = "non_sermon_rejected",
                    )
                ),
                HttpStatusCode.UnprocessableEntity,
                jsonHeaders,
            )
        }
        val http = createHttpClient(AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost), engine = engine)
        SermonRepository.configureForTesting(InMemorySermonStore(), http, PlatformSermonRecorder())

        val outcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.BOTH)
        assertIs<SermonProcessOutcome.NonSermonRejected>(outcome)
        assertFalse(sawDebugHeader)
        assertFalse(seenPaths.contains(ProtectedEndpoints.sermonBackupPath()))
    }

    @Test
    fun clearStaleSessionTokenErrorsClearsExpiredTokenNoticesOnly() {
        val tokenErrRow = SavedSermonRecord(
            id = "local_stale_token_1",
            title = "Sun, Dec 6 · 12:44 PM",
            createdAt = 1_700_000_000_000L,
            localOriginalPath = "",
            localRecapPath = null,
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 1800,
            spokenDurationSec = 1800,
            musicSkippedSec = 0,
            summary = "Saved safely on this device. Valid session token is required.",
            keyTakeaway = "",
            recapScript = "",
            pendingCloudSync = true,
            lastSyncError = "Valid session token is required.",
        )
        val otherErrRow = tokenErrRow.copy(
            id = "local_other_err_2",
            summary = "Saved safely on this device. Network timeout.",
            lastSyncError = "Network timeout",
        )
        val store = InMemorySermonStore(listOf(tokenErrRow, otherErrRow))
        SermonRepository.configureForTesting(store = store, httpClient = null, recorder = PlatformSermonRecorder())

        SermonRepository.clearStaleSessionTokenErrors()
        val cleaned = assertNotNull(SermonRepository.savedSermons.firstOrNull { it.id == "local_stale_token_1" })
        val untouched = assertNotNull(SermonRepository.savedSermons.firstOrNull { it.id == "local_other_err_2" })
        assertEquals(null, cleaned.lastSyncError)
        assertFalse(cleaned.summary.contains("session token", ignoreCase = true))
        assertEquals("Network timeout", untouched.lastSyncError)
    }

    @Test
    fun sermonAudioPlaybackControllerManagesGlobalSessionMetadataAndSeek() {
        val desktopPlayer = PlatformChapterAudioPlayer()
        SermonAudioPlaybackController.configureForTesting(desktopPlayer)

        val sermon = SavedSermonRecord(
            id = "sermon-global-play-1",
            title = "Divine Choices",
            createdAt = 1_700_000_000_000L,
            localOriginalPath = "/tmp/orig.m4a",
            localRecapPath = "/tmp/recap.mp3",
            localVoiceFocusPath = "/tmp/vf.mp3",
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 1800,
            spokenDurationSec = 1500,
            musicSkippedSec = 300,
            summary = "Summary.",
            keyTakeaway = "Takeaway.",
            recapScript = "Script.",
            pendingCloudSync = false,
        )

        SermonAudioPlaybackController.playTrack(sermon, SermonTrackSelection.AI_RECAP, seekSeconds = 42)
        assertTrue(SermonAudioPlaybackController.hasActiveSession)
        assertEquals("Divine Choices", desktopPlayer.lastMetadata?.title)
        assertEquals("AI Studio Recap", desktopPlayer.lastMetadata?.subtitle)
        assertEquals(ChapterAudioStatus.PLAYING, SermonAudioPlaybackController.playbackState.value.status)
        assertEquals(42_000L, SermonAudioPlaybackController.playbackState.value.positionMs)

        SermonAudioPlaybackController.togglePlayPause()
        assertEquals(ChapterAudioStatus.PAUSED, SermonAudioPlaybackController.playbackState.value.status)

        SermonAudioPlaybackController.togglePlayPause()
        assertEquals(ChapterAudioStatus.PLAYING, SermonAudioPlaybackController.playbackState.value.status)

        SermonAudioPlaybackController.clearIfDeleted("unrelated-id")
        assertTrue(SermonAudioPlaybackController.hasActiveSession)

        SermonAudioPlaybackController.clearIfDeleted("sermon-global-play-1")
        assertFalse(SermonAudioPlaybackController.hasActiveSession)
        assertEquals(ChapterAudioStatus.IDLE, SermonAudioPlaybackController.playbackState.value.status)
    }
}
