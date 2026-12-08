package com.liskovsoft.smartyoutubetv2.mobile.ui.feed

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * The TV settings grid as a phone settings list. Each entry opens the shared settings dialog.
 */
class SettingsListAdapter : RecyclerView.Adapter<SettingsListAdapter.Holder>() {
    private val items = ArrayList<SettingsItem>()

    fun submit(newItems: List<SettingsItem>?) {
        items.clear()
        if (newItems != null) {
            items.addAll(newItems)
        }
        notifyDataSetChanged()
    }

    fun isEmpty(): Boolean = items.isEmpty()

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_settings, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val icon: ImageView = itemView.findViewById(R.id.icon)
        private val title: TextView = itemView.findViewById(R.id.title)
        private var item: SettingsItem? = null

        init {
            itemView.setOnClickListener { item?.onClick?.run() }
        }

        fun bind(settingsItem: SettingsItem) {
            item = settingsItem
            title.text = settingsItem.title
            if (settingsItem.imageResId > 0) {
                icon.setImageResource(phoneIcon(settingsItem.imageResId))
                icon.visibility = View.VISIBLE
            } else {
                icon.setImageDrawable(null)
                icon.visibility = View.INVISIBLE
            }
        }
    }

    companion object {
        /** Shared icons that can't be tinted (colored bitmaps) */
        private fun phoneIcon(resId: Int): Int = when (resId) {
            CommonR.drawable.settings_dearrow -> R.drawable.ic_settings_dearrow
            else -> resId
        }
    }
}
