package com.liskovsoft.smartyoutubetv2.mobile.ui.splash

import android.content.Intent
import android.os.Bundle
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SplashPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity

/**
 * Entry point. The shared [SplashPresenter] handles the startup routine
 * (intents from other apps, bridges, backups) and then opens the browse view.
 */
class SplashActivity : MobileActivity(), SplashView {
    private var lastIntent: Intent? = null
    private lateinit var presenter: SplashPresenter

    override val isPartOfViewStack: Boolean = false

    override val themeResId: Int
        get() = R.style.Theme_SmartTubeMobile_Splash

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lastIntent = intent

        presenter = SplashPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)

        lastIntent = intent
        presenter.onViewInitialized()
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onViewDestroyed()
    }

    override fun getNewIntent(): Intent? = lastIntent

    override fun finishView() {
        finishWithoutParent()
    }

    override fun finish() {
        // Splash isn't part of the view stack. Never start a parent view from here.
        finishWithoutParent()
    }
}
