package com.liskovsoft.smartyoutubetv2.mobile.ui.signin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.bumptech.glide.Glide
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView
import com.liskovsoft.smartyoutubetv2.common.utils.Utils
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivitySignInBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Sign in with a device code, the same flow as on the TV (YouTube or Google account, chosen by the presenter).
 * On a phone the activation page can be opened directly in the browser.
 */
class SignInActivity : MobileActivity(), SignInView {
    private lateinit var binding: ActivitySignInBinding
    private lateinit var presenter: SignInPresenter
    private var signInUrl: String? = null
    private var fullSignInUrl: String? = null
    private var userCode: String? = null

    override val isPartOfViewStack: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivitySignInBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { onBackPressed() }
        binding.openBrowser.setOnClickListener { openBrowser() }
        binding.copy.setOnClickListener { copyCode() }
        binding.openBrowser.visible(false)
        binding.copy.visible(false)
        binding.qr.visible(false)
        binding.step1.text = getString(R.string.sign_in_step1, "…")

        presenter = SignInPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onViewDestroyed()
    }

    // region SignInView

    override fun showCode(userCode: String?, signInUrl: String?) = showCode(userCode, signInUrl, null)

    override fun showCode(userCode: String?, signInUrl: String?, fullSignInUrl: String?) {
        if (userCode.isNullOrEmpty()) {
            return
        }

        this.userCode = userCode
        this.signInUrl = signInUrl
        this.fullSignInUrl = fullSignInUrl ?: signInUrl

        binding.code.text = userCode
        val hasUrl = !signInUrl.isNullOrEmpty()
        binding.step1.text = getString(R.string.sign_in_step1, signInUrl.orEmpty())
        binding.openBrowser.visible(hasUrl)
        binding.copy.visible(hasUrl) // no url: the "code" is an error message
        binding.qr.visible(hasUrl)

        if (hasUrl) {
            Glide.with(this).load(Utils.toQrCodeLink(this.fullSignInUrl)).into(binding.qr)
        }
    }

    override fun close() {
        finish()
    }

    // endregion

    private fun openBrowser() {
        val url = fullSignInUrl ?: return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Utils.openLinkExt(this, url)
        }
    }

    private fun copyCode() {
        val code = userCode ?: return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
        Toast.makeText(this, R.string.sign_in_copied, Toast.LENGTH_SHORT).show()
    }
}
