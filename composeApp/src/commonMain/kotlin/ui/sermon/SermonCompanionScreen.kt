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
import data.config.CloudSessionManager
import data.sermon.SavedSermonRecord
import data.sermon.SermonProcessOutcome
import data.sermon.SermonRepository
import data.sermon.SermonScriptureTimestampDto
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.launch
import ui.audio.ChapterAudioStatus
import ui.audio.rememberPlatformChapterAudioPlayer

private enum class SermonTrackSelection(val label: String) {
    AI_RECAP("AI Studio Recap"),
    VOICE_FOCUS("DeepFilterNet3"),
    ORIGINAL("Local Recording"),
}

@Composable
internal fun SermonCompanionScreen(
    startRecorderImmediately: Boolean = false,
    onBack: () -> Unit,
    onOpenScripture: (SermonScriptureTimestampDto) -> Unit,
    onRequestSignIn: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showRecorder by remember(startRecorderImmediately) { mutableStateOf(startRecorderImmediately) }
    var isProcessing by remember { mutableStateOf(false) }
    var recorderError by remember { mutableStateOf<String?>(null) }
    var selectedSermon by remember { mutableStateOf<SavedSermonRecord?>(null) }

    val sermons = SermonRepository.savedSermons
    val quota = SermonRepository.quotaStatus
    val isSignedIn = AuthRepository.isSignedIn

    LaunchedEffect(Unit) {
        SermonRepository.loadLocalSermons()
        SermonRepository.fetchQuota()
        if (selectedSermon == null && !startRecorderImmediately) {
            selectedSermon = SermonRepository.savedSermons.firstOrNull()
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
                }
            },
            onStopAndProcess = { recordedFile, outputMode, _ ->
                isProcessing = true
                recorderError = null
                scope.launch {
                    when (val outcome = SermonRepository.processRecordedSermon(recordedFile, outputMode)) {
                        is SermonProcessOutcome.Success -> {
                            isProcessing = false
                            showRecorder = false
                            selectedSermon = outcome.sermon
                        }
                        is SermonProcessOutcome.SavedLocally -> {
                            isProcessing = false
                            showRecorder = false
                            selectedSermon = outcome.sermon
                        }
                        is SermonProcessOutcome.QuotaExceeded -> {
                            isProcessing = false
                            if (outcome.requiresSignInUpgrade && !isSignedIn) {
                                showRecorder = false
                                selectedSermon = outcome.savedSermon ?: selectedSermon
                                onRequestSignIn(outcome.message)
                            } else {
                                recorderError = "${outcome.message} Recording was saved locally."
                                selectedSermon = outcome.savedSermon ?: selectedSermon
                            }
                        }
                        is SermonProcessOutcome.NonSermonRejected -> {
                            isProcessing = false
                            recorderError = "${outcome.message} Recording was saved locally."
                            selectedSermon = outcome.savedSermon ?: selectedSermon
                        }
                        is SermonProcessOutcome.Error -> {
                            isProcessing = false
                            recorderError = outcome.message
                            selectedSermon = outcome.savedSermon ?: selectedSermon
                        }
                    }
                }
            },
        )
        return
    }

    val gold = Color(0xFFFBD38D)
    val coral = Color(0xFFF48B8B)
    val player = rememberPlatformChapterAudioPlayer()
    val playbackState by player.state.collectAsState()
    var activeTrack by remember(selectedSermon?.id) { mutableStateOf(SermonTrackSelection.AI_RECAP) }
    var activeTimestampSec by remember(selectedSermon?.id) { mutableStateOf<Int?>(null) }
    var pendingSeekMs by remember(selectedSermon?.id) { mutableStateOf<Long?>(null) }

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
        SermonTrackSelection.AI_RECAP -> sermon.localRecapPath ?: sermon.localVoiceFocusPath ?: sermon.localOriginalPath
        SermonTrackSelection.VOICE_FOCUS -> sermon.localVoiceFocusPath ?: sermon.localOriginalPath
        SermonTrackSelection.ORIGINAL -> sermon.localOriginalPath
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
                IconButton(onClick = {
                    player.stop()
                    onBack()
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = gold,
                    )
                }
                Text(
                    text = "Sermon Companion",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Button(
                onClick = {
                    player.stop()
                    recorderError = null
                    showRecorder = true
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.testTag("sermon_new_record_btn"),
            ) {
                Text("Record", fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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

        val activeSermon = selectedSermon ?: sermons.firstOrNull()
        if (activeSermon == null) {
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
                        text = "Record discreetly in Sanctuary Dim Mode. BibleBible automatically skips worship songs, normalizes volume to -19 LUFS, creates a max 2-minute AI Studio Recap, and timestamps every Bible verse heard.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                    )
                    Button(
                        onClick = { showRecorder = true },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        Text("Start Sanctuary Recording", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (sermons.size > 1) {
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            sermons.take(4).forEach { s ->
                                val picked = s.id == activeSermon.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (picked) Color(0x28FBD38D) else Color(0xFF0E1A2C),
                                    border = BorderStroke(1.dp, if (picked) gold else Color(0x22FFFFFF)),
                                    modifier = Modifier.weight(1f).clickable {
                                        player.stop()
                                        selectedSermon = s
                                    },
                                ) {
                                    Text(
                                        text = s.title,
                                        color = if (picked) gold else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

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
                                !activeSermon.cloudBackupUri.isNullOrBlank() -> "Backed up to Cloud GCS"
                                activeSermon.pendingCloudSync -> "Saved Locally · Tap Retry"
                                else -> "Stored on device"
                            }
                            Text(
                                text = listOfNotNull(
                                    "${(activeSermon.spokenDurationSec / 60)}m preaching",
                                    "${(activeSermon.musicSkippedSec / 60)}m music skipped",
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
                            if (activeSermon.pendingCloudSync || !activeSermon.lastSyncError.isNullOrBlank()) {
                                var retrying by remember(activeSermon.id) { mutableStateOf(false) }
                                Button(
                                    enabled = !retrying,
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
                                        .testTag("sermon_retry_cloud_btn"),
                                ) {
                                    Text(
                                        text = if (retrying) "Uploading & Processing..." else "Retry Cloud Backup & AI",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                    )
                                }
                            }

                            // Track selection buttons
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val availableTracks = listOfNotNull(
                                    SermonTrackSelection.AI_RECAP.takeIf { activeSermon.localRecapPath != null },
                                    SermonTrackSelection.VOICE_FOCUS.takeIf { activeSermon.localVoiceFocusPath != null },
                                    SermonTrackSelection.ORIGINAL,
                                )
                                availableTracks.forEach { tr ->
                                    val selected = tr == activeTrack
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) gold else Color(0xFF0E1A2C),
                                        modifier = Modifier.weight(1f).clickable {
                                            playTrackAt(activeSermon, tr)
                                        },
                                    ) {
                                        Text(
                                            text = tr.label,
                                            color = if (selected) Color(0xFF09111E) else Color(0xFFE2E8F0),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }

                            // Playback bar using reusable PlatformChapterAudioPlayer
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF0E1A2C),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(12.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        val isPlaying = playbackState.status == ChapterAudioStatus.PLAYING
                                        Text(
                                            text = "${activeTrack.label} (-19 LUFS)",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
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
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("sermon_audio_play_btn"),
                                        ) {
                                            Text(if (isPlaying) "Pause" else "Play", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                        }
                                    }
                                    val dur = playbackState.durationMs.coerceAtLeast(1L)
                                    val pos = playbackState.positionMs.coerceIn(0L, dur)
                                    if (playbackState.durationMs > 0L) {
                                        Slider(
                                            value = pos.toFloat() / dur.toFloat(),
                                            onValueChange = { frac -> player.seekTo((frac * dur).toLong()) },
                                            colors = SliderDefaults.colors(thumbColor = gold, activeTrackColor = gold),
                                            modifier = Modifier.fillMaxWidth().height(20.dp),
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

                // Timestamped Scripture Links
                if (activeSermon.scriptureTimestamps.isNotEmpty()) {
                    item {
                        Text(
                            text = "Scriptures Heard in Sermon",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(activeSermon.scriptureTimestamps) { ts ->
                        val isHighlighted = activeTimestampSec == ts.timestampSeconds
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
                                    Text(
                                        text = "${ts.reference} · ${formatMinSec(ts.timestampSeconds)}",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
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
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0x22FFFFFF),
                                        modifier = Modifier.clickable {
                                            val targetTrack = if (activeSermon.localVoiceFocusPath != null) {
                                                SermonTrackSelection.VOICE_FOCUS
                                            } else {
                                                SermonTrackSelection.ORIGINAL
                                            }
                                            playTrackAt(activeSermon, targetTrack, ts.timestampSeconds)
                                        },
                                    ) {
                                        Text(
                                            text = "Hear ${formatMinSec(ts.timestampSeconds)}",
                                            color = gold,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = gold,
                                        modifier = Modifier.clickable {
                                            player.stop()
                                            onOpenScripture(ts)
                                        },
                                    ) {
                                        Text(
                                            text = "Read",
                                            color = Color(0xFF09111E),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        )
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
                                        "PASS" -> Color(0xFF6EE7B7)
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

                // Local File Deletion Control
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp),
                    ) {
                        Text(
                            text = "Delete Local Recording from Device",
                            color = coral,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                player.stop()
                                SermonRepository.deleteLocalSermon(activeSermon)
                                selectedSermon = SermonRepository.savedSermons.firstOrNull()
                            },
                        )
                    }
                }
            }
        }
    }
}
