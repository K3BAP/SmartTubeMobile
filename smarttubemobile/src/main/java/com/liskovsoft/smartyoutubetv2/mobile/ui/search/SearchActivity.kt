package com.liskovsoft.smartyoutubetv2.mobile.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.search.MediaServiceSearchTagProvider
import com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView
import com.liskovsoft.smartyoutubetv2.mobile.R
import com.liskovsoft.smartyoutubetv2.mobile.databinding.ActivitySearchBinding
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.limitContentWidth
import com.liskovsoft.smartyoutubetv2.mobile.ui.common.visible
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.FeedCallbacks
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.ScrollEndListener
import com.liskovsoft.smartyoutubetv2.mobile.ui.feed.SectionedFeedAdapter

/**
 * Search screen (YouTube app style): search field in the toolbar, suggestions while typing,
 * results below. Implements the shared [SearchView].
 */
class SearchActivity : MobileActivity(), SearchView, FeedCallbacks {
    private lateinit var binding: ActivitySearchBinding
    private lateinit var presenter: SearchPresenter
    private lateinit var resultsAdapter: SectionedFeedAdapter
    private val suggestionsAdapter = SuggestionsAdapter()
    private var tagsProvider: MediaServiceSearchTagProvider? = null

    /** Query of the results currently shown */
    private var shownQuery: String? = null
    private var ignoreTextChange = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        resultsAdapter = SectionedFeedAdapter(this)
        binding.results.layoutManager = LinearLayoutManager(this)
        binding.results.adapter = resultsAdapter
        binding.results.limitContentWidth()
        binding.suggestions.limitContentWidth()
        binding.results.addOnScrollListener(ScrollEndListener(threshold = 4) {
            resultsAdapter.lastCardVideo()?.let(presenter::onScrollEnd)
        })
        binding.results.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        binding.suggestions.layoutManager = LinearLayoutManager(this)
        binding.suggestions.adapter = suggestionsAdapter

        binding.back.setOnClickListener { onBackPressed() }
        binding.clear.setOnClickListener {
            binding.query.setText("")
            showSuggestions(true)
            binding.query.requestFocus()
            showKeyboard()
        }
        binding.voice.setOnClickListener { startVoiceRecognition() }
        binding.settings.setOnClickListener { presenter.onSearchSettingsClicked() }

        binding.query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                binding.clear.visible(!s.isNullOrEmpty())
                if (ignoreTextChange) return
                showSuggestions(true)
                loadSuggestions(s?.toString().orEmpty())
            }
        })
        binding.query.setOnEditorActionListener { view, actionId, event ->
            val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || isEnter) {
                submit(view.text.toString())
                true
            } else {
                false
            }
        }
        binding.query.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) showSuggestions(true)
        }

        presenter = SearchPresenter.instance(this)
        presenter.setView(this)
        presenter.onViewInitialized()
    }

    override fun onResume() {
        super.onResume()
        presenter.onViewResumed()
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

    override fun onBackPressed() {
        // First back: from the suggestions to the results (like the YouTube app)
        if (binding.suggestions.visibility == View.VISIBLE && !resultsAdapter.isEmpty) {
            hideKeyboard()
            showSuggestions(false)
            setQueryText(shownQuery)
            return
        }
        super.onBackPressed()
    }

    // region SearchView

    override fun updateSearch(group: VideoGroup?) {
        group ?: return
        resultsAdapter.update(group)
    }

    override fun clearSearch() {
        resultsAdapter.clear()
    }

    override fun clearSearchTags() {
        suggestionsAdapter.submit(emptyList())
    }

    override fun removeSearchTag(tag: Tag?) {
        tag ?: return
        suggestionsAdapter.remove(tag)
    }

    override fun setTagsProvider(provider: MediaServiceSearchTagProvider?) {
        tagsProvider = provider
    }

    override fun showProgressBar(show: Boolean) {
        binding.progress.visible(show)
    }

    /**
     * Called by the presenter. Null opens an empty search with the keyboard.
     */
    override fun startSearch(searchText: String?) {
        if (searchText.isNullOrEmpty()) {
            setQueryText("")
            showSuggestions(true)
            loadSuggestions("")
            binding.query.requestFocus()
            showKeyboard()
        } else {
            setQueryText(searchText)
            submit(searchText)
        }
    }

    override fun getSearchText(): String? = binding.query.text?.toString()

    override fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_VOICE)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.voice_not_available, Toast.LENGTH_SHORT).show()
            startSearch(null)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VOICE && resultCode == Activity.RESULT_OK) {
            val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrEmpty()) {
                setQueryText(text)
                submit(text)
            }
        }
    }

    // endregion

    // region FeedCallbacks

    override fun onVideoClicked(video: Video) {
        presenter.onVideoItemSelected(video)
        presenter.onVideoItemClicked(video)
    }

    override fun onVideoMenu(video: Video) {
        presenter.onVideoItemSelected(video)
        presenter.onVideoItemLongClicked(video)
    }

    override fun onScrollEnd(video: Video) {
        presenter.onScrollEnd(video)
    }

    // endregion

    private fun submit(query: String) {
        val text = query.trim()
        if (text.isEmpty()) {
            return
        }

        hideKeyboard()
        binding.query.clearFocus()
        showSuggestions(false)

        if (text != shownQuery) {
            shownQuery = text
            binding.results.scrollToPosition(0)
            presenter.onSearch(text)
        }
    }

    private fun loadSuggestions(query: String) {
        tagsProvider?.search(query) { tags ->
            runOnUiThread {
                // Ignore late results of an older query
                if (getSearchText().orEmpty() == query) {
                    suggestionsAdapter.submit(tags.orEmpty())
                }
            }
        }
    }

    private fun setQueryText(text: String?) {
        ignoreTextChange = true
        binding.query.setText(text)
        binding.query.setSelection(binding.query.text?.length ?: 0)
        ignoreTextChange = false
    }

    private fun showSuggestions(show: Boolean) {
        binding.suggestions.visible(show)
    }

    private fun showKeyboard() {
        binding.query.post {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.query, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.query.windowToken, 0)
    }

    private inner class SuggestionsAdapter : RecyclerView.Adapter<SuggestionsAdapter.Holder>() {
        private val tags = ArrayList<Tag>()

        fun submit(items: List<Tag>) {
            tags.clear()
            tags.addAll(items)
            notifyDataSetChanged()
        }

        fun remove(tag: Tag) {
            val index = tags.indexOfFirst { it.tag == tag.tag }
            if (index != -1) {
                tags.removeAt(index)
                notifyItemRemoved(index)
            }
        }

        override fun getItemCount(): Int = tags.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_search_suggestion, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(tags[position])

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val icon: ImageView = itemView.findViewById(R.id.icon)
            private val text: TextView = itemView.findViewById(R.id.text)
            private var tag: Tag? = null

            init {
                itemView.setOnClickListener {
                    tag?.let {
                        setQueryText(it.tag)
                        submit(it.tag)
                    }
                }
                itemView.setOnLongClickListener {
                    tag?.let(presenter::onTagLongClicked)
                    true
                }
                itemView.findViewById<View>(R.id.fill).setOnClickListener {
                    tag?.let {
                        binding.query.setText("${it.tag} ")
                        binding.query.setSelection(binding.query.text?.length ?: 0)
                    }
                }
            }

            fun bind(item: Tag) {
                tag = item
                text.text = item.tag
                // Empty query: the tags are the search history
                icon.setImageResource(if (getSearchText().isNullOrEmpty()) R.drawable.ic_history else R.drawable.ic_search)
            }
        }
    }

    companion object {
        private const val REQUEST_VOICE = 1001
    }
}
