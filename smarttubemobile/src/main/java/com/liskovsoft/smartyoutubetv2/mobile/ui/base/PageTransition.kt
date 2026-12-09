package com.liskovsoft.smartyoutubetv2.mobile.ui.base

import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.view.doOnPreDraw
import androidx.interpolator.view.animation.FastOutSlowInInterpolator

/**
 * Watch page transitions in the style of the YouTube app: the page slides up over the current screen
 * and slides down again when it's minimized or closed.
 *
 * The watch page lives in its own task, so both screens are never on the screen together, and Android
 * ignores custom animations for task switches. The switches run without a system animation
 * (see MobileApplication and PlaybackActivity.startActivity) and the watch page animates in its own window:
 * - before the watch page is opened, the current screen is captured ([captureBelow]);
 * - the watch page shows it as window background and slides up over it ([playEnter]);
 * - minimize/close: the page slides down over it again, then the screen below is brought back ([playExit]).
 *
 * Needs PixelCopy (Android 8+). Off when the animations are switched off in the system settings.
 */
object PageTransition {
    private const val MAX_AGE_MS = 2_000L
    private const val CAPTURE_TIMEOUT_MS = 150L
    private const val MAX_START_DELAY_MS = 250L
    private const val ENTER_DURATION_MS = 300L
    private const val EXIT_DURATION_MS = 250L

    private val handler = Handler(Looper.getMainLooper())

    /** Captured screen, not yet taken by the watch page */
    private var pending: Bitmap? = null
    private var pendingMs = 0L

    /** Screen below the open watch page */
    private var below: Bitmap? = null

    /** The window background of the watch page while the screen below isn't shown */
    private var pageBackground: Drawable? = null

    fun isEnabled(): Boolean = Build.VERSION.SDK_INT >= 26 && ValueAnimator.areAnimatorsEnabled()

    /** The current screen, before the watch page is opened over it. [onDone] starts the watch page. */
    fun captureBelow(activity: Activity, onDone: () -> Unit) {
        val decor = activity.window.decorView
        if (!isEnabled() || decor.width == 0 || decor.height == 0) {
            onDone()
            return
        }

        // Runs once: copy finished or timeout, whichever comes first
        var done = false
        val finish: (Bitmap?) -> Unit = { bitmap ->
            if (!done) {
                done = true
                pending = bitmap
                pendingMs = SystemClock.uptimeMillis()
                onDone()
            }
        }
        handler.postDelayed({ finish(null) }, CAPTURE_TIMEOUT_MS)

        try {
            copyWindow(activity, finish)
        } catch (e: RuntimeException) { // IllegalArgumentException: the window has no surface...
            finish(null)
        }
    }

    /**
     * Watch page: called before it is drawn (opened or expanded from the mini player).
     * The page slides up over the captured screen. Without a capture it is shown as it is.
     * [isNewPage]: the page has its startup work to do (player, lists), the slide waits for it,
     * otherwise it would stall halfway.
     */
    fun playEnter(activity: Activity, page: View, isNewPage: Boolean) {
        val bitmap = pending?.takeIf { SystemClock.uptimeMillis() - pendingMs < MAX_AGE_MS }
        pending = null
        if (bitmap == null) {
            reset(activity, page) // slid out when it was minimized
            return
        }

        below = bitmap
        showBelow(activity, bitmap)

        page.animate().cancel()
        page.translationY = activity.resources.displayMetrics.heightPixels * 2f // below the screen, the window isn't laid out yet
        page.doOnPreDraw {
            page.translationY = page.rootView.height.toFloat()
            // The first frame shows the screen below only, the slide starts with the next one
            startWhenIdle(page, if (isNewPage) MAX_START_DELAY_MS else 0) {
                page.animate()
                    .translationY(0f)
                    .setDuration(ENTER_DURATION_MS)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .withEndAction { hideBelow(activity) } // no overdraw while watching
                    .start()
            }
        }
    }

    /**
     * Watch page is minimized or closed: the page slides down over the screen below, then [onDone]
     * switches to it (the same screen, so the switch isn't visible). Without a matching capture [onDone] runs at once.
     */
    fun playExit(activity: Activity, page: View, onDone: () -> Unit) {
        val bitmap = below
        val decor = activity.window.decorView
        if (!isEnabled() || bitmap == null || !matches(bitmap, decor)) {
            onDone()
            return
        }

        showBelow(activity, bitmap)
        page.animate().cancel()
        page.animate()
            .translationY(decor.height.toFloat())
            .setDuration(EXIT_DURATION_MS)
            .setInterpolator(FastOutSlowInInterpolator())
            .withEndAction(onDone)
            .start()
    }

    /**
     * Back to the normal state. Not done when the page is hidden: Android shows its screenshot of the task
     * when it comes back, and the slid out page (screen below only) blends with the slide up.
     */
    private fun reset(activity: Activity, page: View) {
        page.animate().cancel()
        page.translationY = 0f
        hideBelow(activity)
    }

    /** Watch page destroyed */
    fun release() {
        below = null
        pageBackground = null
    }

    private fun showBelow(activity: Activity, bitmap: Bitmap) {
        val window = activity.window
        val current = window.decorView.background
        if (current !is BelowDrawable) {
            pageBackground = current
        }
        window.setBackgroundDrawable(BelowDrawable(activity.resources, bitmap))
    }

    private fun hideBelow(activity: Activity) {
        val window = activity.window
        if (window.decorView.background is BelowDrawable) {
            window.setBackgroundDrawable(pageBackground)
        }
    }

    /** Same orientation as the window (the page could have been rotated since the capture) */
    private fun matches(bitmap: Bitmap, view: View): Boolean =
        view.width > 0 && view.height > 0 && (bitmap.width > bitmap.height) == (view.width > view.height)

    /** Runs [start] with the next frame once the main thread is idle, at the latest after [maxDelayMs] */
    private fun startWhenIdle(view: View, maxDelayMs: Long, start: () -> Unit) {
        var started = false
        val run = Runnable {
            if (!started) {
                started = true
                start()
            }
        }
        Looper.myQueue().addIdleHandler {
            view.postOnAnimation(run)
            false
        }
        if (maxDelayMs > 0) {
            view.postDelayed(run, maxDelayMs)
        } else {
            view.postOnAnimation(run)
        }
    }

    @RequiresApi(26)
    private fun copyWindow(activity: Activity, onDone: (Bitmap?) -> Unit) {
        val decor = activity.window.decorView
        val scale = scale(activity)
        val bitmap = Bitmap.createBitmap((decor.width * scale).toInt(), (decor.height * scale).toInt(), Bitmap.Config.ARGB_8888)
        PixelCopy.request(activity.window, bitmap, { result ->
            onDone(if (result == PixelCopy.SUCCESS) bitmap else null)
        }, handler)
    }

    /** Full size screenshots, half size on low memory devices */
    private fun scale(context: Context): Float {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return if (activityManager.isLowRamDevice) 0.5f else 1f
    }

    /** Window background of the watch page while the screen below is shown */
    private class BelowDrawable(resources: Resources, bitmap: Bitmap) : BitmapDrawable(resources, bitmap)
}
