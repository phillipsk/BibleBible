package data.sermon

import data.AppHttpClientConfig
import data.bible.isLocalSunday
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.createHttpClient
import email.kevinphillips.biblebible.DebugBuildFlag
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

        val outcome = SermonRepository.processRecordedSermon(recorded, SermonOutputMode.BOTH)
        val success = assertIs<SermonProcessOutcome.Success>(outcome)
        assertEquals("sermon-sunday-01", success.sermon.id)
        assertEquals(1, success.sermon.scriptureTimestamps.size)
        assertEquals(612, success.sermon.scriptureTimestamps.first().timestampSeconds)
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
}
