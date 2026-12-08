package com.liskovsoft.smartyoutubetv2.mobile.ui.common

import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import com.bumptech.glide.Glide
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

fun View.visible(show: Boolean) {
    visibility = if (show) View.VISIBLE else View.GONE
}

fun ImageView.loadThumbnail(url: String?) {
    if (url.isNullOrEmpty()) {
        Glide.with(context).clear(this)
        setImageDrawable(null)
        return
    }

    Glide.with(context)
        .load(url)
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .transition(DrawableTransitionOptions.withCrossFade(150))
        .into(this)
}

fun ImageView.loadAvatar(url: String?) {
    if (url.isNullOrEmpty()) {
        Glide.with(context).clear(this)
        setImageResource(R.drawable.bg_placeholder_round)
        return
    }

    Glide.with(context)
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
