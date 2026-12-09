package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ui.DefaultTimeBar
import com.google.android.exoplayer2.ui.TimeBar
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Touch controls of the phone player (YouTube app style):
 * single tap toggles the controls, double tap on the left/right third seeks, a time bar at the bottom.
 * In [shortsMode] a tap pauses and a vertical swipe switches to the next/previous short.
 *
 * The view only draws and reports user actions. Playback state comes from [update].
 */
class PlayerControlsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    interface Callbacks {
        fun onToggleControls()
        fun onPlayPause()
        fun onPrevious()
        fun onNext()
        fun onSeekBy(deltaMs: Long)
        fun onSeekTo(positionMs: Long)
        fun onScrubbing(positionMs: Long)
        fun onFullscreen()
        fun onCollapse()
        fun onSettings()
        fun onBackgroundPlayback()
        fun onChapters()
        fun onSubtitles()
        fun onSubtitlesLong()
        /** Any interaction with visible controls (restarts the auto hide timer) */
        fun onInteraction()
        /** Shorts mode: vertical swipe, [next] is true for a swipe up */
        fun onSwipe(next: Boolean)
        /** Regular videos: swipe down on the video (minimize / leave fullscreen) */
        fun onSwipeDown()
    }

    var callbacks: Callbacks? = null
    var seekIncrementMs: Long = 10_000

    private val controlsRoot: View
    private val title: TextView
    private val playPause: ImageButton
    private val previous: ImageButton
    private val next: ImageButton
    private val time: TextView
    private val liveBadge: TextView
    private val fullscreen: ImageButton
    private val subtitles: ImageButton
    private val backgroundButton: ImageButton
    private val chapterPill: View
    private val chapterTitle: TextView
    private var chapters: List<Chapter> = emptyList()
    private var chapterIndex = -1
    private val timeBar: DefaultTimeBar
    private val seekBack: TextView
    private val seekForward: TextView
    private val centerIndicator: ImageView

    private var isScrubbing = false
    private var durationMs = C.TIME_UNSET
    private var accumulatedSeekMs = 0L
    private var accumulatedDirection = 0
    private val hideSeekIndicators = Runnable { resetSeekIndicators() }
    private var isPlaying = false

    /**
     * Shorts mode (YouTube Shorts style): no controls, a tap pauses, a vertical swipe opens the next/previous short.
     */
    var shortsMode: Boolean = false
        set(value) {
            field = value
            if (value) showControls(false)
            updateCenterIndicator()
        }

    val isControlsShown: Boolean
        get() = controlsRoot.visibility == View.VISIBLE

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (shortsMode) {
                callbacks?.onPlayPause()
                return true
            }
            // Keep seeking while the user taps fast after a double tap (like the YouTube app)
            if (accumulatedDirection != 0 && directionOf(e.x) == accumulatedDirection) {
                seek(accumulatedDirection)
                return true
            }
            callbacks?.onToggleControls()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null) {
                return false
            }
            val dy = e2.y - e1.y
            val dx = e2.x - e1.x
            if (Math.abs(dy) <= Math.abs(dx) || Math.abs(dy) <= height / 8f) {
                return false
            }
            if (shortsMode) {
                callbacks?.onSwipe(next = dy < 0)
            } else if (dy > 0) {
                callbacks?.onSwipeDown()
            } else {
                return false
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (shortsMode) {
                callbacks?.onPlayPause()
                return true
            }
            val direction = directionOf(e.x)
            if (direction == 0) {
                callbacks?.onToggleControls()
            } else {
                seek(direction)
            }
            return true
        }
    })

    init {
        LayoutInflater.from(context).inflate(R.layout.view_player_controls, this, true)

        controlsRoot = findViewById(R.id.controls_root)
        title = findViewById(R.id.player_title)
        playPause = findViewById(R.id.play_pause)
        previous = findViewById(R.id.previous)
        next = findViewById(R.id.next)
        time = findViewById(R.id.time)
        liveBadge = findViewById(R.id.live_badge)
        fullscreen = findViewById(R.id.fullscreen)
        subtitles = findViewById(R.id.subtitles_button)
        timeBar = findViewById(R.id.time_bar)
        seekBack = findViewById(R.id.seek_back_indicator)
        seekForward = findViewById(R.id.seek_forward_indicator)
        centerIndicator = findViewById(R.id.center_indicator)
        centerIndicator.setImageResource(R.drawable.ic_player_play)

        playPause.setOnClickListener { callbacks?.onPlayPause(); callbacks?.onInteraction() }
        previous.setOnClickListener { callbacks?.onPrevious() }
        next.setOnClickListener { callbacks?.onNext() }
        fullscreen.setOnClickListener { callbacks?.onFullscreen() }
        findViewById<View>(R.id.collapse).setOnClickListener { callbacks?.onCollapse() }
        findViewById<View>(R.id.settings_button).setOnClickListener { callbacks?.onSettings() }
        backgroundButton = findViewById(R.id.background_button)
        backgroundButton.setOnClickListener { callbacks?.onBackgroundPlayback() }
        chapterPill = findViewById(R.id.chapter_pill)
        chapterTitle = findViewById(R.id.chapter_title)
        chapterPill.setOnClickListener { callbacks?.onChapters() }
        subtitles.setOnClickListener { callbacks?.onSubtitles(); callbacks?.onInteraction() }
        subtitles.setOnLongClickListener { callbacks?.onSubtitlesLong(); true }

        timeBar.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) {
                isScrubbing = true
                updateTime(position)
                callbacks?.onScrubbing(position)
                callbacks?.onInteraction()
            }

            override fun onScrubMove(timeBar: TimeBar, position: Long) {
                updateTime(position)
                callbacks?.onScrubbing(position)
            }

            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                isScrubbing = false
                if (!canceled) {
                    callbacks?.onSeekTo(position)
                }
                callbacks?.onInteraction()
            }
        })

        showControls(false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    fun showControls(show: Boolean) {
        controlsRoot.visible(show && !shortsMode)
    }

    fun setTitle(text: CharSequence?) {
        title.text = text
    }

    /** Background playback mode (PlayerConstants.BACKGROUND_MODE_*): icon of its button */
    fun setBackgroundMode(mode: Int) {
        backgroundButton.setImageResource(
            when (mode) {
                PlayerConstants.BACKGROUND_MODE_PIP -> R.drawable.ic_player_pip
                PlayerConstants.BACKGROUND_MODE_SOUND -> R.drawable.ic_player_headphones
                else -> R.drawable.ic_player_background_off
            }
        )
    }

    fun setFullscreen(isFullscreen: Boolean) {
        fullscreen.setImageResource(if (isFullscreen) R.drawable.ic_player_fullscreen_exit else R.drawable.ic_player_fullscreen)
        title.visibility = if (isFullscreen) View.VISIBLE else View.INVISIBLE
    }

    fun setPlaying(isPlaying: Boolean) {
        this.isPlaying = isPlaying
        playPause.setImageResource(if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play)
        updateCenterIndicator()
    }

    /** Shorts mode: a play icon in the center while paused */
    private fun updateCenterIndicator() {
        centerIndicator.visibility = if (shortsMode && !isPlaying) View.VISIBLE else View.INVISIBLE
    }

    fun setEnded() {
        playPause.setImageResource(R.drawable.ic_player_replay)
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        subtitles.alpha = if (enabled) 1f else 0.6f
        subtitles.isActivated = enabled
    }

    /**
     * Marks (e.g. sponsor segments) shown as dots on the time bar.
     */
    fun setMarkers(markersMs: LongArray?) {
        if (markersMs == null || markersMs.isEmpty()) {
            timeBar.setAdGroupTimesMs(null, null, 0)
        } else {
            timeBar.setAdGroupTimesMs(markersMs, BooleanArray(markersMs.size), markersMs.size)
        }
    }

    fun update(positionMs: Long, bufferedMs: Long, durationMs: Long, isLive: Boolean) {
        this.durationMs = durationMs
        liveBadge.visible(isLive)

        if (isScrubbing) {
            return
        }

        val hasDuration = durationMs != C.TIME_UNSET && durationMs > 0
        timeBar.isEnabled = hasDuration
        timeBar.setDuration(if (hasDuration) durationMs else 0)
        timeBar.setPosition(positionMs.coerceAtLeast(0))
        timeBar.setBufferedPosition(bufferedMs.coerceAtLeast(0))
        updateTime(positionMs)
    }

    private fun updateTime(positionMs: Long) {
        val hasDuration = durationMs != C.TIME_UNSET && durationMs > 0
        time.text = if (hasDuration) "${formatTime(positionMs)} / ${formatTime(durationMs)}" else formatTime(positionMs)
        updateChapter(positionMs)
    }

    /** Chapters of the video (empty: no chapter pill) */
    fun setChapters(chapters: List<Chapter>) {
        this.chapters = chapters
        chapterIndex = -1
        chapterPill.visible(chapters.isNotEmpty())
        updateChapter(timeBarPosition)
    }

    private var timeBarPosition = 0L

    /** The pill shows the chapter at the position (also while scrubbing) */
    private fun updateChapter(positionMs: Long) {
        timeBarPosition = positionMs
        if (chapters.isEmpty()) {
            return
        }
        val index = Chapter.indexAt(chapters, positionMs).coerceAtLeast(0)
        if (index != chapterIndex) {
            chapterIndex = index
            chapterTitle.text = chapters[index].title
        }
    }

    /** -1 left third, 1 right third, 0 center */
    private fun directionOf(x: Float): Int = when {
        x < width / 3f -> -1
        x > width * 2 / 3f -> 1
        else -> 0
    }

    private fun seek(direction: Int) {
        if (accumulatedDirection != direction) {
            accumulatedSeekMs = 0
        }
        accumulatedDirection = direction
        accumulatedSeekMs += seekIncrementMs
        callbacks?.onSeekBy(direction * seekIncrementMs)

        val indicator = if (direction < 0) seekBack else seekForward
        val other = if (direction < 0) seekForward else seekBack
        other.visibility = View.INVISIBLE
        indicator.text = context.getString(R.string.seek_seconds, (accumulatedSeekMs / 1_000).toInt())
        indicator.visibility = View.VISIBLE

        removeCallbacks(hideSeekIndicators)
        postDelayed(hideSeekIndicators, 800)
    }

    private fun resetSeekIndicators() {
        seekBack.visibility = View.INVISIBLE
        seekForward.visibility = View.INVISIBLE
        accumulatedSeekMs = 0
        accumulatedDirection = 0
    }

    companion object {
        fun formatTime(timeMs: Long): String {
            val totalSeconds = (timeMs.coerceAtLeast(0) + 500) / 1000
            val seconds = totalSeconds % 60
            val minutes = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return if (hours > 0) {
                String.format("%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format("%d:%02d", minutes, seconds)
            }
        }
    }
}
