package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * A vertical feed built from several [VideoGroup]s (search results, channel page, watch page suggestions).
 *
 * Each group is either a horizontal shelf or a vertical list of big cards (decided by [isShelf]).
 * Channels inside the lists are shown as channel rows (round avatar) like in the YouTube app.
 * Subclasses may add a header above the groups.
 */
open class SectionedFeedAdapter(protected val callbacks: FeedCallbacks) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    protected class Section(val group: VideoGroup, val isShelf: Boolean, callbacks: FeedCallbacks) {
        val id: Int = group.id
        val title: String? = group.title
        val shelfAdapter: ShelfItemsAdapter? = if (isShelf) ShelfItemsAdapter(callbacks, group.isShorts) else null
        private val list: VideoList? = if (isShelf) null else VideoList(NO_OP)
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

    /** Show a header (see [onCreateHeader]) above the groups */
    protected open val hasHeader: Boolean = false

    /** Groups shown as a horizontal shelf instead of a vertical list */
    protected open fun isShelf(group: VideoGroup): Boolean = group.isShorts

    protected open fun onCreateHeader(parent: ViewGroup): RecyclerView.ViewHolder =
        throw IllegalStateException("No header")

    protected open fun onBindHeader(holder: RecyclerView.ViewHolder) = Unit

    val isEmpty: Boolean get() = sections.isEmpty()

    fun update(group: VideoGroup) {
        val existing = sections.firstOrNull { it.id == group.id }

        when (group.action) {
            VideoGroup.ACTION_SYNC -> existing?.videos?.sync(group)
            VideoGroup.ACTION_REMOVE -> existing?.videos?.remove(group)
            VideoGroup.ACTION_REMOVE_AUTHOR -> existing?.videos?.removeAuthor(group)
            VideoGroup.ACTION_REPLACE -> {
                if (existing != null) {
                    existing.videos.clear()
                    if (!group.isEmpty) existing.videos.add(group)
                } else if (!group.isEmpty) {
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

        sections.removeAll { it.videos.isEmpty() }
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

    /** Adapter position of the given group (its title or shelf row) */
    fun positionOfSection(index: Int): Int {
        val section = sections.getOrNull(index) ?: return -1
        return rows.indexOfFirst {
            (it is Row.Shelf && it.section === section) ||
                    (it is Row.Title && it.text == section.title) ||
                    (it is Row.Card && section.videos.items.firstOrNull() === it.video)
        }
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

    /** Last video of the vertical lists, used to load more results when scrolled down */
    fun lastCardVideo(): Video? = (rows.lastOrNull() as? Row.Card)?.video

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

    protected fun rebuild() {
        rows.clear()
        if (hasHeader) {
            rows.add(Row.Header)
        }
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

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (val row = rows[position]) {
        Row.Header -> TYPE_HEADER
        is Row.Title -> TYPE_TITLE
        is Row.Shelf -> TYPE_SHELF
        is Row.Card -> if (row.video.isChannel) TYPE_CHANNEL else TYPE_CARD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> onCreateHeader(parent)
            TYPE_TITLE -> object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_section_title, parent, false)) {}
            TYPE_SHELF -> ShelfHolder(inflater.inflate(R.layout.item_shelf, parent, false))
            TYPE_CHANNEL -> ChannelHolder(inflater.inflate(R.layout.item_channel_row, parent, false))
            else -> VideoCardViewHolder.create(parent, R.layout.item_video_card, callbacks)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            Row.Header -> onBindHeader(holder)
            is Row.Title -> (holder.itemView as TextView).text = row.text
            is Row.Shelf -> (holder as ShelfHolder).bind(row.section)
            is Row.Card -> if (holder is ChannelHolder) holder.bind(row.video) else (holder as VideoCardViewHolder).bind(row.video)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        (holder as? ShelfHolder)?.saveState()
    }

    private inner class ChannelHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val avatar: ImageView = itemView.findViewById(R.id.channel_avatar)
        private val name: TextView = itemView.findViewById(R.id.channel_name)
        private val meta: TextView = itemView.findViewById(R.id.channel_meta)
        private var video: Video? = null

        init {
            itemView.setOnClickListener { video?.let(callbacks::onVideoClicked) }
            itemView.setOnLongClickListener {
                video?.let(callbacks::onVideoMenu)
                true
            }
        }

        fun bind(item: Video) {
            video = item
            avatar.loadAvatar(item.getCardImageUrl())
            name.text = item.getTitle() ?: item.getAuthor()
            meta.text = item.getSecondTitle()
            meta.visible(!meta.text.isNullOrEmpty())
        }
    }

    private inner class ShelfHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.shelf_title)
        private val list: RecyclerView = itemView.findViewById(R.id.shelf_list)
        private val layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
        private var section: Section? = null

        init {
            // Cards of the next row are prepared with the row while scrolling down (nested lists)
            layoutManager.initialPrefetchItemCount = 3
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
            saveState()
            section = item
            title.text = item.title
            title.visible(!item.title.isNullOrEmpty())
            list.adapter = item.shelfAdapter
            when {
                item.pendingFocus != -1 -> {
                    layoutManager.scrollToPositionWithOffset(
                        item.pendingFocus, itemView.resources.getDimensionPixelSize(R.dimen.st_screen_padding)
                    )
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
        private const val TYPE_CHANNEL = 4

        private val NO_OP = object : VideoList.Listener {
            override fun onInserted(position: Int, count: Int) = Unit
            override fun onRemoved(position: Int, count: Int) = Unit
            override fun onChanged(position: Int, count: Int) = Unit
        }
    }
}
