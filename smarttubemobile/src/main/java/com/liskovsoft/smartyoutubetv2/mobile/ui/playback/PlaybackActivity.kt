package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.app.Dialog
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Rational
import android.view.Gravity
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ControlDispatcher
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection
import com.google.android.exoplayer2.video.VideoListener
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.ChatReceiver
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView
import com.liskovsoft.smartyoutubetv2.common.exoplayer.controller.ExoPlayerController
import com.liskovsoft.smartyoutubetv2.common.exoplayer.controller.PlayerView
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.SubtitleManager
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.selector.RestoreTrackSelector
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData
import com.liskovsoft.smartyoutubetv2.mobile.BackgroundPlayback
import java.lang.ref.WeakReference
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.PageTransition
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivityPlaybackBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.hintIfNotAvailable
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.isTablet
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.limitContentWidth
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadThumbnail
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ScrollEndListener
import com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer.MiniPlayer
import java.io.InputStream
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Watch page of the phone app: player on top, details and suggestions below,
 * fullscreen player in landscape. Shorts play full screen, swiping up/down opens the next/previous short.
 * Tablets: two columns in landscape (player and details | suggestions), fullscreen only with the button.
 * Back, the collapse button or a swipe down minimize the watch page into the [MiniPlayer].
 *
 * Implements the shared [PlaybackView]. All playback logic (format selection, suggestions, history,
 * SponsorBlock, playback modes...) lives in the controllers of the shared [PlaybackPresenter],
 * this class mirrors what the TV PlaybackFragment does with a touch UI instead of Leanback.
 */
class PlaybackActivity : MobileActivity(), PlaybackView, PlayerControlsView.Callbacks, FeedCallbacks,
    WatchAdapter.HeaderActions, MiniPlayer.Host {

    private lateinit var binding: ActivityPlaybackBinding
    private lateinit var presenter: PlaybackPresenter
    private lateinit var exoController: ExoPlayerController
    private lateinit var initializer: ExoPlayerInitializer
    private lateinit var watchAdapter: WatchAdapter
    /** Details column of the two column layout (header only, no suggestions) */
    private lateinit var detailsAdapter: WatchAdapter
    private lateinit var orientationListener: OrientationEventListener

    private var player: SimpleExoPlayer? = null
    private var subtitleManager: SubtitleManager? = null
    private var mediaSession: MediaSessionCompat? = null
    private var mediaSessionConnector: MediaSessionConnector? = null

    private val handler = Handler(Looper.getMainLooper())
    private val buttonStates = HashMap<Int, Int>()
    private var isEngineBlockedState = false
    private var isControlsShownPreviously: Boolean? = null
    private var videoAspectRatio = 16f / 9f
    private var aspectRatioOverride = 0f
    private var pixelRatio = 1f
    private var selectedVideoId: String? = null
    private var defaultSystemUiFlags = 0
    private var channelIconUrl: String? = null

    private val chatAdapter = LiveChatAdapter()
    private var chatReceiver: ChatReceiver? = null
    /** The chat follows new messages until the user scrolls up to read older ones */
    private var isChatFollowing = true

    /** The watch page is minimized, the player keeps running for the mini player of the other screens */
    private var isMiniMode = false

    /** Shorts are shown full screen with a vertical pager (YouTube Shorts style) */
    private var isShortsMode = false

    /** Tablets don't rotate for the fullscreen mode */
    private var isTabletFullscreen = false

    /** Orientation forced by the fullscreen button. Released once the device is turned that way. */
    private var forcedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    private val progressUpdater = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, PROGRESS_UPDATE_MS)
        }
    }

    // ExoPlayerController reports the selected quality here. Not shown yet.
    private val qualityInfoView = object : PlayerView {
        override fun setQualityInfo(info: String?) = Unit
        override fun setVideo(video: Video?) = Unit
    }

    override val isBelowWatchPage: Boolean = false

    /** First start after onCreate (see [PageTransition.playEnter]) */
    private var isNewPage = true

    /** The page slides down before it's closed (see [PageTransition]) */
    private var isClosing = false

    override val themeResId: Int
        get() = R.style.Theme_SmartTubeMobile_Player

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null) // don't restore the fragment/view state of a killed player

        binding = ActivityPlaybackBinding.inflate(layoutInflater)
        setContentView(binding.root)
        defaultSystemUiFlags = window.decorView.systemUiVisibility

        selectedVideoId = savedInstanceState?.getString(SELECTED_VIDEO_ID)

        initializer = ExoPlayerInitializer(this)
        presenter = PlaybackPresenter.instance(this)
        presenter.setView(this)
        exoController = ExoPlayerController(this, presenter)

        // Fix open previous video
        if (presenter.video != null) {
            selectedVideoId = null
        }

        binding.controls.callbacks = this
        initShortsOverlay()
        binding.controls.seekIncrementMs = PlayerData.instance(this).seekIncrementMs.toLong()

        watchAdapter = WatchAdapter(this, this)
        binding.watchList.layoutManager = LinearLayoutManager(this)
        binding.watchList.adapter = watchAdapter
        binding.watchList.addOnScrollListener(ScrollEndListener(threshold = 4) {
            watchAdapter.lastCardVideo()?.let(presenter::onScrollEnd)
        })
        binding.watchList.limitContentWidth()

        detailsAdapter = WatchAdapter(this, this)
        binding.detailsList.layoutManager = LinearLayoutManager(this)
        binding.detailsList.adapter = detailsAdapter

        binding.chat.chatList.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.chat.chatList.adapter = chatAdapter
        binding.chat.chatList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            private var isUserScroll = false

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    isUserScroll = true
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE && isUserScroll) {
                    isUserScroll = false
                    isChatFollowing = !recyclerView.canScrollVertically(1)
                }
            }
        })
        binding.chat.chatClose.setOnClickListener { closeChat() }

        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) = releaseForcedOrientationIfNeeded(degrees)
        }

        applyLayout()

        presenter.onViewInitialized()

        selectedVideoId?.let { presenter.openVideo(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Restore the video if the activity is killed in background
        outState.putString(SELECTED_VIDEO_ID, video?.videoId)
    }

    // region Lifecycle (same order as the TV PlaybackFragment)

    override fun onStart() {
        super.onStart()
        showOverlay(false)
        if (Build.VERSION.SDK_INT > 23) {
            initializePlayer()
        }
        visible = WeakReference(this)
        restoreFromMiniPlayer()
        PageTransition.playEnter(this, binding.root, isNewPage) // opened or expanded: slide up over the previous screen
        isNewPage = false
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT <= 23 || player == null) {
            initializePlayer()
        }

        // NOTE: multiple shared controllers rely on this call
        presenter.onViewResumed()

        blockEngine(false) // reset background mode
        handler.post(progressUpdater)
        isInForeground = true
        updatePipParams() // the background mode could have been changed in the settings
        binding.controls.setBackgroundMode(BackgroundPlayback.mode(this))
    }

    override fun onPause() {
        super.onPause()
        isInForeground = false
        presenter.onViewPaused()

        if (Build.VERSION.SDK_INT <= 23) {
            maybeReleasePlayer()
        }
        handler.removeCallbacks(progressUpdater)
    }

    override fun onStop() {
        super.onStop()
        if (visible?.get() === this) {
            visible = null
        }
        if (Build.VERSION.SDK_INT > 23) {
            maybeReleasePlayer()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        PageTransition.release()
        if (MiniPlayer.host === this) {
            MiniPlayer.hide()
        }
        orientationListener.disable()
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        if (presenter.view === this) {
            presenter.onViewDestroyed()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyLayout()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            showOverlay(false)
        }
        applyLayout()
    }

    /**
     * HOME pressed: continue playback in background or picture-in-picture, depending on the player settings.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()

        // Minimized (the mini player plays on the other screens) or closing: not a background playback
        if (isFinishing || isMiniMode || isClosing || viewManager.isNewViewPending) {
            return
        }

        when (PlayerData.instance(this).backgroundMode) {
            PlayerConstants.BACKGROUND_MODE_PIP -> {
                // Android 12+ enters picture-in-picture by itself (auto enter, smooth with the home gesture)
                if (isAutoEnterPip || enterPip()) {
                    blockEngine(true)
                    viewManager.blockTop(this)
                }
            }
            PlayerConstants.BACKGROUND_MODE_SOUND -> {
                blockEngine(true)
                viewManager.blockTop(this)
            }
        }
    }

    /**
     * Back pressed or closed by the presenter.
     */
    override fun finish() {
        if (isBackPressed && isFullscreen() && !isInPIPMode) {
            resetBackState()
            setFullscreen(false)
            return
        }

        // Back on the watch page: continue in the mini player (YouTube app behaviour)
        if (isBackPressed && canMinimize()) {
            resetBackState()
            minimize()
            return
        }

        // Closed while visible: the page slides down over the previous screen
        if (isInForeground && !isInPIPMode && viewManager.hasParentView(this) && PageTransition.isEnabled()) {
            if (!isClosing) {
                isClosing = true
                PageTransition.playExit(this, binding.root) { finishNow() }
            }
            return
        }

        finishNow()
    }

    private fun finishNow() {
        isClosing = false
        super.finish()
    }

    override fun finishReally() {
        super.finishReally()

        if (Build.VERSION.SDK_INT > 23) {
            maybeReleasePlayer()
        }
        presenter.onFinish()
    }

    // endregion

    // region Engine

    private fun initializePlayer() {
        if (player != null) {
            return
        }

        createPlayer()
        createMediaSession()

        presenter.setView(this) // could be replaced by another player instance
        presenter.onEngineInitialized()
    }

    private fun createPlayer() {
        val trackSelector = RestoreTrackSelector(AdaptiveTrackSelection.Factory())
        exoController.setTrackSelector(trackSelector)

        val newPlayer = initializer.createPlayer(this, PhoneRenderersFactory(this), trackSelector)
        exoController.setPlayer(newPlayer)
        exoController.setPlayerView(qualityInfoView)

        newPlayer.setVideoSurfaceView(binding.surface)
        newPlayer.addVideoListener(videoListener)
        newPlayer.addListener(playerListener)

        val subtitles = SubtitleManager(binding.subtitles)
        newPlayer.textComponent?.addTextOutput(subtitles)
        subtitleManager = subtitles

        pixelRatio = PlayerTweaksData.instance(this).pixelRatio
        player = newPlayer
    }

    private fun createMediaSession() {
        val currentPlayer = player ?: return

        // Notification and lock screen controls, headset buttons
        val session = MediaSessionCompat(applicationContext, packageName)
        session.isActive = !PlayerTweaksData.instance(this).isPlaybackNotificationsDisabled
        val connector = MediaSessionConnector(session)

        try {
            connector.setPlayer(currentPlayer)
        } catch (e: NoSuchMethodError) {
            session.release()
            return
        }

        connector.setMediaMetadataProvider {
            val item = video ?: return@setMediaMetadataProvider null
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, item.videoId)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, item.getTitleFull())
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, item.getTitleFull())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, item.getAuthor())
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, Helpers.toString(item.getSecondTitleFull()))
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, item.getCardImageUrl())
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, getDurationMs())
                .build()
        }
        connector.setQueueNavigator(queueNavigator)

        mediaSession = session
        mediaSessionConnector = connector
    }

    private val queueNavigator = object : MediaSessionConnector.QueueNavigator {
        override fun getSupportedQueueNavigatorActions(player: Player): Long =
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_SKIP_TO_NEXT

        override fun onTimelineChanged(player: Player) = Unit
        override fun onCurrentWindowIndexChanged(player: Player) = Unit
        override fun getActiveQueueItemId(player: Player?): Long = 0
        override fun onSkipToPrevious(player: Player, controlDispatcher: ControlDispatcher) {
            presenter.onPreviousClicked()
        }

        override fun onSkipToQueueItem(player: Player, controlDispatcher: ControlDispatcher, id: Long) = Unit
        override fun onSkipToNext(player: Player, controlDispatcher: ControlDispatcher) {
            presenter.onNextClicked()
        }

        override fun onCommand(
            player: Player, controlDispatcher: ControlDispatcher, command: String, extras: Bundle?, cb: ResultReceiver?
        ): Boolean = false
    }

    /** Media notification (and the service that keeps the playback alive in the background) */
    private fun updateNotification() {
        val currentPlayer = player ?: return
        val session = mediaSession
        val item = video
        val state = currentPlayer.playbackState
        if (session == null || item == null || state == Player.STATE_IDLE || !session.isActive) {
            return
        }
        PlaybackNotification.show(this, session.sessionToken, item, currentPlayer.playWhenReady && state != Player.STATE_ENDED)
    }

    private fun maybeReleasePlayer() {
        if (isEngineBlocked) {
            return
        }
        releasePlayer()
    }

    private fun releasePlayer() {
        val currentPlayer = player ?: return

        presenter.onEngineReleased()

        PlaybackNotification.hide(this)
        mediaSessionConnector?.setPlayer(null)
        mediaSessionConnector?.setMediaMetadataProvider(null)
        mediaSessionConnector?.setQueueNavigator(null)
        mediaSessionConnector = null
        mediaSession?.let {
            it.isActive = false
            it.release()
        }
        mediaSession = null

        currentPlayer.removeVideoListener(videoListener)
        currentPlayer.removeListener(playerListener)
        subtitleManager?.let { currentPlayer.textComponent?.removeTextOutput(it) }
        subtitleManager = null

        initializer.release()
        exoController.release() // releases the player as well
        player = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private val videoListener = object : VideoListener {
        override fun onVideoSizeChanged(width: Int, height: Int, unappliedRotationDegrees: Int, pixelWidthHeightRatio: Float) {
            if (width > 0 && height > 0) {
                videoAspectRatio = width * pixelWidthHeightRatio / height
                applyAspectRatio()
                updatePipParams()
            }
        }

        override fun onRenderedFirstFrame() {
            binding.backgroundImage.visible(false)
        }
    }

    private val playerListener = object : Player.EventListener {
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            binding.buffering.visible(buffering && playWhenReady)

            if (playbackState == Player.STATE_ENDED) {
                binding.controls.setEnded()
            } else {
                binding.controls.setPlaying(playWhenReady)
            }

            updateNotification()
            updatePipParams()

            val keepScreenOn = playWhenReady && playbackState != Player.STATE_ENDED && playbackState != Player.STATE_IDLE
            if (keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            updateProgress()
        }
    }

    private fun updateProgress() {
        val currentPlayer = player ?: return
        val duration = exoController.durationMs
        binding.controls.update(
            exoController.positionMs,
            currentPlayer.bufferedPosition,
            if (duration > 0) duration else C.TIME_UNSET,
            video?.isLive == true
        )
    }

    private fun applyAspectRatio() {
        val ratio = if (aspectRatioOverride > 0) aspectRatioOverride else videoAspectRatio
        binding.contentFrame.setAspectRatio(ratio * pixelRatio)
    }

    // endregion

    // region Layout: portrait watch page / fullscreen

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun isFullscreen(): Boolean = if (isTablet()) isTabletFullscreen else isLandscape()

    private fun applyLayout() {
        val pip = isInPIPMode
        val fullscreen = isFullscreen() || pip
        val shorts = isShortsMode && !pip
        val twoColumns = isTablet() && isLandscape() && !fullscreen && !shorts

        binding.root.orientation = if (twoColumns) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        binding.mainColumn.layoutParams = (binding.mainColumn.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (twoColumns) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            height = if (twoColumns || fullscreen || shorts) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
            weight = if (twoColumns) MAIN_COLUMN_WEIGHT else 0f
        }
        binding.watchArea.layoutParams = (binding.watchArea.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (twoColumns) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            height = if (twoColumns) ViewGroup.LayoutParams.MATCH_PARENT else 0
            weight = if (twoColumns) 1f - MAIN_COLUMN_WEIGHT else 1f
        }

        val params = binding.playerContainer.layoutParams
        if (fullscreen || shorts) {
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            val width = resources.displayMetrics.widthPixels * (if (twoColumns) MAIN_COLUMN_WEIGHT else 1f)
            params.height = (width * 9f / 16f).toInt()
        }
        binding.playerContainer.layoutParams = params

        binding.detailsList.visible(twoColumns)
        watchAdapter.showHeader = !twoColumns
        binding.watchArea.visible(!fullscreen && !shorts)
        binding.controls.setFullscreen(fullscreen && !pip)
        binding.controls.visible(!pip)
        binding.controls.shortsMode = shorts
        binding.shorts.root.visible(shorts)
        applyChatLayout(fullscreen, pip)

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (fullscreen && !pip) {
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        } else {
            defaultSystemUiFlags
        }
    }

    /**
     * Fullscreen button: rotate like the YouTube app. The rotation is locked until the user turns
     * the device that way, then auto rotation works again.
     */
    private fun setFullscreen(fullscreen: Boolean) {
        if (isTablet()) {
            isTabletFullscreen = fullscreen
            applyLayout()
            return
        }

        forcedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        requestedOrientation = forcedOrientation
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }
    }

    private fun releaseForcedOrientationIfNeeded(degrees: Int) {
        if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) {
            return
        }

        val devicePortrait = degrees < 20 || degrees > 340
        val deviceLandscape = degrees in 70..110 || degrees in 250..290

        val reached = when (forcedOrientation) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> devicePortrait
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> deviceLandscape
            else -> true
        }

        if (reached) {
            forcedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            orientationListener.disable()
        }
    }

    private fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT < 26 || !Helpers.isPictureInPictureSupported(this) || isInPIPMode) {
            return false
        }

        return try {
            enterPictureInPictureMode(pipParams(autoEnter = false))
        } catch (e: Exception) {
            false
        }
    }

    /** Picture-in-picture would be entered by Android itself when the user leaves the app (Android 12+) */
    private var isAutoEnterPip = false

    /**
     * Android 12+: picture-in-picture starts by itself when the user leaves the watch page to the home screen
     * (the system animates the video into the window). Only while the watch page is shown and plays.
     */
    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < 31 || !Helpers.isPictureInPictureSupported(this)) {
            return
        }

        val currentPlayer = player
        val autoEnter = PlayerData.instance(this).backgroundMode == PlayerConstants.BACKGROUND_MODE_PIP &&
                isInForeground && !isMiniMode && !isClosing && !isShortsMode &&
                currentPlayer != null && currentPlayer.playWhenReady && currentPlayer.playbackState != Player.STATE_ENDED
        isAutoEnterPip = autoEnter
        try {
            setPictureInPictureParams(pipParams(autoEnter))
        } catch (e: Exception) {
            isAutoEnterPip = false
        }
    }

    @RequiresApi(26)
    private fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val ratio = videoAspectRatio.coerceIn(0.42f, 2.38f) // allowed by the system: 1/2.39 .. 2.39
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))

        // The video moves from its place into the window
        val bounds = Rect()
        if (binding.surface.getGlobalVisibleRect(bounds)) {
            builder.setSourceRectHint(bounds)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(false) // video: crossfade instead of stretching the old frame
        }
        return builder.build()
    }

    // endregion

    // region Mini player

    private fun canMinimize(): Boolean =
        !isInPIPMode && !isShortsMode && !viewManager.isPlayerOnlyModeEnabled && viewManager.hasParentView(this)

    /**
     * Shows the previous screen and keeps the player running (same mechanism as the background playback
     * of the TV app: the engine is blocked, so it isn't released when the activity is stopped).
     */
    private fun minimize(openNext: (() -> Unit)? = null) {
        if (isMiniMode) {
            return
        }
        isMiniMode = true
        updatePipParams()
        showOverlay(false)
        // The page slides down over the previous screen, then the mini player comes in
        PageTransition.playExit(this, binding.root) {
            blockEngine(true)
            MiniPlayer.show(this)
            if (openNext != null) {
                openNext() // the watch page stays in the view stack: back on that screen returns to it
            } else {
                viewManager.startParentView(this) // the player activity lives in its own task and stays alive
            }
        }
    }

    /**
     * Another screen (channel, search) is opened from the watch page: the player continues in the mini
     * player of that screen instead of being stopped (YouTube app behaviour).
     */
    private fun minimizeAndOpen(open: () -> Unit): Boolean {
        if (isMiniMode || isClosing || isFinishing || !canMinimize()) {
            return false
        }
        if (isFullscreen()) {
            setFullscreen(false)
        }
        minimize(open)
        return true
    }

    private fun restoreFromMiniPlayer() {
        if (!isMiniMode) {
            return
        }
        isMiniMode = false
        MiniPlayer.hide()
        // The mini player rendered on its own surface
        player?.setVideoSurfaceView(binding.surface)
    }

    override val exoPlayer: SimpleExoPlayer?
        get() = player

    override val currentVideo: Video?
        get() = video

    override fun onMiniPlayPause() = onPlayPause()

    override fun onMiniExpand() {
        viewManager.startView(PlaybackView::class.java)
    }

    override fun onMiniClose() {
        isMiniMode = false
        MiniPlayer.hide()
        blockEngine(false)
        setPlayWhenReady(false)
        releasePlayer() // saves the position (history)
        presenter.onFinish()
        finishWithoutParent() // not part of the view stack anymore
    }

    // endregion

    // region Live chat

    /**
     * Portrait: the chat replaces the suggestions below the player (closable).
     * Fullscreen: transparent overlay on the right side of the video, below the controls.
     */
    private fun applyChatLayout(fullscreen: Boolean, pip: Boolean) {
        val panel = binding.chat.root
        val target: ViewGroup = if (fullscreen) binding.playerContainer else binding.watchArea

        if (panel.parent !== target) {
            (panel.parent as? ViewGroup)?.removeView(panel)
            if (fullscreen) {
                val width = minOf(dp(320), resources.displayMetrics.widthPixels * 2 / 5)
                val params = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END)
                binding.playerContainer.addView(panel, binding.playerContainer.indexOfChild(binding.controls), params)
            } else {
                binding.watchArea.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }

        panel.setBackgroundColor(ContextCompat.getColor(this, if (fullscreen) R.color.st_chat_overlay else R.color.st_background))
        binding.chat.chatHeader.visible(!fullscreen)
        binding.chat.chatDivider.visible(!fullscreen)
        chatAdapter.isOverlay = fullscreen
        panel.visible(chatReceiver != null && !pip && !isShortsMode)

        if (chatAdapter.itemCount > 0) {
            binding.chat.chatList.scrollToPosition(chatAdapter.itemCount - 1)
        }
    }

    private fun addChatItem(item: ChatItem) {
        chatAdapter.add(item)
        // Messages come in bursts, before the list is laid out again: a flag instead of the visible positions
        if (isChatFollowing || chatAdapter.isOverlay) {
            binding.chat.chatList.scrollToPosition(chatAdapter.itemCount - 1)
        }
    }

    private fun closeChat() {
        // Same as the chat button of the TV player, also persists the choice
        presenter.onButtonClicked(CommonR.id.action_chat, PlayerUI.BUTTON_ON)
        setChatReceiver(null)
    }

    // endregion

    // region Shorts

    private fun initShortsOverlay() {
        val shorts = binding.shorts
        shorts.shortsLike.setOnClickListener { onHeaderButton(CommonR.id.action_thumbs_up) }
        shorts.shortsDislike.setOnClickListener { onHeaderButton(CommonR.id.action_thumbs_down) }
        shorts.shortsComments.setOnClickListener { onHeaderButton(CommonR.id.action_chat) }
        shorts.shortsShare.setOnClickListener { onHeaderButton(CommonR.id.action_share) }
        shorts.shortsMore.setOnClickListener { onSettings() }
        shorts.shortsChannel.setOnClickListener { onHeaderButton(CommonR.id.action_channel) }
    }

    private fun setShortsMode(shorts: Boolean) {
        if (isShortsMode == shorts) {
            return
        }
        isShortsMode = shorts
        if (shorts) {
            showOverlay(false)
        }
        applyLayout()
    }

    private fun updateShortsOverlay() {
        val item = video
        val shorts = binding.shorts
        shorts.shortsTitle.text = item?.getTitle()
        shorts.shortsAuthor.text = item?.getAuthor()
        shorts.shortsAvatar.loadAvatar(channelIconUrl)
        shorts.shortsLike.text = item?.likeCount?.takeIf { it.isNotEmpty() } ?: getString(R.string.like)

        val liked = getButtonState(CommonR.id.action_thumbs_up) == PlayerUI.BUTTON_ON
        val disliked = getButtonState(CommonR.id.action_thumbs_down) == PlayerUI.BUTTON_ON
        setShortsActionSelected(shorts.shortsLike, liked)
        setShortsActionSelected(shorts.shortsDislike, disliked)
    }

    private fun setShortsActionSelected(view: TextView, selected: Boolean) {
        val color = if (selected) ContextCompat.getColor(this, R.color.st_red) else 0xFFFFFFFF.toInt()
        view.compoundDrawablesRelative.filterNotNull().forEach { it.mutate().setTint(color) }
    }

    override fun onSwipe(next: Boolean) {
        if (next) presenter.onNextClicked() else presenter.onPreviousClicked()
    }

    override fun onSwipeDown() = onCollapse()

    // endregion

    // region PlayerControlsView.Callbacks

    override fun onToggleControls() {
        showOverlay(!isOverlayShown)
    }

    override fun onPlayPause() {
        val currentPlayer = player ?: return
        if (currentPlayer.playbackState == Player.STATE_ENDED) {
            setPositionMs(0)
            presenter.onPlayClicked()
            setPlayWhenReady(true)
            return
        }
        // Like the leanback glue of the TV app: toggle the player, then notify the controllers
        if (getPlayWhenReady()) {
            setPlayWhenReady(false)
            presenter.onPauseClicked()
        } else {
            setPlayWhenReady(true)
            presenter.onPlayClicked()
        }
    }

    override fun onPrevious() {
        presenter.onPreviousClicked()
    }

    override fun onNext() {
        presenter.onNextClicked()
    }

    override fun onSeekBy(deltaMs: Long) {
        if (!containsMedia()) return
        showOverlay(false)
        val duration = getDurationMs()
        var target = getPositionMs() + deltaMs
        if (duration > 0) target = target.coerceAtMost(duration)
        setPositionMs(target.coerceAtLeast(0))
        presenter.onSeekEnd()
        updateProgress()
    }

    override fun onSeekTo(positionMs: Long) {
        setPositionMs(positionMs)
        presenter.onSeekEnd()
    }

    override fun onScrubbing(positionMs: Long) {
        presenter.onSeekPositionChanged(positionMs)
    }

    override fun onFullscreen() {
        setFullscreen(!isFullscreen())
    }

    override fun onCollapse() {
        when {
            isFullscreen() -> setFullscreen(false)
            canMinimize() -> minimize()
            else -> finish()
        }
    }

    override fun onSettings() {
        presenter.onButtonClicked(CommonR.id.lb_control_high_quality, PlayerUI.BUTTON_OFF)
    }

    override fun onBackgroundPlayback() {
        BackgroundPlayback.showDialog(this) {
            binding.controls.setBackgroundMode(BackgroundPlayback.mode(this))
            updatePipParams()
        }
    }

    override fun onSubtitles() {
        presenter.onButtonClicked(CommonR.id.lb_control_closed_captioning, getButtonState(CommonR.id.lb_control_closed_captioning))
    }

    override fun onSubtitlesLong() {
        presenter.onButtonLongClicked(CommonR.id.lb_control_closed_captioning, getButtonState(CommonR.id.lb_control_closed_captioning))
    }

    override fun onInteraction() {
        if (isOverlayShown) {
            presenter.onControlsShown(true) // restarts the auto hide timer
        }
    }

    // endregion

    // region FeedCallbacks (suggestions) and header actions

    override fun onVideoClicked(video: Video) {
        presenter.onSuggestionItemClicked(video)
    }

    override fun onVideoMenu(video: Video) {
        presenter.onSuggestionItemLongClicked(video)
    }

    override fun onScrollEnd(video: Video) {
        presenter.onScrollEnd(video)
    }

    override fun onHeaderButton(buttonId: Int) {
        if (buttonId == CommonR.id.action_channel && hintIfNotAvailable(ChannelView::class.java)) {
            return
        }
        presenter.onButtonClicked(buttonId, getButtonState(buttonId))
    }

    override fun onHeaderButtonLong(buttonId: Int) {
        presenter.onButtonLongClicked(buttonId, getButtonState(buttonId))
    }

    // endregion

    // region PlayerManager

    override fun setVideo(item: Video?) {
        exoController.setVideo(item)
        if (item != null) {
            binding.controls.setTitle(item.getTitleFull() ?: item.getTitle())
            if (watchAdapter.video?.videoId != item.videoId) {
                binding.watchList.scrollToPosition(0)
                binding.detailsList.scrollToPosition(0)
                channelIconUrl = null
            }
            setShortsMode(item.isShorts)
        }
        watchAdapter.setVideo(item)
        detailsAdapter.setVideo(item)
        updateShortsOverlay()
        mediaSessionConnector?.invalidateMediaSessionMetadata()
        updateNotification()
        if (isMiniMode) {
            MiniPlayer.notifyChanged()
        }
    }

    override fun getVideo(): Video? = if (::exoController.isInitialized) exoController.video else null

    override fun showBackground(url: String?) {
        if (url.isNullOrEmpty()) {
            binding.backgroundImage.visible(false)
            return
        }
        binding.backgroundImage.loadThumbnail(url)
        binding.backgroundImage.visible(true)
    }

    override fun showBackgroundColor(colorResId: Int) {
        binding.backgroundImage.visible(false)
        binding.playerContainer.setBackgroundColor(
            if (colorResId > 0) ContextCompat.getColor(this, colorResId) else 0xFF000000.toInt()
        )
    }

    override fun resetPlayerState() {
        exoController.resetPlayerState()
        binding.backgroundImage.visible(false)
        setSeekBarSegments(null)
    }

    override fun isEmbed(): Boolean = false

    override fun isEmbedMuted(): Boolean = false

    // endregion

    // region PlayerEngine

    override fun openSabr(formatInfo: MediaItemFormatInfo?) = exoController.openSabr(formatInfo)
    override fun openDash(formatInfo: MediaItemFormatInfo?) = exoController.openDash(formatInfo)
    override fun openDash(dashManifest: InputStream?) = exoController.openDash(dashManifest)
    override fun openDashUrl(dashManifestUrl: String?) = exoController.openDashUrl(dashManifestUrl)
    override fun openHlsUrl(hlsPlaylistUrl: String?) = exoController.openHlsUrl(hlsPlaylistUrl)
    override fun openUrlList(urlList: List<String>?) = exoController.openUrlList(urlList)
    override fun openMerged(formatInfo: MediaItemFormatInfo?, hlsPlaylistUrl: String?) = exoController.openMerged(formatInfo, hlsPlaylistUrl)
    override fun openMerged(dashManifest: InputStream?, hlsPlaylistUrl: String?) = exoController.openMerged(dashManifest, hlsPlaylistUrl)
    override fun getPositionMs(): Long = exoController.positionMs
    override fun setPositionMs(positionMs: Long) = exoController.setPositionMs(positionMs)
    override fun getDurationMs(): Long = exoController.durationMs
    override fun setPlayWhenReady(play: Boolean) = exoController.setPlayWhenReady(play)
    override fun getPlayWhenReady(): Boolean = exoController.playWhenReady
    override fun isPlaying(): Boolean = exoController.isPlaying
    override fun isLoading(): Boolean = exoController.isLoading
    override fun getVideoFormats(): List<FormatItem> = exoController.videoFormats
    override fun getAudioFormats(): List<FormatItem> = exoController.audioFormats
    override fun getSubtitleFormats(): List<FormatItem> = exoController.subtitleFormats
    override fun setFormat(option: FormatItem?) = exoController.selectFormat(option)
    override fun getVideoFormat(): FormatItem? = exoController.videoFormat
    override fun getAudioFormat(): FormatItem? = exoController.audioFormat
    override fun getSubtitleFormat(): FormatItem? = exoController.subtitleFormat
    override fun isEngineInitialized(): Boolean = player != null

    override fun restartEngine() {
        if (isDestroyed) {
            return
        }
        releasePlayer()
        initializePlayer()
    }

    override fun reloadPlayback() {
        if (player != null) {
            presenter.onEngineReleased()
            presenter.onEngineInitialized()
        }
    }

    override fun blockEngine(block: Boolean) {
        isEngineBlockedState = block
    }

    override fun isEngineBlocked(): Boolean = isEngineBlockedState

    override fun isInPIPMode(): Boolean = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode

    override fun containsMedia(): Boolean = exoController.containsMedia()
    override fun setSpeed(speed: Float) {
        exoController.speed = speed
        setButtonState(CommonR.id.action_video_speed, if (speed != 1.0f) PlayerUI.BUTTON_ON else PlayerUI.BUTTON_OFF)
    }

    override fun getSpeed(): Float = exoController.speed
    override fun setPitch(pitch: Float) { exoController.pitch = pitch }
    override fun getPitch(): Float = exoController.pitch
    override fun setVolume(volume: Float) { exoController.volume = volume }
    override fun getVolume(): Float = exoController.volume
    override fun setResizeMode(mode: Int) = binding.contentFrame.setResizeMode(mode)
    override fun getResizeMode(): Int = binding.contentFrame.resizeMode
    override fun setZoomPercents(percents: Int) = binding.contentFrame.setZoom(percents)

    override fun setAspectRatio(ratio: Float) {
        aspectRatioOverride = ratio
        applyAspectRatio()
    }

    // Rotation and flip need a TextureView (TV only option for now)
    override fun setRotationAngle(angle: Int) = Unit
    override fun setVideoFlipEnabled(enabled: Boolean) = Unit
    override fun setVideoGravity(gravity: Int) = Unit

    override fun getUnthrownError(): Throwable? = exoController.unthrownError

    // endregion

    // region PlayerUI

    override fun updateSuggestions(group: VideoGroup?) {
        if (group == null) return
        watchAdapter.update(group)
        if (group.isChapters) {
            setChapters(Chapter.from(group.videos.orEmpty()))
        }
    }

    override fun removeSuggestions(group: VideoGroup?) {
        if (group == null) return
        watchAdapter.remove(group)
        if (group.isChapters) {
            setChapters(emptyList())
        }
    }

    override fun getSuggestionsIndex(group: VideoGroup?): Int = if (group == null) -1 else watchAdapter.indexOf(group)

    override fun getSuggestionsByIndex(index: Int): VideoGroup? {
        if (video?.hasVideo() != true) return null
        return watchAdapter.groupAt(index)
    }

    override fun focusSuggestedItem(index: Int) = Unit

    override fun focusSuggestedItem(video: Video?) = watchAdapter.focus(video)

    override fun resetSuggestedPosition() = Unit

    override fun isSuggestionsEmpty(): Boolean = watchAdapter.isEmpty

    override fun clearSuggestions() {
        watchAdapter.clear()
        setChapters(emptyList())
    }

    // Chapters (pill in the controls, chapter list)

    private var chapters: List<Chapter> = emptyList()
    private var chapterSheet: Dialog? = null

    private fun setChapters(chapters: List<Chapter>) {
        this.chapters = chapters
        binding.controls.setChapters(if (video?.isLive == true) emptyList() else chapters)
        if (chapters.isEmpty()) {
            chapterSheet?.dismiss()
        }
    }

    /** The chapter pill of the controls: chapter list, a tap jumps to the chapter */
    override fun onChapters() {
        if (chapters.isEmpty()) {
            return
        }
        chapterSheet?.dismiss()
        chapterSheet = ChapterSheet.show(this, chapters, exoController.positionMs) { chapter ->
            setPositionMs(chapter.startMs)
            updateProgress()
        }.apply { setOnDismissListener { if (chapterSheet === this) chapterSheet = null } }
    }

    override fun showOverlay(show: Boolean) {
        if (show && isInPIPMode) {
            return
        }

        binding.controls.showControls(show && !isShortsMode)

        // Throttle: called very often by the controllers
        if (isControlsShownPreviously == show) {
            return
        }
        isControlsShownPreviously = show
        presenter.onControlsShown(show)
    }

    override fun isOverlayShown(): Boolean = binding.controls.isControlsShown

    /** On the phone the suggestions are always visible below the player (portrait). */
    override fun showSuggestions(show: Boolean) = showOverlay(show)

    override fun isSuggestionsShown(): Boolean = false

    override fun showControls(show: Boolean) = showOverlay(show)

    override fun isControlsShown(): Boolean = binding.controls.isControlsShown

    override fun getButtonState(buttonId: Int): Int = buttonStates[buttonId] ?: PlayerUI.BUTTON_OFF

    override fun setButtonState(buttonId: Int, buttonState: Int) {
        buttonStates[buttonId] = buttonState

        when (buttonId) {
            CommonR.id.lb_control_closed_captioning ->
                binding.controls.setSubtitlesEnabled(buttonState == PlayerUI.BUTTON_ON)
            CommonR.id.action_thumbs_up, CommonR.id.action_thumbs_down, CommonR.id.action_subscribe -> {
                watchAdapter.refreshHeader()
                detailsAdapter.refreshHeader()
                updateShortsOverlay()
            }
        }
    }

    override fun setChannelIcon(iconUrl: String?) {
        channelIconUrl = iconUrl
        watchAdapter.setChannelIcon(iconUrl)
        detailsAdapter.setChannelIcon(iconUrl)
        binding.shorts.shortsAvatar.loadAvatar(iconUrl)
    }

    override fun setSeekPreviewTitle(title: String?) = Unit

    override fun setNextTitle(nextVideo: Video?) = Unit

    override fun showDebugInfo(show: Boolean) = Unit

    override fun showSubtitles(show: Boolean) {
        subtitleManager?.show(show)
    }

    override fun loadStoryboard() = Unit

    override fun setTitle(title: String?) {
        binding.controls.setTitle(title)
    }

    override fun showProgressBar(show: Boolean) {
        // The player shows its own buffering state
        if (exoController.isLoading || exoController.isBuffering) {
            return
        }
        binding.buffering.visible(show)
    }

    override fun setSeekBarSegments(segments: List<SeekBarSegment>?) {
        val duration = getDurationMs()
        if (segments.isNullOrEmpty() || duration <= 0) {
            binding.controls.setMarkers(null)
            return
        }
        binding.controls.setMarkers(segments.map { (it.startProgress * duration).toLong() }.toLongArray())
    }

    override fun updateEndingTime() = Unit

    override fun setChatReceiver(chatReceiver: ChatReceiver?) {
        if (this.chatReceiver === chatReceiver) {
            return
        }
        this.chatReceiver?.setCallback(null)
        this.chatReceiver = chatReceiver
        chatAdapter.clear()
        isChatFollowing = true

        chatReceiver?.setCallback { item ->
            runOnUiThread {
                if (this.chatReceiver === chatReceiver && item != null) {
                    addChatItem(item)
                }
            }
        }

        val pip = isInPIPMode
        applyChatLayout(isFullscreen() || pip, pip)
    }

    // endregion

    // region Transitions

    /**
     * The watch page lives in its own task. Android animates every switch between tasks like opening or
     * leaving another app (and ignores custom animations for it), so the switches run without a system
     * animation. The theme has no starting window: the previous screen stays until the watch page is drawn.
     * On minimize the mini player of the other screens slides in. The starts into the player task are
     * handled in MobileApplication.
     */
    override fun startActivity(intent: Intent, options: Bundle?) {
        // Every screen started from here (parent view on minimize/close, channel...) is in the other task.
        // NO_USER_ACTION: not the user leaving the app (onUserLeaveHint, picture-in-picture/background playback).
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        super.startActivity(intent, options)
    }

    // endregion

    companion object {
        /** The watch page is the visible screen (starts from here leave the player task) */
        var isInForeground = false
            private set

        /** Started (also under a dialog) */
        private var visible: WeakReference<PlaybackActivity>? = null

        /**
         * Opens a screen over the visible watch page: the player is minimized first, [open] starts the screen.
         * @return false: no watch page to minimize, start the screen directly
         */
        fun minimizeAndOpen(open: () -> Unit): Boolean = visible?.get()?.minimizeAndOpen(open) ?: false

        private const val SELECTED_VIDEO_ID = "SelectedVideoId"
        private const val PROGRESS_UPDATE_MS = 500L
        /** Width of the player column of the two column layout (tablets) */
        private const val MAIN_COLUMN_WEIGHT = 0.65f
    }
}
