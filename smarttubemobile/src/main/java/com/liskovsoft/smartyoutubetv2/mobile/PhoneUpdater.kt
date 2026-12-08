package com.liskovsoft.smartyoutubetv2.mobile

import android.annotation.SuppressLint
import android.content.Context
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.appupdatechecker2.AppUpdateCheckerListener
import com.liskovsoft.sharedutils.helpers.MessageHelpers
import com.liskovsoft.sharedutils.locale.LocaleUtility
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData
import com.liskovsoft.smartyoutubetv2.common.utils.Utils
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Updates of the phone app from the GitHub releases of this fork (see .github/workflows/mobile-release.yml).
 *
 * Every release carries an update manifest (smarttubemobile.json) in the format of the shared update checker.
 * The app only reads the manifest on start; the APK (~28 MB) is downloaded when the user taps "Install".
 * Download and install are done by the shared AppUpdateChecker (the APK for the ABI of the phone).
 *
 * The update check of the TV app stays switched off (see PhoneDefaults): it would download every update in
 * the background, on mobile data too. Debug builds have another package name and no update channel.
 */
object PhoneUpdater {
    private const val PREFS = "phone_updater"
    private const val KEY_AUTO_CHECK = "auto_check"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val AUTO_CHECK_INTERVAL_MS = 12 * 60 * 60 * 1_000L
    private const val TIMEOUT_MS = 15_000

    private var checkAction: Disposable? = null
    @SuppressLint("StaticFieldLeak") // application context
    private var installer: AppUpdateChecker? = null

    val isAvailable: Boolean
        get() = BuildConfig.UPDATE_MANIFEST_URL.isNotEmpty()

    val releasesUrl: String
        get() = "https://github.com/${BuildConfig.UPDATE_REPO}/releases"

    fun isAutoCheckEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK, enable).apply()
    }

    /** Called when the main screen is shown: checks at most every few hours */
    fun checkOnStart(context: Context) {
        if (!isAvailable || !isAutoCheckEnabled(context) || checkAction != null || installer != null) {
            return
        }

        val now = System.currentTimeMillis()
        if (now - prefs(context).getLong(KEY_LAST_CHECK_MS, 0) < AUTO_CHECK_INTERVAL_MS) {
            return
        }

        check(context.applicationContext, manual = false)
    }

    /** "Check for updates" in the About dialog */
    fun checkNow(context: Context) {
        if (!isAvailable || checkAction != null) {
            return
        }

        check(context.applicationContext, manual = true)
    }

    private fun check(context: Context, manual: Boolean) {
        checkAction = Observable.fromCallable { fetchRelease(context) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ release ->
                checkAction = null
                prefs(context).edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()

                when {
                    release.versionCode > BuildConfig.VERSION_CODE -> showUpdate(context, release, manual)
                    manual -> MessageHelpers.showMessage(context, CommonR.string.update_not_found)
                }
            }, { error ->
                checkAction = null
                if (manual) {
                    showError(context, error)
                }
            })
    }

    private fun showUpdate(context: Context, release: Release, manual: Boolean) {
        // Don't interrupt a video or show the dialog while the app is in the background
        if (!manual && (!Utils.isAppInForegroundFixed() || ViewManager.instance(context).isPlayerInForeground)) {
            prefs(context).edit().remove(KEY_LAST_CHECK_MS).apply() // try again on the next start
            return
        }

        val dialog = AppDialogPresenter.instance(context)
        dialog.appendSingleButton(UiOptionItem.from(context.getString(CommonR.string.install_update)) {
            dialog.closeDialog()
            install(context, release)
        })
        if (release.changelog.isNotEmpty()) {
            dialog.appendStringsCategory(
                context.getString(CommonR.string.update_changelog),
                release.changelog.map { UiOptionItem.from(it) }
            )
        }
        dialog.showDialog("${context.getString(R.string.mobile_app_name)} ${release.versionName}")
    }

    private fun install(context: Context, release: Release) {
        if (installer != null) {
            return
        }

        MessageHelpers.showMessage(context, R.string.update_downloading)

        installer = AppUpdateChecker(context, object : AppUpdateCheckerListener {
            override fun onUpdateFound(versionName: String?, changelog: MutableList<String>?, apkPath: String?) {
                GeneralData.instance(context).changelog = release.changelog
                installer?.installUpdate() // opens the system installer
                installer = null
            }

            override fun onUpdateError(error: Exception) {
                installer = null
                if (error.message == AppUpdateCheckerListener.LATEST_VERSION) {
                    MessageHelpers.showMessage(context, CommonR.string.update_not_found)
                } else {
                    showError(context, error)
                }
            }
        }).apply { forceCheckForUpdates(BuildConfig.UPDATE_MANIFEST_URL) }
    }

    private fun showError(context: Context, error: Throwable) {
        val reason = error.cause?.message ?: error.message ?: error.javaClass.simpleName
        MessageHelpers.showLongMessage(context, "${context.getString(CommonR.string.update_error)}: $reason")
    }

    /** Reads the newest version from the update manifest (see AppVersionChecker for the format) */
    private fun fetchRelease(context: Context): Release {
        val connection = URL(BuildConfig.UPDATE_MANIFEST_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true // GitHub redirects the release assets

        val json = try {
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_NOT_FOUND -> return NO_RELEASE // nothing published yet
                else -> throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }

        val manifest = JSONObject(json)
        val language = LocaleUtility.getCurrentLanguage(context)
        var latest: Release? = null

        for (key in manifest.keys()) {
            if (key == "package") {
                continue
            }
            val version = manifest.getJSONObject(key)
            val versionCode = version.getInt("versionCode")
            if (latest != null && versionCode <= latest.versionCode) {
                continue
            }
            val changes = version.optJSONArray("changelog_$language") ?: version.optJSONArray("changelog")
            val changelog = (0 until (changes?.length() ?: 0)).map { changes!!.getString(it) }
            latest = Release(key, versionCode, changelog)
        }

        return latest ?: throw IllegalStateException("Empty update manifest")
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private class Release(val versionName: String, val versionCode: Int, val changelog: List<String>)

    private val NO_RELEASE = Release("", 0, emptyList())
}
