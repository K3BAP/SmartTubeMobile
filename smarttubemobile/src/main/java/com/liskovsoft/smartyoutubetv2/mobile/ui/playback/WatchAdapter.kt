package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.os.Parcelable
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ScrollEndListener
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ShelfItemsAdapter
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.VideoCardViewHolder
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.VideoList
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Content below the player: video details followed by the suggestion groups of the shared
 * SuggestionsController (chapters, playlist, related videos...).
 *
 * Chapters, shorts and the playlist that contains the current video are horizontal shelves,
 * all other groups are vertical lists of big cards like on the YouTube watch page.
 */
class WatchAdapter(
    private val callbacks: FeedCallbacks,
    private val actions: HeaderActions
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    interface HeaderActions {
        fun onHeaderButton(buttonId: Int)
        fun onHeaderButtonLong(buttonId: Int)
        fun getButtonState(buttonId: Int): Int
    }

    private class Section(val group: VideoGroup, val isShelf: Boolean, callbacks: FeedCallbacks) {
        val id: Int = group.id
        val title: String? = group.title
        val shelfAdapter: ShelfItemsAdapter? = if (isShelf) ShelfItemsAdapter(callbacks, group.isShorts) else null
        val list: VideoList? = if (isShelf) null else VideoList(NO_OP)
        var scrollState: Parcelable? = null
        var pendingFocus: Int = -1

        val videos: VideoList get() = shelfAdapter?.videos ?: list!!
    }

    private sealed class Row {
        object Header : Row()
        class Title(val text: String) : Row()
        class Shelf(val section: Section) : Row()
        class Card(val video: Video) : Row()
    }

    private val sections = ArrayList<Section>()
    private val rows = ArrayList<Row>()
    private val sharedPool = RecyclerView.RecycledViewPool()

    var video: Video? = null
        private set
    private var channelIconUrl: String? = null

    init {
        rebuild()
    }

    // region Header

    fun setVideo(video: Video?) {
        this.video = video
        notifyItemChanged(0)
    }

    fun setChannelIcon(url: String?) {
        channelIconUrl = url
        notifyItemChanged(0)
    }

    fun refreshHeader() = notifyItemChanged(0)

    // endregion

    // region Suggestions

    val isEmpty: Boolean get() = sections.isEmpty()

    fun update(group: VideoGroup) {
        val existing = sections.firstOrNull { it.id == group.id }

        when (group.action) {
            VideoGroup.ACTION_SYNC -> existing?.videos?.sync(group)
            VideoGroup.ACTION_REPLACE -> {
                if (existing != null) {
                    existing.videos.clear()
                    existing.videos.add(group)
                } else {
                    addSection(group)
                }
            }
            else -> {
                if (group.isEmpty) {
                    return
                }
                if (existing == null) {
                    addSection(group)
                } else {
                    existing.videos.add(group) // continuation
                }
            }
        }

        rebuild()
    }

    fun remove(group: VideoGroup) {
        val existing = sections.firstOrNull { it.id == group.id } ?: return
        existing.videos.remove(group)
        if (existing.videos.isEmpty()) {
            sections.remove(existing)
        }
        rebuild()
    }

    fun clear() {
        sections.clear()
        rebuild()
    }

    fun indexOf(group: VideoGroup): Int = sections.indexOfFirst { it.id == group.id }

    fun groupAt(index: Int): VideoGroup? {
        val section = sections.getOrNull(index) ?: return null
        return VideoGroup.from(ArrayList(section.videos.items))
    }

    /**
     * Scroll a shelf to the given video (e.g. the current item of a playlist).
     */
    fun focus(video: Video?) {
        video ?: return
        for (section in sections) {
            val index = section.videos.indexOf(video)
            if (index != -1) {
                if (section.isShelf) {
                    section.pendingFocus = index
                    section.scrollState = null
                    val row = rows.indexOfFirst { it is Row.Shelf && it.section === section }
                    if (row != -1) notifyItemChanged(row)
                }
                return
            }
        }
    }

    private fun addSection(group: VideoGroup) {
        val section = Section(group, isShelf(group), callbacks)
        section.videos.add(group)

        val position = group.position
        if (position < 0 || position > sections.size) {
            sections.add(section)
        } else {
            sections.add(position, section)
        }
    }

    private fun isShelf(group: VideoGroup): Boolean {
        val videos = group.videos.orEmpty()
        val current = video?.videoId
        return group.isShorts ||
                videos.any { it.isChapter } ||
                (current != null && videos.any { it.videoId == current })
    }

    private fun rebuild() {
        rows.clear()
        rows.add(Row.Header)
        for (section in sections) {
            if (section.isShelf) {
                rows.add(Row.Shelf(section))
            } else {
                if (!section.title.isNullOrEmpty()) {
                    rows.add(Row.Title(section.title))
                }
                section.videos.items.forEach { rows.add(Row.Card(it)) }
            }
        }
        notifyDataSetChanged()
    }

    /** Last video of the vertical lists, used to load more suggestions when scrolled down */
    fun lastCardVideo(): Video? = (rows.lastOrNull() as? Row.Card)?.video

    // endregion

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        Row.Header -> TYPE_HEADER
        is Row.Title -> TYPE_TITLE
        is Row.Shelf -> TYPE_SHELF
        is Row.Card -> TYPE_CARD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(inflater.inflate(R.layout.item_watch_header, parent, false))
            TYPE_TITLE -> object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_section_title, parent, false)) {}
            TYPE_SHELF -> ShelfHolder(inflater.inflate(R.layout.item_shelf, parent, false))
            else -> VideoCardViewHolder.create(parent, R.layout.item_video_card, callbacks)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            Row.Header -> (holder as HeaderHolder).bind()
            is Row.Title -> (holder.itemView as TextView).text = row.text
            is Row.Shelf -> (holder as ShelfHolder).bind(row.section)
            is Row.Card -> (holder as VideoCardViewHolder).bind(row.video)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        (holder as? ShelfHolder)?.saveState()
    }

    private inner class HeaderHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.watch_title)
        private val meta: TextView = itemView.findViewById(R.id.watch_meta)
        private val avatar: ImageView = itemView.findViewById(R.id.channel_avatar)
        private val channelName: TextView = itemView.findViewById(R.id.channel_name)
        private val subscribers: TextView = itemView.findViewById(R.id.channel_subscribers)
        private val subscribe: TextView = itemView.findViewById(R.id.subscribe)
        private val like: TextView = itemView.findViewById(R.id.action_like)
        private val dislike: TextView = itemView.findViewById(R.id.action_dislike)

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
        }

        /** Selected like/dislike are shown in the accent color */
        private fun setIconFilled(view: TextView, selected: Boolean) {
            val color = if (selected) ContextCompat.getColor(itemView.context, R.color.st_red) else channelName.currentTextColor
            view.compoundDrawablesRelative.filterNotNull().forEach { it.mutate().setTint(color) }
        }
    }

    private inner class ShelfHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.shelf_title)
        private val list: RecyclerView = itemView.findViewById(R.id.shelf_list)
        private val layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
        private var section: Section? = null

        init {
            list.layoutManager = layoutManager
            list.setRecycledViewPool(sharedPool)
            list.addOnScrollListener(ScrollEndListener(threshold = 4) {
                section?.videos?.last()?.let(callbacks::onScrollEnd)
            })
        }

        fun bind(item: Section) {
            // Rebound after another section changed: keep the current scroll position
            if (section === item && list.adapter === item.shelfAdapter && item.pendingFocus == -1) {
                return
            }
            section = item
            title.text = item.title
            title.visible(!item.title.isNullOrEmpty())
            list.adapter = item.shelfAdapter
            when {
                item.pendingFocus != -1 -> {
                    layoutManager.scrollToPositionWithOffset(item.pendingFocus, itemView.resources.getDimensionPixelSize(R.dimen.st_screen_padding))
                    item.pendingFocus = -1
                }
                item.scrollState != null -> layoutManager.onRestoreInstanceState(item.scrollState)
                else -> layoutManager.scrollToPosition(0)
            }
        }

        fun saveState() {
            section?.scrollState = layoutManager.onSaveInstanceState()
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_TITLE = 1
        private const val TYPE_SHELF = 2
        private const val TYPE_CARD = 3

        private val NO_OP = object : VideoList.Listener {
            override fun onInserted(position: Int, count: Int) = Unit
            override fun onRemoved(position: Int, count: Int) = Unit
            override fun onChanged(position: Int, count: Int) = Unit
        }
    }
}
