package com.liskovsoft.smartyoutubetv2.mobile.ui.web

import android.app.Activity
import android.os.Bundle
import com.liskovsoft.smartyoutubetv2.common.app.presenters.WebBrowserPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.WebBrowserView
import com.liskovsoft.smartyoutubetv2.common.utils.Utils

/**
 * Links of the shared settings (SponsorBlock status, releases, sources, donations...).
 *
 * The TV app shows them in its own WebView, often as a QR code to scan with a phone.
 * On the phone the real page is opened in a Custom Tab (or the browser) instead.
 * This activity has no UI: it lives in its own task, hands the link over and finishes.
 */
class WebBrowserActivity : Activity(), WebBrowserView {
    private lateinit var presenter: WebBrowserPresenter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        presenter = WebBrowserPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized() // calls loadUrl() with the pending link

        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onViewDestroyed()
    }

    override fun loadUrl(url: String?) {
        if (url.isNullOrEmpty()) {
            return
        }

        Utils.openLinkExt(this, unwrapQrCode(url))
    }

    /** The TV app wraps some links in a QR code image (see Utils.toQrCodeLink, the data isn't encoded) */
    private fun unwrapQrCode(url: String): String {
        val qrCodeLink = Utils.toQrCodeLink("")
        return url.removePrefix(qrCodeLink).ifEmpty { url }
    }
}
