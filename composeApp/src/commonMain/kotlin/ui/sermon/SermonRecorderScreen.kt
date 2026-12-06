package ui.sermon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.auth.AuthRepository
import data.bible.currentTimeMillis
import data.config.CloudSessionManager
import data.sermon.PlatformSermonRecorder
import data.sermon.RecordedSermonFile
import data.sermon.SermonOutputMode
import data.sermon.SermonRepository
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.GoldSpinningProgressIndicator

@Composable
internal fun SermonRecorderView(
    recorder: PlatformSermonRecorder = remember { SermonRepository.recorder() },
    isProcessing: Boolean,
    errorMessage: String?,
    onCancel: () -> Unit,
    onStopAndProcess: (RecordedSermonFile, SermonOutputMode, List<Int>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val gold = Color(0xFFFBD38D)
    val coral = Color(0xFFF48B8B)
    var hasPermission by remember { mutableStateOf(recorder.hasPermission()) }
    var isRecording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableStateOf(0) }
    var selectedMode by remember { mutableStateOf(SermonOutputMode.BOTH) }
    var localError by remember { mutableStateOf<String?>(null) }
    val waveLevels = remember { mutableStateListOf<Float>().apply { repeat(18) { add(0.22f) } } }
    val userBookmarks = remember { mutableStateListOf<Int>() }

    fun beginRecordingSession() {
        val sermonId = "sermon_${currentTimeMillis()}"
        recorder.startRecording(sermonId)
            .onSuccess {
                localError = null
                elapsedSec = 0
                isRecording = true
            }
            .onFailure { err ->
                localError = err.message ?: "Unable to access microphone."
            }
    }

    LaunchedEffect(Unit) {
        if (hasPermission && !isRecording && !isProcessing) {
            beginRecordingSession()
        }
    }

    // Wall-clock driven elapsed timer + microphone amplitude bars (no infiniteTransition)
    LaunchedEffect(isRecording) {
        if (!isRecording) return@LaunchedEffect
        val startMs = currentTimeMillis()
        while (isRecording) {
            elapsedSec = ((currentTimeMillis() - startMs) / 1000L).toInt().coerceAtLeast(0)
            val amp = recorder.currentAmplitude().coerceIn(0.14f, 1f)
            waveLevels.removeAt(0)
            waveLevels.add(amp)
            delay(180L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isRecording) {
                recorder.cancelRecording()
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF05080F)) // Dimmed OLED Sanctuary screen
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .testTag("sermon_recorder_view"),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x22FFFFFF),
                modifier = Modifier.clickable(enabled = !isProcessing) {
                    if (isRecording) recorder.cancelRecording()
                    isRecording = false
                    onCancel()
                },
            ) {
                Text(
                    text = "Close",
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }

            Surface(
                shape = CircleShape,
                color = Color(0x22FBD38D),
                border = BorderStroke(1.dp, Color(0x55FBD38D)),
            ) {
                Text(
                    text = "Sanctuary Dim Mode",
                    color = gold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (isProcessing) "CREATING AI RECAP & VERSE LINKS" else "RECORDING SERMON (PRIVATE ON DEVICE)",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                textAlign = TextAlign.Center,
            )

            if (isProcessing) {
                GoldSpinningProgressIndicator(
                    modifier = Modifier.size(46.dp),
                    color = gold,
                    strokeWidth = 3.5.dp,
                )
                Text(
                    text = "Running DeepFilterNet3 de-reverb, skipping worship songs, and normalizing to -19 LUFS...",
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = formatMinSec(elapsedSec),
                    color = gold,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("sermon_recorder_timer"),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(48.dp),
                ) {
                    waveLevels.forEach { level ->
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height((10f + level * 36f).dp)
                                .clip(CircleShape)
                                .background(gold.copy(alpha = 0.45f + level * 0.55f))
                        )
                    }
                }

                Text(
                    text = "Music and announcements are skipped automatically. Audio stays locally on your phone.",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )

                if (userBookmarks.isNotEmpty()) {
                    Text(
                        text = "Marked moments: ${userBookmarks.joinToString(", ") { formatMinSec(it) }}",
                        color = gold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val flags = CloudSessionManager.featureFlags
                if (DebugBuildFlag.isDebug && flags.sermonDebugDiagnosticsEnabled) {
                    val liveSignal = waveLevels.lastOrNull() ?: 0f
                    val green = Color(0xFF6EE7B7)
                    val authStatusText = if (AuthRepository.isSignedIn) {
                        "Signed In"
                    } else if (flags.sermonDebugRelaxGatesEnabled) {
                        "Guest / Bypass · Relaxed"
                    } else {
                        "Guest · Strict Prod"
                    }
                    val lengthStatusText = when {
                        elapsedSec >= 120 -> "${formatMinSec(elapsedSec)} · Prod Pass"
                        flags.sermonDebugRelaxGatesEnabled && elapsedSec >= 3 -> "${formatMinSec(elapsedSec)} · Relaxed (Prod 2m+)"
                        flags.sermonDebugRelaxGatesEnabled -> "${formatMinSec(elapsedSec)} · Need 3s Min"
                        else -> "${formatMinSec(elapsedSec)} · Prod 2m+ Min"
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0E1A2C),
                        border = BorderStroke(1.dp, Color(0x44FBD38D)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sermon_debug_gate_monitor"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = "V3 DEBUG GATE MONITOR",
                                color = gold,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            )
                            DebugGateMonitorLine("Auth", authStatusText, AuthRepository.isSignedIn, gold, green)
                            DebugGateMonitorLine("Length", lengthStatusText, elapsedSec >= 120, gold, green)
                            DebugGateMonitorLine(
                                "Mic Signal",
                                if (liveSignal >= 0.28f) "Active Speech Level" else "Low / Quiet Pickup",
                                liveSignal >= 0.28f,
                                gold,
                                green,
                            )
                            DebugGateMonitorLine(
                                "Content Gate",
                                if (flags.sermonDebugRelaxGatesEnabled) "Relaxed (Logs Gemini Verdict)" else "Strict Spoken Sermon Only",
                                !flags.sermonDebugRelaxGatesEnabled,
                                gold,
                                green,
                            )
                            DebugGateMonitorLine(
                                "Cloud Backup",
                                if (flags.sermonDebugCloudBackupEnabled) "GCS Archive ON" else "Local Device Only",
                                flags.sermonDebugCloudBackupEnabled,
                                gold,
                                green,
                            )
                        }
                    }
                }
            }

            val shownError = errorMessage ?: localError
            if (!shownError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x28F48B8B),
                    border = BorderStroke(1.dp, coral),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = shownError,
                        color = Color.White,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Output Format (-19 LUFS Normalized)",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SermonOutputMode.entries.forEach { mode ->
                    val selected = mode == selectedMode
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0x26FBD38D) else Color(0xFF0E1624),
                        border = BorderStroke(1.dp, if (selected) gold else Color(0x28FFFFFF)),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = !isProcessing) { selectedMode = mode }
                            .testTag("sermon_mode_${mode.wireValue}"),
                    ) {
                        Text(
                            text = when (mode) {
                                SermonOutputMode.BOTH -> "Both Tracks"
                                SermonOutputMode.AI_STUDIO_RECAP -> "AI Recap"
                                SermonOutputMode.VOICE_FOCUS -> "DeepFilterNet3"
                            },
                            color = if (selected) gold else Color(0xFFCBD5E1),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                        )
                    }
                }
            }

            if (!hasPermission) {
                Button(
                    onClick = {
                        recorder.requestPermission { granted ->
                            hasPermission = granted
                            if (granted) {
                                beginRecordingSession()
                            } else {
                                localError = "Microphone permission is needed to record a sermon."
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(backgroundColor = gold, contentColor = Color(0xFF09111E)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sermon_grant_mic_btn"),
                ) {
                    Text("Allow Microphone & Start", fontWeight = FontWeight.Bold)
                }
            } else {
                OutlinedButton(
                    enabled = isRecording && !isProcessing,
                    onClick = { userBookmarks.add(elapsedSec) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0x55FBD38D)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                ) {
                    Text("Bookmark Moment (${formatMinSec(elapsedSec)})", color = gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    enabled = isRecording && !isProcessing,
                    onClick = {
                        isRecording = false
                        scope.launch {
                            recorder.stopRecording()
                                .onSuccess { file ->
                                    onStopAndProcess(file, selectedMode, userBookmarks.toList())
                                }
                                .onFailure { err ->
                                    localError = err.message ?: "Unable to finish recording."
                                }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(backgroundColor = coral, contentColor = Color(0xFF09111E)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sermon_stop_process_btn"),
                ) {
                    Text("Stop & Generate Notes", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

internal fun formatMinSec(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    val mStr = if (m < 10) "0$m" else m.toString()
    val sStr = if (s < 10) "0$s" else s.toString()
    return "$mStr:$sStr"
}

@Composable
private fun DebugGateMonitorLine(
    label: String,
    statusText: String,
    isGreen: Boolean,
    amber: Color,
    green: Color,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = statusText,
            color = if (isGreen) green else amber,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
