package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Context
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData

/**
 * Settings of the shared core that only make sense on a TV and are fixed on the phone.
 * The matching options are hidden in the settings (see TvOnlySettings).
 */
object PhoneDefaults {
    fun apply(context: Context) {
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
        val mainUi = MainUIData.instance(context)
        if (mainUi.isMenuItemEnabled(MainUIData.MENU_ITEM_UPDATE_CHECK)) {
            mainUi.setMenuItemDisabled(MainUIData.MENU_ITEM_UPDATE_CHECK)
        }
    }
}
