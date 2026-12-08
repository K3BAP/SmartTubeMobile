package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.mobile.R

/**
 * Vertical feed of big cards (subscriptions, history...) or a Shorts grid.
 *
 * Optionally starts with a horizontal channel strip (the TV "multi grid" of the channels section,
 * which looks like the avatar row on top of the YouTube app's subscriptions page).
 */
class GridFeedAdapter(
    private val callbacks: FeedCallbacks,
    private val stripCallbacks: FeedCallbacks
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    companion object {
        const val TYPE_STRIP = 0
        const val TYPE_CARD = 1
        const val TYPE_SHORT = 2
    }

    var shortsMode = false
        private set
    var hasStrip = false
        private set
    /** Columns > 1: rounded thumbnails with gaps (tablet/landscape), 1: edge to edge (phone portrait) */
    var columns = 1
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    private val headerCount: Int get() = if (hasStrip) 1 else 0

    val videos = VideoList(object : VideoList.Listener {
        override fun onInserted(position: Int, count: Int) = notifyItemRangeInserted(position + headerCount, count)
        override fun onRemoved(position: Int, count: Int) = notifyItemRangeRemoved(position + headerCount, count)
        override fun onChanged(position: Int, count: Int) = notifyItemRangeChanged(position + headerCount, count)
    })

    val stripAdapter = ChannelStripAdapter(stripCallbacks)

    fun configure(shorts: Boolean, strip: Boolean) {
        if (shortsMode == shorts && hasStrip == strip) {
            return
        }
        shortsMode = shorts
        hasStrip = strip
        notifyDataSetChanged()
    }

    fun clear() {
        videos.clear()
        stripAdapter.channels.clear()
    }

    fun updateVideos(group: VideoGroup) = videos.apply(group)

    fun updateStrip(group: VideoGroup) {
        if (group.action == VideoGroup.ACTION_REPLACE) {
            // A new channel list: the uploads below belong to the old selection
            videos.clear()
        }
        stripAdapter.channels.apply(group)
    }

    fun adapterPositionOf(video: Video?): Int {
        val index = videos.indexOf(video)
        return if (index == -1) -1 else index + headerCount
    }

    fun isHeader(position: Int): Boolean = hasStrip && position == 0

    override fun getItemCount(): Int = videos.size + headerCount

    override fun getItemViewType(position: Int): Int = when {
        isHeader(position) -> TYPE_STRIP
        shortsMode -> TYPE_SHORT
        else -> TYPE_CARD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        TYPE_STRIP -> {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_channel_strip, parent, false) as RecyclerView
            view.layoutManager = LinearLayoutManager(parent.context, LinearLayoutManager.HORIZONTAL, false)
            view.adapter = stripAdapter
            view.addOnScrollListener(ScrollEndListener { stripAdapter.channels.last()?.let(stripCallbacks::onScrollEnd) })
            object : RecyclerView.ViewHolder(view) {}
        }
        TYPE_SHORT -> VideoCardViewHolder.create(parent, R.layout.item_short_card, callbacks)
        else -> VideoCardViewHolder.create(parent, R.layout.item_video_card, callbacks)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is VideoCardViewHolder) {
            holder.bind(videos.items[position - headerCount], roundedThumbnail = if (shortsMode) null else columns > 1)
        }
    }
}

/**
 * Calls [onEnd] when the list is scrolled close to its end.
 */
class ScrollEndListener(private val threshold: Int = 5, private val onEnd: () -> Unit) : RecyclerView.OnScrollListener() {
    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) {
            return
        }
        check(recyclerView)
    }

    fun check(recyclerView: RecyclerView) {
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val count = recyclerView.adapter?.itemCount ?: return
        if (count == 0) {
            return
        }
        if (layoutManager.findLastVisibleItemPosition() >= count - threshold) {
            onEnd()
        }
    }
}
