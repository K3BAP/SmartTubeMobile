package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Intent
import android.os.Bundle
import androidx.multidex.MultiDexApplication
import androidx.work.Configuration
import com.liskovsoft.smartyoutubetv2.common.app.views.AppDialogView
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager
import com.liskovsoft.smartyoutubetv2.common.app.views.WebBrowserView
import com.liskovsoft.smartyoutubetv2.common.exoplayer.ExoMediaSourceFactory
import com.liskovsoft.smartyoutubetv2.common.prefs.NetworkData
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.PageTransition
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.BrowseActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.channel.ChannelActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.channel.ChannelUploadsActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.search.SearchActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.signin.SignInActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialog.AppDialogActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.PlaybackActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.splash.SplashActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.web.WebBrowserActivity
import org.conscrypt.Conscrypt
import java.security.Provider
import java.security.Security

/**
 * Phone counterpart of the TV app's MainApplication.
 *
 * The whole app logic (presenters, player engine, settings) lives in :common.
 * This class only wires the common view interfaces to the phone activities.
 */
class MobileApplication : MultiDexApplication(), Configuration.Provider {
    companion object {
        init {
            // Same as the TV app: less buffering on streams
            System.setProperty("http.keepAlive", "false")
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Initialize Conscrypt before any prefs are read (see TV MainApplication for details)
        val conscryptProvider: Provider? = try {
            Conscrypt.newProvider()
        } catch (e: Throwable) {
            null // UnsatisfiedLinkError
        }

        if (conscryptProvider != null && NetworkData.instance(this).isConscryptEnabled) {
            try {
                Security.insertProviderAt(conscryptProvider, 1)
            } catch (e: Throwable) {
                // UnsatisfiedLinkError
            }
        }

        setupViewManager()
        PhoneDefaults.apply(this)
        ExoMediaSourceFactory.installSabrLiveHead()
    }

    /**
     * The shared ViewManager starts all screens through the application context.
     *
     * The bottom sheet dialog and the watch page live in their own tasks: the system would animate every
     * switch to or from them like opening another app (custom animations are ignored for task switches).
     * These starts run without a system animation, the sheet and the watch page animate themselves.
     */
    override fun startActivity(intent: Intent) {
        startActivity(intent, null)
    }

    override fun startActivity(intent: Intent, options: Bundle?) {
        // A channel (or search) opened from the watch page: the video continues in the mini player
        if (intent.component?.className in screensWithMiniPlayer &&
            PlaybackActivity.minimizeAndOpen { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION), options) }) {
            return
        }

        withoutTaskAnimation(intent)

        // Opening the watch page: capture the current screen first, the page slides up over it (PageTransition)
        val below = MobileActivity.screenBelowWatchPage
        if (intent.component?.className == PlaybackActivity::class.java.name && below != null && PageTransition.isEnabled()) {
            PageTransition.captureBelow(below) { startActivityNow(intent, options) }
        } else {
            startActivityNow(intent, options)
        }
    }

    /** Screens with a mini player that can be opened from the watch page */
    private val screensWithMiniPlayer = setOf(
        ChannelActivity::class.java.name,
        ChannelUploadsActivity::class.java.name,
        SearchActivity::class.java.name
    )

    private fun startActivityNow(intent: Intent, options: Bundle?) {
        super.startActivity(intent, options)
    }

    private fun withoutTaskAnimation(intent: Intent): Intent {
        val target = intent.component?.className
        if (target == AppDialogActivity::class.java.name ||
            target == PlaybackActivity::class.java.name ||
            PlaybackActivity.isInForeground) { // e.g. a channel opened from the watch page
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        return intent
    }

    /**
     * Lazy WorkManager init (auto-init is removed in the manifest), same as the TV app.
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    private fun setupViewManager() {
        val viewManager = ViewManager.instance(this)

        viewManager.setRoot(BrowseActivity::class.java)
        viewManager.register(SplashView::class.java, SplashActivity::class.java) // root, no parent
        viewManager.register(BrowseView::class.java, BrowseActivity::class.java) // root, no parent
        viewManager.register(AppDialogView::class.java, AppDialogActivity::class.java, BrowseActivity::class.java)
        viewManager.register(PlaybackView::class.java, PlaybackActivity::class.java, BrowseActivity::class.java)

        viewManager.register(SearchView::class.java, SearchActivity::class.java, BrowseActivity::class.java)
        viewManager.register(ChannelView::class.java, ChannelActivity::class.java, BrowseActivity::class.java)
        viewManager.register(ChannelUploadsView::class.java, ChannelUploadsActivity::class.java, BrowseActivity::class.java)
        viewManager.register(SignInView::class.java, SignInActivity::class.java, BrowseActivity::class.java)
        viewManager.register(WebBrowserView::class.java, WebBrowserActivity::class.java, BrowseActivity::class.java)

        // Not implemented on the phone: AddDeviceView (remote control settings are hidden, see TvOnlySettings)
    }
}
