package com.liskovsoft.smartyoutubetv2.mobile.ui.common

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import com.liskovsoft.smartyoutubetv2.mobile.R

/**
 * FrameLayout with a fixed aspect ratio (height = width * heightRatio), e.g. 16:9 thumbnails.
 */
class RatioFrameLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {
    var heightRatio: Float = 9f / 16f
        set(value) {
            field = value
            requestLayout()
        }

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.RatioFrameLayout)
            heightRatio = a.getFloat(R.styleable.RatioFrameLayout_heightRatio, heightRatio)
            a.recycle()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = (width * heightRatio).toInt()
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }
}
