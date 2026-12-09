package com.liskovsoft.smartyoutubetv2.mobile.ui.base

import android.os.Bundle
import java.lang.ref.WeakReference
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer.MiniPlayer
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Base class of all phone activities.
 *
 * It extends the shared [MotherActivity] because :common relies on it (permission/result callbacks,
 * screensaver, locale handling), but switches off the TV specific behaviour:
 * - no fake TV density (the TV app scales everything to a 1920px wide "virtual" screen)
 * - no forced fullscreen, the phone keeps its status and navigation bars
 * - Material theme instead of the Leanback themes
 */
abstract class MobileActivity : MotherActivity() {
    /**
     * The TV screensaver dims the screen after a timeout. Phones have their own screen timeout,
     * so it's only kept where the player may need it.
     */
    protected open val isScreensaverAllowed: Boolean = false

    /**
     * Views tracked by the shared ViewManager (back navigation between views).
     * Splash and dialogs are not part of it, same as on TV.
     */
    protected open val isPartOfViewStack: Boolean = true

    /** Screens the watch page can be opened over: they are captured for its transition (see [PageTransition]) */
    protected open val isBelowWatchPage: Boolean
        get() = isPartOfViewStack

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!isScreensaverAllowed) {
            screensaverManager?.let {
                it.disable()
                it.setBlocked(true)
            }
        }
    }

    override fun initTheme() {
        setTheme(themeResId)
    }

    protected open val themeResId: Int
        get() = R.style.Theme_SmartTubeMobile

    override fun setTheme(resid: Int) {
        // MotherActivity layers this TV style (translucent bars) on top when fullscreen mode is off
        if (resid == CommonR.style.FitSystemWindows) {
            return
        }
        super.setTheme(resid)
    }

    override fun initDpi() {
        // Keep the real display density of the phone
    }

    override fun applyFullscreenModeIfNeeded() {
        // Phone UI keeps the system bars. The player handles fullscreen by itself.
    }

    override fun onResume() {
        super.onResume()
        if (isBelowWatchPage) {
            visible = WeakReference(this)
        }
        if (isPartOfViewStack) {
            if (shouldReturnToPlayer()) {
                viewManager.startView(PlaybackView::class.java)
                return
            }
            viewManager.addTop(this)
        }
    }

    /**
     * The watch page runs in its own task (see the manifest). When the app is opened again from the
     * launcher or the recents while a video was open, show the video like the YouTube app does.
     */
    private fun shouldReturnToPlayer(): Boolean {
        val playback = PlaybackPresenter.instance(this)
        return viewManager.topView == PlaybackView::class.java &&
                viewManager.getView(javaClass) != PlaybackView::class.java &&
                !viewManager.isNewViewPending &&
                !MiniPlayer.isActive &&
                playback.view != null &&
                !playback.isInPipMode
    }

    override fun onStart() {
        super.onStart()
        startedActivities++
    }

    override fun onPause() {
        super.onPause()
        if (visible?.get() === this) {
            visible = null
        }
    }

    override fun onStop() {
        super.onStop()
        startedActivities--
        if (startedActivities == 0) {
            onAppBackground()
        }
    }

    /**
     * No activity of the app is visible anymore (home button, screen off...). The mini player only
     * continues if background playback is enabled in the player settings.
     */
    private fun onAppBackground() {
        val host = MiniPlayer.host ?: return
        if (PlayerData.instance(this).backgroundMode == PlayerConstants.BACKGROUND_MODE_DEFAULT &&
            host.exoPlayer?.playWhenReady == true) {
            host.onMiniPlayPause()
        }
    }

    /**
     * Back navigation: return to the parent view or leave the app like any other phone app.
     */
    override fun finish() {
        if (!viewManager.hasParentView(this)) {
            MiniPlayer.close() // leaving the app stops the mini player
            moveTaskToBack(true)
        } else {
            finishReally()
        }
    }

    /**
     * Close this activity without touching the view stack.
     */
    protected fun finishWithoutParent() {
        super.finishReally()
    }

    override fun finishReally() {
        // Mandatory: keeps the ViewManager's activity stack in sync (same as the TV LeanbackActivity)
        viewManager.startParentView(this)
        super.finishReally()
    }

    companion object {
        private var visible: WeakReference<MobileActivity>? = null

        /** The screen in front, if the watch page can be opened over it */
        val screenBelowWatchPage: MobileActivity?
            get() = visible?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

        /** Started activities of the app. The next activity is started before the previous one is stopped. */
        private var startedActivities = 0
    }
}
