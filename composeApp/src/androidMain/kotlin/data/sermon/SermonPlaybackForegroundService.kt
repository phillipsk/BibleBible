package data.sermon

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import email.kevinphillips.biblebible.MainActivity

/**
 * Foreground media service + Android MediaSession so playing sermon recaps and cleaned
 * pew tracks displays native lock screen and notification transport controls.
 */
class SermonPlaybackForegroundService : Service() {

    private var mediaSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                onStopCallback?.invoke()
                shutdownForeground()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (lastIsPlaying) {
                    onPauseCallback?.invoke()
                } else {
                    onPlayCallback?.invoke()
                }
                return START_NOT_STICKY
            }
            ACTION_REWIND -> {
                onSkipByCallback?.invoke(-15_000L)
                return START_NOT_STICKY
            }
            ACTION_FORWARD -> {
                onSkipByCallback?.invoke(15_000L)
                return START_NOT_STICKY
            }
        }

        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: lastTitle
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: lastSubtitle
        val artist = intent?.getStringExtra(EXTRA_ARTIST)?.takeIf { it.isNotBlank() } ?: lastArtist
        val isPlaying = intent?.getBooleanExtra(EXTRA_IS_PLAYING, lastIsPlaying) ?: lastIsPlaying
        val positionMs = intent?.getLongExtra(EXTRA_POSITION_MS, lastPositionMs) ?: lastPositionMs
        val durationMs = intent?.getLongExtra(EXTRA_DURATION_MS, lastDurationMs) ?: lastDurationMs

        lastTitle = title
        lastSubtitle = subtitle
        lastArtist = artist
        lastIsPlaying = isPlaying
        lastPositionMs = positionMs
        lastDurationMs = durationMs

        ensureChannel()
        val session = ensureMediaSession()
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
                .build()
        )
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_STOP
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    positionMs.coerceAtLeast(0L),
                    if (isPlaying) 1.0f else 0.0f,
                    SystemClock.elapsedRealtime(),
                )
                .build()
        )
        session.isActive = true

        val openIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SERMON_PLAYBACK, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val toggleIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val toggleLabel = if (isPlaying) "Pause" else "Play"

        builder
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(subtitle.ifBlank { artist })
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_rew,
                    "Back 15s",
                    serviceActionIntent(ACTION_REWIND, 1),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    toggleIcon,
                    toggleLabel,
                    serviceActionIntent(ACTION_TOGGLE, 2),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_ff,
                    "Forward 15s",
                    serviceActionIntent(ACTION_FORWARD, 3),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Stop",
                    serviceActionIntent(ACTION_STOP, 4),
                ).build()
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        val notification = builder.build()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseSession()
        super.onDestroy()
    }

    private fun ensureMediaSession(): MediaSession {
        mediaSession?.let { return it }
        return MediaSession(this, "BibleBibleSermonPlayer").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        onPlayCallback?.invoke()
                    }

                    override fun onPause() {
                        onPauseCallback?.invoke()
                    }

                    override fun onSeekTo(pos: Long) {
                        onSeekToCallback?.invoke(pos)
                    }

                    override fun onFastForward() {
                        onSkipByCallback?.invoke(15_000L)
                    }

                    override fun onRewind() {
                        onSkipByCallback?.invoke(-15_000L)
                    }

                    override fun onStop() {
                        onStopCallback?.invoke()
                        shutdownForeground()
                    }
                }
            )
            mediaSession = this
        }
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, SermonPlaybackForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun shutdownForeground() {
        releaseSession()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseSession() {
        mediaSession?.let { session ->
            runCatching {
                session.isActive = false
                session.release()
            }
        }
        mediaSession = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Sermon Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Lock screen and notification controls for sermon audio playback."
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "sermon_playback"
        const val NOTIFICATION_ID = 4402
        const val EXTRA_OPEN_SERMON_PLAYBACK = "open_sermon_playback"

        private const val ACTION_UPDATE = "email.kevinphillips.biblebible.SERMON_PLAY_UPDATE"
        private const val ACTION_TOGGLE = "email.kevinphillips.biblebible.SERMON_PLAY_TOGGLE"
        private const val ACTION_REWIND = "email.kevinphillips.biblebible.SERMON_PLAY_REWIND"
        private const val ACTION_FORWARD = "email.kevinphillips.biblebible.SERMON_PLAY_FORWARD"
        private const val ACTION_STOP = "email.kevinphillips.biblebible.SERMON_PLAY_STOP"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"
        private const val EXTRA_POSITION_MS = "extra_position_ms"
        private const val EXTRA_DURATION_MS = "extra_duration_ms"

        private var lastTitle: String = "Sermon Audio"
        private var lastSubtitle: String = ""
        private var lastArtist: String = "BibleBible"
        private var lastIsPlaying: Boolean = false
        private var lastPositionMs: Long = 0L
        private var lastDurationMs: Long = 0L

        internal var onPlayCallback: (() -> Unit)? = null
        internal var onPauseCallback: (() -> Unit)? = null
        internal var onSeekToCallback: ((Long) -> Unit)? = null
        internal var onSkipByCallback: ((Long) -> Unit)? = null
        internal var onStopCallback: (() -> Unit)? = null

        fun updatePlayback(
            context: Context,
            title: String,
            subtitle: String,
            artist: String,
            isPlaying: Boolean,
            positionMs: Long,
            durationMs: Long,
        ) {
            val intent = Intent(context, SermonPlaybackForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_DURATION_MS, durationMs)
            }
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SermonPlaybackForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }
}
