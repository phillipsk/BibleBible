package data.analytics

import data.config.CloudSessionManager
import data.httpClientCloudGateway
import data.shorts.BiblicalShortDto
import data.shorts.platformShortsPrefsBacking
import email.kevinphillips.biblebible.getPlatformName
import email.kevinphillips.biblebible.isDebugBuild
import email.kevinphillips.biblebible.security.ProtectedEndpoints
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
internal data class AnalyticsEventDto(
    @SerialName("name") val name: String,
    @SerialName("category") val category: String,
    @SerialName("platform") val platform: String,
    @SerialName("sessionId") val sessionId: String,
    @SerialName("deviceId") val deviceId: String = "",
    @SerialName("timestamp") val timestamp: String,
    @SerialName("properties") val properties: Map<String, String> = emptyMap(),
)

@Serializable
internal data class AnalyticsBatchRequestDto(
    @SerialName("events") val events: List<AnalyticsEventDto>,
)

@Serializable
internal data class AnalyticsAckResponseDto(
    @SerialName("status") val status: String = "",
    @SerialName("ingested") val ingested: Int = 0,
    @SerialName("totalEvents") val totalEvents: Long = 0,
)

/**
 * Thread-safe first-party KMP telemetry collector. Buffers events in a lock-free
 * channel and batches uploads to the Google Cloud Run gateway `/v1/analytics/events`.
 */
internal object AnalyticsTracker {
    private const val KEY_DEVICE_ID = "analytics_device_id_v1"
    private val platformName: String = getPlatformName()
    private val sessionIdValue: String =
        "$platformName-${Clock.System.now().toEpochMilliseconds()}-${Random.nextInt(1000, 9999)}"
    private val persistentDeviceId: String by lazy { loadOrGenerateDeviceId() }

    private val mutex = Mutex()
    private val eventChannel = Channel<AnalyticsEventDto>(capacity = 512)
    private val pendingQueue = mutableListOf<AnalyticsEventDto>()
    private val history = mutableListOf<AnalyticsEventDto>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal var remoteDispatchEnabled: Boolean = !isDebugBuild()
    private val workerJob: Job by lazy {
        scope.launch {
            while (true) {
                val first = eventChannel.receive()
                val batch = mutableListOf(first)
                // Brief coalescing window so rapid taps batch into a single HTTP request
                delay(750L)
                while (batch.size < 25) {
                    val next = eventChannel.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                mutex.withLock {
                    recordIntoBuffersLocked(batch)
                }
                if (remoteDispatchEnabled && CloudSessionManager.isGatewayConfigured) {
                    flushNow(httpClientCloudGateway)
                }
            }
        }
    }

    val sessionId: String get() = sessionIdValue
    val deviceId: String get() = persistentDeviceId

    private fun generateDeviceId(): String {
        val partA = Random.nextInt(0x100000, 0xFFFFFF).toString(16)
        val partB = Random.nextInt(0x100000, 0xFFFFFF).toString(16)
        return "${platformName.lowercase()}-$partA$partB"
    }

    private fun loadOrGenerateDeviceId(): String {
        val persisted = runCatching {
            val backing = platformShortsPrefsBacking()
            val existing = backing.getString(KEY_DEVICE_ID)?.trim()
            if (!existing.isNullOrEmpty()) {
                existing
            } else {
                generateDeviceId().also { generated ->
                    backing.putString(KEY_DEVICE_ID, generated)
                }
            }
        }.getOrNull()
        return persisted ?: generateDeviceId()
    }

    private fun resolveDeviceId(): String = persistentDeviceId

    private fun ensureWorkerStarted() {
        if (!remoteDispatchEnabled) return
        workerJob
    }

    private fun recordIntoBuffersLocked(events: List<AnalyticsEventDto>) {
        if (events.isEmpty()) return
        history.addAll(events)
        if (history.size > 500) {
            history.subList(0, history.size - 500).clear()
        }
        pendingQueue.addAll(events)
        if (pendingQueue.size > 500) {
            pendingQueue.subList(0, pendingQueue.size - 500).clear()
        }
    }

    private fun drainChannelLocked() {
        val drained = mutableListOf<AnalyticsEventDto>()
        while (true) {
            val next = eventChannel.tryReceive().getOrNull() ?: break
            drained.add(next)
        }
        recordIntoBuffersLocked(drained)
    }

    fun track(
        name: String,
        category: String,
        properties: Map<String, String> = emptyMap(),
    ) {
        val cleanName = name.trim().lowercase()
        if (cleanName.isEmpty()) return
        val event = AnalyticsEventDto(
            name = cleanName,
            category = category.trim().lowercase().ifEmpty { "general" },
            platform = platformName,
            sessionId = sessionIdValue,
            deviceId = resolveDeviceId(),
            timestamp = Clock.System.now().toString(),
            properties = properties,
        )
        ensureWorkerStarted()
        eventChannel.trySend(event)
    }

    fun trackScreenView(screen: String, properties: Map<String, String> = emptyMap()) {
        track(
            name = "screen_view",
            category = "navigation",
            properties = mapOf("screen" to screen) + properties,
        )
    }

    fun trackBookSelected(bookId: String, bookName: String, source: String) {
        track(
            name = "book_selected",
            category = "reading",
            properties = mapOf(
                "bookId" to bookId,
                "bookName" to bookName,
                "source" to source,
            ),
        )
    }

    fun trackChapterLoaded(
        bookId: Int,
        chapter: Int,
        version: String,
        source: String,
    ) {
        track(
            name = "chapter_loaded",
            category = "reading",
            properties = mapOf(
                "bookId" to bookId.toString(),
                "chapter" to chapter.toString(),
                "version" to version.uppercase(),
                "source" to source,
            ),
        )
    }

    fun trackShortViewed(
        shortItem: BiblicalShortDto,
        advanceSource: String = "manual",
        viewCount: Long = 1L,
        isRepeat: Boolean = false,
        isManualRevisit: Boolean = false,
        unseenRemaining: Int? = null,
    ) {
        val props = buildMap {
            put("shortId", shortItem.id)
            put("order", shortItem.order.toString())
            put("title", shortItem.title)
            put("category", shortItem.category)
            put("bookUsfm", shortItem.bookUsfm)
            put("chapter", shortItem.chapter.toString())
            put("advanceSource", advanceSource)
            put("viewCount", viewCount.toString())
            put("isRepeat", isRepeat.toString())
            put("isManualRevisit", isManualRevisit.toString())
            if (unseenRemaining != null) {
                put("unseenRemaining", unseenRemaining.toString())
            }
        }
        track(
            name = "short_viewed",
            category = "biblical_shorts",
            properties = props,
        )
    }

    fun trackShortReplayed(
        shortItem: BiblicalShortDto,
        loopsInSession: Int,
        lifetimeReplays: Long,
        lifetimeViews: Long,
    ) {
        track(
            name = "short_replayed",
            category = "biblical_shorts",
            properties = mapOf(
                "shortId" to shortItem.id,
                "loopsInSession" to loopsInSession.toString(),
                "lifetimeReplays" to lifetimeReplays.toString(),
                "lifetimeViews" to lifetimeViews.toString(),
            ),
        )
    }

    fun trackShortPaused(
        shortItem: BiblicalShortDto,
        elapsedSeconds: Int,
        pauseCountInSession: Int,
        lifetimePauses: Long,
    ) {
        track(
            name = "short_paused",
            category = "biblical_shorts",
            properties = mapOf(
                "shortId" to shortItem.id,
                "elapsedSeconds" to elapsedSeconds.coerceAtLeast(0).toString(),
                "pauseCountInSession" to pauseCountInSession.toString(),
                "lifetimePauses" to lifetimePauses.toString(),
            ),
        )
    }

    fun trackShortWatchSummary(
        shortItem: BiblicalShortDto,
        watchTimeMs: Long,
        completedLoops: Int,
        pauseCountInSession: Int,
        wasManualRevisit: Boolean,
        lifetimeViews: Long,
        lifetimeWatchTimeMs: Long,
        exitReason: String,
    ) {
        val cleanWatchMs = watchTimeMs.coerceIn(0L, 3_600_000L)
        track(
            name = "short_watch_summary",
            category = "biblical_shorts",
            properties = mapOf(
                "shortId" to shortItem.id,
                "title" to shortItem.title,
                "watchTimeMs" to cleanWatchMs.toString(),
                "watchSeconds" to (cleanWatchMs / 1000L).toString(),
                "completedLoops" to completedLoops.toString(),
                "pauseCountInSession" to pauseCountInSession.toString(),
                "wasManualRevisit" to wasManualRevisit.toString(),
                "lifetimeViews" to lifetimeViews.toString(),
                "lifetimeWatchTimeMs" to lifetimeWatchTimeMs.toString(),
                "exitReason" to exitReason,
            ),
        )
    }

    fun trackChapterReadingTime(
        bookKey: String,
        bookName: String,
        chapter: Int,
        version: String,
        durationSeconds: Long,
    ) {
        val clampedSeconds = durationSeconds.coerceIn(0L, 7200L)
        if (clampedSeconds < 2L) return
        track(
            name = "chapter_reading_time",
            category = "reading",
            properties = mapOf(
                "bookKey" to bookKey,
                "bookName" to bookName.ifBlank { bookKey },
                "chapter" to chapter.toString(),
                "version" to version.uppercase(),
                "durationSeconds" to clampedSeconds.toString(),
            ),
        )
    }

    fun trackTranslationChanged(fromVersion: String, toVersion: String) {
        track(
            name = "translation_changed",
            category = "preferences",
            properties = mapOf(
                "fromVersion" to fromVersion.uppercase(),
                "toVersion" to toVersion.uppercase(),
            ),
        )
    }

    fun trackFontSizeChanged(fontSize: Float, source: String) {
        track(
            name = "font_size_changed",
            category = "preferences",
            properties = mapOf(
                "fontSize" to fontSize.toInt().toString(),
                "source" to source,
            ),
        )
    }

    fun trackAiSummary(action: String, properties: Map<String, String> = emptyMap()) {
        track(
            name = action,
            category = "ai_summary",
            properties = properties,
        )
    }

    fun trackError(source: String, message: String) {
        track(
            name = "app_error",
            category = "error",
            properties = mapOf(
                "source" to source,
                "message" to message.take(160),
            ),
        )
    }

    suspend fun snapshotEvents(): List<AnalyticsEventDto> = mutex.withLock {
        drainChannelLocked()
        history.toList()
    }

    suspend fun flushNow(client: HttpClient = httpClientCloudGateway): Int {
        val batch = mutex.withLock {
            drainChannelLocked()
            if (pendingQueue.isEmpty()) return 0
            pendingQueue.toList()
        }
        val baseUrl = CloudSessionManager.configuredGatewayUrl
            .takeIf { CloudSessionManager.parseSecureGatewayUrl(it) != null }
            ?: return 0
        val prefix = if ("://" in baseUrl) baseUrl else "https://$baseUrl"
        val endpoint = "$prefix${ProtectedEndpoints.analyticsEventsPath()}"

        return try {
            val response = withContext(Dispatchers.IO) {
                client.post {
                    expectSuccess = false
                    url(endpoint)
                    header(ProtectedEndpoints.headerClientPlatform(), platformName)
                    header(ProtectedEndpoints.headerClientDeviceId(), resolveDeviceId())
                    header("X-Client-Build-Type", if (isDebugBuild()) "debug" else "release")
                    contentType(ContentType.Application.Json)
                    setBody(AnalyticsBatchRequestDto(batch))
                }
            }
            if (response.status.isSuccess()) {
                mutex.withLock {
                    val removeCount = batch.size.coerceAtMost(pendingQueue.size)
                    repeat(removeCount) { pendingQueue.removeAt(0) }
                }
                batch.size
            } else {
                0
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.d("Analytics flush skipped (${e::class.simpleName})", tag = "Analytics")
            0
        }
    }

    suspend fun resetForTesting() {
        mutex.withLock {
            while (eventChannel.tryReceive().isSuccess) {
                // drain channel
            }
            pendingQueue.clear()
            history.clear()
            remoteDispatchEnabled = !isDebugBuild()
        }
    }
}
