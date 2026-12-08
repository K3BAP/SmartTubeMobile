package com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer

import com.google.android.exoplayer2.SimpleExoPlayer
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * State of the mini player (YouTube app style): the watch page was minimized, the player keeps
 * running in the background (like the background playback of the TV app) and every screen with a
 * [MiniPlayerView] shows the video at the bottom.
 */
object MiniPlayer {
    /** The minimized player (PlaybackActivity) */
    interface Host {
        val exoPlayer: SimpleExoPlayer?
        val currentVideo: Video?
        fun onMiniPlayPause()
        fun onMiniExpand()
        fun onMiniClose()
    }

    fun interface Listener {
        fun onMiniPlayerChanged()
    }

    var host: Host? = null
        private set

    val isActive: Boolean
        get() = host != null

    private val listeners = LinkedHashSet<Listener>()

    fun show(host: Host) {
        this.host = host
        notifyChanged()
    }

    fun hide() {
        if (host == null) {
            return
        }
        host = null
        notifyChanged()
    }

    /** Video or state changed */
    fun notifyChanged() {
        listeners.toList().forEach { it.onMiniPlayerChanged() }
    }

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /** Stop the playback, e.g. when the app is left with the back button */
    fun close() {
        host?.onMiniClose()
    }
}
