package com.liskovsoft.smartyoutubetv2.mobile.ui.dialog

import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible

/**
 * A row of the bottom sheet.
 */
sealed class OptionRow {
    /** An entry of the category list (opens the category, or acts directly for switches/buttons) */
    class Category(val category: OptionCategory, val summary: CharSequence?) : OptionRow()

    /** An option inside a category */
    class Option(val category: OptionCategory, val item: OptionItem, val isChecked: Boolean) : OptionRow()

    /** Plain text, e.g. a video description */
    class Text(val text: CharSequence?) : OptionRow()
}

class OptionsAdapter(
    private val onCategoryClick: (OptionCategory) -> Unit,
    private val onOptionClick: (OptionCategory, OptionItem) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val rows = ArrayList<OptionRow>()

    fun submit(newRows: List<OptionRow>) {
        rows.clear()
        rows.addAll(newRows)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = if (rows[position] is OptionRow.Text) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 1) {
            object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_option_text, parent, false)) {}
        } else {
            RowHolder(inflater.inflate(R.layout.item_option, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is OptionRow.Text -> (holder.itemView as TextView).text = row.text
            is OptionRow.Category -> (holder as RowHolder).bindCategory(row)
            is OptionRow.Option -> (holder as RowHolder).bindOption(row)
        }
    }

    inner class RowHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val indicator: View = itemView.findViewById(R.id.indicator_container)
        private val check: ImageView = itemView.findViewById(R.id.check)
        private val checkbox: CheckBox = itemView.findViewById(R.id.checkbox)
        private val title: TextView = itemView.findViewById(R.id.title)
        private val summary: TextView = itemView.findViewById(R.id.summary)
        private val toggle: SwitchMaterial = itemView.findViewById(R.id.toggle)
        private val chevron: ImageView = itemView.findViewById(R.id.chevron)

        fun bindCategory(row: OptionRow.Category) {
            val category = row.category
            val item = category.options?.firstOrNull()

            indicator.visible(false)

            when (category.type) {
                OptionCategory.TYPE_SINGLE_SWITCH -> {
                    setTexts(item?.title, item?.description)
                    toggle.visible(true)
                    toggle.isChecked = item?.isSelected == true
                    chevron.visible(false)
                }
                OptionCategory.TYPE_SINGLE_BUTTON -> {
                    setTexts(item?.title, item?.description)
                    toggle.visible(false)
                    chevron.visible(false)
                }
                else -> {
                    setTexts(category.title, row.summary)
                    toggle.visible(false)
                    chevron.visible(true)
                }
            }

            itemView.setOnClickListener { onCategoryClick(category) }
        }

        fun bindOption(row: OptionRow.Option) {
            val multiSelect = row.category.type == OptionCategory.TYPE_CHECKBOX_LIST
            val stringList = row.category.type == OptionCategory.TYPE_STRING_LIST

            indicator.visible(!stringList)
            checkbox.visible(multiSelect)
            checkbox.isChecked = row.isChecked
            check.visibility = if (!multiSelect && row.isChecked) View.VISIBLE else View.INVISIBLE

            setTexts(row.item.title, row.item.description)
            toggle.visible(false)
            chevron.visible(false)

            itemView.setOnClickListener { onOptionClick(row.category, row.item) }
        }

        private fun setTexts(titleText: CharSequence?, summaryText: CharSequence?) {
            title.text = titleText
            summary.text = summaryText
            summary.visible(!TextUtils.isEmpty(summaryText))
        }
    }
}
