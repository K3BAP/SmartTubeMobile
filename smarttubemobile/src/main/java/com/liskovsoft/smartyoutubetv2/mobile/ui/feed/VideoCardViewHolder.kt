package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadThumbnail
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import kotlin.math.abs

/**
 * Callbacks from the feed to the hosting view (which forwards them to the shared presenter).
 */
interface FeedCallbacks {
    fun onVideoClicked(video: Video)
    fun onVideoMenu(video: Video)
    fun onScrollEnd(video: Video)
}

/**
 * View holder for all video card layouts (feed card, shelf card, shorts card).
 * Views that don't exist in a layout are simply skipped.
 */
class VideoCardViewHolder(itemView: View, private val callbacks: FeedCallbacks) : RecyclerView.ViewHolder(itemView) {
    private val thumbnail: ShapeableImageView = itemView.findViewById(R.id.thumbnail)
    private val title: TextView = itemView.findViewById(R.id.title)
    private val meta: TextView? = itemView.findViewById(R.id.meta)
    private val badge: TextView? = itemView.findViewById(R.id.badge)
    private val watched: ProgressBar? = itemView.findViewById(R.id.watched)
    private val avatar: TextView? = itemView.findViewById(R.id.avatar)
    private val more: ImageButton? = itemView.findViewById(R.id.more)
    private var video: Video? = null

    init {
        itemView.setOnClickListener { video?.let(callbacks::onVideoClicked) }
        itemView.setOnLongClickListener {
            video?.let(callbacks::onVideoMenu)
            true
        }
        more?.setOnClickListener { video?.let(callbacks::onVideoMenu) }
    }

    fun bind(item: Video, roundedThumbnail: Boolean? = null) {
        video = item

        if (roundedThumbnail != null) {
            thumbnail.shapeAppearanceModel = if (roundedThumbnail) roundedShape(itemView) else ShapeAppearanceModel()
        }

        thumbnail.loadThumbnail(item.getCardImageUrl())
        title.text = item.getTitle()

        meta?.let {
            val secondTitle = item.getSecondTitle()
            it.text = secondTitle
            it.visible(!secondTitle.isNullOrEmpty())
        }

        badge?.let {
            when {
                item.isLive -> {
                    it.setText(R.string.live_badge)
                    it.setBackgroundResource(R.drawable.bg_badge_live)
                    it.visible(true)
                }
                !item.badge.isNullOrEmpty() -> {
                    it.text = item.badge
                    it.setBackgroundResource(R.drawable.bg_badge)
                    it.visible(true)
                }
                else -> it.visible(false)
            }
        }

        watched?.let {
            val percent = item.percentWatched
            it.visible(percent > 0)
            it.progress = percent.toInt().coerceIn(0, 100)
        }

        avatar?.let { bindLetterAvatar(it, item.getAuthor()) }
    }

    companion object {
        private val AVATAR_COLORS = intArrayOf(
            0xFF5C6BC0.toInt(), 0xFF26A69A.toInt(), 0xFFEF5350.toInt(), 0xFFAB47BC.toInt(),
            0xFF42A5F5.toInt(), 0xFFFF7043.toInt(), 0xFF66BB6A.toInt(), 0xFF8D6E63.toInt()
        )

        fun create(parent: ViewGroup, layoutResId: Int, callbacks: FeedCallbacks): VideoCardViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(layoutResId, parent, false)
            return VideoCardViewHolder(view, callbacks)
        }

        private fun roundedShape(view: View): ShapeAppearanceModel =
            ShapeAppearanceModel.builder().setAllCornerSizes(view.context.dp(12).toFloat()).build()

        /**
         * The feed items don't contain channel avatars. Show the first letter like the YouTube app
         * does for channels without a picture.
         */
        fun bindLetterAvatar(view: TextView, author: String?) {
            if (author.isNullOrBlank()) {
                view.visibility = View.INVISIBLE
                return
            }
            view.visibility = View.VISIBLE
            view.text = author.trim().substring(0, 1).uppercase()
            val color = AVATAR_COLORS[abs(author.hashCode()) % AVATAR_COLORS.size]
            ViewCompat.setBackgroundTintList(view, ColorStateList.valueOf(color))
        }
    }
}
