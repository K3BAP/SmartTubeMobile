package com.liskovsoft.smartyoutubetv2.mobile.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager
import com.liskovsoft.smartyoutubetv2.mobile.R
import kotlin.math.max

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun Context.widthDp(): Int = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()

/**
 * Number of grid columns so that one column is at most [maxColumnWidthDp] wide.
 */
fun Context.columnsFor(maxColumnWidthDp: Int, min: Int = 1): Int =
    max(min, (widthDp() + maxColumnWidthDp - 1) / maxColumnWidthDp)

/** Tablets: smallest width of at least 600dp */
fun Context.isTablet(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

/**
 * Lists of big cards (search, channel, watch page) would get huge on tablets. The content is centered
 * and limited to [maxWidthDp] by padding the list.
 */
fun RecyclerView.limitContentWidth(maxWidthDp: Int = 720) {
    val maxWidth = context.dp(maxWidthDp)
    clipToPadding = false
    // Follows the width (rotation, two column layout)
    addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
        if (right - left != oldRight - oldLeft) {
            val padding = max(0, (right - left - maxWidth) / 2)
            if (padding != view.paddingLeft) {
                view.post { view.setPadding(padding, view.paddingTop, padding, view.paddingBottom) }
            }
        }
    }
}

fun View.visible(show: Boolean) {
    visibility = if (show) View.VISIBLE else View.GONE
}

/**
 * Glide for this view, or null when its activity is already destroyed (Glide throws then).
 * The shared PlaybackPresenter keeps calling a finished watch page until a new one is created.
 */
private fun ImageView.glide(): RequestManager? {
    var ctx: Context? = context
    while (ctx is ContextWrapper && ctx !is Activity) {
        ctx = ctx.baseContext
    }
    return if (ctx is Activity && ctx.isDestroyed) null else Glide.with(context)
}

fun ImageView.loadThumbnail(url: String?) {
    if (url.isNullOrEmpty()) {
        glide()?.clear(this)
        setImageDrawable(null)
        return
    }

    val glide = glide() ?: return
    val request = glide
        .load(url)
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)

    if (DeviceClass.isLowEnd(context)) {
        // Half the memory per thumbnail (no alpha needed) and no cross fade (two layers per card while scrolling)
        request
            .format(DecodeFormat.PREFER_RGB_565)
            .dontAnimate()
            .into(this)
    } else {
        request
            .transition(DrawableTransitionOptions.withCrossFade(150))
            .into(this)
    }
}

fun ImageView.loadAvatar(url: String?) {
    if (url.isNullOrEmpty()) {
        glide()?.clear(this)
        setImageResource(R.drawable.bg_placeholder_round)
        return
    }

    val glide = glide() ?: return
    glide
        .load(url)
        .circleCrop()
        .placeholder(R.drawable.bg_placeholder_round)
        .into(this)
}

/**
 * Some views of the shared core are not implemented on the phone yet.
 * Returns true (and shows a hint) when [viewClass] has no phone activity.
 */
fun Context.hintIfNotAvailable(viewClass: Class<*>): Boolean {
    if (ViewManager.instance(this).getActivity(viewClass) != null) {
        return false
    }

    Toast.makeText(this, R.string.not_available_yet, Toast.LENGTH_SHORT).show()
    return true
}
