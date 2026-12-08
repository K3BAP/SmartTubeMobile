package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar

/**
 * Messages of the live chat (fed by the shared ChatController through PlaybackView.setChatReceiver).
 * Only the last [MAX_ITEMS] messages are kept.
 */
class LiveChatAdapter : RecyclerView.Adapter<LiveChatAdapter.Holder>() {
    private val items = ArrayList<ChatItem>()

    /** Fullscreen overlay on top of the video: white text */
    var isOverlay = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    fun add(item: ChatItem) {
        if (item.id != null && items.any { it.id == item.id }) {
            return
        }
        items.add(item)
        notifyItemInserted(items.size - 1)

        if (items.size > MAX_ITEMS) {
            val removed = items.size - MAX_ITEMS
            repeat(removed) { items.removeAt(0) }
            notifyItemRangeRemoved(0, removed)
        }
    }

    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_chat, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val avatar: ImageView = itemView.findViewById(R.id.chat_avatar)
        private val text: TextView = itemView.findViewById(R.id.chat_text)

        fun bind(item: ChatItem) {
            avatar.loadAvatar(item.authorPhoto)

            val context = itemView.context
            val authorColor = if (isOverlay) 0xCCFFFFFF.toInt() else ContextCompat.getColor(context, R.color.st_text_secondary)
            val textColor = if (isOverlay) 0xFFFFFFFF.toInt() else ContextCompat.getColor(context, R.color.st_on_background)

            val builder = SpannableStringBuilder()
            val author = item.authorName.orEmpty()
            builder.append(author)
            builder.setSpan(ForegroundColorSpan(authorColor), 0, author.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.setSpan(StyleSpan(Typeface.BOLD), 0, author.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.append("  ")
            builder.append(item.message.orEmpty())

            text.setTextColor(textColor)
            text.setShadowLayer(if (isOverlay) 4f else 0f, 0f, 0f, 0x80000000.toInt())
            text.text = builder
        }
    }

    companion object {
        private const val MAX_ITEMS = 200
    }
}
