package com.liskovsoft.smartyoutubetv2.mobile.ui.common

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import com.liskovsoft.smartyoutubetv2.mobile.R

/**
 * LinearLayout that never grows above a fraction of the screen height (bottom sheets).
 * [fixedHeight] forces an exact height instead (e.g. the comments panel below the player).
 */
class MaxHeightLinearLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {
    private var maxHeightFraction = 0.85f

    var fixedHeight: Int = 0
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.MaxHeightLinearLayout)
            maxHeightFraction = a.getFloat(R.styleable.MaxHeightLinearLayout_maxHeightFraction, maxHeightFraction)
            a.recycle()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (fixedHeight > 0) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(fixedHeight, MeasureSpec.EXACTLY))
            return
        }

        val maxHeight = (resources.displayMetrics.heightPixels * maxHeightFraction).toInt()
        val size = MeasureSpec.getSize(heightMeasureSpec)
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val limited = if (mode == MeasureSpec.UNSPECIFIED) maxHeight else minOf(size, maxHeight)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limited, MeasureSpec.AT_MOST))
    }
}
