package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Vertical list of horizontal shelves, one per [VideoGroup] (the rows of the TV app).
 * Update semantics follow the TV app's MultipleRowsFragment.
 */
class ShelvesAdapter(
    private val callbacks: FeedCallbacks,
    /** "More" next to the shelf title: all videos of the shelf as a vertical list */
    private val onMore: ((Shelf) -> Unit)? = null
) : RecyclerView.Adapter<ShelvesAdapter.ShelfHolder>() {
    class Shelf(val id: Int, val title: String?, val isShorts: Boolean, callbacks: FeedCallbacks) {
        val adapter = ShelfItemsAdapter(callbacks, isShorts)
        var scrollState: Parcelable? = null
    }

    private val shelves = ArrayList<Shelf>()
    private val sharedPool = RecyclerView.RecycledViewPool()

    fun isEmpty(): Boolean = shelves.isEmpty()

    fun clear() {
        val count = shelves.size
        shelves.clear()
        if (count > 0) {
            notifyItemRangeRemoved(0, count)
        }
    }

    fun update(group: VideoGroup) {
        when (group.action) {
            VideoGroup.ACTION_REPLACE -> if (group.position == -1) clear() else removeById(group.id)
            VideoGroup.ACTION_REMOVE -> {
                find(group.id)?.adapter?.videos?.remove(group)
                return
            }
            VideoGroup.ACTION_REMOVE_AUTHOR -> {
                shelves.forEach { it.adapter.videos.removeAuthor(group) }
                return
            }
            VideoGroup.ACTION_SYNC -> {
                find(group.id)?.adapter?.videos?.sync(group)
                return
            }
        }

        if (group.isEmpty) {
            return
        }

        val existing = find(group.id)

        if (existing != null) {
            existing.adapter.videos.add(group) // continuation
            return
        }

        val shelf = Shelf(group.id, group.title, group.isShorts, callbacks)
        shelf.adapter.videos.add(group)

        val position = group.position
        if (position == -1 || position > shelves.size) {
            shelves.add(shelf)
            notifyItemInserted(shelves.size - 1)
        } else {
            shelves.add(position, shelf)
            notifyItemInserted(position)
        }
    }

    private fun find(id: Int): Shelf? = shelves.firstOrNull { it.id == id }

    private fun removeById(id: Int) {
        val index = shelves.indexOfFirst { it.id == id }
        if (index != -1) {
            shelves.removeAt(index)
            notifyItemRemoved(index)
        }
    }

    override fun getItemCount(): Int = shelves.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShelfHolder =
        ShelfHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_shelf, parent, false))

    override fun onBindViewHolder(holder: ShelfHolder, position: Int) = holder.bind(shelves[position])

    override fun onViewRecycled(holder: ShelfHolder) = holder.saveState()

    inner class ShelfHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.shelf_title)
        private val more: TextView = itemView.findViewById(R.id.shelf_more)
        private val list: RecyclerView = itemView.findViewById(R.id.shelf_list)
        private val layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
        private var shelf: Shelf? = null

        init {
            // Cards of the next row are prepared with the row while scrolling down (nested lists)
            layoutManager.initialPrefetchItemCount = 3
            list.layoutManager = layoutManager
            list.setRecycledViewPool(sharedPool)
            list.addOnScrollListener(ScrollEndListener(threshold = 4) {
                shelf?.adapter?.videos?.last()?.let(callbacks::onScrollEnd)
            })
            more.setOnClickListener { shelf?.let { onMore?.invoke(it) } }
        }

        fun bind(item: Shelf) {
            shelf = item
            title.text = item.title
            title.visible(!item.title.isNullOrEmpty())
            (title.parent as View).visible(!item.title.isNullOrEmpty())
            more.visible(onMore != null && !item.title.isNullOrEmpty())
            list.adapter = item.adapter
            if (item.scrollState != null) {
                layoutManager.onRestoreInstanceState(item.scrollState)
            } else {
                layoutManager.scrollToPosition(0)
            }
        }

        fun saveState() {
            shelf?.scrollState = layoutManager.onSaveInstanceState()
        }
    }
}

/**
 * Cards inside one shelf.
 */
class ShelfItemsAdapter(private val callbacks: FeedCallbacks, private val isShorts: Boolean) :
    RecyclerView.Adapter<VideoCardViewHolder>() {
    val videos = VideoList(object : VideoList.Listener {
        override fun onInserted(position: Int, count: Int) = notifyItemRangeInserted(position, count)
        override fun onRemoved(position: Int, count: Int) = notifyItemRangeRemoved(position, count)
        override fun onChanged(position: Int, count: Int) = notifyItemRangeChanged(position, count)
    })

    override fun getItemViewType(position: Int): Int = if (isShorts) 1 else 0

    override fun getItemCount(): Int = videos.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoCardViewHolder {
        val context = parent.context
        val holder = if (viewType == 1) {
            VideoCardViewHolder.create(parent, R.layout.item_short_card, callbacks)
        } else {
            VideoCardViewHolder.create(parent, R.layout.item_video_compact, callbacks)
        }

        // Cards peek out of the screen edge like in the YouTube app
        val screenWidth = context.resources.displayMetrics.widthPixels
        holder.itemView.layoutParams.width = if (viewType == 1) {
            minOf((screenWidth * 0.42f).toInt(), context.dp(200))
        } else {
            minOf((screenWidth * 0.82f).toInt(), context.dp(360))
        }

        return holder
    }

    override fun onBindViewHolder(holder: VideoCardViewHolder, position: Int) = holder.bind(videos.items[position])
}
