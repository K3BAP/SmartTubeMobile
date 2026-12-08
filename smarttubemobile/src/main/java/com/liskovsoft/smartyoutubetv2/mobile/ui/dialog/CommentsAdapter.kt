package com.liskovsoft.smartyoutubetv2.mobile.ui.dialog

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * Comments of a video or replies of a comment (YouTube app style list).
 *
 * The shared CommentsReceiver semantics are kept: a click opens the replies, a long click (or the
 * like button) toggles the like. Tapping the text expands long comments.
 */
class CommentsAdapter(
    private val onOpenReplies: (CommentItem) -> Unit,
    private val onToggleLike: (CommentItem) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val comments = ArrayList<CommentItem>()
    private val expanded = HashSet<String>()

    /** Loading / empty / error message shown below the list, null hides it */
    var status: CharSequence? = null
        set(value) {
            val hadStatus = field != null
            field = value
            when {
                hadStatus && value == null -> notifyItemRemoved(comments.size)
                !hadStatus && value != null -> notifyItemInserted(comments.size)
                value != null -> notifyItemChanged(comments.size)
            }
        }

    fun addAll(items: List<CommentItem>) {
        val start = comments.size
        comments.addAll(items)
        notifyItemRangeInserted(start, items.size)
    }

    fun sync(item: CommentItem) {
        val index = comments.indexOfFirst { it.id != null && it.id == item.id }
        if (index != -1) {
            comments[index] = item
            notifyItemChanged(index)
        }
    }

    override fun getItemCount(): Int = comments.size + if (status != null) 1 else 0

    override fun getItemViewType(position: Int): Int = if (position < comments.size) TYPE_COMMENT else TYPE_STATUS

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_COMMENT) {
            CommentHolder(inflater.inflate(R.layout.item_comment, parent, false))
        } else {
            object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_comments_status, parent, false)) {}
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is CommentHolder) {
            holder.bind(comments[position])
        } else {
            (holder.itemView as TextView).text = status
        }
    }

    private inner class CommentHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val avatar: ImageView = itemView.findViewById(R.id.comment_avatar)
        private val meta: TextView = itemView.findViewById(R.id.comment_meta)
        private val text: TextView = itemView.findViewById(R.id.comment_text)
        private val like: TextView = itemView.findViewById(R.id.comment_like)
        private val replies: TextView = itemView.findViewById(R.id.comment_replies)
        private var item: CommentItem? = null

        init {
            text.setOnClickListener {
                val id = item?.id ?: return@setOnClickListener
                if (!expanded.add(id)) expanded.remove(id)
                @Suppress("DEPRECATION") notifyItemChanged(adapterPosition)
            }
            itemView.setOnClickListener { item?.takeIf { !it.isEmpty }?.let(onOpenReplies) }
            replies.setOnClickListener { item?.takeIf { !it.isEmpty }?.let(onOpenReplies) }
            itemView.setOnLongClickListener { item?.let(onToggleLike); true }
            like.setOnClickListener { item?.let(onToggleLike) }
        }

        fun bind(comment: CommentItem) {
            item = comment
            avatar.loadAvatar(comment.authorPhoto)
            meta.text = listOfNotNull(comment.authorName, comment.publishedDate)
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
            text.text = comment.message
            text.maxLines = if (comment.id != null && comment.id in expanded) Int.MAX_VALUE else COLLAPSED_LINES

            like.text = comment.likeCount.orEmpty()
            val likeColor = if (comment.isLiked) {
                ContextCompat.getColor(itemView.context, R.color.st_red)
            } else {
                ContextCompat.getColor(itemView.context, R.color.st_on_background)
            }
            like.compoundDrawablesRelative.filterNotNull().forEach { it.mutate().setTint(likeColor) }

            val replyCount = comment.replyCount
            replies.visible(!replyCount.isNullOrEmpty())
            replies.text = replyCount // label of the backend, e.g. "12 replies"
        }
    }

    companion object {
        private const val TYPE_COMMENT = 0
        private const val TYPE_STATUS = 1
        private const val COLLAPSED_LINES = 6
    }
}
