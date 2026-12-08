package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Context
import com.liskovsoft.sharedutils.helpers.AppInfoHelpers
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter
import com.liskovsoft.smartyoutubetv2.common.utils.Utils
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * "About" of the phone app.
 *
 * The shared About dialogs are made for the TV builds: they check for (and install) TV app updates
 * and offer the TV voice search bridge. The phone shows its version and the link to the upstream sources instead.
 */
object PhoneAbout {
    fun replaceIn(context: Context, items: List<SettingsItem>): List<SettingsItem> {
        val aboutTitle = context.getString(CommonR.string.settings_about)
        return items.map {
            if (it.title == aboutTitle) SettingsItem(it.title, { show(context) }, it.imageResId) else it
        }
    }

    private fun show(context: Context) {
        val dialog = AppDialogPresenter.instance(context)

        dialog.appendSingleButton(UiOptionItem.from(
            context.getString(R.string.about_based_on),
            context.getString(CommonR.string.sources_url)
        ) { Utils.openLink(context, context.getString(CommonR.string.sources_url)) })

        dialog.showDialog("${context.getString(R.string.mobile_app_name)} ${AppInfoHelpers.getAppVersionName(context)}")
    }
}
