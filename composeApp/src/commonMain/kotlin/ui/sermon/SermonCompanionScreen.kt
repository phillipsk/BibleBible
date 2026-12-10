package ui.sermon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.auth.AuthRepository
import data.bible.currentTimeMillis
import data.config.CloudSessionManager
import data.sermon.SavedSermonRecord
import data.sermon.SermonProcessOutcome
import data.sermon.SermonProcessingStage
import data.sermon.SermonRecordingController
import data.sermon.SermonRepository
import data.sermon.SermonScriptureTimestampDto
import data.sermon.StoppedSermonCapture
import data.sermon.formatLocalRecordingStartTitle
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.GoldSpinningProgressIndicator
import ui.audio.ChapterAudioStatus
import ui.audio.rememberPlatformChapterAudioPlayer

private enum class SermonTrackSelection(val label: String) {
    AI_RECAP("AI Studio Recap"),
    VOICE_FOCUS("DeepFilterNet3"),
    ORIGINAL("Local Recording"),
}

@Composable
internal fun SermonProcessingProgressCard(
    stage: SermonProcessingStage,
    modifier: Modifier = Modifier,
) {
    val gold = Color(0xFFFBD38D)
    val green = Color(0xFF6EE7B7)
    var elapsedSec by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        val startedMs = currentTimeMillis()
        while (true) {
            elapsedSec = ((currentTimeMillis() - startedMs) / 1000L).toInt().coerceAtLeast(0)
            delay(500L)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0E1A2C),
        border = BorderStroke(1.dp, Color(0x66FBD38D)),
        modifier = modifier.testTag("sermon_processing_progress_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GoldSpinningProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = gold,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = "Processing Sermon Audio",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = formatMinSec(elapsedSec),
                    color = gold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SermonProcessingStage.entries.forEach { step ->
                    val completed = step.ordinal < stage.ordinal
                    val active = step == stage
                    val dotColor = when {
                        completed -> green
                        active -> gold
                        else -> Color(0xFF475569)
                    }
                    val statusTag = when {
                        completed -> "Done"
                        active -> "Active"
                        else -> "Pending"
                    }
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = step.label,
                                color = when {
                                    active -> Color.White
                                    completed -> green
                                    else -> Color(0xFF94A3B8)
                                },
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                        Text(
                            text = statusTag,
                            color = dotColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SermonCompanionScreen(
    startRecorderImmediately: Boolean = false,
    onBack: () -> Unit,
    onMinimizeToBible: () -> Unit = onBack,
    onOpenScripture: (SermonScriptureTimestampDto) -> Unit,
    onRequestSignIn: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val startInRecorder = startRecorderImmediately || SermonRecordingController.isRecording
    var showRecorder by remember(startRecorderImmediately) { mutableStateOf(startInRecorder) }
    var showLibrary by remember(startRecorderImmediately) { mutableStateOf(!startInRecorder) }
    var isProcessing by remember { mutableStateOf(false) }
    var recorderError by remember { mutableStateOf<String?>(null) }
    var selectedSermon by remember { mutableStateOf<SavedSermonRecord?>(null) }

    val sermons = SermonRepository.savedSermons
    val quota = SermonRepository.quotaStatus
    val isSignedIn = AuthRepository.isSignedIn
    val activeProcessingId = SermonRepository.activeProcessingSermonId
    val processingStage = SermonRepository.processingStage

    fun handleStoppedCapture(capture: StoppedSermonCapture) {
        isProcessing = true
        recorderError = null
        scope.launch {
            val outcome = SermonRepository.processRecordedSermon(
                recorded = capture.file,
                outputMode = capture.outputMode,
                browsedScriptures = capture.browsedScriptures,
            )
            isProcessing = false
            when (outcome) {
                is SermonProcessOutcome.Success -> {
                    showRecorder = false
                    showLibrary = false
                    selectedSermon = outcome.sermon
                }
                is SermonProcessOutcome.SavedLocally -> {
                    showRecorder = false
                    showLibrary = false
                    selectedSermon = outcome.sermon
                }
                is SermonProcessOutcome.QuotaExceeded -> {
                    if (outcome.requiresSignInUpgrade && !isSignedIn) {
                        showRecorder = false
                        showLibrary = false
                        selectedSermon = outcome.savedSermon ?: selectedSermon
                        onRequestSignIn(outcome.message)
                    } else {
                        recorderError = "${outcome.message} Recording was saved locally."
                        selectedSermon = outcome.savedSermon ?: selectedSermon
                    }
                }
                is SermonProcessOutcome.NonSermonRejected -> {
                    recorderError = "${outcome.message} Recording was saved locally."
                    selectedSermon = outcome.savedSermon ?: selectedSermon
                }
                is SermonProcessOutcome.Error -> {
                    recorderError = outcome.message
                    selectedSermon = outcome.savedSermon ?: selectedSermon
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        SermonRepository.loadLocalSermons()
        SermonRepository.fetchQuota()
        if (selectedSermon == null && !startInRecorder) {
            selectedSermon = SermonRepository.savedSermons.firstOrNull()
        }
    }

    LaunchedEffect(SermonRecordingController.pendingStopFromFloatingBar) {
        if (SermonRecordingController.pendingStopFromFloatingBar && SermonRecordingController.isRecording) {
            SermonRecordingController.pendingStopFromFloatingBar = false
            showRecorder = true
            SermonRecordingController.stopRecording()
                .onSuccess { capture -> handleStoppedCapture(capture) }
                .onFailure { err ->
                    recorderError = err.message ?: "Unable to finish recording."
                }
        }
    }

    if (showRecorder) {
        SermonRecorderView(
            isProcessing = isProcessing,
            errorMessage = recorderError,
            onCancel = {
                recorderError = null
                showRecorder = false
                if (selectedSermon == null) {
                    selectedSermon = SermonRepository.savedSermons.firstOrNull()
                    showLibrary = true
                }
            },
            onMinimizeToBible = onMinimizeToBible,
            onStopCapture = { capture -> handleStoppedCapture(capture) },
        )
        return
    }

    val gold = Color(0xFFFBD38D)
    val coral = Color(0xFFF48B8B)
    val green = Color(0xFF6EE7B7)
    val player = rememberPlatformChapterAudioPlayer()
    val playbackState by player.state.collectAsState()
    val activeSermon = if (showLibrary) null else {
        selectedSermon?.let { picked -> sermons.firstOrNull { it.id == picked.id } ?: picked }
            ?: sermons.firstOrNull()
    }
    var activeTrack by remember(activeSermon?.id, activeSermon?.localRecapPath, activeSermon?.localVoiceFocusPath) {
        val defaultChoice = when {
            activeSermon?.localRecapPath != null -> SermonTrackSelection.AI_RECAP
            activeSermon?.localVoiceFocusPath != null -> SermonTrackSelection.VOICE_FOCUS
            else -> SermonTrackSelection.ORIGINAL
        }
        mutableStateOf(defaultChoice)
    }
    var activeTimestampSec by remember(activeSermon?.id) { mutableStateOf<Int?>(null) }
    var pendingSeekMs by remember(activeSermon?.id) { mutableStateOf<Long?>(null) }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(playbackState.status, playbackState.durationMs, pendingSeekMs) {
        val targetMs = pendingSeekMs ?: return@LaunchedEffect
        val isReady = playbackState.status == ChapterAudioStatus.PLAYING || playbackState.durationMs > 0L
        if (isReady) {
            player.seekTo(targetMs)
            pendingSeekMs = null
        }
    }

    fun resolveTrackPath(sermon: SavedSermonRecord, choice: SermonTrackSelection): String? = when (choice) {
        SermonTrackSelection.AI_RECAP -> sermon.localRecapPath
            ?: sermon.localVoiceFocusPath
            ?: sermon.localOriginalPath.takeIf { it.isNotBlank() }
        SermonTrackSelection.VOICE_FOCUS -> sermon.localVoiceFocusPath
            ?: sermon.localOriginalPath.takeIf { it.isNotBlank() }
        SermonTrackSelection.ORIGINAL -> sermon.localOriginalPath.takeIf { it.isNotBlank() }
    }

    fun playTrackAt(sermon: SavedSermonRecord, choice: SermonTrackSelection, seekSeconds: Int? = null) {
        val path = resolveTrackPath(sermon, choice) ?: return
        activeTrack = choice
        player.play(path)
        if (seekSeconds != null && seekSeconds > 0) {
            activeTimestampSec = seekSeconds
            pendingSeekMs = seekSeconds * 1000L
        } else {
            activeTimestampSec = null
            pendingSeekMs = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF142030))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("sermon_companion_screen"),
    ) {
        // Header Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        player.stop()
                        if (!showLibrary && sermons.isNotEmpty()) {
                            showLibrary = true
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier.testTag("sermon_header_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (!showLibrary && sermons.isNotEmpty()) "All Sermons" else "Back",
                        tint = gold,
                    )
                }
                Column {
                    Text(
                        text = if (showLibrary) "Saved Sermons" else "Sermon Details",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!showLibrary && sermons.isNotEmpty()) {
                        Text(
                            text = "Tap back for all ${sermons.size} saved recordings",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.5.sp,
                        )
                    }
                }
            }
            Button(
                onClick = {
                    player.stop()
                    recorderError = null
                    showRecorder = true
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("sermon_new_record_btn"),
            ) {
                Text("Record", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }

        // Quota Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0E1A2C),
            border = BorderStroke(1.dp, Color(0x33FBD38D)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .clickable(enabled = !isSignedIn) {
                    onRequestSignIn("Sign in to unlock 3 AI Sermon recaps per week (1/day).")
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                val debugBypass = AuthRepository.debugAuthBypassEnabled
                val quotaText = if (debugBypass) {
                    "Debug Test Mode (Auth Skipped) · DeepFilterNet3 Live"
                } else if (quota != null) {
                    "${quota.remaining.thisWeek} of ${quota.limits.maxPerWeek} recaps left this week (${if (quota.isSignedIn) "Signed In" else "Guest Trial"})"
                } else if (isSignedIn) {
                    "Signed In Tier: 1 recap/day, up to 3/week"
                } else {
                    "Guest Trial: 1/week. Tap to sign in for 3/week"
                }
                Text(
                    text = quotaText,
                    color = Color(0xFFE2E8F0),
                    fontSize = 11.5.sp,
                    modifier = Modifier.weight(1f),
                )
                if (!isSignedIn) {
                    Text("Sign In", color = gold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (sermons.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(28.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "No Sermons Recorded Yet",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Record discreetly in Sanctuary Dim Mode while following along in Scripture. BibleBible keeps recordings private on this phone, skips worship songs, normalizes speech to -19 LUFS, and builds a 2m AI recap.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                    )
                    Button(
                        onClick = { showRecorder = true },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                        modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp),
                    ) {
                        Text("Start Sanctuary Recording", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (showLibrary || activeSermon == null) {
            val totalMbText = formatMegabytes(SermonRepository.totalLocalStorageBytes())
            val shortClipsCount = sermons.count { it.originalDurationSec < 300 }
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("saved_sermons_library_list"),
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF132238),
                        border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "${sermons.size} recording${if (sermons.size == 1) "" else "s"} on this phone only",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "$totalMbText · Local",
                                    color = gold,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (shortClipsCount > 0) {
                                OutlinedButton(
                                    onClick = {
                                        player.stop()
                                        SermonRepository.deleteShortClipsUnderSeconds(300)
                                        selectedSermon = SermonRepository.savedSermons.firstOrNull()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0x55F48B8B)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 42.dp)
                                        .testTag("sermon_cleanup_short_btn"),
                                ) {
                                    Text(
                                        text = "Remove $shortClipsCount Short Clips (< 5m)",
                                        color = coral,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                items(sermons, key = { it.id }) { item ->
                    val itemBytes = SermonRepository.sermonStorageBytes(item)
                    val isAiReady = item.hasCompletedAiRecap()
                    val isSyncingThis = activeProcessingId == item.id
                    val statusLabel = when {
                        isSyncingThis -> "Processing..."
                        isAiReady -> "AI Ready"
                        !item.cloudBackupUri.isNullOrBlank() -> "Backed Up · Needs AI"
                        else -> "Needs AI Sync"
                    }
                    val statusColor = when {
                        isSyncingThis -> gold
                        isAiReady -> green
                        !item.cloudBackupUri.isNullOrBlank() -> gold
                        else -> coral
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF1A2A3E),
                        border = BorderStroke(1.dp, Color(0x33FBD38D)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                player.stop()
                                selectedSermon = item
                                showLibrary = false
                            }
                            .testTag("saved_sermon_card_${item.id}"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = statusColor.copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = statusLabel,
                                        color = statusColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            val startTimeLabel = formatLocalRecordingStartTitle(item.createdAt)
                            val metaParts = buildList {
                                if (!item.title.equals(startTimeLabel, ignoreCase = true)) {
                                    add(startTimeLabel)
                                }
                                add(formatDurationHuman(item.originalDurationSec))
                                if (itemBytes > 0L) add(formatMegabytes(itemBytes))
                                if (item.scriptureTimestamps.isNotEmpty()) {
                                    add("${item.scriptureTimestamps.size} scripture${if (item.scriptureTimestamps.size == 1) "" else "s"}")
                                }
                            }
                            Text(
                                text = metaParts.joinToString(" · "),
                                color = gold,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )

                            if (item.summary.isNotBlank()) {
                                Text(
                                    text = item.summary,
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 18.sp,
                                )
                            }

                            if (!isAiReady && !item.lastSyncError.isNullOrBlank()) {
                                Text(
                                    text = "Last Sync Issue: ${item.lastSyncError}",
                                    color = coral,
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 16.sp,
                                )
                            }

                            if (isSyncingThis && processingStage != null) {
                                SermonProcessingProgressCard(
                                    stage = processingStage,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            ) {
                                if (!isAiReady) {
                                    var retryingRow by remember(item.id) { mutableStateOf(false) }
                                    Button(
                                        enabled = !retryingRow && !isSyncingThis,
                                        onClick = {
                                            retryingRow = true
                                            scope.launch {
                                                val outcome = SermonRepository.retrySavedSermon(item)
                                                retryingRow = false
                                                when (outcome) {
                                                    is SermonProcessOutcome.Success -> {
                                                        selectedSermon = outcome.sermon
                                                        showLibrary = false
                                                    }
                                                    is SermonProcessOutcome.SavedLocally -> {
                                                        selectedSermon = outcome.sermon
                                                        showLibrary = false
                                                    }
                                                    is SermonProcessOutcome.QuotaExceeded -> {
                                                        selectedSermon = outcome.savedSermon ?: item
                                                        showLibrary = false
                                                        if (outcome.requiresSignInUpgrade && !isSignedIn) {
                                                            onRequestSignIn(outcome.message)
                                                        }
                                                    }
                                                    is SermonProcessOutcome.NonSermonRejected -> {
                                                        selectedSermon = outcome.savedSermon ?: item
                                                        showLibrary = false
                                                    }
                                                    is SermonProcessOutcome.Error -> {
                                                        selectedSermon = outcome.savedSermon ?: item
                                                        showLibrary = false
                                                    }
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    ) {
                                        Text(
                                            text = if (retryingRow || isSyncingThis) "Generating..." else "Generate AI Recap",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            player.stop()
                                            selectedSermon = item
                                            showLibrary = false
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0x55FBD38D)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    ) {
                                        Text(
                                            text = "Open Recap & Audio",
                                            color = gold,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        player.stop()
                                        SermonRepository.deleteLocalSermon(item)
                                        if (selectedSermon?.id == item.id) {
                                            selectedSermon = SermonRepository.savedSermons.firstOrNull()
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0x44F48B8B)),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 42.dp),
                                ) {
                                    Text(
                                        text = "Delete",
                                        color = coral,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val needsAiProcessing = !activeSermon.hasCompletedAiRecap()
            val isProcessingThisSermon = activeProcessingId == activeSermon.id
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("sermon_detail_view"),
            ) {
                // Sermon Overview & Track Switcher Card
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF1A2A3E),
                        border = BorderStroke(1.dp, Color(0x44FBD38D)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            Text(
                                text = activeSermon.title,
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            val engineBadge = when {
                                activeSermon.localVoiceFocusPath == null -> null
                                activeSermon.voiceFocusEngine == "ffmpeg_option3" -> "FFmpeg Option 3 Fallback · -19 LUFS"
                                else -> "DeepFilterNet3 Neural · -19 LUFS"
                            }
                            val backupBadge = when {
                                activeSermon.hasCompletedAiRecap() -> "AI Recap Ready"
                                !activeSermon.cloudBackupUri.isNullOrBlank() -> "Backed up to GCS · Needs AI Sync"
                                else -> "Stored on device · Needs AI Sync"
                            }
                            val startTimeLabel = formatLocalRecordingStartTitle(activeSermon.createdAt)
                            Text(
                                text = listOfNotNull(
                                    startTimeLabel.takeUnless { activeSermon.title.equals(it, ignoreCase = true) },
                                    formatDurationHuman(activeSermon.originalDurationSec),
                                    if (activeSermon.musicSkippedSec > 0) "${(activeSermon.musicSkippedSec / 60)}m music skipped" else null,
                                    engineBadge,
                                    backupBadge,
                                ).joinToString(" · "),
                                color = gold,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (activeSermon.summary.isNotBlank()) {
                                Text(
                                    text = activeSermon.summary,
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                )
                            }

                            if (!activeSermon.lastSyncError.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0x22F48B8B),
                                    border = BorderStroke(1.dp, coral.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Last Sync Issue: ${activeSermon.lastSyncError}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }

                            if (needsAiProcessing) {
                                var retrying by remember(activeSermon.id) { mutableStateOf(false) }
                                if ((retrying || isProcessingThisSermon) && processingStage != null) {
                                    SermonProcessingProgressCard(
                                        stage = processingStage,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Button(
                                    enabled = !retrying && !isProcessingThisSermon,
                                    onClick = {
                                        retrying = true
                                        scope.launch {
                                            val outcome = SermonRepository.retrySavedSermon(activeSermon)
                                            retrying = false
                                            when (outcome) {
                                                is SermonProcessOutcome.Success -> selectedSermon = outcome.sermon
                                                is SermonProcessOutcome.SavedLocally -> selectedSermon = outcome.sermon
                                                else -> selectedSermon = SermonRepository.savedSermons.firstOrNull { it.id == activeSermon.id } ?: selectedSermon
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 46.dp)
                                        .testTag("sermon_retry_cloud_btn"),
                                ) {
                                    Text(
                                        text = if (retrying || isProcessingThisSermon) {
                                            "Processing Sermon..."
                                        } else {
                                            "Generate AI Recap & Verse Links"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                }
                            }

                            // Track selection buttons
                            val availableTracks = listOfNotNull(
                                SermonTrackSelection.AI_RECAP.takeIf { activeSermon.localRecapPath != null },
                                SermonTrackSelection.VOICE_FOCUS.takeIf { activeSermon.localVoiceFocusPath != null },
                                SermonTrackSelection.ORIGINAL.takeIf { activeSermon.localOriginalPath.isNotBlank() },
                            )
                            if (availableTracks.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    availableTracks.forEach { tr ->
                                        val selected = tr == activeTrack
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) gold else Color(0xFF0E1A2C),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 40.dp)
                                                .clickable { playTrackAt(activeSermon, tr) },
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                            ) {
                                                Text(
                                                    text = tr.label,
                                                    color = if (selected) Color(0xFF09111E) else Color(0xFFE2E8F0),
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                // Playback bar using reusable PlatformChapterAudioPlayer
                                val trackTitle = when (activeTrack) {
                                    SermonTrackSelection.AI_RECAP -> "AI Studio Recap (-19 LUFS)"
                                    SermonTrackSelection.VOICE_FOCUS -> "DeepFilterNet3 (-19 LUFS)"
                                    SermonTrackSelection.ORIGINAL -> "Original Recording (Unprocessed)"
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF0E1A2C),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = trackTitle,
                                                    color = Color.White,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                val statusLine = when (playbackState.status) {
                                                    ChapterAudioStatus.LOADING -> "Loading local audio..."
                                                    ChapterAudioStatus.PLAYING -> "Playing on device"
                                                    ChapterAudioStatus.PAUSED -> "Paused"
                                                    ChapterAudioStatus.ENDED -> "Playback finished"
                                                    ChapterAudioStatus.ERROR -> playbackState.errorMessage ?: "Unable to play local file"
                                                    ChapterAudioStatus.IDLE -> "Tap Play to listen"
                                                }
                                                Text(
                                                    text = statusLine,
                                                    color = if (playbackState.status == ChapterAudioStatus.ERROR) coral else Color(0xFF94A3B8),
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    when (playbackState.status) {
                                                        ChapterAudioStatus.PLAYING -> player.pause()
                                                        ChapterAudioStatus.PAUSED -> player.resume()
                                                        else -> playTrackAt(activeSermon, activeTrack)
                                                    }
                                                },
                                                shape = CircleShape,
                                                colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 42.dp)
                                                    .testTag("sermon_audio_play_btn"),
                                            ) {
                                                val buttonLabel = when (playbackState.status) {
                                                    ChapterAudioStatus.PLAYING -> "Pause"
                                                    ChapterAudioStatus.LOADING -> "Loading"
                                                    else -> "Play"
                                                }
                                                Text(buttonLabel, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                            }
                                        }
                                        val dur = playbackState.durationMs.coerceAtLeast(1L)
                                        val pos = playbackState.positionMs.coerceIn(0L, dur)
                                        if (playbackState.durationMs > 0L) {
                                            Slider(
                                                value = pos.toFloat() / dur.toFloat(),
                                                onValueChange = { frac -> player.seekTo((frac * dur).toLong()) },
                                                colors = SliderDefaults.colors(thumbColor = gold, activeTrackColor = gold),
                                                modifier = Modifier.fillMaxWidth().height(24.dp),
                                            )
                                            Text(
                                                text = "${formatMinSec((pos / 1000L).toInt())} / ${formatMinSec((dur / 1000L).toInt())}",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Practice Today Card
                if (activeSermon.keyTakeaway.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF132238),
                            border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Text("PRACTICE TODAY", color = gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(activeSermon.keyTakeaway, color = Color.White, fontSize = 13.5.sp, lineHeight = 20.sp)
                            }
                        }
                    }
                }

                // Timestamped Scripture Links (AI detected + Opened Live While Listening)
                if (activeSermon.scriptureTimestamps.isNotEmpty()) {
                    item {
                        Text(
                            text = "Scriptures Heard & Opened in Sermon",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(activeSermon.scriptureTimestamps) { ts ->
                        val isHighlighted = activeTimestampSec == ts.timestampSeconds
                        val isReadLive = ts.contextSnippet.startsWith("Opened while listening", ignoreCase = true)
                        val canPlaySeek = activeSermon.localVoiceFocusPath != null ||
                            activeSermon.localOriginalPath.isNotBlank() ||
                            activeSermon.localRecapPath != null
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isHighlighted) Color(0x24FBD38D) else Color(0xFF132238),
                            border = BorderStroke(1.dp, if (isHighlighted) gold else Color(0x22FFFFFF)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(12.dp),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${ts.reference} · ${formatMinSec(ts.timestampSeconds)}",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (isReadLive) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0x28FBD38D),
                                            ) {
                                                Text(
                                                    text = "Read Live",
                                                    color = gold,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (ts.contextSnippet.isNotBlank()) {
                                        Text(
                                            text = ts.contextSnippet,
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 11.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (canPlaySeek) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0x22FFFFFF),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .clickable {
                                                    val targetTrack = when {
                                                        activeSermon.localVoiceFocusPath != null -> SermonTrackSelection.VOICE_FOCUS
                                                        activeSermon.localOriginalPath.isNotBlank() -> SermonTrackSelection.ORIGINAL
                                                        else -> SermonTrackSelection.AI_RECAP
                                                    }
                                                    playTrackAt(activeSermon, targetTrack, ts.timestampSeconds)
                                                },
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            ) {
                                                Text(
                                                    text = "Hear ${formatMinSec(ts.timestampSeconds)}",
                                                    color = gold,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = gold,
                                        modifier = Modifier
                                            .heightIn(min = 38.dp)
                                            .clickable {
                                                player.stop()
                                                onOpenScripture(ts)
                                            },
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        ) {
                                            Text(
                                                text = "Read",
                                                color = Color(0xFF09111E),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // V3 Debug Gate Checks Diagnostic Report
                if (DebugBuildFlag.isDebug &&
                    CloudSessionManager.featureFlags.sermonDebugDiagnosticsEnabled &&
                    activeSermon.gateDiagnostics.isNotEmpty()
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF0E1A2C),
                            border = BorderStroke(1.dp, Color(0x44FBD38D)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sermon_debug_gate_report"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Text(
                                    text = "V3 DEBUG GATE CHECKS",
                                    color = gold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                )
                                activeSermon.gateDiagnostics.forEach { diag ->
                                    val badgeColor = when (diag.status) {
                                        "PASS" -> green
                                        "RELAXED" -> gold
                                        else -> coral
                                    }
                                    val badgeLabel = if (diag.status == "RELAXED" && diag.wouldBlockInProd) {
                                        "RELAXED · WOULD BLOCK IN PROD"
                                    } else {
                                        diag.status
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(diag.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text(badgeLabel, color = badgeColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        if (diag.detail.isNotBlank()) {
                                            Text(diag.detail, color = Color(0xFFCBD5E1), fontSize = 11.5.sp, lineHeight = 16.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Storage Hygiene & Local File Deletion Controls
                item {
                    val hasProcessedCopy = activeSermon.hasCompletedAiRecap()
                    val rawBytes = activeSermon.localOriginalPath.takeIf { it.isNotBlank() }?.let {
                        SermonRepository.recorder().fileByteCount(it)
                    } ?: 0L

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp),
                    ) {
                        if (hasProcessedCopy && activeSermon.localOriginalPath.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    player.stop()
                                    SermonRepository.deleteRawAudioOnly(activeSermon)
                                    selectedSermon = SermonRepository.savedSermons.firstOrNull { it.id == activeSermon.id }
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0x44FBD38D)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .testTag("sermon_free_raw_btn"),
                            ) {
                                val sizeLabel = if (rawBytes > 0L) " (${formatMegabytes(rawBytes)})" else ""
                                Text(
                                    text = "Free Up Raw Audio$sizeLabel",
                                    color = gold,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                player.stop()
                                SermonRepository.deleteLocalSermon(activeSermon)
                                selectedSermon = SermonRepository.savedSermons.firstOrNull()
                                showLibrary = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0x44F48B8B)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("sermon_delete_local_btn"),
                        ) {
                            Text(
                                text = "Delete Local Recording from Device",
                                color = coral,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationHuman(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val rem = safe % 60
    return if (mins > 0) "${mins}m ${rem.toString().padStart(2, '0')}s" else "${rem}s"
}

private fun formatMegabytes(bytes: Long): String {
    val tenths = ((bytes.coerceAtLeast(0L) * 10L) / (1024L * 1024L))
    val whole = tenths / 10L
    val frac = tenths % 10L
    return "$whole.$frac MB"
}
