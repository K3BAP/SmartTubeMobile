package com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout
import com.google.android.exoplayer2.video.VideoListener
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadThumbnail
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Mini player bar at the bottom of the screens (above the bottom navigation in Browse).
 *
 * While the screen is visible it renders the running player of the minimized watch page on its own surface.
 * A tap expands the watch page again, the buttons pause/resume and close the player.
 */
class MiniPlayerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), MiniPlayer.Listener {

    private val progress: ProgressBar
    private lateinit var thumbnail: ImageView
    private lateinit var frame: AspectRatioFrameLayout
    private val surface: SurfaceView
    private val title: TextView
    private val author: TextView
    private val playPause: ImageButton

    /** Player that currently renders on [surface] */
    private var attachedPlayer: SimpleExoPlayer? = null
    private var isWindowVisible = false

    private val updater = object : Runnable {
        override fun run() {
            updateProgress()
            postDelayed(this, UPDATE_MS)
        }
    }

    private val videoListener: VideoListener by lazy { object : VideoListener {
        override fun onVideoSizeChanged(width: Int, height: Int, unappliedRotationDegrees: Int, pixelWidthHeightRatio: Float) {
            if (width > 0 && height > 0) {
                frame.setAspectRatio(width * pixelWidthHeightRatio / height)
            }
        }

        override fun onRenderedFirstFrame() {
            thumbnail.visible(false)
        }
    } }

    init {
        orientation = VERTICAL
        setBackgroundResource(R.color.st_surface_elevated)
        LayoutInflater.from(context).inflate(R.layout.view_mini_player, this, true)

        progress = findViewById(R.id.mini_progress)
        thumbnail = findViewById(R.id.mini_thumbnail)
        frame = findViewById(R.id.mini_frame)
        surface = findViewById(R.id.mini_surface)
        title = findViewById(R.id.mini_title)
        author = findViewById(R.id.mini_author)
        playPause = findViewById(R.id.mini_play_pause)

        frame.setAspectRatio(16f / 9f)
        findViewById<View>(R.id.mini_content).setOnClickListener { MiniPlayer.host?.onMiniExpand() }
        playPause.setOnClickListener {
            MiniPlayer.host?.onMiniPlayPause()
            updateProgress()
        }
        findViewById<View>(R.id.mini_close).setOnClickListener { MiniPlayer.close() }

        visibility = View.GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MiniPlayer.addListener(this)
        onMiniPlayerChanged()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        MiniPlayer.removeListener(this)
        detachPlayer()
        removeCallbacks(updater)
    }

    /** The activity was started/stopped */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        isWindowVisible = visibility == View.VISIBLE
        onMiniPlayerChanged()
    }

    override fun onMiniPlayerChanged() {
        val host = MiniPlayer.host
        val wasShown = visibility == View.VISIBLE
        visible(host != null)
        if (host != null && !wasShown && isWindowVisible) {
            animateIn() // the watch page was minimized
        }

        if (host == null || !isWindowVisible) {
            detachPlayer()
            removeCallbacks(updater)
            return
        }

        val video = host.currentVideo
        title.text = video?.getTitle()
        author.text = video?.getAuthor()

        val player = host.exoPlayer
        if (player !== attachedPlayer) {
            detachPlayer()
            if (player != null) {
                thumbnail.loadThumbnail(video?.getCardImageUrl())
                thumbnail.visible(true)
                player.addVideoListener(videoListener)
                player.setVideoSurfaceView(surface)
                player.videoFormat?.let { format ->
                    if (format.width > 0 && format.height > 0) {
                        frame.setAspectRatio(format.width * format.pixelWidthHeightRatio / format.height)
                    }
                }
                attachedPlayer = player
            }
        }

        removeCallbacks(updater)
        post(updater)
    }

    /** The watch page switched to this screen without a system animation: the bar slides in instead */
    private fun animateIn() {
        animate().cancel()
        alpha = 0f
        translationY = resources.displayMetrics.density * ENTER_OFFSET_DP
        animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(ENTER_DURATION_MS)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
    }

    private fun detachPlayer() {
        val player = attachedPlayer ?: return
        player.removeVideoListener(videoListener)
        player.clearVideoSurfaceView(surface) // no-op if the watch page took the player back
        attachedPlayer = null
    }

    private fun updateProgress() {
        val player = MiniPlayer.host?.exoPlayer ?: return
        val duration = player.duration
        progress.progress = if (duration > 0) (player.currentPosition * 1000 / duration).toInt() else 0
        playPause.setImageResource(if (player.playWhenReady) R.drawable.ic_player_pause else R.drawable.ic_player_play)
    }

    companion object {
        private const val UPDATE_MS = 500L
        private const val ENTER_OFFSET_DP = 64f
        private const val ENTER_DURATION_MS = 220L
    }
}
