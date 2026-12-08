package com.liskovsoft.smartyoutubetv2.mobile.ui.channel

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivityChannelBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.dp
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.loadAvatar
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.limitContentWidth
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.SectionedFeedAdapter
import com.liskovsoft.smartyoutubetv2.common.R as CommonR

/**
 * Channel page: header (avatar, name, subscribers) and the channel shelves (videos, shorts, playlists...).
 * Implements the shared [ChannelView].
 */
class ChannelActivity : MobileActivity(), ChannelView, FeedCallbacks {
    private lateinit var binding: ActivityChannelBinding
    private lateinit var presenter: ChannelPresenter
    private lateinit var adapter: ChannelAdapter
    private var isCreated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null) // the presenter restores the state

        binding = ActivityChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { onBackPressed() }
        binding.toolbar.inflateMenu(R.menu.channel_toolbar)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_channel_search -> showChannelSearch()
                R.id.action_channel_sorting -> presenter.onSearchSettingsClicked()
            }
            true
        }

        adapter = ChannelAdapter(this)
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.list.limitContentWidth()
        binding.refresh.isEnabled = false

        presenter = ChannelPresenter.instance(this)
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

    // region ChannelView

    override fun update(videoGroup: VideoGroup?) {
        videoGroup ?: return
        adapter.update(videoGroup)
        adapter.refreshHeader()

        // Channel search and sorting put their results on top: show them
        if (videoGroup.action == VideoGroup.ACTION_REPLACE && videoGroup.position == 0) {
            binding.list.scrollToPosition(0)
        }
    }

    /**
     * The presenter only uses this after a channel search, with the leanback row index of the TV UI
     * (which would scroll past the results here). The results are revealed in [update] instead.
     */
    override fun setPosition(index: Int) = Unit

    override fun showProgressBar(show: Boolean) {
        binding.progress.visible(show)
    }

    override fun clear() {
        adapter.clear()
        adapter.refreshHeader()
        binding.list.scrollToPosition(0)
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

    private fun showChannelSearch() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            maxLines = 1
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.search_in_channel)
            .setView(container)
            .setPositiveButton(CommonR.string.action_search) { _, _ -> submitChannelSearch(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        input.setOnEditorActionListener { _, _, _ ->
            submitChannelSearch(input.text.toString())
            dialog.dismiss()
            true
        }
        dialog.show()
        input.requestFocus()
    }

    private fun submitChannelSearch(query: String) {
        if (query.isNotBlank()) {
            presenter.onSearchSubmit(query.trim())
            binding.list.scrollToPosition(0)
        }
    }

    /** Title shown in the header and the toolbar */
    private fun channelTitle(): String? {
        val channel = presenter.channel
        if (channel == null) {
            val id = presenter.channelId
            return if (Helpers.startsWith(id, "@")) id else null
        }
        return channel.getAuthor() ?: channel.getTitle()
    }

    private inner class ChannelAdapter(callbacks: FeedCallbacks) : SectionedFeedAdapter(callbacks) {
        override val hasHeader: Boolean = true

        init {
            rebuild()
        }

        fun refreshHeader() = notifyItemChanged(0)

        // The channel page consists of shelves like in the YouTube app
        override fun isShelf(group: VideoGroup): Boolean = true

        override fun onCreateHeader(parent: ViewGroup): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(
                LayoutInflater.from(parent.context).inflate(R.layout.item_channel_header, parent, false)
            ) {}

        override fun onBindHeader(holder: RecyclerView.ViewHolder) {
            val view = holder.itemView
            val channel = presenter.channel
            val title = channelTitle()

            view.findViewById<TextView>(R.id.channel_name).text = title
            binding.toolbar.title = title

            val meta = view.findViewById<TextView>(R.id.channel_meta)
            meta.text = channel?.subscriberCount ?: channel?.getSecondTitle()
            meta.visible(!meta.text.isNullOrEmpty())

            val avatar = view.findViewById<ImageView>(R.id.channel_avatar)
            val avatarUrl = channel?.getCardImageUrl()
            avatar.loadAvatar(avatarUrl)
            avatar.visible(!avatarUrl.isNullOrEmpty())
            view.visibility = if (title.isNullOrEmpty() && avatarUrl.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
    }
}
