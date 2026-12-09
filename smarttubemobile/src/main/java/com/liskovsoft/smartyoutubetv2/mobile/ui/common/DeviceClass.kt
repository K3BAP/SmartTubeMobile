package com.liskovsoft.smartyoutubetv2.mobile.ui.common

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * Rough device class: low end devices get lighter defaults (video quality, thumbnails).
 */
object DeviceClass {
    private const val LOW_END_RAM_BYTES = 3L * 1024 * 1024 * 1024

    private var lowEnd: Boolean? = null

    /** Low RAM devices (Android Go), up to 3 GB RAM or older than Android 8 */
    fun isLowEnd(context: Context): Boolean = lowEnd ?: detect(context.applicationContext).also { lowEnd = it }

    private fun detect(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26) {
            return true
        }
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (activityManager.isLowRamDevice) {
            return true
        }
        val memory = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)
        // totalMem is a bit less than the nominal size (kernel), "3 GB" devices are below the limit
        return memory.totalMem <= LOW_END_RAM_BYTES
    }
}
