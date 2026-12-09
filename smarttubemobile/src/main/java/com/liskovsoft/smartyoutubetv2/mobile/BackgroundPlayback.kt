package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Context
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Background playback on the phone: what happens when the user leaves the watch page with HOME.
 * Three choices instead of the TV list (picture-in-picture/only audio by HOME, BACK or both: BACK always
 * minimizes into the mini player on the phone). Replaces the TV category in the general settings and is
 * shown by the button of the player.
 */
object BackgroundPlayback {
    fun mode(context: Context): Int = PlayerData.instance(context).backgroundMode

    fun isPip(context: Context): Boolean = mode(context) == PlayerConstants.BACKGROUND_MODE_PIP

    fun isAudio(context: Context): Boolean = mode(context) == PlayerConstants.BACKGROUND_MODE_SOUND

    /** The phone category in place of the TV one (general settings) */
    fun replaceIn(context: Context, categories: List<OptionCategory>): List<OptionCategory> {
        val tvTitle = context.getString(CommonR.string.category_background_playback)
        return categories.map { if (it.title?.toString() == tvTitle) category(context) else it }
    }

    /** Quick switch in the player. [onChanged] runs after a choice. */
    fun showDialog(context: Context, onChanged: () -> Unit) {
        val dialog = AppDialogPresenter.instance(context)
        dialog.appendCategory(category(context) {
            onChanged()
            dialog.closeDialog()
        })
        dialog.showDialog(context.getString(CommonR.string.category_background_playback))
    }

    private fun category(context: Context, onChanged: () -> Unit = {}): OptionCategory {
        val current = mode(context)
        val options = ArrayList<OptionItem>()

        fun add(title: String, description: String, mode: Int) {
            options.add(UiOptionItem.from(title, description, {
                set(context, mode)
                onChanged()
            }, current == mode))
        }

        add(
            context.getString(CommonR.string.option_background_playback_off),
            context.getString(R.string.background_playback_off_desc),
            PlayerConstants.BACKGROUND_MODE_DEFAULT
        )
        if (Helpers.isPictureInPictureSupported(context)) {
            add(
                context.getString(R.string.background_playback_pip),
                context.getString(R.string.background_playback_pip_desc),
                PlayerConstants.BACKGROUND_MODE_PIP
            )
        }
        add(
            context.getString(CommonR.string.option_background_playback_only_audio),
            context.getString(R.string.background_playback_audio_desc),
            PlayerConstants.BACKGROUND_MODE_SOUND
        )

        return OptionCategory.radioList(context.getString(CommonR.string.category_background_playback), options)
    }

    private fun set(context: Context, mode: Int) {
        PlayerData.instance(context).backgroundMode = mode
        // The phone starts the background playback with HOME only (see PhoneDefaults)
        GeneralData.instance(context).backgroundPlaybackShortcut = GeneralData.BACKGROUND_PLAYBACK_SHORTCUT_HOME
    }
}
