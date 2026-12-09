package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.mobile.R

/**
 * Media notification of the running player (like music apps): title, thumbnail, previous/play-pause/next.
 * Android shows it in the notification shade and on the lock screen (media controls, from the media session).
 *
 * It belongs to a foreground service ([MediaPlaybackService]) while the player is alive, so Android doesn't
 * stop the playback in the background (only audio, picture-in-picture, mini player behind another app).
 */
object PlaybackNotification {
    private const val CHANNEL_ID = "playback"
    private const val NOTIFICATION_ID = 1001
    private const val ACTION_PREVIOUS = "previous"
    private const val ACTION_PLAY_PAUSE = "play_pause"
    private const val ACTION_NEXT = "next"

    /** Current notification, posted by the service */
    private var notification: Notification? = null
    private var session: MediaSessionCompat.Token? = null
    private var isServiceRunning = false

    private var artworkVideoId: String? = null
    private var artwork: Bitmap? = null

    /**
     * Shows or updates the notification. The service is started while the app is visible (Android doesn't
     * allow it from the background), later updates only replace the notification.
     */
    fun show(context: Context, token: MediaSessionCompat.Token, video: Video, isPlaying: Boolean) {
        val appContext = context.applicationContext
        session = token
        loadArtwork(appContext, token, video, isPlaying)

        val built = build(appContext, token, video, isPlaying)
        notification = built

        if (isServiceRunning) {
            appContext.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, built)
            return
        }

        try {
            ContextCompat.startForegroundService(appContext, Intent(appContext, MediaPlaybackService::class.java))
            isServiceRunning = true
        } catch (e: Exception) {
            // Started from the background (not allowed since Android 12): shown with the next start in the app
        }
    }

    /** The player was released or closed */
    fun hide(context: Context) {
        val appContext = context.applicationContext
        notification = null
        session = null
        artwork = null
        artworkVideoId = null
        if (isServiceRunning) {
            isServiceRunning = false
            appContext.stopService(Intent(appContext, MediaPlaybackService::class.java))
        }
        appContext.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    private fun build(context: Context, token: MediaSessionCompat.Token, video: Video, isPlaying: Boolean): Notification {
        createChannel(context)

        // Opens the watch page (from the mini player too)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, PlaybackActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_player_play)
            .setContentTitle(video.getTitle())
            .setContentText(video.getAuthor())
            .setLargeIcon(artwork.takeIf { artworkVideoId == video.videoId })
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(isPlaying)
            .addAction(R.drawable.ic_player_previous, context.getString(R.string.player_previous), action(context, ACTION_PREVIOUS, 1))
            .addAction(
                if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                context.getString(R.string.player_play_pause),
                action(context, ACTION_PLAY_PAUSE, 2)
            )
            .addAction(R.drawable.ic_player_next, context.getString(R.string.player_next), action(context, ACTION_NEXT, 3))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context, requestCode, Intent(context, MediaPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.playback_notification_channel), NotificationManager.IMPORTANCE_LOW)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    /** Thumbnail of the video, then the notification is posted again */
    private fun loadArtwork(context: Context, token: MediaSessionCompat.Token, video: Video, isPlaying: Boolean) {
        val videoId = video.videoId
        if (videoId == artworkVideoId) {
            return
        }
        artworkVideoId = videoId
        artwork = null
        val url = video.getCardImageUrl() ?: return

        Glide.with(context)
            .asBitmap()
            .load(url)
            .into(object : CustomTarget<Bitmap>(480, 270) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    if (artworkVideoId != videoId || session != token) {
                        return
                    }
                    artwork = resource
                    show(context, token, video, isPlaying)
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) = Unit
            })
    }

    /** Keeps the app alive in the background while the player runs and handles the notification buttons */
    class MediaPlaybackService : Service() {
        override fun onBind(intent: Intent?): IBinder? = null

        override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
            val current = notification
            if (current == null) {
                stopSelf()
                return START_NOT_STICKY
            }

            // Foreground at once: Android requires it after startForegroundService
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, current, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, current)
            }

            val token = session ?: return START_NOT_STICKY
            val controls = MediaControllerCompat(this, token).transportControls
            when (intent?.action) {
                ACTION_PREVIOUS -> controls.skipToPrevious()
                ACTION_NEXT -> controls.skipToNext()
                ACTION_PLAY_PAUSE -> {
                    val state = MediaControllerCompat(this, token).playbackState?.state
                    if (state == android.support.v4.media.session.PlaybackStateCompat.STATE_PLAYING ||
                        state == android.support.v4.media.session.PlaybackStateCompat.STATE_BUFFERING) {
                        controls.pause()
                    } else {
                        controls.play()
                    }
                }
            }
            return START_NOT_STICKY
        }

        override fun onTaskRemoved(rootIntent: Intent?) {
            // App swiped away from the recents: the playback ends with it
            hide(this)
            stopSelf()
        }

        override fun onDestroy() {
            isServiceRunning = false
            super.onDestroy()
        }
    }
}
