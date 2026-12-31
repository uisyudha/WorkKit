package com.workkit.workbench.feature.browser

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
import androidx.core.content.ContextCompat
import com.workkit.workbench.MainActivity
import com.workkit.workbench.R

/**
 * Snapshot passed from GeckoView's MediaSession delegate into the foreground
 * Android MediaSession service (drives OS Dynamic Island / media pill / lockscreen).
 */
data class ActiveMediaNotificationState(
    val title: String = "Smart Browser",
    val artist: String = "WorkBench",
    val isPlaying: Boolean = false,
    val durationMs: Long = -1L,
    val positionMs: Long = 0L,
    val playbackRate: Float = 1f,
    val canSeek: Boolean = true,
    val canNext: Boolean = true,
    val canPrevious: Boolean = true,
)

/**
 * Lightweight in-process bridge connecting [BrowserTabManager] and
 * [BrowserMediaPlaybackService] without IPC overhead or leaking Activity references.
 */
object BrowserMediaBridge {
    @Volatile
    var currentState: ActiveMediaNotificationState = ActiveMediaNotificationState()

    @Volatile
    var onPlay: (() -> Unit)? = null

    @Volatile
    var onPause: (() -> Unit)? = null

    @Volatile
    var onNext: (() -> Unit)? = null

    @Volatile
    var onPrevious: (() -> Unit)? = null

    @Volatile
    var onSeekTo: ((positionMs: Long) -> Unit)? = null

    @Volatile
    var onStop: (() -> Unit)? = null
}

/**
 * Foreground mediaPlayback Service hosting a native framework [MediaSession] and
 * [Notification.MediaStyle] notification so audio/video playback continues when
 * WorkBench is minimized and integrates with Android/OEM Dynamic Island pills,
 * notification shade controls, lockscreen controls, and Bluetooth/headset buttons.
 */
class BrowserMediaPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var notificationManager: NotificationManager? = null
    private var isForegroundStarted = false

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel()
        mediaSession = MediaSession(this, "WorkBenchSmartBrowserMedia").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        BrowserMediaBridge.onPlay?.invoke()
                    }

                    override fun onPause() {
                        BrowserMediaBridge.onPause?.invoke()
                    }

                    override fun onSkipToNext() {
                        BrowserMediaBridge.onNext?.invoke()
                    }

                    override fun onSkipToPrevious() {
                        BrowserMediaBridge.onPrevious?.invoke()
                    }

                    override fun onSeekTo(pos: Long) {
                        BrowserMediaBridge.onSeekTo?.invoke(pos.coerceAtLeast(0L))
                    }

                    override fun onStop() {
                        BrowserMediaBridge.onStop?.invoke()
                        stopAndDismiss()
                    }
                },
            )
            setSessionActivity(createContentIntent())
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                BrowserMediaBridge.onStop?.invoke()
                stopAndDismiss()
                return START_NOT_STICKY
            }
            ACTION_PLAY -> BrowserMediaBridge.onPlay?.invoke()
            ACTION_PAUSE -> BrowserMediaBridge.onPause?.invoke()
            ACTION_TOGGLE_PLAY -> {
                if (BrowserMediaBridge.currentState.isPlaying) {
                    BrowserMediaBridge.onPause?.invoke()
                } else {
                    BrowserMediaBridge.onPlay?.invoke()
                }
            }
            ACTION_NEXT -> BrowserMediaBridge.onNext?.invoke()
            ACTION_PREV -> BrowserMediaBridge.onPrevious?.invoke()
        }

        val state = BrowserMediaBridge.currentState
        updateMediaSession(state)
        val notification = buildNotification(state)

        if (!isForegroundStarted) {
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                true
            }.getOrDefault(false)
            isForegroundStarted = started
            if (!started) {
                runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        isForegroundStarted = false
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        BrowserMediaBridge.onStop?.invoke()
        stopAndDismiss()
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopAndDismiss() {
        isForegroundStarted = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching { notificationManager?.cancel(NOTIFICATION_ID) }
        stopSelf()
    }

    private fun updateMediaSession(state: ActiveMediaNotificationState) {
        val session = mediaSession ?: return
        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.title.ifBlank { "Smart Browser" })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, state.artist.ifBlank { "WorkBench" })
        if (state.durationMs > 0L) {
            metadataBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
        }
        session.setMetadata(metadataBuilder.build())

        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP
        if (state.canNext) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        }
        if (state.canPrevious) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }
        if (state.canSeek && state.durationMs > 0L) {
            actions = actions or PlaybackState.ACTION_SEEK_TO
        }

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                state.positionMs.coerceAtLeast(0L),
                if (state.isPlaying) state.playbackRate.coerceAtLeast(0.25f) else 0f,
            )
            .build()
        session.setPlaybackState(playbackState)
        session.isActive = true
    }

    private fun buildNotification(state: ActiveMediaNotificationState): Notification {
        val prevIntent = servicePendingIntent(REQ_PREV, ACTION_PREV)
        val toggleIntent = servicePendingIntent(
            REQ_TOGGLE,
            if (state.isPlaying) ACTION_PAUSE else ACTION_PLAY,
        )
        val nextIntent = servicePendingIntent(REQ_NEXT, ACTION_NEXT)
        val stopIntent = servicePendingIntent(REQ_STOP, ACTION_STOP)

        val playPauseIcon = if (state.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (state.isPlaying) "Jeda" else "Putar"

        val actionsList = ArrayList<Notification.Action>(4)
        val compactIndices = ArrayList<Int>(3)

        if (state.canPrevious) {
            compactIndices.add(actionsList.size)
            actionsList.add(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Sebelumnya",
                    prevIntent,
                ).build(),
            )
        }
        compactIndices.add(actionsList.size)
        actionsList.add(
            Notification.Action.Builder(
                playPauseIcon,
                playPauseLabel,
                toggleIntent,
            ).build(),
        )
        if (state.canNext) {
            compactIndices.add(actionsList.size)
            actionsList.add(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Berikutnya",
                    nextIntent,
                ).build(),
            )
        }
        actionsList.add(
            Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Tutup",
                stopIntent,
            ).build(),
        )

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(mediaSession?.sessionToken)
            .setShowActionsInCompactView(*compactIndices.toIntArray())

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(state.title.ifBlank { "Smart Browser" })
            .setContentText(state.artist.ifBlank { "WorkBench" })
            .setContentIntent(createContentIntent())
            .setDeleteIntent(stopIntent)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setStyle(mediaStyle)
        actionsList.forEach { builder.addAction(it) }
        return builder.build()
    }

    private fun createContentIntent(): PendingIntent {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQ_CONTENT,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, BrowserMediaPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = notificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Pemutaran Media Smart Browser",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Kontrol media latar belakang & Dynamic Island untuk video/audio di Smart Browser."
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "workbench_browser_media"
        private const val NOTIFICATION_ID = 4201

        private const val REQ_CONTENT = 100
        private const val REQ_PREV = 101
        private const val REQ_TOGGLE = 102
        private const val REQ_NEXT = 103
        private const val REQ_STOP = 104

        const val ACTION_UPDATE = "com.workkit.workbench.media.UPDATE"
        const val ACTION_PLAY = "com.workkit.workbench.media.PLAY"
        const val ACTION_PAUSE = "com.workkit.workbench.media.PAUSE"
        const val ACTION_TOGGLE_PLAY = "com.workkit.workbench.media.TOGGLE_PLAY"
        const val ACTION_NEXT = "com.workkit.workbench.media.NEXT"
        const val ACTION_PREV = "com.workkit.workbench.media.PREV"
        const val ACTION_STOP = "com.workkit.workbench.media.STOP"

        fun syncState(context: Context, state: ActiveMediaNotificationState) {
            BrowserMediaBridge.currentState = state
            val intent = Intent(context, BrowserMediaPlaybackService::class.java).apply {
                action = ACTION_UPDATE
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BrowserMediaPlaybackService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
