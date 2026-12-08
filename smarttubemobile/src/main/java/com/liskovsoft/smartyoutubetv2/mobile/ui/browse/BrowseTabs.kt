package com.liskovsoft.smartyoutubetv2.mobile.ui.browse

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.data.BrowseSection
import com.liskovsoft.smartyoutubetv2.mobile.R

/**
 * Bottom navigation tabs of the phone app. The TV sidebar sections are distributed among them
 * and shown as chips inside a tab (like the topic chips of the YouTube app).
 */
enum class BrowseTab(val menuId: Int, val defaultSectionId: Int) {
    HOME(R.id.nav_home, MediaGroup.TYPE_HOME),
    SHORTS(R.id.nav_shorts, MediaGroup.TYPE_SHORTS),
    SUBSCRIPTIONS(R.id.nav_subscriptions, MediaGroup.TYPE_SUBSCRIPTIONS),
    YOU(R.id.nav_you, MediaGroup.TYPE_HISTORY);

    companion object {
        fun of(section: BrowseSection): BrowseTab {
            if (section.type == BrowseSection.TYPE_ERROR) {
                return HOME
            }

            return when (section.id) {
                MediaGroup.TYPE_HOME,
                MediaGroup.TYPE_TRENDING,
                MediaGroup.TYPE_MUSIC,
                MediaGroup.TYPE_GAMING,
                MediaGroup.TYPE_NEWS,
                MediaGroup.TYPE_LIVE,
                MediaGroup.TYPE_SPORTS,
                MediaGroup.TYPE_KIDS_HOME,
                MediaGroup.TYPE_MOVIES -> HOME

                MediaGroup.TYPE_SHORTS -> SHORTS

                MediaGroup.TYPE_SUBSCRIPTIONS,
                MediaGroup.TYPE_CHANNEL_UPLOADS,
                MediaGroup.TYPE_NOTIFICATIONS -> SUBSCRIPTIONS

                // History, playlists, queue, my videos, blocked channels, settings and pinned items
                else -> YOU
            }
        }

        fun ofMenuId(menuId: Int): BrowseTab? = values().firstOrNull { it.menuId == menuId }
    }
}
