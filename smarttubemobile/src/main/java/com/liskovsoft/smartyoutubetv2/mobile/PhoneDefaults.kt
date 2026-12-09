package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Context
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.DeviceClass
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.isTablet

/**
 * Settings of the shared core that only make sense on a TV and are fixed on the phone.
 * The matching options are hidden in the settings (see TvOnlySettings).
 */
object PhoneDefaults {
    private const val PREFS = "phone_defaults"
    private const val KEY_VIDEO_FORMAT = "video_format_v1"

    fun apply(context: Context) {
        applyVideoFormat(context)

        val tweaks = PlayerTweaksData.instance(context)

        // The TV dialogs sit beside the video and shrink it. On the phone the menus are bottom sheets
        // and the comments are shown below the player, so the video keeps its size.
        if (!tweaks.isDontResizeVideoToFitDialogEnabled) {
            tweaks.isDontResizeVideoToFitDialogEnabled = true
        }

        // The update check of the shared core downloads the TV app (its update manifests) in the background.
        // The phone app has its own update channel (PhoneUpdater, in About), so the shared check on start
        // and the "Check for updates" item of the context menus are off.
        val updateChecker = AppUpdateChecker(context, null)
        if (updateChecker.isUpdateCheckEnabled) {
            updateChecker.setUpdateCheckEnabled(false)
        }
        // BACK minimizes into the mini player: the background playback (picture-in-picture, only audio)
        // starts with HOME only. The BACK variants are hidden in the settings (TvOnlySettings).
        val general = GeneralData.instance(context)
        if (general.backgroundPlaybackShortcut != GeneralData.BACKGROUND_PLAYBACK_SHORTCUT_HOME) {
            general.backgroundPlaybackShortcut = GeneralData.BACKGROUND_PLAYBACK_SHORTCUT_HOME
        }

        val mainUi = MainUIData.instance(context)
        if (mainUi.isMenuItemEnabled(MainUIData.MENU_ITEM_UPDATE_CHECK)) {
            mainUi.setMenuItemDisabled(MainUIData.MENU_ITEM_UPDATE_CHECK)
        }
    }

    /**
     * The TV default quality is the best the decoder can do, often 4K 60fps. A phone screen doesn't need more
     * than 1080p, and low end phones stutter (and get hot) even when their decoder claims 4K support.
     * Set once, only while the user hasn't picked a quality.
     */
    private fun applyVideoFormat(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_VIDEO_FORMAT, false)) {
            return
        }

        val playerData = PlayerData.instance(context)
        val tvDefault = playerData.defaultVideoFormat
        val current = playerData.getFormat(FormatItem.TYPE_VIDEO)
        if (current == null || current == tvDefault) {
            val phoneDefault = when {
                DeviceClass.isLowEnd(context) -> FormatItem.VIDEO_HD_AVC_30
                tvDefault == FormatItem.VIDEO_4K_VP9_60 && !context.isTablet() -> FormatItem.VIDEO_FHD_VP9_60
                else -> null
            }
            phoneDefault?.let(playerData::setFormat)
        }

        prefs.edit().putBoolean(KEY_VIDEO_FORMAT, true).apply()
    }
}
