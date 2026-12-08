package com.liskovsoft.smartyoutubetv2.mobile.ui.base

import android.os.Bundle
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity
import com.liskovsoft.smartyoutubetv2.mobile.R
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
        if (isPartOfViewStack) {
            viewManager.addTop(this)
        }
    }

    /**
     * Back navigation: return to the parent view or leave the app like any other phone app.
     */
    override fun finish() {
        if (!viewManager.hasParentView(this)) {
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
}
