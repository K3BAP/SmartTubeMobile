package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.SectionedFeedAdapter
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Content below the player: video details followed by the suggestion groups of the shared
 * SuggestionsController (chapters, playlist, related videos...).
 *
 * Chapters, shorts and the playlist that contains the current video are horizontal shelves,
 * all other groups are vertical lists of big cards like on the YouTube watch page.
 */
class WatchAdapter(
    callbacks: FeedCallbacks,
    private val actions: HeaderActions
) : SectionedFeedAdapter(callbacks) {

    interface HeaderActions {
        fun onHeaderButton(buttonId: Int)
        fun onHeaderButtonLong(buttonId: Int)
        fun getButtonState(buttonId: Int): Int
    }

    var video: Video? = null
        private set
    private var channelIconUrl: String? = null

    /** The details header (hidden when it's shown in its own column on tablets) */
    var showHeader: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                rebuild()
            }
        }

    override val hasHeader: Boolean
        get() = showHeader

    init {
        rebuild()
    }

    fun setVideo(video: Video?) {
        this.video = video
        refreshHeader()
    }

    fun setChannelIcon(url: String?) {
        channelIconUrl = url
        refreshHeader()
    }

    fun refreshHeader() {
        if (showHeader) {
            notifyItemChanged(0)
        }
    }

    override fun isShelf(group: VideoGroup): Boolean {
        val videos = group.videos.orEmpty()
        val current = video?.videoId
        return group.isShorts ||
                videos.any { it.isChapter } ||
                (current != null && videos.any { it.videoId == current })
    }

    override fun onCreateHeader(parent: ViewGroup): RecyclerView.ViewHolder =
        HeaderHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_watch_header, parent, false))

    override fun onBindHeader(holder: RecyclerView.ViewHolder) = (holder as HeaderHolder).bind()

    private inner class HeaderHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.watch_title)
        private val meta: TextView = itemView.findViewById(R.id.watch_meta)
        private val avatar: ImageView = itemView.findViewById(R.id.channel_avatar)
        private val channelName: TextView = itemView.findViewById(R.id.channel_name)
        private val subscribers: TextView = itemView.findViewById(R.id.channel_subscribers)
        private val subscribe: TextView = itemView.findViewById(R.id.subscribe)
        private val like: TextView = itemView.findViewById(R.id.action_like)
        private val dislike: TextView = itemView.findViewById(R.id.action_dislike)
        private val commentsTitle: TextView = itemView.findViewById(R.id.comments_teaser_title)
        private val commentsText: TextView = itemView.findViewById(R.id.comments_teaser_text)

        init {
            itemView.findViewById<View>(R.id.title_block).setOnClickListener { actions.onHeaderButton(CommonR.id.action_info) }
            itemView.findViewById<View>(R.id.channel_row).setOnClickListener { actions.onHeaderButton(CommonR.id.action_channel) }
            subscribe.setOnClickListener { actions.onHeaderButton(CommonR.id.action_subscribe) }
            subscribe.setOnLongClickListener { actions.onHeaderButtonLong(CommonR.id.action_subscribe); true }
            like.setOnClickListener { actions.onHeaderButton(CommonR.id.action_thumbs_up) }
            dislike.setOnClickListener { actions.onHeaderButton(CommonR.id.action_thumbs_down) }
            itemView.findViewById<View>(R.id.action_share).setOnClickListener { actions.onHeaderButton(CommonR.id.action_share) }
            itemView.findViewById<View>(R.id.action_save).setOnClickListener { actions.onHeaderButton(CommonR.id.action_playlist_add) }
            itemView.findViewById<View>(R.id.action_speed).setOnClickListener { actions.onHeaderButton(CommonR.id.action_video_speed) }
            itemView.findViewById<View>(R.id.action_repeat).apply {
                setOnClickListener { actions.onHeaderButtonLong(CommonR.id.action_repeat) } // opens the playback mode dialog
            }
            itemView.findViewById<View>(R.id.action_block).setOnClickListener { actions.onHeaderButton(CommonR.id.action_content_block) }
            itemView.findViewById<View>(R.id.action_info).setOnClickListener { actions.onHeaderButton(CommonR.id.action_info) }
            // Comments, or the live chat of a stream (handled by the shared Comments/ChatController)
            itemView.findViewById<View>(R.id.comments_teaser).setOnClickListener { actions.onHeaderButton(CommonR.id.action_chat) }
        }

        fun bind() {
            val item = video
            title.text = item?.getTitleFull() ?: item?.getTitle()
            meta.text = item?.getSecondTitleFull()
            meta.visible(!TextUtils.isEmpty(meta.text))

            channelName.text = item?.getAuthor()
            subscribers.text = item?.subscriberCount
            subscribers.visible(!item?.subscriberCount.isNullOrEmpty())
            avatar.loadAvatar(channelIconUrl)

            val isSubscribed = actions.getButtonState(CommonR.id.action_subscribe) == PlayerUI.BUTTON_ON
            subscribe.setText(if (isSubscribed) R.string.subscribed else R.string.subscribe)
            subscribe.setBackgroundResource(if (isSubscribed) R.drawable.bg_subscribed_button else R.drawable.bg_subscribe_button)
            subscribe.setTextColor(
                if (isSubscribed) channelName.currentTextColor
                else ContextCompat.getColor(itemView.context, R.color.st_background)
            )

            like.text = item?.likeCount?.takeIf { it.isNotEmpty() } ?: itemView.context.getString(R.string.like)
            dislike.text = item?.dislikeCount?.takeIf { it.isNotEmpty() } ?: itemView.context.getString(R.string.dislike)
            like.isActivated = actions.getButtonState(CommonR.id.action_thumbs_up) == PlayerUI.BUTTON_ON
            dislike.isActivated = actions.getButtonState(CommonR.id.action_thumbs_down) == PlayerUI.BUTTON_ON
            setIconFilled(like, like.isActivated)
            setIconFilled(dislike, dislike.isActivated)

            val live = item?.isLive == true
            commentsTitle.setText(if (live) R.string.live_chat else R.string.comments)
            commentsText.setText(if (live) R.string.live_chat_teaser else R.string.comments_teaser)
        }

        /** Selected like/dislike are shown in the accent color */
        private fun setIconFilled(view: TextView, selected: Boolean) {
            val color = if (selected) ContextCompat.getColor(itemView.context, R.color.st_red) else channelName.currentTextColor
            view.compoundDrawablesRelative.filterNotNull().forEach { it.mutate().setTint(color) }
        }
    }

}
