package au.com.shiftyjelly.pocketcasts.discover.view

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.discover.databinding.FragmentDiscoverBinding
import au.com.shiftyjelly.pocketcasts.discover.viewmodel.DiscoverViewModel
import au.com.shiftyjelly.pocketcasts.discover.viewmodel.PodcastList
import au.com.shiftyjelly.pocketcasts.localization.helper.tryToLocalise
import au.com.shiftyjelly.pocketcasts.models.type.EpisodeViewSource
import au.com.shiftyjelly.pocketcasts.podcasts.view.episode.EpisodeContainerFragment
import au.com.shiftyjelly.pocketcasts.podcasts.view.podcast.PodcastFragment
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.categories.CategoriesManager
import au.com.shiftyjelly.pocketcasts.search.SearchFragment
import au.com.shiftyjelly.pocketcasts.servers.cdn.StaticServiceManager
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverCategory
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverEpisode
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverListSummary
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverPodcast
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverRegion
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverRow
import au.com.shiftyjelly.pocketcasts.servers.model.NetworkLoadableList
import au.com.shiftyjelly.pocketcasts.ui.helper.FragmentHostListener
import au.com.shiftyjelly.pocketcasts.views.extensions.quickScrollToTop
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseFragment
import au.com.shiftyjelly.pocketcasts.views.fragments.TopScrollable
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx2.asFlowable

@AndroidEntryPoint
class DiscoverFragment :
    BaseFragment(),
    DiscoverAdapter.Listener,
    RegionSelectFragment.Listener,
    TopScrollable {

    @Inject lateinit var settings: Settings

    @Inject lateinit var staticServiceManager: StaticServiceManager

    private val viewModel: DiscoverViewModel by viewModels()
    private var adapter: DiscoverAdapter? = null
    private var binding: FragmentDiscoverBinding? = null

    override fun onPodcastClicked(podcast: DiscoverPodcast, listUuid: String?, listDate: String?, isFeatured: Boolean) {
        val fragment = PodcastFragment.newInstance(
            podcastUuid = podcast.uuid,
            fromListUuid = listUuid,
            fromListDate = listDate,
            sourceView = SourceView.DISCOVER,
            featuredPodcast = isFeatured,
        )
        (activity as FragmentHostListener).addFragment(fragment)
    }

    override fun onPodcastSubscribe(podcast: DiscoverPodcast, listUuid: String?, listDate: String?) {
        viewModel.subscribeToPodcast(podcast)
    }

    override fun onPodcastListClicked(contentList: NetworkLoadableList, podcastList: PodcastList?) {
        val transformedList = viewModel.transformNetworkLoadableList(contentList, resources) // Replace any [regionCode] etc references
        if (contentList.expandedStyle.usePodcastGrid) {
            val fragment = PodcastGridFragment.newInstance(transformedList)
            (activity as FragmentHostListener).addFragment(fragment)
        } else {
            val fragment = PodcastListFragment.newInstance(transformedList)
            (activity as FragmentHostListener).addFragment(fragment)
        }
    }

    override fun onCollectionHeaderClicked(list: NetworkLoadableList) {
        val transformedList = viewModel.transformNetworkLoadableList(list, resources)
        if (list.expandedStyle.usePodcastGrid) {
            val fragment = PodcastGridFragment.newInstance(transformedList)
            (activity as FragmentHostListener).addFragment(fragment)
        }
    }

    override fun onNetworkClicked(network: DiscoverListSummary) {
        (activity as FragmentHostListener).openNetworkPage(
            listId = network.uuid,
            title = network.title,
            sourceView = SourceView.DISCOVER,
        )
    }

    override fun onNetworksShowAllClicked(row: DiscoverRow, listDate: String?) {
        val transformedList = viewModel.transformNetworkLoadableList(row, resources)
        val fragment = NetworksGridFragment.newInstance(
            sourceUrl = transformedList.source,
            title = transformedList.title.tryToLocalise(resources),
        )
        (activity as FragmentHostListener).addFragment(fragment)
    }

    override fun onEpisodeClicked(episode: DiscoverEpisode, listUuid: String?) {
        val fragment = EpisodeContainerFragment.newInstance(
            episodeUuid = episode.uuid,
            source = EpisodeViewSource.DISCOVER,
            podcastUuid = episode.podcast_uuid,
            fromListUuid = listUuid,
        )
        fragment.show(parentFragmentManager, "episode_card")
    }

    override fun onEpisodePlayClicked(episode: DiscoverEpisode) {
        viewModel.findOrDownloadEpisode(episode) { databaseEpisode ->
            viewModel.playEpisode(databaseEpisode)
        }
    }

    override fun onEpisodeStopClicked() {
        viewModel.stopPlayback()
    }

    @Inject lateinit var categoriesManager: CategoriesManager

    override fun onClickSearch() {
        val searchFragment = SearchFragment.newInstance(
            floating = true,
            onlySearchRemote = true,
            source = SourceView.DISCOVER,
        )
        (activity as FragmentHostListener).addFragment(searchFragment, onTop = true)
        binding?.recyclerView?.smoothScrollToPosition(0)
    }

    override fun onSelectCategory(category: DiscoverCategory) {
        categoriesManager.selectCategory(category.id)
    }

    override fun onDismissSelectedCategory(category: DiscoverCategory) {
        categoriesManager.dismissSelectedCategory()
    }

    override fun onShowAllCategories() {
        CategoriesBottomSheet
            .newInstance()
            .show(childFragmentManager, "categories_bottom_sheet")
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = FragmentDiscoverBinding.inflate(inflater, container, false)
        return binding?.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val recyclerView = binding?.recyclerView ?: return
        recyclerView.layoutManager = LinearLayoutManager(context, RecyclerView.VERTICAL, false)
        if (adapter == null) {
            adapter = DiscoverAdapter(
                context = requireContext(),
                staticServiceManager = staticServiceManager,
                listener = this,
                theme = theme,
                loadPodcastList = { source, authenticated -> viewModel.loadPodcastList(source, authenticated) },
                loadNetworkList = { source, authenticated -> viewModel.loadNetworkList(source, authenticated) },
                loadCarouselSponsoredPodcastList = viewModel::loadCarouselSponsoredPodcasts,
                categoriesState = { (url, popularIds, sponsoredIds) ->
                    categoriesManager.setRowInfo(popularCategoryIds = popularIds, sponsoredCategoryIds = sponsoredIds)
                    categoriesManager.loadCategories(url)
                    categoriesManager.state.asFlowable()
                },
            )
        }
        recyclerView.adapter = adapter
        recyclerView.itemAnimator = null

        viewLifecycleOwner.lifecycleScope.launch {
            val binding = binding ?: return@launch

            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    if (state.isError) {
                        binding.loading.isVisible = false
                        binding.errorLayout.isVisible = true
                        binding.recyclerView.isVisible = false

                        binding.btnRetry.setOnClickListener { viewModel.loadFeed(resources) }
                        return@collect
                    }

                    binding.loading.isVisible = state.isLoading
                    binding.errorLayout.isVisible = false
                    binding.recyclerView.isVisible = true

                    if (state.rows != null) {
                        adapter?.submitList(state.rows)
                    }

                    val feed = state.discoverFeed ?: return@collect
                    adapter?.onChangeRegion = {
                        val fragment = RegionSelectFragment.newInstance(feed.regionList, feed.selectedRegion)
                        (activity as FragmentHostListener).addFragment(fragment)
                        fragment.listener = this@DiscoverFragment
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                settings.bottomInset.collect {
                    binding?.recyclerView?.updatePadding(bottom = it)
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.CREATED) {
                categoriesManager.selectedCategory.collect { category ->
                    if (category == null) {
                        viewModel.loadFeed(resources)
                    } else {
                        viewModel.loadCategory(category, resources)
                    }
                }
            }
        }
    }

    override fun onRegionSelected(region: DiscoverRegion) {
        viewModel.changeRegion(region, resources)

        activity?.onBackPressedDispatcher?.onBackPressed()

        binding?.recyclerView?.scrollToPosition(0)
    }

    override fun scrollToTop(): Boolean {
        val canScroll = binding?.recyclerView?.canScrollVertically(-1) ?: false
        binding?.recyclerView?.quickScrollToTop()
        return canScroll
    }
}
