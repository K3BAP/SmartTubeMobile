package com.liskovsoft.smartyoutubetv2.mobile.ui.channel

import android.content.res.Configuration
import android.os.Bundle
import androidx.recyclerview.widget.GridLayoutManager
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivityChannelBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.columnsFor
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.GridFeedAdapter
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ScrollEndListener

/**
 * Plain video list of a channel or playlist ("Open playlist", channels of the subscriptions section).
 * Implements the shared [ChannelUploadsView].
 */
class ChannelUploadsActivity : MobileActivity(), ChannelUploadsView, FeedCallbacks {
    private lateinit var binding: ActivityChannelBinding
    private lateinit var presenter: ChannelUploadsPresenter
    private lateinit var adapter: GridFeedAdapter
    private lateinit var layoutManager: GridLayoutManager
    private var isCreated = false
    private var isShorts = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null) // the presenter restores the state

        binding = ActivityChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { onBackPressed() }

        adapter = GridFeedAdapter(this, this)
        layoutManager = GridLayoutManager(this, 1)
        binding.list.layoutManager = layoutManager
        binding.list.adapter = adapter
        binding.list.addOnScrollListener(ScrollEndListener(threshold = 6) {
            adapter.videos.last()?.let(presenter::onScrollEnd)
        })

        binding.refresh.setColorSchemeResources(R.color.st_red)
        binding.refresh.setOnRefreshListener { presenter.refresh() }

        presenter = ChannelUploadsPresenter.instance(this)
        presenter.setView(this)
        isCreated = true
        presenter.onViewInitialized()
    }

    override fun onResume() {
        super.onResume()
        if (!isCreated) {
            presenter.onViewResumed()
        }
        isCreated = false
    }

    override fun onDestroy() {
        super.onDestroy()
        if (presenter.view === this) {
            presenter.onViewDestroyed()
        }
    }

    override fun finishReally() {
        super.finishReally()
        presenter.onFinish()
    }

    // region ChannelUploadsView

    override fun update(videoGroup: VideoGroup?) {
        videoGroup ?: return

        if (adapter.videos.isEmpty()) {
            isShorts = videoGroup.isShorts
            adapter.configure(shorts = isShorts, strip = false)
            applyColumns()
        }

        adapter.updateVideos(videoGroup)
        binding.toolbar.title = presenter.channel?.let { it.getTitle() ?: it.getAuthor() } ?: videoGroup.title
    }

    override fun showProgressBar(show: Boolean) {
        if (!show) {
            binding.refresh.isRefreshing = false
        }
        binding.progress.visible(show && !binding.refresh.isRefreshing)
    }

    override fun clear() {
        adapter.clear()
    }

    // endregion

    // region FeedCallbacks

    override fun onVideoClicked(video: Video) {
        presenter.onVideoItemSelected(video)
        presenter.onVideoItemClicked(video)
    }

    override fun onVideoMenu(video: Video) {
        presenter.onVideoItemLongClicked(video)
    }

    override fun onScrollEnd(video: Video) {
        presenter.onScrollEnd(video)
    }

    // endregion

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColumns() // rotation, tablets
    }

    private fun applyColumns() {
        val columns = if (isShorts) {
            columnsFor(resources.getDimensionPixelSize(R.dimen.st_shorts_column_width).toDp(), min = 2)
        } else {
            columnsFor(resources.getDimensionPixelSize(R.dimen.st_feed_column_width).toDp())
        }
        if (layoutManager.spanCount != columns || adapter.columns != columns) {
            layoutManager.spanCount = columns
            adapter.columns = columns
            adapter.notifyDataSetChanged()
        }
    }

    private fun Int.toDp(): Int = (this / resources.displayMetrics.density).toInt()
}
