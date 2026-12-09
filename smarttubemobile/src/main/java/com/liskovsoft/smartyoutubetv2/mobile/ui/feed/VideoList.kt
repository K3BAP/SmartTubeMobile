package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup

/**
 * Ordered list of videos built from one or more [VideoGroup]s.
 *
 * Same update semantics as the TV app's VideoGroupObjectAdapter, so the shared presenters
 * behave identically: a continued group is the same object with more videos, only the new tail is added.
 */
class VideoList(private val listener: Listener) {
    interface Listener {
        fun onInserted(position: Int, count: Int)
        fun onRemoved(position: Int, count: Int)
        fun onChanged(position: Int, count: Int)
    }

    val items: MutableList<Video> = ArrayList()
    private val groups: MutableList<VideoGroup> = ArrayList()

    val size: Int get() = items.size

    /** Groups in the order of the list (a continued group is the same object) */
    val groupList: List<VideoGroup> get() = groups

    fun isEmpty(): Boolean = items.isEmpty()

    fun last(): Video? = items.lastOrNull()

    fun add(group: VideoGroup) {
        val videos = group.videos ?: return

        if (group.action == VideoGroup.ACTION_PREPEND) {
            prepend(group, videos)
        } else {
            append(group, videos)
        }
    }

    private fun prepend(group: VideoGroup, videos: List<Video>) {
        val begin = items.size

        if (groups.contains(group)) {
            if (videos.size > begin) {
                items.addAll(0, videos.subList(begin, videos.size))
            }
        } else {
            items.addAll(0, videos)
            groups.add(0, group)
        }

        val count = items.size - begin
        if (count > 0) {
            listener.onInserted(0, count)
        }
    }

    private fun append(group: VideoGroup, videos: List<Video>) {
        val begin = items.size

        if (groups.contains(group)) {
            // The continued group contains the old videos as well. Add only the tail.
            val groupStart = indexOfGroupStart(group)
            val alreadyAdded = items.size - groupStart
            if (videos.size > alreadyAdded) {
                items.addAll(videos.subList(alreadyAdded, videos.size))
            }
        } else {
            items.addAll(videos)
            groups.add(group)
        }

        val count = items.size - begin
        if (count > 0) {
            listener.onInserted(begin, count)
        }
    }

    private fun indexOfGroupStart(group: VideoGroup): Int {
        val first = group.videos?.firstOrNull() ?: return items.size
        val index = items.indexOfFirst { it === first }
        return if (index == -1) items.size else index
    }

    fun remove(group: VideoGroup) {
        val videos = group.videos ?: return
        for (video in videos) {
            while (true) {
                val index = items.indexOf(video)
                if (index == -1) {
                    break
                }
                items.removeAt(index)
                listener.onRemoved(index, 1)
                video.group?.remove(video)
            }
        }
    }

    fun removeAuthor(group: VideoGroup) {
        val author = group.videos?.firstOrNull()?.getAuthor() ?: return
        val result = items.filter { it.getAuthor() == author }
        if (result.isNotEmpty()) {
            remove(VideoGroup.from(result))
        }
    }

    fun sync(group: VideoGroup) {
        val videos = group.videos ?: return
        for (video in videos) {
            for (i in items.indices) {
                val origin = items[i]
                if (origin == video) {
                    origin.sync(video)
                    listener.onChanged(i, 1)
                }
            }
        }
    }

    fun clear() {
        val count = items.size
        items.clear()
        groups.clear()
        if (count > 0) {
            listener.onRemoved(0, count)
        }
    }

    fun indexOf(video: Video?): Int = if (video == null) -1 else items.indexOf(video)

    /**
     * Apply a presenter update (append/replace/remove/sync) to this list.
     */
    fun apply(group: VideoGroup) {
        when (group.action) {
            VideoGroup.ACTION_REPLACE -> {
                clear()
                if (!group.isEmpty) add(group)
            }
            VideoGroup.ACTION_REMOVE -> remove(group)
            VideoGroup.ACTION_REMOVE_AUTHOR -> removeAuthor(group)
            VideoGroup.ACTION_SYNC -> sync(group)
            else -> if (!group.isEmpty) add(group)
        }
    }
}
