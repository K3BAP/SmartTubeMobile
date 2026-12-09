package com.liskovsoft.smartyoutubetv2.mobile.ui.dialog

import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.text.TextUtils
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.AppDialogView
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.BackgroundPlayback
import com.liskovsoft.smartyoutubetv2.mobile.TvOnlySettings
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
 * Comments (and their replies) are pages with their own list, sized like the YouTube comments panel.
 */
class AppDialogActivity : MobileActivity(), AppDialogView {
    private class Page(val title: CharSequence?, val categories: List<OptionCategory>, val single: OptionCategory?) {
        var comments: CommentsSession? = null
        var scrollState: Parcelable? = null
    }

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
    /** The window transition is over, the sheet can slide in (see [onEnterAnimationComplete]) */
    private var isWindowReady = false
    private val windowReadyFallback = Runnable { onWindowReady() }

    override val isPartOfViewStack: Boolean = false

    // Translucent window, the calling screen stays visible behind the sheet
    override val themeResId: Int
        get() = R.style.Theme_SmartTubeMobile_Dialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableWindowTransitions()

        binding = ActivityAppDialogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = OptionsAdapter(::onCategoryClicked, ::onOptionClicked)
        binding.options.layoutManager = LinearLayoutManager(this)
        binding.options.adapter = adapter
        binding.options.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = checkLoadMoreComments()
        })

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

        // Invisible while the system animates the window in (it would slide the scrim up with it)
        binding.root.visibility = View.INVISIBLE
        binding.root.postDelayed(windowReadyFallback, WINDOW_READY_TIMEOUT_MS)

        presenter = AppDialogPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        onWindowReady()
    }

    private fun onWindowReady() {
        if (isWindowReady) {
            return
        }
        isWindowReady = true
        binding.root.removeCallbacks(windowReadyFallback)
        binding.root.visibility = View.VISIBLE
        if (pages.isNotEmpty() && behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
            binding.sheet.post { behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        }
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

        val list = BackgroundPlayback.replaceIn(this, TvOnlySettings.filterCategories(this, categories.orEmpty().filter { it.options != null }))

        if (isExpandable && list.size == 1) {
            openPage(Page(list[0].title ?: title, list, list[0]))
        } else {
            openPage(Page(title, list, null))
        }

        if (behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
            if (isWindowReady) {
            binding.sheet.post { behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        }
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
            pages.removeAt(pages.size - 1).comments?.finish()
            render()
        } else {
            closeNow()
        }
    }

    override fun clearBackstack() {
        if (pages.size > 1) {
            val top = pages.last()
            pages.dropLast(1).forEach { it.comments?.finish() }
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

    private fun openPage(page: Page) {
        // Return to the same scroll position later (e.g. comments -> replies -> back)
        pages.lastOrNull()?.scrollState = binding.options.layoutManager?.onSaveInstanceState()

        val receiver = page.single?.takeIf { it.type == OptionCategory.TYPE_COMMENTS }
            ?.options?.firstOrNull()?.commentsReceiver
        val session = receiver?.let { CommentsSession(it) }
        page.comments = session

        pages.add(page)
        render()
        session?.start()
    }

    private fun render() {
        val page = pages.lastOrNull() ?: return
        val comments = page.comments

        val title = if (comments != null) {
            getString(if (pages.count { it.comments != null } > 1) R.string.comment_replies_title else R.string.comments)
        } else {
            page.title
        }
        binding.title.text = title
        binding.title.visible(!TextUtils.isEmpty(title))
        binding.back.visible(canGoBack())
        binding.header.visible(!TextUtils.isEmpty(title) || canGoBack())
        binding.headerDivider.visible(binding.header.visibility == View.VISIBLE)

        if (comments != null) {
            binding.options.adapter = comments.adapter
        } else {
            binding.options.adapter = adapter
            adapter.submit(buildRows(page))
        }

        val state = page.scrollState
        if (state != null) {
            binding.options.layoutManager?.onRestoreInstanceState(state)
            page.scrollState = null
        } else {
            binding.options.scrollToPosition(0)
        }

        applySheetSize(comments != null)
    }

    private fun refresh() {
        val page = pages.lastOrNull() ?: return
        if (page.comments == null) {
            adapter.submit(buildRows(page))
        }
    }

    /**
     * Comments use a fixed height. Opened from the watch page on a phone, they fill the space below the
     * player like in the YouTube app, the video stays visible (no scrim).
     */
    private fun applySheetSize(isComments: Boolean) {
        if (!isComments) {
            binding.scrim.setBackgroundColor(ContextCompat.getColor(this, R.color.st_scrim))
            binding.sheet.fixedHeight = 0
            return
        }

        binding.root.post {
            val rootHeight = binding.root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
            val rootWidth = binding.root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val belowPlayer = rootHeight > rootWidth &&
                    resources.configuration.smallestScreenWidthDp < 600 &&
                    viewManager.topView == PlaybackView::class.java
            binding.scrim.setBackgroundColor(
                if (belowPlayer) android.graphics.Color.TRANSPARENT else ContextCompat.getColor(this, R.color.st_scrim)
            )
            binding.sheet.fixedHeight = if (belowPlayer) {
                rootHeight - rootWidth * 9 / 16
            } else {
                (rootHeight * 0.85f).toInt()
            }
        }
    }

    private fun checkLoadMoreComments() {
        val session = pages.lastOrNull()?.comments ?: return
        val layoutManager = binding.options.layoutManager as? LinearLayoutManager ?: return
        if (layoutManager.findLastVisibleItemPosition() >= session.adapter.itemCount - 5) {
            session.loadMore()
        }
    }

    private fun buildRows(page: Page): List<OptionRow> {
        val single = page.single ?: return page.categories.map { OptionRow.Category(it, summaryOf(it)) }
        val options = TvOnlySettings.filterOptions(this, single.options.orEmpty())

        return when (single.type) {
            OptionCategory.TYPE_LONG_TEXT -> listOf(OptionRow.Text(options.firstOrNull()?.title))
            OptionCategory.TYPE_CHAT -> listOf(OptionRow.Text(getString(R.string.not_available_yet)))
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
            val selected = TvOnlySettings.filterOptions(this, category.options.orEmpty()).filter { it.isSelected }.map { it.title }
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
            OptionCategory.TYPE_CHAT -> {
                Toast.makeText(this, R.string.not_available_yet, Toast.LENGTH_SHORT).show()
            }
            else -> openPage(Page(category.title, listOf(category), category))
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
        pages.forEach { it.comments?.finish() }
        presenter.onFinish()
        finishWithoutParent()
        overridePendingTransition(0, 0)
    }

    /** State of the comments restored by the shared CommentsController when the comments are opened again */
    private class CommentsBackup(val comments: List<CommentItem>, val group: CommentGroup?) : CommentsReceiver.Backup

    /**
     * Connects a page to the shared [CommentsReceiver] (same contract as the TV CommentsPreferenceDialogFragment).
     */
    private inner class CommentsSession(private val receiver: CommentsReceiver) : CommentsReceiver.Callback {
        val adapter = CommentsAdapter(receiver::onCommentClicked, receiver::onCommentLongClicked)
        private var group: CommentGroup? = null
        private var isLoading = false
        private var isFinished = false

        fun start() {
            isLoading = true
            adapter.status = receiver.loadingMessage
            receiver.setCallback(this)
            receiver.onStart()
        }

        fun loadMore() {
            val current = group ?: return
            if (isLoading || isFinished || current.nextCommentsKey == null) {
                return
            }
            isLoading = true
            receiver.onLoadMore(current)
        }

        fun finish() {
            if (isFinished) {
                return
            }
            isFinished = true
            if (adapter.comments.isNotEmpty()) {
                receiver.onFinish(CommentsBackup(ArrayList(adapter.comments), group))
            } else {
                receiver.setCallback(null)
            }
        }

        override fun onCommentGroup(commentGroup: CommentGroup?) = runOnUiThread {
            if (isFinished) return@runOnUiThread
            isLoading = false

            val items = commentGroup?.comments
            if (commentGroup != null && items != null) {
                val isFirstPage = adapter.comments.isEmpty()
                adapter.addAll(items.filter { !it.message.isNullOrEmpty() || !it.authorName.isNullOrEmpty() })
                group = commentGroup
                if (isFirstPage && pages.lastOrNull()?.comments === this) {
                    // The list is anchored at the loading row otherwise
                    binding.options.scrollToPosition(0)
                }
            }
            updateStatus()
            binding.options.post { checkLoadMoreComments() } // short lists don't scroll
        }

        override fun onBackup(backup: CommentsReceiver.Backup?) = runOnUiThread {
            val data = backup as? CommentsBackup ?: return@runOnUiThread
            isLoading = false
            adapter.addAll(data.comments)
            group = data.group
            updateStatus()
        }

        override fun onSync(commentItem: CommentItem?) = runOnUiThread {
            commentItem?.let(adapter::sync)
        }

        private fun updateStatus() {
            adapter.status = when {
                adapter.comments.isEmpty() -> receiver.errorMessage
                group?.nextCommentsKey != null -> receiver.loadingMessage
                else -> null
            }
        }
    }

    /**
     * The sheet slides in and the scrim fades in by themselves, the window must not move
     * (Android 14+ ignores the window animation style for some transitions).
     */
    private fun disableWindowTransitions() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /** Centered, not wider than a phone on tablets / landscape */
    private fun limitSheetWidth() {
        val maxWidth = dp(640)
        if (resources.displayMetrics.widthPixels > maxWidth) {
            binding.sheet.layoutParams = binding.sheet.layoutParams.apply { width = maxWidth }
        }
    }

    companion object {
        /** In case the system doesn't report the end of the window transition */
        private const val WINDOW_READY_TIMEOUT_MS = 500L
    }
}
