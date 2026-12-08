package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Horizontal row of channel avatars (subscriptions page of the YouTube app).
 */
class ChannelStripAdapter(private val callbacks: FeedCallbacks) : RecyclerView.Adapter<ChannelStripAdapter.Holder>() {
    val channels = VideoList(object : VideoList.Listener {
        override fun onInserted(position: Int, count: Int) = notifyItemRangeInserted(position, count)
        override fun onRemoved(position: Int, count: Int) = notifyItemRangeRemoved(position, count)
        override fun onChanged(position: Int, count: Int) = notifyItemRangeChanged(position, count)
    })

    override fun getItemCount(): Int = channels.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_channel_avatar, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(channels.items[position])

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val avatar: ImageView = itemView.findViewById(R.id.avatar)
        private val name: TextView = itemView.findViewById(R.id.name)
        private val newContent: View = itemView.findViewById(R.id.new_content)
        private var channel: Video? = null

        init {
            itemView.setOnClickListener { channel?.let(callbacks::onVideoClicked) }
            itemView.setOnLongClickListener {
                channel?.let(callbacks::onVideoMenu)
                true
            }
        }

        fun bind(item: Video) {
            channel = item
            avatar.loadAvatar(item.getCardImageUrl())
            name.text = item.getTitle()
            newContent.visible(item.hasNewContent)
        }
    }
}
