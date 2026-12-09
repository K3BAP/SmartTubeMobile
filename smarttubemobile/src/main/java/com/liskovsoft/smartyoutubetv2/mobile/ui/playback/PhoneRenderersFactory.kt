package com.liskovsoft.smartyoutubetv2.mobile.ui.playback

import android.content.Context
import android.os.Handler
import com.google.android.exoplayer2.Renderer
import com.google.android.exoplayer2.drm.DrmSessionManager
import com.google.android.exoplayer2.drm.FrameworkMediaCrypto
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector
import com.google.android.exoplayer2.video.VideoRendererEventListener
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.renderer.CustomOverridesRenderersFactory
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.renderer.DebugInfoMediaCodecVideoRenderer

/**
 * Renderers of the TV app, but the video decoder keeps running when the surface changes.
 *
 * The TV app forces the "set output surface workaround": every surface change releases the decoder and
 * creates a new one. On the phone the surface changes on every minimize/expand (watch page <-> mini player).
 * A new decoder has to start at the next key frame: it showed that (future) frame as a still image for
 * seconds until the playback reached it, while the audio went on.
 * Without the workaround the decoder just switches its output surface (and renders to a placeholder surface
 * while there is none). ExoPlayer's own list of devices with a broken switch still applies.
 */
class PhoneRenderersFactory(context: Context) : CustomOverridesRenderersFactory(context) {
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        drmSessionManager: DrmSessionManager<FrameworkMediaCrypto>?,
        playClearSamplesWithoutKeys: Boolean,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        super.buildVideoRenderers(
            context, extensionRendererMode, mediaCodecSelector, drmSessionManager, playClearSamplesWithoutKeys,
            enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out
        )
        out.filterIsInstance<DebugInfoMediaCodecVideoRenderer>().forEach { it.enableSetOutputSurfaceWorkaround(false) }
    }
}
