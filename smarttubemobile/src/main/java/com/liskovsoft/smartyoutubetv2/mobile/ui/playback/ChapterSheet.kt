package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.app.Activity
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadThumbnail
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/** Chapter of the current video (from the chapter suggestions of the SuggestionsController) */
class Chapter(val title: String, val startMs: Long, val imageUrl: String?) {
    companion object {
        fun from(videos: List<Video>): List<Chapter> =
            videos.filter { it.isChapter }
                .map { Chapter(it.getTitle().orEmpty(), it.startTimeMs, it.cardImageUrl) }
                .sortedBy { it.startMs }

        /** Index of the chapter at [positionMs], -1 before the first one */
        fun indexAt(chapters: List<Chapter>, positionMs: Long): Int = chapters.indexOfLast { it.startMs <= positionMs }
    }
}

/**
 * Chapter list of the watch page (YouTube app style): chapters in chronological order with their start
 * time, the current one highlighted. A tap jumps to the chapter.
 */
object ChapterSheet {
    fun show(activity: Activity, chapters: List<Chapter>, positionMs: Long, onSelected: (Chapter) -> Unit): BottomSheetDialog {
        val dialog = BottomSheetDialog(activity)
        val content = LayoutInflater.from(activity).inflate(R.layout.view_chapters_sheet, null)
        content.findViewById<TextView>(R.id.chapters_title).setText(CommonR.string.chapters)
        content.findViewById<View>(R.id.chapters_close).setOnClickListener { dialog.dismiss() }

        val current = Chapter.indexAt(chapters, positionMs)
        val list = content.findViewById<RecyclerView>(R.id.chapters_list)
        val layoutManager = LinearLayoutManager(activity)
        list.layoutManager = layoutManager
        list.adapter = Adapter(chapters, current) { chapter ->
            dialog.dismiss()
            onSelected(chapter)
        }
        if (current > 0) {
            layoutManager.scrollToPositionWithOffset(current, 0)
        }

        dialog.setContentView(content)
        dialog.setOnShowListener {
            // The sheet draws its own rounded background
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.setBackgroundColor(Color.TRANSPARENT)
        }
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.show()
        return dialog
    }

    private class Adapter(
        private val chapters: List<Chapter>,
        private val current: Int,
        private val onClick: (Chapter) -> Unit
    ) : RecyclerView.Adapter<Adapter.Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_chapter, parent, false))

        override fun getItemCount(): Int = chapters.size

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(chapters[position], position == current)

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val thumbnail: ImageView = itemView.findViewById(R.id.chapter_thumbnail)
            private val title: TextView = itemView.findViewById(R.id.chapter_title)
            private val time: TextView = itemView.findViewById(R.id.chapter_time)
            private val defaultBackground = itemView.background

            fun bind(chapter: Chapter, isCurrent: Boolean) {
                title.text = chapter.title
                time.text = PlayerControlsView.formatTime(chapter.startMs)
                thumbnail.visible(!chapter.imageUrl.isNullOrEmpty())
                thumbnail.loadThumbnail(chapter.imageUrl)
                itemView.isSelected = isCurrent
                if (isCurrent) {
                    itemView.setBackgroundResource(R.drawable.bg_chapter_current)
                } else {
                    itemView.background = defaultBackground
                }
                itemView.setOnClickListener { onClick(chapter) }
            }
        }
    }
}
