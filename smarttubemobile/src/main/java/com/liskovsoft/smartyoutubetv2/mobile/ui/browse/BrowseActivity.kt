package com.liskovsoft.smartyoutubetv2.mobile.ui.browse

import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.liskovsoft.smartyoutubetv2.common.app.models.data.BrowseSection
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.errors.ErrorFragmentData
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.AccountSettingsPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.PhoneAbout
import com.liskovsoft.smartyoutubetv2.mobile.PhoneUpdater
import com.liskovsoft.smartyoutubetv2.mobile.TvOnlySettings
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivityBrowseBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.columnsFor
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.hintIfNotAvailable
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.GridFeedAdapter
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ScrollEndListener
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.SettingsListAdapter
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ShelvesAdapter
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Main screen: bottom navigation + topic chips + feed (YouTube app layout).
 *
 * Implements the shared [BrowseView]; all data and actions come from the shared [BrowsePresenter],
 * exactly as on TV. The TV sidebar sections are mapped to bottom tabs and chips (see [BrowseTab]).
 */
class BrowseActivity : MobileActivity(), BrowseView {
    private enum class Mode { NONE, GRID, SHORTS, MULTI_GRID, SHELVES, SETTINGS }

    private lateinit var binding: ActivityBrowseBinding
    private lateinit var presenter: BrowsePresenter

    /** Sections in the order of the presenter (indexes of selectSection refer to this list) */
    private val sections = ArrayList<BrowseSection>()
    private var currentSectionId = NO_SECTION
    private val lastSectionOfTab = HashMap<BrowseTab, Int>()
    private var mode = Mode.NONE
    private var ignoreNavEvents = false
    private var chipSectionIds: List<Int> = emptyList()

    /** Videos for which a continuation has already been requested */
    private val requestedContinuations: MutableSet<Video> = Collections.newSetFromMap(IdentityHashMap())

    private val feedCallbacks = object : FeedCallbacks {
        override fun onVideoClicked(video: Video) {
            presenter.onVideoItemSelected(video)

            when {
                video.hasVideo() && hintIfNotAvailable(PlaybackView::class.java) -> return
                video.isChannel && hintIfNotAvailable(ChannelView::class.java) -> return
            }

            presenter.onVideoItemClicked(video)
        }

        override fun onVideoMenu(video: Video) {
            presenter.onVideoItemSelected(video)
            presenter.onVideoItemLongClicked(video)
        }

        override fun onScrollEnd(video: Video) = requestContinuation(video)
    }

    /** Channel avatars of the multi grid: a click loads the channel's uploads below */
    private val stripCallbacks = object : FeedCallbacks {
        override fun onVideoClicked(video: Video) {
            presenter.onVideoItemSelected(video)
            presenter.onVideoItemClicked(video)
        }

        override fun onVideoMenu(video: Video) {
            presenter.onVideoItemSelected(video)
            presenter.onVideoItemLongClicked(video)
        }

        override fun onScrollEnd(video: Video) = requestContinuation(video)
    }

    private val gridAdapter by lazy { GridFeedAdapter(feedCallbacks, stripCallbacks) }
    private val shelvesAdapter by lazy { ShelvesAdapter(feedCallbacks, ::openShelfPage) }
    /** All videos of one shelf ("More"), see [openShelfPage] */
    private val shelfPageAdapter by lazy { GridFeedAdapter(feedCallbacks, stripCallbacks) }
    private var shelfPageId = NO_SHELF
    private val shelfPageScrollEnd = ScrollEndListener(threshold = 6) {
        shelfPageAdapter.videos.last()?.let(::requestContinuation)
    }
    private val settingsAdapter by lazy { SettingsListAdapter() }
    private val feedScrollEnd = ScrollEndListener(threshold = 6) { onFeedScrollEnd() }
    private val rebuildNavigation = Runnable { updateNavigation() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityBrowseBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupBottomNavigation()
        setupFeed()
        setupShelfPage()

        presenter = BrowsePresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onResume() {
        super.onResume()
        presenter.onViewResumed()
        PhoneUpdater.checkOnStart(this)
    }

    override fun onPause() {
        super.onPause()
        presenter.onViewPaused()
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.root.removeCallbacks(rebuildNavigation)
        presenter.onViewDestroyed()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyLayoutManager(force = true)
        if (shelfPageId != NO_SHELF) {
            applyShelfPageLayout()
        }
    }

    private fun setupToolbar() {
        binding.toolbar.inflateMenu(R.menu.browse_toolbar)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_search -> {
                    if (!hintIfNotAvailable(SearchView::class.java)) {
                        SearchPresenter.instance(this).startSearch(null)
                    }
                    true
                }
                R.id.action_account -> {
                    // Account switching, sign in and sign out (the TV account selection has no sign in entry)
                    AccountSettingsPresenter.instance(this).show()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            if (ignoreNavEvents) {
                return@setOnItemSelectedListener true
            }
            val tab = BrowseTab.ofMenuId(item.itemId) ?: return@setOnItemSelectedListener false
            val target = lastSectionOfTab[tab]?.takeIf { id -> sections.any { it.id == id } }
                ?: sections.firstOrNull { it.id == tab.defaultSectionId }?.id
                ?: sections.firstOrNull { BrowseTab.of(it) == tab }?.id
                ?: return@setOnItemSelectedListener false
            selectSectionById(target, true)
            true
        }
        binding.bottomNav.setOnItemReselectedListener {
            if (!ignoreNavEvents) {
                scrollToTop()
            }
        }
    }

    private fun setupFeed() {
        binding.feed.addOnScrollListener(feedScrollEnd)
        binding.feed.addItemDecoration(gridSpacing)
        binding.refresh.setColorSchemeResources(R.color.st_red)
        binding.refresh.setOnRefreshListener {
            requestedContinuations.clear()
            presenter.refresh(false)
        }
    }

    // region BrowseView

    override fun addSection(index: Int, section: BrowseSection?) {
        if (section == null) {
            return
        }

        val existing = sections.indexOfFirst { it.id == section.id }

        if (existing != -1 && (index == -1 || existing == index)) {
            return
        }

        if (existing != -1) {
            sections.removeAt(existing)
        }

        if (index < 0 || index > sections.size) {
            sections.add(section)
        } else {
            sections.add(index, section)
        }

        scheduleNavigationUpdate()
    }

    override fun removeSection(section: BrowseSection?) {
        if (section == null) {
            return
        }

        if (sections.removeAll { it.id == section.id }) {
            scheduleNavigationUpdate()
        }
    }

    override fun removeAllSections() {
        sections.clear()
        scheduleNavigationUpdate()
    }

    override fun selectSection(index: Int, focusOnContent: Boolean) {
        if (index < 0 || sections.isEmpty()) {
            return
        }

        val section = sections[minOf(index, sections.size - 1)]
        // Like the leanback headers: selecting the current section again doesn't reload it.
        // A second load would cancel the running one (and its shared requests), leaving the section empty.
        selectSectionById(section.id, notifyPresenter = section.id != currentSectionId)
    }

    override fun updateSection(group: VideoGroup?) {
        if (group == null) {
            return
        }

        val section = group.section ?: sections.firstOrNull { it.id == currentSectionId }

        // Late results of a section that isn't shown anymore
        if (section != null && currentSectionId != NO_SECTION && section.id != currentSectionId) {
            return
        }

        hideMessage()

        when (modeOf(section)) {
            Mode.SHELVES -> {
                switchMode(Mode.SHELVES)
                shelvesAdapter.update(group)
                if (group.id == shelfPageId) {
                    shelfPageAdapter.updateVideos(group) // continuation loaded on the shelf page
                    binding.shelfPageList.post { shelfPageScrollEnd.check(binding.shelfPageList) }
                }
            }
            Mode.MULTI_GRID -> {
                switchMode(Mode.MULTI_GRID)
                if (group.position <= 0) {
                    gridAdapter.updateStrip(group)
                } else {
                    gridAdapter.updateVideos(group)
                }
            }
            Mode.SHORTS -> {
                switchMode(Mode.SHORTS)
                gridAdapter.updateVideos(group)
            }
            else -> {
                switchMode(Mode.GRID)
                gridAdapter.updateVideos(group)
            }
        }

        // Short lists can't be scrolled. Load more right away.
        binding.feed.post { feedScrollEnd.check(binding.feed) }
    }

    override fun updateSection(group: SettingsGroup?) {
        if (group == null) {
            return
        }

        hideMessage()
        switchMode(Mode.SETTINGS)
        settingsAdapter.submit(group.items?.let { PhoneAbout.replaceIn(this, TvOnlySettings.filterSections(this, it)) })
    }

    override fun clearSection(section: BrowseSection?) {
        clearContent()
    }

    override fun selectSectionItem(index: Int) {
        if (index >= 0 && mode != Mode.NONE) {
            val position = if (gridAdapter.hasStrip && isGridMode()) index + 1 else index
            binding.feed.scrollToPosition(position)
        }
    }

    override fun selectSectionItem(item: Video?) {
        if (item != null && isGridMode()) {
            val position = gridAdapter.adapterPositionOf(item)
            if (position != -1) {
                binding.feed.scrollToPosition(position)
            }
        }
    }

    override fun showError(data: ErrorFragmentData?) {
        if (data == null) {
            return
        }

        clearContent()
        binding.refresh.visible(false)
        binding.messageView.visible(true)
        binding.messageText.text = data.message
        binding.messageAction.text = data.actionText
        binding.messageAction.visible(!data.actionText.isNullOrEmpty())
        binding.messageAction.setOnClickListener { data.onAction() }
    }

    override fun showProgressBar(show: Boolean) {
        if (!show) {
            binding.refresh.isRefreshing = false
        }
        binding.progress.visible(show && !binding.refresh.isRefreshing)
    }

    override fun isProgressBarShowing(): Boolean =
        binding.progress.visibility == View.VISIBLE || binding.refresh.isRefreshing

    override fun focusOnContent() {
        // Touch UI: nothing to focus
    }

    override fun isEmpty(): Boolean = when (mode) {
        Mode.SHELVES -> shelvesAdapter.isEmpty()
        Mode.SETTINGS -> settingsAdapter.isEmpty()
        Mode.NONE -> true
        else -> gridAdapter.videos.isEmpty() && gridAdapter.stripAdapter.channels.isEmpty()
    }

    override fun updateBadge() {
        // TV only (bridge app badge)
    }

    // endregion

    private fun selectSectionById(sectionId: Int, notifyPresenter: Boolean) {
        val section = sections.firstOrNull { it.id == sectionId } ?: return

        if (sectionId != currentSectionId) {
            clearContent()
        }
        closeShelfPage()

        currentSectionId = sectionId
        lastSectionOfTab[BrowseTab.of(section)] = sectionId
        binding.root.removeCallbacks(rebuildNavigation)
        updateNavigation()

        if (notifyPresenter) {
            requestedContinuations.clear()
            presenter.onSectionFocused(sectionId)
        }
    }

    // region Shelf page

    private fun setupShelfPage() {
        binding.shelfPageToolbar.setNavigationOnClickListener { closeShelfPage() }
        binding.shelfPageList.adapter = shelfPageAdapter
        binding.shelfPageList.addOnScrollListener(shelfPageScrollEnd)
        binding.shelfPageList.addItemDecoration(shelfPageSpacing)
    }

    /**
     * All videos of a shelf as a vertical list (like the search results), over the feed. More videos are
     * loaded at the end of the list, the presenter continues the shelf's group.
     */
    private fun openShelfPage(shelf: ShelvesAdapter.Shelf) {
        shelfPageId = shelf.id
        binding.shelfPageToolbar.title = shelf.title
        shelfPageAdapter.clear()
        shelfPageAdapter.configure(shorts = shelf.isShorts, strip = false)
        applyShelfPageLayout()
        shelf.adapter.videos.groupList.forEach { shelfPageAdapter.videos.add(it) }
        binding.shelfPageList.scrollToPosition(0)

        binding.shelfPage.visible(true)
        binding.shelfPage.translationX = binding.shelfPage.width.toFloat().takeIf { it > 0 } ?: dp(360).toFloat()
        binding.shelfPage.animate().translationX(0f).setDuration(220).start()
        shelfPageBack.isEnabled = true
        binding.shelfPageList.post { shelfPageScrollEnd.check(binding.shelfPageList) }
    }

    private fun closeShelfPage() {
        if (shelfPageId == NO_SHELF) {
            return
        }
        shelfPageId = NO_SHELF
        shelfPageBack.isEnabled = false
        binding.shelfPage.animate().translationX(binding.shelfPage.width.toFloat()).setDuration(200)
            .withEndAction {
                if (shelfPageId == NO_SHELF) {
                    binding.shelfPage.visible(false)
                    shelfPageAdapter.clear()
                }
            }
            .start()
    }

    private val shelfPageBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeShelfPage()
    }.also { onBackPressedDispatcher.addCallback(this, it) }

    private fun applyShelfPageLayout() {
        val shorts = shelfPageAdapter.shortsMode
        val columns = if (shorts) {
            columnsFor(resources.getDimensionPixelSize(R.dimen.st_shorts_column_width).toDp(), min = 2)
        } else {
            columnsFor(resources.getDimensionPixelSize(R.dimen.st_feed_column_width).toDp())
        }
        shelfPageAdapter.columns = columns
        val padding = if (shorts || columns > 1) dp(6) else 0
        binding.shelfPageList.setPadding(padding, binding.shelfPageList.paddingTop, padding, binding.shelfPageList.paddingBottom)
        binding.shelfPageList.layoutManager = GridLayoutManager(this, columns)
        binding.shelfPageList.invalidateItemDecorations()
    }

    /** Gaps between big cards with several columns (tablets, landscape) */
    private val shelfPageSpacing = object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            if (!shelfPageAdapter.shortsMode && shelfPageAdapter.columns > 1) {
                outRect.set(dp(6), 0, dp(6), 0)
            } else {
                outRect.set(0, 0, 0, 0)
            }
        }
    }

    // endregion

    private fun requestContinuation(video: Video) {
        if (requestedContinuations.add(video)) {
            presenter.onScrollEnd(video)
        }
    }

    private fun onFeedScrollEnd() {
        if (isGridMode()) {
            gridAdapter.videos.last()?.let(::requestContinuation)
        }
    }

    private fun isGridMode(): Boolean = mode == Mode.GRID || mode == Mode.SHORTS || mode == Mode.MULTI_GRID

    private fun modeOf(section: BrowseSection?): Mode = when (section?.type) {
        BrowseSection.TYPE_ROW -> Mode.SHELVES
        BrowseSection.TYPE_SHORTS_GRID -> Mode.SHORTS
        BrowseSection.TYPE_MULTI_GRID -> Mode.MULTI_GRID
        BrowseSection.TYPE_SETTINGS_GRID -> Mode.SETTINGS
        else -> Mode.GRID
    }

    private fun switchMode(newMode: Mode) {
        binding.refresh.visible(true)

        if (mode == newMode) {
            return
        }

        mode = newMode

        when (newMode) {
            Mode.SHELVES -> binding.feed.adapter = shelvesAdapter
            Mode.SETTINGS -> binding.feed.adapter = settingsAdapter
            Mode.GRID, Mode.SHORTS, Mode.MULTI_GRID -> {
                gridAdapter.configure(shorts = newMode == Mode.SHORTS, strip = newMode == Mode.MULTI_GRID)
                binding.feed.adapter = gridAdapter
            }
            Mode.NONE -> binding.feed.adapter = null
        }

        applyLayoutManager(force = true)
    }

    private fun applyLayoutManager(force: Boolean) {
        if (!force && binding.feed.layoutManager != null) {
            return
        }

        val columns = when (mode) {
            Mode.SHORTS -> columnsFor(resources.getDimensionPixelSize(R.dimen.st_shorts_column_width).toDp(), min = 2)
            Mode.GRID, Mode.MULTI_GRID -> columnsFor(resources.getDimensionPixelSize(R.dimen.st_feed_column_width).toDp())
            else -> 1
        }

        gridAdapter.columns = columns
        val horizontalPadding = if (isGridMode() && (columns > 1 || mode == Mode.SHORTS)) dp(6) else 0
        binding.feed.setPadding(horizontalPadding, binding.feed.paddingTop, horizontalPadding, binding.feed.paddingBottom)

        binding.feed.layoutManager = if (isGridMode()) {
            GridLayoutManager(this, columns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int = if (gridAdapter.isHeader(position)) columns else 1
                }
            }
        } else {
            LinearLayoutManager(this)
        }

        binding.feed.invalidateItemDecorations()
    }

    private fun Int.toDp(): Int = (this / resources.displayMetrics.density).toInt()

    /** Gaps between big cards when the feed has several columns (tablets, landscape) */
    private val gridSpacing = object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            if (mode == Mode.GRID || mode == Mode.MULTI_GRID) {
                val position = parent.getChildAdapterPosition(view)
                if (gridAdapter.columns > 1 && position != RecyclerView.NO_POSITION && !gridAdapter.isHeader(position)) {
                    outRect.set(dp(6), 0, dp(6), 0)
                    return
                }
            }
            outRect.set(0, 0, 0, 0)
        }
    }

    private fun clearContent() {
        gridAdapter.clear()
        shelvesAdapter.clear()
        settingsAdapter.submit(null)
    }

    private fun hideMessage() {
        binding.messageView.visible(false)
    }

    private fun scrollToTop() {
        binding.appBar.setExpanded(true, true)
        binding.feed.scrollToPosition(0)
    }

    private fun scheduleNavigationUpdate() {
        binding.root.removeCallbacks(rebuildNavigation)
        binding.root.post(rebuildNavigation)
    }

    /**
     * Sync bottom tabs and chips with the sections and the current selection.
     */
    private fun updateNavigation() {
        val byTab = sections.groupBy { BrowseTab.of(it) }

        // Hide tabs without sections (e.g. Shorts disabled in the settings)
        if (byTab.isNotEmpty()) {
            for (tab in BrowseTab.values()) {
                binding.bottomNav.menu.findItem(tab.menuId)?.isVisible = byTab.containsKey(tab)
            }
        }

        val current = sections.firstOrNull { it.id == currentSectionId } ?: return
        val tab = BrowseTab.of(current)

        ignoreNavEvents = true
        if (binding.bottomNav.selectedItemId != tab.menuId) {
            binding.bottomNav.selectedItemId = tab.menuId
        }
        ignoreNavEvents = false

        updateChips(byTab[tab].orEmpty(), current.id)
    }

    private fun updateChips(tabSections: List<BrowseSection>, checkedId: Int) {
        binding.chipsScroll.visible(tabSections.size > 1)

        val ids = tabSections.map { it.id }

        if (ids != chipSectionIds) {
            chipSectionIds = ids
            binding.chips.removeAllViews()

            for (section in tabSections) {
                val chip = Chip(this).apply {
                    id = View.generateViewId()
                    tag = section.id
                    text = section.title
                    isCheckable = true
                    setOnClickListener { onChipClicked(section.id) }
                }
                binding.chips.addView(chip)
            }
        }

        for (i in 0 until binding.chips.childCount) {
            val chip = binding.chips.getChildAt(i) as Chip
            if (chip.tag == checkedId && !chip.isChecked) {
                binding.chips.check(chip.id)
                binding.chipsScroll.post { binding.chipsScroll.smoothScrollTo(maxOf(0, chip.left - dp(12)), 0) }
            }
        }
    }

    private fun onChipClicked(sectionId: Int) {
        if (sectionId == currentSectionId) {
            scrollToTop()
        } else {
            selectSectionById(sectionId, true)
        }
    }

    companion object {
        private const val NO_SECTION = Int.MIN_VALUE
        private const val NO_SHELF = Int.MIN_VALUE
    }
}
