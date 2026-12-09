package com.liskovsoft.smartyoutubetv2.mobile

import android.content.Context
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Settings of the shared core that only apply to the TV UI (remote control keys, Leanback layout,
 * TV launcher, TV hardware fixes...). They are hidden on the phone.
 *
 * The settings are built by the shared presenters, so the entries are matched by their (localized) title.
 * This keeps the upstream code untouched: a renamed or new option simply shows up again.
 */
object TvOnlySettings {
    /** Entries of the settings section (Browse) */
    private val SECTIONS = intArrayOf(
        CommonR.string.settings_remote_control, // link this TV with a phone
        CommonR.string.auto_frame_rate          // switches the refresh rate of the TV
    )

    /** Whole categories inside the settings dialogs */
    private val CATEGORIES = intArrayOf(
        // General
        CommonR.string.key_remapping,
        CommonR.string.screen_dimming,
        CommonR.string.screen_dimming_amount,
        CommonR.string.screen_dimming_timeout,
        CommonR.string.app_exit_shortcut,
        // Main UI (Leanback layout)
        CommonR.string.various_buttons,
        CommonR.string.color_scheme,
        CommonR.string.card_preview,
        CommonR.string.cards_style,
        CommonR.string.card_title_lines_num,
        CommonR.string.playlists_style,
        CommonR.string.scale_ui,
        CommonR.string.card_text_scroll_factor,
        CommonR.string.video_grid_scale,
        CommonR.string.time_format,
        // Player (remote control and TV player UI)
        CommonR.string.auto_frame_rate, // also in the quality menu of the player
        CommonR.string.player_ok_button_behavior,
        CommonR.string.player_seek_preview,
        CommonR.string.player_buttons,
        CommonR.string.player_seek_type,
        CommonR.string.player_show_ending_time,
        CommonR.string.player_exit_shortcut
    )

    /** Single options inside the categories */
    private val OPTIONS = intArrayOf(
        // General
        CommonR.string.disable_ok_long_press,
        CommonR.string.return_to_launcher,
        CommonR.string.search_exit_shortcut,
        CommonR.string.check_for_updates, // context menu item, checks for TV app updates (see PhoneDefaults)
        // Main UI
        CommonR.string.app_corner_clock,
        CommonR.string.channels_old_look,
        CommonR.string.fullscreen_mode,
        CommonR.string.pinned_channel_rows,
        CommonR.string.playlists_rows,
        CommonR.string.channel_search_bar,
        // Player
        CommonR.string.suggestions_horizontally_scrolled,
        CommonR.string.dont_resize_video_to_fit_dialog, // fixed, see PhoneDefaults
        CommonR.string.place_chat_left,
        CommonR.string.place_comments_left,
        CommonR.string.player_number_key_seek,
        CommonR.string.player_corner_clock,
        CommonR.string.player_corner_ending_time,
        CommonR.string.player_speed_button_old_behavior,
        CommonR.string.player_show_clock,
        CommonR.string.player_show_quality_info,
        CommonR.string.player_show_quality_info_bitrate,
        CommonR.string.player_global_focus,
        CommonR.string.player_ui_animations,
        CommonR.string.player_show_tooltips,
        CommonR.string.long_press_for_options,
        CommonR.string.player_button_long_click,
        // Developer tweaks for TV boxes and the TV launcher
        CommonR.string.oculus_quest_fix,
        CommonR.string.ambilight_ratio_fix,
        CommonR.string.amlogic_fix,
        CommonR.string.sony_frame_drop_fix,
        CommonR.string.amazon_frame_drop_fix,
        CommonR.string.keep_finished_activities,
        CommonR.string.disable_channels_service,
        CommonR.string.hide_settings_section
    )

    private var titles: Triple<Set<String>, Set<String>, Set<String>>? = null
    private var cacheKey: String? = null

    private fun titles(context: Context): Triple<Set<String>, Set<String>, Set<String>> {
        // The app language can be changed in the settings: a localized title is the cache key
        val key = context.getString(SECTIONS[0])
        val cached = titles
        if (cached != null && key == cacheKey) {
            return cached
        }

        fun IntArray.toTitles() = mapTo(HashSet()) { context.getString(it) }
        val options = OPTIONS.toTitles()
        // Background playback "by pressing BACK": on the phone BACK minimizes into the mini player,
        // the background playback starts with HOME (see PhoneDefaults)
        for (mode in intArrayOf(CommonR.string.option_background_playback_pip, CommonR.string.option_background_playback_only_audio)) {
            for (key in intArrayOf(CommonR.string.pressing_home_back, CommonR.string.pressing_back)) {
                options.add(String.format("%s (%s)", context.getString(mode), context.getString(key)))
            }
        }
        return Triple(SECTIONS.toTitles(), CATEGORIES.toTitles(), options).also {
            titles = it
            cacheKey = key
        }
    }

    fun filterSections(context: Context, items: List<SettingsItem>): List<SettingsItem> {
        val hidden = titles(context).first
        return items.filter { it.title !in hidden }
    }

    fun filterCategories(context: Context, categories: List<OptionCategory>): List<OptionCategory> {
        val hidden = titles(context).second
        return categories.filter { it.title?.toString() !in hidden }
    }

    fun filterOptions(context: Context, options: List<OptionItem>): List<OptionItem> {
        val hidden = titles(context).third
        return options.filter { it.title?.toString() !in hidden }
    }
}
