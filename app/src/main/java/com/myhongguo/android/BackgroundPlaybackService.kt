// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

/** Lightweight callback bridge between the background media notification / MediaSession and the active player screen. */
internal object BackgroundPlaybackBridge {
    interface Listener {
        fun onTogglePlay()
        fun onNextEpisode()
        fun onPreviousEpisode()
        fun onStopBackground()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var listener: Listener? = null

    fun attach(next: Listener?) {
        listener = next
    }

    fun dispatchTogglePlay() { mainHandler.post { listener?.onTogglePlay() } }
    fun dispatchNext() { mainHandler.post { listener?.onNextEpisode() } }
    fun dispatchPrevious() { mainHandler.post { listener?.onPreviousEpisode() } }
    fun dispatchStop() { mainHandler.post { listener?.onStopBackground() } }
}

/**
 * Keeps audio playback alive when the screen locks or the user switches apps with「后台播放」enabled,
 * and exposes lock-screen / notification-shade media controls using platform MediaSession (no extra dependencies).
 */
class BackgroundPlaybackService : Service() {
    private var mediaSession: MediaSession? = null
    private var published: PlaybackNotification? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        mediaSession = MediaSession(this, "HongguoBackgroundPlayback").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = BackgroundPlaybackBridge.dispatchTogglePlay()
                override fun onPause() = BackgroundPlaybackBridge.dispatchTogglePlay()
                override fun onSkipToNext() = BackgroundPlaybackBridge.dispatchNext()
                override fun onSkipToPrevious() = BackgroundPlaybackBridge.dispatchPrevious()
                override fun onStop() = BackgroundPlaybackBridge.dispatchStop()
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                BackgroundPlaybackBridge.dispatchTogglePlay()
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                BackgroundPlaybackBridge.dispatchNext()
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                BackgroundPlaybackBridge.dispatchPrevious()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                BackgroundPlaybackBridge.dispatchStop()
                stop()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SYNC -> {
                val initial = pendingStart
                pendingStart = null
                val desired = requestedNotification
                // A canceled request still has to enter the foreground before it can stop.
                val notification = desired ?: initial ?: PlaybackNotification("我的红果", "", false, false, false)
                if (publish(notification, starting = true) && desired != null) {
                    running = this
                } else {
                    stopSelf()
                }
            }
        }
        return if (running === this) START_STICKY else START_NOT_STICKY
    }

    /** Keeps the media session alive when the task is swiped away while background listening. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (requestedNotification != null) {
            runCatching {
                startForegroundService(Intent(this, BackgroundPlaybackService::class.java).setAction(ACTION_SYNC))
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun publish(status: PlaybackNotification, starting: Boolean = false): Boolean {
        if (!starting && published == status) return true
        val (title, subtitle, playing, hasPrev, hasNext) = status
        val notification = buildNotification(title, subtitle, playing, hasPrev, hasNext)
        return try {
            updateMediaSession(title, subtitle, playing, hasPrev, hasNext)
            if (starting) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
            published = status
            true
        } catch (_: RuntimeException) {
            if (running === this) running = null
            stopSelf()
            false
        }
    }

    override fun onDestroy() {
        if (running === this) running = null
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateMediaSession(title: String, subtitle: String, playing: Boolean, hasPrev: Boolean, hasNext: Boolean) {
        val session = mediaSession ?: return
        session.setMetadata(metadataOf(title, subtitle))
        session.setPlaybackState(buildPlaybackState(actionsOf(hasPrev, hasNext), playing))
    }

    /**
     * Republishes the real position / duration so the lock screen, HyperOS「超级岛」and the notification
     * shade can animate the progress bar instead of showing a frozen 00:00.
     */
    private fun applyProgress(positionMs: Long, durationMs: Long, speed: Float) {
        val session = mediaSession ?: return
        val status = published ?: return
        progressPositionMs = positionMs.coerceAtLeast(0L)
        progressSpeed = if (speed > 0f) speed else 1f
        if (durationMs > 0 && durationMs != progressDurationMs) {
            progressDurationMs = durationMs
            session.setMetadata(metadataOf(status.title, status.subtitle))
        }
        session.setPlaybackState(buildPlaybackState(actionsOf(status.hasPrev, status.hasNext), status.playing))
    }

    private fun metadataOf(title: String, subtitle: String): MediaMetadata {
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
        if (progressDurationMs > 0) builder.putLong(MediaMetadata.METADATA_KEY_DURATION, progressDurationMs)
        return builder.build()
    }

    private fun actionsOf(hasPrev: Boolean, hasNext: Boolean): Long {
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO
        if (hasPrev) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (hasNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        return actions
    }

    private fun buildPlaybackState(actions: Long, playing: Boolean): PlaybackState {
        val position = if (progressDurationMs > 0) {
            progressPositionMs.coerceIn(0L, progressDurationMs)
        } else {
            progressPositionMs
        }
        return PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                position,
                if (playing) progressSpeed else 0f,
                SystemClock.elapsedRealtime(),
            )
            .build()
    }

    private fun buildNotification(title: String, subtitle: String, playing: Boolean, hasPrev: Boolean, hasNext: Boolean): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentPending)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        val compactIndices = mutableListOf<Int>()
        var actionIndex = 0
        if (hasPrev) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    "上一集",
                    serviceAction(ACTION_PREV, 1),
                ).build()
            )
            compactIndices += actionIndex++
        }
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                if (playing) "暂停" else "播放",
                serviceAction(ACTION_TOGGLE, 2),
            ).build()
        )
        compactIndices += actionIndex++
        if (hasNext) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "下一集",
                    serviceAction(ACTION_NEXT, 3),
                ).build()
            )
            compactIndices += actionIndex++
        }
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "停止",
                serviceAction(ACTION_STOP, 4),
            ).build()
        )

        val style = Notification.MediaStyle()
            .setShowActionsInCompactView(*compactIndices.take(3).toIntArray())
        mediaSession?.sessionToken?.let { style.setMediaSession(it) }
        builder.style = style
        return builder.build()
    }

    private fun serviceAction(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, BackgroundPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "后台听剧播放",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "开启后台播放后，在锁屏与通知栏控制短剧播放"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private data class PlaybackNotification(
        val title: String,
        val subtitle: String,
        val playing: Boolean,
        val hasPrev: Boolean,
        val hasNext: Boolean,
    )

    companion object {
        private const val CHANNEL_ID = "hongguo_background_playback"
        private const val NOTIFICATION_ID = 4801
        private const val ACTION_SYNC = "com.myhongguo.android.action.BG_SYNC"
        private const val ACTION_TOGGLE = "com.myhongguo.android.action.BG_TOGGLE"
        private const val ACTION_NEXT = "com.myhongguo.android.action.BG_NEXT"
        private const val ACTION_PREV = "com.myhongguo.android.action.BG_PREV"
        private const val ACTION_STOP = "com.myhongguo.android.action.BG_STOP"
        // The playback owner and the service run on the main thread in the same process.
        private var requestedNotification: PlaybackNotification? = null
        private var pendingStart: PlaybackNotification? = null
        private var running: BackgroundPlaybackService? = null

        // Shared progress so lock screen / HyperOS 超级岛 can render a real timeline instead of 00:00.
        @Volatile private var progressPositionMs = 0L

        @Volatile private var progressDurationMs = 0L

        @Volatile private var progressSpeed = 1f

        fun sync(
            context: Context,
            title: String,
            subtitle: String,
            playing: Boolean,
            hasPrev: Boolean,
            hasNext: Boolean,
            canStart: Boolean,
            positionMs: Long = 0L,
            durationMs: Long = 0L,
            speed: Float = 1f,
        ) {
            waitingTitle = title
            waitingHasPrev = hasPrev
            waitingHasNext = hasNext
            // 断网等待期间通知固定显示“等待网络恢复”，播放器一恢复就会把标志清掉。
            val status = PlaybackNotification(
                title,
                if (networkWaiting) WAITING_SUBTITLE else subtitle,
                if (networkWaiting) false else playing,
                hasPrev,
                hasNext,
            )
            // 重新开始播放说明用户已经离开了「停止」状态，恢复暂停会话的资格。
            if (status.playing) dismissedByUser = false
            if (durationMs > 0) progressDurationMs = durationMs
            progressPositionMs = positionMs.coerceAtLeast(0L)
            progressSpeed = if (speed > 0f) speed else 1f
            lastSyncAtMs = SystemClock.elapsedRealtime()
            stopHandler.removeCallbacks(stopRunnable)
            requestedNotification = status
            running?.let { service ->
                service.publish(status)
                service.applyProgress(progressPositionMs, progressDurationMs, progressSpeed)
                return
            }
            if (!canStart || pendingStart != null) return
            pendingStart = status
            val app = context.applicationContext
            val intent = Intent(app, BackgroundPlaybackService::class.java).setAction(ACTION_SYNC)
            runCatching { app.startForegroundService(intent) }.onFailure { pendingStart = null }
        }

        private val stopHandler = Handler(Looper.getMainLooper())
        private val stopRunnable = Runnable {
            if (SystemClock.elapsedRealtime() - lastSyncAtMs >= 3_000L) stop()
        }

        @Volatile private var lastSyncAtMs = 0L

        @Volatile private var networkWaiting = false

        @Volatile private var dismissedByUser = false

        @Volatile private var waitingTitle: String? = null

        @Volatile private var waitingHasPrev = false

        @Volatile private var waitingHasNext = false
        private const val WAITING_SUBTITLE = "等待网络恢复"

        /**
         * Grace-period stop: a composable teardown or an episode handoff must never kill the media
         * session in flight, otherwise the lock screen / floating card silently disappears.
         */
        /**
         * 断网 / 换网重连期间置位：服务不许停，通知改成“等待网络恢复”。
         * 网络恢复、正常出画后由播放器调 onNetworkWaiting(false) 解除。
         */
        fun onNetworkWaiting(waiting: Boolean) {
            if (networkWaiting == waiting) return
            networkWaiting = waiting
            if (!waiting) {
                requestedNotification?.let { running?.publish(it) }
                return
            }
            val status = PlaybackNotification(
                waitingTitle ?: "我的红果",
                WAITING_SUBTITLE,
                false,
                waitingHasPrev,
                waitingHasNext,
            )
            requestedNotification = status
            stopHandler.removeCallbacks(stopRunnable)
            running?.publish(status)
        }

        fun stopDeferred() {
            stopHandler.removeCallbacks(stopRunnable)
            stopHandler.postDelayed(stopRunnable, 5_000L)
        }

        /**
         * 用户在通知 / 锁屏点了「停止」：随后的暂停事件不得再把暂停通知重新拉起来。
         * 重新开始播放（sync playing = true）时自动解除。
         */
        fun stopByUser() {
            dismissedByUser = true
            stop()
        }

        fun isDismissedByUser(): Boolean = dismissedByUser

        /** Pushed about once per second by the player screen so the system progress bar keeps advancing. */
        fun updateProgress(positionMs: Long, durationMs: Long, speed: Float = 1f) {
            if (durationMs > 0) progressDurationMs = durationMs
            progressPositionMs = positionMs.coerceAtLeast(0L)
            progressSpeed = if (speed > 0f) speed else 1f
            running?.applyProgress(progressPositionMs, progressDurationMs, progressSpeed)
        }

        fun stop() {
            if (networkWaiting) {
                // 服务实例已经不在了（进程内标志比服务活得久，例如被系统回收过一次）：
                // 这时"保活"没有任何意义，必须把标志清掉正常收尾，否则下一次启起来的
                // 服务会永远卡在"等待网络恢复"上，stopSelf 再也走不到。
                if (running != null) {
                    // 断网等待中：服务、通知、媒体会话全部留着，等网络回来原地续播，不 stopSelf。
                    val status = PlaybackNotification(
                        waitingTitle ?: "我的红果",
                        WAITING_SUBTITLE,
                        false,
                        waitingHasPrev,
                        waitingHasNext,
                    )
                    requestedNotification = status
                    running?.publish(status)
                    return
                }
                networkWaiting = false
            }
            requestedNotification = null
            progressPositionMs = 0L
            progressDurationMs = 0L
            val service = running ?: return
            running = null
            service.stopSelf()
        }
    }
}
