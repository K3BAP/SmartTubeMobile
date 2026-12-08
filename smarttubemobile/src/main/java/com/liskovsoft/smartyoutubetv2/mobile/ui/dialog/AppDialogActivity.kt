package com.liskovsoft.smartyoutubetv2.mobile.ui.dialog

import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.AppDialogView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivityAppDialogBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import java.util.IdentityHashMap
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * All menus and settings of the shared core (video menu, quality, settings pages...) as a bottom sheet.
 *
 * Implements the shared [AppDialogView]. Nested categories are shown as pages inside the sheet,
 * the back button returns to the previous page (same behaviour as the TV preference screens).
 */
class AppDialogActivity : MobileActivity(), AppDialogView {
    private class Page(val title: CharSequence?, val categories: List<OptionCategory>, val single: OptionCategory?)

    private lateinit var binding: ActivityAppDialogBinding
    private lateinit var behavior: BottomSheetBehavior<View>
    private lateinit var presenter: AppDialogPresenter
    private lateinit var adapter: OptionsAdapter

    private val pages = ArrayList<Page>()
    /** Radio lists only report the newly selected item, so the current choice is tracked here */
    private val radioSelection = IdentityHashMap<OptionCategory, OptionItem>()
    private var isPausedState = false
    private var isTransparentState = false
    private var isOverlayState = false
    private var dialogId = 0
    private var isClosed = false

    override val isPartOfViewStack: Boolean = false

    // Translucent window, the calling screen stays visible behind the sheet
    override val themeResId: Int
        get() = R.style.Theme_SmartTubeMobile_Dialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityAppDialogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = OptionsAdapter(::onCategoryClicked, ::onOptionClicked)
        binding.options.layoutManager = LinearLayoutManager(this)
        binding.options.adapter = adapter

        binding.back.setOnClickListener { goBack() }
        binding.scrim.setOnClickListener { dismissAnimated() }
        limitSheetWidth()

        behavior = BottomSheetBehavior.from(binding.sheet)
        behavior.isHideable = true
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_HIDDEN
        behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_EXPANDED) {
                    binding.scrim.animate().alpha(1f).setDuration(150).start()
                }
                if (newState == BottomSheetBehavior.STATE_HIDDEN && pages.isNotEmpty()) {
                    closeNow()
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) {
                binding.scrim.alpha = (slideOffset + 1f).coerceIn(0f, 1f)
            }
        })

        presenter = AppDialogPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onResume() {
        super.onResume()
        isPausedState = false
    }

    override fun onPause() {
        super.onPause()
        isPausedState = true
    }

    override fun onDestroy() {
        super.onDestroy()
        if (presenter.view === this) {
            presenter.onViewDestroyed()
        }
    }

    // region AppDialogView

    override fun show(
        categories: List<OptionCategory>?,
        title: CharSequence?,
        isExpandable: Boolean,
        isTransparent: Boolean,
        isOverlay: Boolean,
        id: Int
    ) {
        if (isFinishing) {
            return
        }

        isTransparentState = if (pages.isEmpty()) isTransparent else isTransparentState
        isOverlayState = isOverlay
        dialogId = id

        val list = categories.orEmpty().filter { it.options != null }

        val page = if (isExpandable && list.size == 1) {
            Page(list[0].title ?: title, list, list[0])
        } else {
            Page(title, list, null)
        }

        pages.add(page)
        render()

        if (behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
            binding.sheet.post { behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        }
    }

    /**
     * Called by the presenter (close dialog) and by the system back button.
     */
    override fun finish() {
        if (isBackPressed) {
            resetBackState()
            if (canGoBack()) {
                goBack()
            } else {
                dismissAnimated()
            }
            return
        }

        closeNow()
    }

    override fun goBack() {
        if (canGoBack()) {
            pages.removeAt(pages.size - 1)
            render()
        } else {
            closeNow()
        }
    }

    override fun clearBackstack() {
        if (pages.size > 1) {
            val top = pages.last()
            pages.clear()
            pages.add(top)
            render()
        }
    }

    override fun canGoBack(): Boolean = pages.size > 1

    override fun isShown(): Boolean = !isPausedState && !isFinishing

    override fun isTransparent(): Boolean = isTransparentState

    override fun isOverlay(): Boolean = isOverlayState

    override fun isPaused(): Boolean = isPausedState

    override fun getViewId(): Int = dialogId

    // endregion

    private fun render() {
        val page = pages.lastOrNull() ?: return

        binding.title.text = page.title
        binding.title.visible(!TextUtils.isEmpty(page.title))
        binding.back.visible(canGoBack())
        binding.header.visible(!TextUtils.isEmpty(page.title) || canGoBack())
        binding.headerDivider.visible(binding.header.visibility == View.VISIBLE)

        adapter.submit(buildRows(page))
        binding.options.scrollToPosition(0)
    }

    private fun refresh() {
        val page = pages.lastOrNull() ?: return
        adapter.submit(buildRows(page))
    }

    private fun buildRows(page: Page): List<OptionRow> {
        val single = page.single ?: return page.categories.map { OptionRow.Category(it, summaryOf(it)) }
        val options = single.options.orEmpty()

        return when (single.type) {
            OptionCategory.TYPE_LONG_TEXT -> listOf(OptionRow.Text(options.firstOrNull()?.title))
            OptionCategory.TYPE_CHAT, OptionCategory.TYPE_COMMENTS -> listOf(OptionRow.Text(getString(R.string.not_available_yet)))
            OptionCategory.TYPE_SINGLE_SWITCH, OptionCategory.TYPE_SINGLE_BUTTON -> listOf(OptionRow.Category(single, null))
            OptionCategory.TYPE_RADIO_LIST -> {
                val selected = selectedRadio(single)
                options.map { OptionRow.Option(single, it, it === selected) }
            }
            else -> options.map { OptionRow.Option(single, it, it.isSelected) }
        }
    }

    private fun summaryOf(category: OptionCategory): CharSequence? = when (category.type) {
        OptionCategory.TYPE_RADIO_LIST -> selectedRadio(category)?.title
        OptionCategory.TYPE_CHECKBOX_LIST -> {
            val selected = category.options.orEmpty().filter { it.isSelected }.map { it.title }
            if (selected.isEmpty()) null else TextUtils.join(", ", selected)
        }
        else -> null
    }

    private fun selectedRadio(category: OptionCategory): OptionItem? =
        radioSelection[category] ?: category.options?.firstOrNull { it.isSelected }

    private fun onCategoryClicked(category: OptionCategory) {
        val item = category.options?.firstOrNull()

        when (category.type) {
            OptionCategory.TYPE_SINGLE_SWITCH -> {
                item?.onSelect(!item.isSelected)
                refresh()
            }
            OptionCategory.TYPE_SINGLE_BUTTON -> {
                item?.onSelect(true)
                refresh()
            }
            OptionCategory.TYPE_CHAT, OptionCategory.TYPE_COMMENTS -> {
                Toast.makeText(this, R.string.not_available_yet, Toast.LENGTH_SHORT).show()
            }
            else -> {
                pages.add(Page(category.title, listOf(category), category))
                render()
            }
        }
    }

    private fun onOptionClicked(category: OptionCategory, item: OptionItem) {
        when (category.type) {
            OptionCategory.TYPE_RADIO_LIST -> {
                radioSelection[category] = item
                item.onSelect(true)
            }
            OptionCategory.TYPE_CHECKBOX_LIST, OptionCategory.TYPE_STRING_LIST -> toggleMultiSelect(item)
        }

        refresh()
    }

    /**
     * Same rules as the TV app's multi select lists (required and mutually exclusive items).
     */
    private fun toggleMultiSelect(item: OptionItem) {
        val select = !item.isSelected

        if (select) {
            item.required?.forEach { required ->
                if (!required.isSelected) {
                    Toast.makeText(this, getString(CommonR.string.require_checked, required.title), Toast.LENGTH_SHORT).show()
                }
            }

            item.radio?.forEach { it.onSelect(false) }
        }

        item.onSelect(select)
    }

    private fun dismissAnimated() {
        if (behavior.state == BottomSheetBehavior.STATE_HIDDEN || binding.sheet.height == 0) {
            closeNow()
        } else {
            behavior.state = BottomSheetBehavior.STATE_HIDDEN
        }
    }

    private fun closeNow() {
        if (isClosed) {
            return
        }
        isClosed = true
        presenter.onFinish()
        finishWithoutParent()
        overridePendingTransition(0, 0)
    }

    /** Centered, not wider than a phone on tablets / landscape */
    private fun limitSheetWidth() {
        val maxWidth = dp(640)
        if (resources.displayMetrics.widthPixels > maxWidth) {
            binding.sheet.layoutParams = binding.sheet.layoutParams.apply { width = maxWidth }
        }
    }
}
