package com.globeiptv.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.ContinueWatchingDao
import com.globeiptv.core.database.ContinueWatchingEntity
import com.globeiptv.core.database.FavoriteDao
import com.globeiptv.core.database.FavoriteItemEntity
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.database.PlaylistDao
import com.globeiptv.core.database.PlaylistEntity
import com.globeiptv.core.database.SeriesDao
import com.globeiptv.core.database.SeriesSummaryEntity
import com.globeiptv.core.database.UserStateDao
import com.globeiptv.core.database.WatchedDao
import com.globeiptv.core.database.WatchedItemEntity
import com.globeiptv.core.metadata.DiscoveryCatalogRepository
import com.globeiptv.core.metadata.MetadataRepository
import com.globeiptv.core.model.CategorySubFilter
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoverFilterState
import com.globeiptv.core.model.DiscoverSortOption
import com.globeiptv.core.model.DiscoverTypeFilter
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.SeasonEpisodeInfo
import com.globeiptv.core.model.SeasonInfo
import com.globeiptv.core.model.StreamCandidate
import com.globeiptv.core.model.StreamingService
import com.globeiptv.core.parser.TitleNormalizer
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.core.security.AdultPinManager
import com.globeiptv.feature.settings.AppSettingsRepository
import com.globeiptv.feature.settings.CloudSyncManager
import com.globeiptv.feature.settings.TraktCalendarEpisode
import com.globeiptv.feature.settings.TraktListSummary
import com.globeiptv.feature.settings.TraktRatingPrompt
import com.globeiptv.feature.settings.TraktSyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HomeTab {
    ALL,
    MOVIES,
    TV_SERIES,
    ARABIC,
    KOREAN_DRAMA,
    INDIAN,
    TURKISH,
    KIDS_ANIMATION,
    LIVE_TV,
    CALENDAR,
    TRAKT_LISTS,
}

data class DiscoveryState(
    val movies: List<DiscoveryItem> = emptyList(),
    val series: List<DiscoveryItem> = emptyList(),
    val arabic: List<DiscoveryItem> = emptyList(),
    val koreanDrama: List<DiscoveryItem> = emptyList(),
    val indian: List<DiscoveryItem> = emptyList(),
    val turkish: List<DiscoveryItem> = emptyList(),
    val kidsAnimation: List<DiscoveryItem> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
)

data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.ALL,
    val selectedSubFilter: CategorySubFilter = CategorySubFilter.ALL,
    val subFilterItems: List<DiscoveryItem> = emptyList(),
    val isLoadingSubFilter: Boolean = false,
    val selectedService: StreamingService? = null,
    val serviceItems: List<DiscoveryItem> = emptyList(),
    val isLoadingService: Boolean = false,
    val playlists: List<PlaylistEntity> = emptyList(),
    val continueWatching: List<MediaEntryEntity> = emptyList(),
    val continueWatchingItems: List<ContinueWatchingEntity> = emptyList(),
    val watchlistItems: List<FavoriteItemEntity> = emptyList(),
    val recommendedForYou: List<DiscoveryItem> = emptyList(),
    val calendarEpisodes: List<TraktCalendarEpisode> = emptyList(),
    val isLoadingCalendar: Boolean = false,
    val isTraktConnected: Boolean = false,
    val myTraktLists: List<TraktListSummary> = emptyList(),
    val popularTraktLists: List<TraktListSummary> = emptyList(),
    val selectedTraktList: TraktListSummary? = null,
    val selectedTraktListItems: List<DiscoveryItem> = emptyList(),
    val isLoadingTraktLists: Boolean = false,
    val pinnedTraktListKeys: Set<String> = emptySet(),
    val pinnedTraktRows: List<Pair<String, List<DiscoveryItem>>> = emptyList(),
    val livePreview: List<MediaEntryEntity> = emptyList(),
    val moviesPreview: List<MediaEntryEntity> = emptyList(),
    val seriesPreview: List<SeriesSummaryEntity> = emptyList(),
    val discovery: DiscoveryState = DiscoveryState(),
    val isAdultUnlocked: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    playlistDao: PlaylistDao,
    private val catalogDao: CatalogDao,
    private val seriesDao: SeriesDao,
    private val userStateDao: UserStateDao,
    private val watchedDao: WatchedDao,
    private val continueWatchingDao: ContinueWatchingDao,
    private val favoriteDao: FavoriteDao,
    private val settingsRepository: AppSettingsRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val traktSyncManager: TraktSyncManager,
    private val discoveryRepository: DiscoveryCatalogRepository,
    adultPinManager: AdultPinManager,
) : ViewModel() {

    private data class TraktListsUiSlice(
        val myLists: List<TraktListSummary> = emptyList(),
        val popularLists: List<TraktListSummary> = emptyList(),
        val selectedList: TraktListSummary? = null,
        val selectedItems: List<DiscoveryItem> = emptyList(),
        val isLoading: Boolean = false,
        val pinnedRows: List<Pair<String, List<DiscoveryItem>>> = emptyList(),
    )

    private val _selectedTab = MutableStateFlow(HomeTab.ALL)
    val selectedTab: StateFlow<HomeTab> = _selectedTab.asStateFlow()
    private val _discovery = MutableStateFlow(DiscoveryState(isLoading = true))
    private val _recommendedForYou = MutableStateFlow<List<DiscoveryItem>>(emptyList())
    private val _calendarState = MutableStateFlow<Pair<List<TraktCalendarEpisode>, Boolean>>(emptyList<TraktCalendarEpisode>() to false)
    private val _traktListsState = MutableStateFlow(TraktListsUiSlice())
    private val _serviceFilter = MutableStateFlow(ServiceFilterState())
    private val _subFilterState = MutableStateFlow(SubFilterState())
    private val categoryPages = mutableMapOf<Pair<DiscoveryCategory, CategorySubFilter>, Int>()
    private val exhaustedCategories = mutableSetOf<Pair<DiscoveryCategory, CategorySubFilter>>()

    private data class ServiceFilterState(
        val selected: StreamingService? = null,
        val items: List<DiscoveryItem> = emptyList(),
        val isLoading: Boolean = false,
    )

    private data class SubFilterState(
        val selected: CategorySubFilter = CategorySubFilter.ALL,
        val items: List<DiscoveryItem> = emptyList(),
        val isLoading: Boolean = false,
    )

    init {
        loadDiscovery(forceRefresh = false)
        traktSyncManager.syncInBackgroundIfConnected()
        viewModelScope.launch {
            var lastConnected = false
            var lastPinnedCsv = ""
            settingsRepository.settings.collect { s ->
                if (s.isTraktConnected && (!lastConnected || _recommendedForYou.value.isEmpty())) {
                    lastConnected = true
                    val recs = runCatching { traktSyncManager.fetchRecommendations(limitPerType = 10) }
                        .getOrDefault(emptyList())
                    if (recs.isNotEmpty()) {
                        discoveryRepository.registerAll(recs)
                        _recommendedForYou.value = recs
                    }
                } else if (!s.isTraktConnected) {
                    lastConnected = false
                    _recommendedForYou.value = emptyList()
                }
                if (s.traktPinnedListsCsv.isNotBlank() && s.traktPinnedListsCsv != lastPinnedCsv) {
                    lastPinnedCsv = s.traktPinnedListsCsv
                    loadPinnedTraktRows(s.traktPinnedListsCsv)
                } else if (s.traktPinnedListsCsv.isBlank() && _traktListsState.value.pinnedRows.isNotEmpty()) {
                    lastPinnedCsv = ""
                    _traktListsState.value = _traktListsState.value.copy(pinnedRows = emptyList())
                }
            }
        }
    }

    private fun parsePinnedEntries(csv: String): List<Triple<String, String, String>> {
        if (csv.isBlank()) return emptyList()
        return csv.split(";;").mapNotNull { chunk ->
            val parts = chunk.split("|")
            if (parts.size >= 3) Triple(parts[0], parts[1], parts.drop(2).joinToString("|")) else null
        }.take(3)
    }

    private fun loadPinnedTraktRows(csv: String) {
        val entries = parsePinnedEntries(csv)
        if (entries.isEmpty()) {
            _traktListsState.value = _traktListsState.value.copy(pinnedRows = emptyList())
            return
        }
        viewModelScope.launch {
            val rows = entries.mapNotNull { (owner, listId, name) ->
                val items = runCatching { traktSyncManager.fetchListItems(owner, listId, limit = 20) }
                    .getOrDefault(emptyList())
                if (items.isNotEmpty()) {
                    discoveryRepository.registerAll(items)
                    name to items
                } else null
            }
            _traktListsState.value = _traktListsState.value.copy(pinnedRows = rows)
        }
    }

    fun refreshTraktLists() {
        viewModelScope.launch {
            _traktListsState.value = _traktListsState.value.copy(isLoading = true, selectedList = null, selectedItems = emptyList())
            val my = runCatching { traktSyncManager.fetchMyLists() }.getOrDefault(emptyList())
            val pop = runCatching { traktSyncManager.fetchPopularLists(limit = 15) }.getOrDefault(emptyList())
            _traktListsState.value = _traktListsState.value.copy(
                myLists = my,
                popularLists = pop,
                isLoading = false,
            )
        }
    }

    fun openTraktList(list: TraktListSummary?) {
        if (list == null) {
            _traktListsState.value = _traktListsState.value.copy(selectedList = null, selectedItems = emptyList(), isLoading = false)
            return
        }
        viewModelScope.launch {
            _traktListsState.value = _traktListsState.value.copy(selectedList = list, selectedItems = emptyList(), isLoading = true)
            val items = runCatching { traktSyncManager.fetchListItems(list.ownerSlug, list.listId, limit = 30) }
                .getOrDefault(emptyList())
            discoveryRepository.registerAll(items)
            _traktListsState.value = _traktListsState.value.copy(selectedItems = items, isLoading = false)
        }
    }

    fun togglePinTraktList(list: TraktListSummary) {
        val current = parsePinnedEntries(settingsRepository.settings.value.traktPinnedListsCsv).toMutableList()
        val existingIdx = current.indexOfFirst { "${it.first}|${it.second}" == list.listKey }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
        } else {
            if (current.size >= 3) {
                current.removeAt(0) // keep max 3 pinned lists
            }
            current.add(Triple(list.ownerSlug, list.listId, list.name.replace(";;", " ").replace("|", " ")))
        }
        val newCsv = current.joinToString(";;") { "${it.first}|${it.second}|${it.third}" }
        settingsRepository.update { it.copy(traktPinnedListsCsv = newCsv) }
    }

    fun removeFromContinueWatching(item: ContinueWatchingEntity, dropOnTrakt: Boolean = false) {
        viewModelScope.launch {
            continueWatchingDao.deleteByKey(item.cwKey)
            if (!item.isDiscovery && item.cwKey.startsWith("m3u_")) {
                userStateDao.clearContinueWatching(item.cwKey.removePrefix("m3u_"))
            }
            if (dropOnTrakt && item.contentType == ContentType.SERIES_EPISODE.name) {
                traktSyncManager.dropShowOnTraktAsync(item.imdbId)
            }
            cloudSyncManager.schedulePushAsync()
        }
    }

    fun markContinueWatchingAsWatched(item: ContinueWatchingEntity) {
        viewModelScope.launch {
            watchedDao.markWatched(
                WatchedItemEntity(
                    itemKey = item.cwKey,
                    title = item.title,
                    imdbId = item.imdbId,
                ),
            )
            continueWatchingDao.deleteByKey(item.cwKey)
            if (!item.isDiscovery && item.cwKey.startsWith("m3u_")) {
                userStateDao.clearContinueWatching(item.cwKey.removePrefix("m3u_"))
            }
            traktSyncManager.pushWatchedAsync(
                imdbId = item.imdbId,
                isSeries = item.contentType == ContentType.SERIES_EPISODE.name,
            )
            cloudSyncManager.schedulePushAsync()
        }
    }

    fun ensureContinueWatchingRegistered(item: ContinueWatchingEntity): String? {
        if (!item.isDiscovery) return null
        val discId = item.discoveryId ?: item.cwKey.removePrefix("disc_")
        if (discoveryRepository.getItemById(discId) == null) {
            discoveryRepository.registerItem(
                DiscoveryItem(
                    id = discId,
                    title = item.title,
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl ?: item.posterUrl,
                    year = item.year,
                    rating = item.rating,
                    contentType = runCatching { ContentType.valueOf(item.contentType) }.getOrDefault(ContentType.MOVIE),
                    category = runCatching { DiscoveryCategory.valueOf(item.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                    imdbId = item.imdbId,
                ),
            )
        }
        return discId
    }

    fun ensureFavoriteRegistered(fav: FavoriteItemEntity): String? {
        if (!fav.isDiscovery) return null
        val discId = fav.discoveryId ?: fav.favKey.removePrefix("disc_")
        if (discoveryRepository.getItemById(discId) == null) {
            discoveryRepository.registerItem(
                DiscoveryItem(
                    id = discId,
                    title = fav.title,
                    posterUrl = fav.posterUrl,
                    backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                    year = fav.year,
                    rating = fav.rating,
                    synopsis = fav.synopsis,
                    contentType = runCatching { ContentType.valueOf(fav.contentType) }.getOrDefault(ContentType.MOVIE),
                    category = runCatching { DiscoveryCategory.valueOf(fav.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                    imdbId = fav.imdbId,
                ),
            )
        }
        return discId
    }

    fun selectTab(tab: HomeTab) {
        _selectedTab.value = tab
        _serviceFilter.value = ServiceFilterState()
        _subFilterState.value = SubFilterState()
        if (tab == HomeTab.CALENDAR) {
            refreshCalendar()
        } else if (tab == HomeTab.TRAKT_LISTS) {
            refreshTraktLists()
        }
    }

    fun refreshCalendar() {
        if (!settingsRepository.settings.value.isTraktConnected) {
            _calendarState.value = emptyList<TraktCalendarEpisode>() to false
            return
        }
        viewModelScope.launch {
            _calendarState.value = _calendarState.value.first to true
            val eps = runCatching { traktSyncManager.fetchMyCalendar(daysBack = 7, daysForward = 7) }
                .getOrDefault(emptyList())
            discoveryRepository.registerAll(
                eps.map { ep ->
                    DiscoveryItem(
                        id = ep.discoveryId,
                        title = ep.showTitle,
                        posterUrl = ep.posterUrl,
                        backdropUrl = ep.backdropUrl ?: ep.posterUrl,
                        year = ep.year,
                        contentType = ContentType.SERIES_EPISODE,
                        category = DiscoveryCategory.TV_SERIES,
                        imdbId = ep.imdbId,
                    )
                }.distinctBy { it.id },
            )
            _calendarState.value = eps to false
        }
    }

    fun selectSubFilter(subFilter: CategorySubFilter) {
        val category = _selectedTab.value.toDiscoveryCategory() ?: return
        if (_subFilterState.value.selected == subFilter && !_subFilterState.value.isLoading) return
        if (subFilter == CategorySubFilter.ALL) {
            _subFilterState.value = SubFilterState(selected = CategorySubFilter.ALL)
            return
        }
        val key = category to subFilter
        categoryPages[key] = 0
        exhaustedCategories.remove(key)
        _subFilterState.value = SubFilterState(selected = subFilter, items = emptyList(), isLoading = true)
        viewModelScope.launch {
            val items = runCatching { discoveryRepository.getCategoryPage(category, page = 0, subFilter = subFilter) }
                .getOrDefault(emptyList())
            if (_selectedTab.value.toDiscoveryCategory() == category && _subFilterState.value.selected == subFilter) {
                _subFilterState.value = SubFilterState(selected = subFilter, items = items, isLoading = false)
            }
        }
    }

    private fun HomeTab.toDiscoveryCategory(): DiscoveryCategory? = when (this) {
        HomeTab.MOVIES -> DiscoveryCategory.MOVIES
        HomeTab.TV_SERIES -> DiscoveryCategory.TV_SERIES
        HomeTab.ARABIC -> DiscoveryCategory.ARABIC
        HomeTab.KOREAN_DRAMA -> DiscoveryCategory.KOREAN_DRAMA
        HomeTab.INDIAN -> DiscoveryCategory.INDIAN
        HomeTab.TURKISH -> DiscoveryCategory.TURKISH
        HomeTab.KIDS_ANIMATION -> DiscoveryCategory.KIDS_ANIMATION
        else -> null
    }

    fun selectService(service: StreamingService?) {
        if (service == null || _serviceFilter.value.selected == service) {
            _serviceFilter.value = ServiceFilterState()
            return
        }
        _serviceFilter.value = ServiceFilterState(selected = service, items = emptyList(), isLoading = true)
        viewModelScope.launch {
            val items = runCatching { discoveryRepository.getByService(service) }.getOrDefault(emptyList())
            if (_serviceFilter.value.selected == service) {
                _serviceFilter.value = ServiceFilterState(selected = service, items = items, isLoading = false)
            }
        }
    }

    fun refreshDiscovery() {
        categoryPages.clear()
        exhaustedCategories.clear()
        loadDiscovery(forceRefresh = true)
    }

    fun loadMoreForTab(tab: HomeTab) {
        val category = tab.toDiscoveryCategory() ?: return
        val subFilter = if (_selectedTab.value == tab) _subFilterState.value.selected else CategorySubFilter.ALL
        val key = category to subFilter
        val cur = _discovery.value
        if (cur.isLoading || cur.isLoadingMore || _subFilterState.value.isLoading || key in exhaustedCategories) return
        val nextPage = (categoryPages[key] ?: 0) + 1
        viewModelScope.launch {
            _discovery.value = _discovery.value.copy(isLoadingMore = true)
            val newItems = runCatching { discoveryRepository.getCategoryPage(category, nextPage, subFilter) }
                .getOrDefault(emptyList())
            if (newItems.isEmpty()) {
                exhaustedCategories.add(key)
                _discovery.value = _discovery.value.copy(isLoadingMore = false)
                return@launch
            }
            categoryPages[key] = nextPage
            fun List<DiscoveryItem>.appendUnique(added: List<DiscoveryItem>): List<DiscoveryItem> {
                val seen = map { it.imdbId ?: it.id }.toSet()
                return this + added.filterNot { (it.imdbId ?: it.id) in seen }
            }
            if (subFilter != CategorySubFilter.ALL) {
                val curSub = _subFilterState.value
                if (_selectedTab.value == tab && curSub.selected == subFilter) {
                    _subFilterState.value = curSub.copy(items = curSub.items.appendUnique(newItems))
                }
                _discovery.value = _discovery.value.copy(isLoadingMore = false)
            } else {
                val latest = _discovery.value
                _discovery.value = when (category) {
                    DiscoveryCategory.MOVIES -> latest.copy(movies = latest.movies.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.TV_SERIES -> latest.copy(series = latest.series.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.ARABIC -> latest.copy(arabic = latest.arabic.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.KOREAN_DRAMA -> latest.copy(koreanDrama = latest.koreanDrama.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.INDIAN -> latest.copy(indian = latest.indian.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.TURKISH -> latest.copy(turkish = latest.turkish.appendUnique(newItems), isLoadingMore = false)
                    DiscoveryCategory.KIDS_ANIMATION -> latest.copy(kidsAnimation = latest.kidsAnimation.appendUnique(newItems), isLoadingMore = false)
                }
            }
        }
    }

    private fun loadDiscovery(forceRefresh: Boolean) {
        viewModelScope.launch {
            _discovery.value = _discovery.value.copy(isLoading = true, error = null)
            runCatching {
                coroutineScope {
                    val moviesDef = async { discoveryRepository.getCategory(DiscoveryCategory.MOVIES, forceRefresh) }
                    val seriesDef = async { discoveryRepository.getCategory(DiscoveryCategory.TV_SERIES, forceRefresh) }
                    val arabicDef = async { discoveryRepository.getCategory(DiscoveryCategory.ARABIC, forceRefresh) }
                    val kdramaDef = async { discoveryRepository.getCategory(DiscoveryCategory.KOREAN_DRAMA, forceRefresh) }
                    val indianDef = async { discoveryRepository.getCategory(DiscoveryCategory.INDIAN, forceRefresh) }
                    val turkishDef = async { discoveryRepository.getCategory(DiscoveryCategory.TURKISH, forceRefresh) }
                    val kidsDef = async { discoveryRepository.getCategory(DiscoveryCategory.KIDS_ANIMATION, forceRefresh) }

                    DiscoveryState(
                        movies = moviesDef.await(),
                        series = seriesDef.await(),
                        arabic = arabicDef.await(),
                        koreanDrama = kdramaDef.await(),
                        indian = indianDef.await(),
                        turkish = turkishDef.await(),
                        kidsAnimation = kidsDef.await(),
                        isLoading = false,
                        error = null,
                    )
                }
            }.onSuccess { loaded ->
                _discovery.value = loaded
            }.onFailure { err ->
                _discovery.value = _discovery.value.copy(
                    isLoading = false,
                    error = err.message ?: "Unable to load free catalog",
                )
            }
        }
    }

    private val localCatalogFlow = adultPinManager.isAdultUnlocked.flatMapLatest { unlocked ->
        val flag = if (unlocked) 1 else 0
        combine(
            playlistDao.observePlaylists(),
            userStateDao.observeContinueWatching(flag),
            catalogDao.observePreviewByType(ContentType.LIVE.name, flag),
            catalogDao.observePreviewByType(ContentType.MOVIE.name, flag),
            seriesDao.observePreviewSeries(flag),
        ) { playlists, cw, live, movies, series ->
            LocalCatalogSnapshot(
                playlists = playlists,
                continueWatching = cw,
                livePreview = live,
                moviesPreview = movies,
                seriesPreview = series,
                isAdultUnlocked = unlocked,
            )
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        _selectedTab,
        localCatalogFlow,
        combine(_discovery, _recommendedForYou, _calendarState, _traktListsState) { d, r, c, tl -> Quad(d, r, c, tl) },
        combine(_serviceFilter, _subFilterState) { svc, sub -> svc to sub },
        combine(
            watchedDao.observeAll(),
            continueWatchingDao.observeAll(20),
            favoriteDao.observeAll(),
            settingsRepository.settings,
        ) { w, cw, favs, s -> Quad(w, cw, favs, s) },
    ) { tab, local, (disc, recs, calPair, tlState), (svc, sub), (watchedEntities, cwEntities, favEntities, settings) ->
        val watchedKeySet = watchedEntities.map { it.itemKey }.toSet()
        val watchedImdbSet = watchedEntities.mapNotNull { it.imdbId?.lowercase()?.takeIf { id -> id.startsWith("tt") } }.toSet()
        val hideWatched = settings.hideWatchedItems
        fun isDiscoveryWatched(item: DiscoveryItem): Boolean {
            if ("disc_${item.id}" in watchedKeySet) return true
            val imdb = item.imdbId?.lowercase()
            if (imdb != null && imdb in watchedImdbSet) return true
            return false
        }
        fun List<DiscoveryItem>.filterWatched(): List<DiscoveryItem> {
            if (!hideWatched || (watchedKeySet.isEmpty() && watchedImdbSet.isEmpty())) return this
            return filterNot { isDiscoveryWatched(it) }
        }
        val filteredMovies = if (!hideWatched || watchedKeySet.isEmpty()) {
            local.moviesPreview
        } else {
            local.moviesPreview.filterNot { entry -> "m3u_${entry.contentKey}" in watchedKeySet }
        }
        val filteredSeries = if (!hideWatched || watchedKeySet.isEmpty()) {
            local.seriesPreview
        } else {
            local.seriesPreview.filterNot { s -> "m3u_${s.seriesKey}" in watchedKeySet }
        }
        val filteredContinueWatching = cwEntities.filterNot { cw ->
            val isMovie = cw.contentType == ContentType.MOVIE.name
            isMovie && (
                cw.cwKey in watchedKeySet ||
                    (cw.imdbId != null && cw.imdbId!!.lowercase() in watchedImdbSet)
                )
        }
        HomeUiState(
            selectedTab = tab,
            selectedSubFilter = sub.selected,
            subFilterItems = sub.items.filterWatched(),
            isLoadingSubFilter = sub.isLoading,
            selectedService = svc.selected,
            serviceItems = svc.items.filterWatched(),
            isLoadingService = svc.isLoading,
            playlists = local.playlists,
            continueWatching = local.continueWatching,
            continueWatchingItems = filteredContinueWatching,
            watchlistItems = favEntities,
            recommendedForYou = recs.filterWatched(),
            calendarEpisodes = calPair.first,
            isLoadingCalendar = calPair.second,
            isTraktConnected = settings.isTraktConnected,
            myTraktLists = tlState.myLists,
            popularTraktLists = tlState.popularLists,
            selectedTraktList = tlState.selectedList,
            selectedTraktListItems = tlState.selectedItems.filterWatched(),
            isLoadingTraktLists = tlState.isLoading,
            pinnedTraktListKeys = parsePinnedEntries(settings.traktPinnedListsCsv).map { "${it.first}|${it.second}" }.toSet(),
            pinnedTraktRows = tlState.pinnedRows.map { (name, listItems) -> name to listItems.filterWatched() }.filter { it.second.isNotEmpty() },
            livePreview = local.livePreview,
            moviesPreview = filteredMovies,
            seriesPreview = filteredSeries,
            discovery = disc.copy(
                movies = disc.movies.filterWatched(),
                series = disc.series.filterWatched(),
                arabic = disc.arabic.filterWatched(),
                koreanDrama = disc.koreanDrama.filterWatched(),
                indian = disc.indian.filterWatched(),
                turkish = disc.turkish.filterWatched(),
                kidsAnimation = disc.kidsAnimation.filterWatched(),
            ),
            isAdultUnlocked = local.isAdultUnlocked,
        )
    }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private data class LocalCatalogSnapshot(
        val playlists: List<PlaylistEntity>,
        val continueWatching: List<MediaEntryEntity>,
        val livePreview: List<MediaEntryEntity>,
        val moviesPreview: List<MediaEntryEntity>,
        val seriesPreview: List<SeriesSummaryEntity>,
        val isAdultUnlocked: Boolean,
    )
}

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val discoveryRepository: DiscoveryCatalogRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val traktSyncManager: TraktSyncManager,
) : ViewModel() {

    val favorites: StateFlow<List<FavoriteItemEntity>> = favoriteDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun ensureRegisteredForDetail(fav: FavoriteItemEntity): String? {
        if (!fav.isDiscovery) return null
        val discId = fav.discoveryId ?: fav.favKey
        val existing = discoveryRepository.getItemById(discId)
        if (existing == null) {
            discoveryRepository.registerItem(
                DiscoveryItem(
                    id = discId,
                    title = fav.title,
                    posterUrl = fav.posterUrl,
                    backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                    year = fav.year,
                    rating = fav.rating,
                    synopsis = fav.synopsis,
                    contentType = runCatching { ContentType.valueOf(fav.contentType) }.getOrDefault(ContentType.MOVIE),
                    category = runCatching { DiscoveryCategory.valueOf(fav.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                    imdbId = fav.imdbId,
                ),
            )
        }
        return discId
    }

    fun ensureFavoriteRegistered(fav: FavoriteItemEntity): String? {
        if (!fav.isDiscovery) return null
        val discId = fav.discoveryId ?: fav.favKey.removePrefix("disc_")
        if (discoveryRepository.getItemById(discId) == null) {
            discoveryRepository.registerItem(
                DiscoveryItem(
                    id = discId,
                    title = fav.title,
                    posterUrl = fav.posterUrl,
                    backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                    year = fav.year,
                    rating = fav.rating,
                    synopsis = fav.synopsis,
                    contentType = runCatching { ContentType.valueOf(fav.contentType) }.getOrDefault(ContentType.MOVIE),
                    category = runCatching { DiscoveryCategory.valueOf(fav.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                    imdbId = fav.imdbId,
                ),
            )
        }
        return discId
    }

    fun removeFavorite(favKey: String) {
        viewModelScope.launch {
            val existing = favoriteDao.getByKey(favKey)
            favoriteDao.deleteByKey(favKey)
            if (existing != null) {
                traktSyncManager.removeWatchlistAsync(
                    imdbId = existing.imdbId,
                    isSeries = existing.contentType == ContentType.SERIES_EPISODE.name,
                )
            }
            cloudSyncManager.schedulePushAsync()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogDao: CatalogDao,
    private val discoveryRepository: DiscoveryCatalogRepository,
    private val adultPinManager: AdultPinManager,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _onlineResults = MutableStateFlow<List<DiscoveryItem>>(emptyList())
    val onlineResults: StateFlow<List<DiscoveryItem>> = _onlineResults.asStateFlow()

    private val _isSearchingOnline = MutableStateFlow(false)
    val isSearchingOnline: StateFlow<Boolean> = _isSearchingOnline.asStateFlow()

    init {
        viewModelScope.launch {
            _query.debounce(350).collectLatest { raw ->
                val cleaned = raw.trim()
                if (cleaned.length < 2) {
                    _onlineResults.value = emptyList()
                    _isSearchingOnline.value = false
                } else {
                    _isSearchingOnline.value = true
                    _onlineResults.value = runCatching { discoveryRepository.searchOnline(cleaned) }
                        .getOrDefault(emptyList())
                    _isSearchingOnline.value = false
                }
            }
        }
    }

    val results: Flow<PagingData<MediaEntryEntity>> = combine(
        _query.debounce(250),
        adultPinManager.isAdultUnlocked,
    ) { q, unlocked -> q to unlocked }.flatMapLatest { (rawQuery, unlocked) ->
        val normalized = TitleNormalizer.normalizeForSearch(rawQuery)
        if (normalized.length < 2) {
            flowOf(PagingData.empty())
        } else {
            val ftsQuery = normalized.split(" ").filter { it.isNotBlank() }.joinToString(" ") { "$it*" }
            Pager(
                config = PagingConfig(pageSize = 60, maxSize = 240, enablePlaceholders = false),
                pagingSourceFactory = {
                    catalogDao.searchFts(
                        ftsQuery = ftsQuery,
                        playlistId = null,
                        isAdultUnlocked = if (unlocked) 1 else 0,
                    )
                },
            ).flow
        }
    }.cachedIn(viewModelScope)

    fun onQueryChanged(value: String) {
        _query.value = value
    }
}

data class DiscoverUiState(
    val filter: DiscoverFilterState = DiscoverFilterState(),
    val items: List<DiscoveryItem> = emptyList(),
    val currentPage: Int = 0,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val discoveryRepository: DiscoveryCatalogRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadFirstPage()
    }

    fun updateFilter(transform: (DiscoverFilterState) -> DiscoverFilterState) {
        val next = transform(_uiState.value.filter)
        if (next == _uiState.value.filter) return
        _uiState.value = _uiState.value.copy(
            filter = next,
            items = emptyList(),
            currentPage = 0,
            hasMore = true,
            error = null,
        )
        loadFirstPage()
    }

    fun resetFilters() {
        updateFilter { DiscoverFilterState() }
    }

    fun loadFirstPage() {
        loadJob?.cancel()
        val filter = _uiState.value.filter
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, isLoadingMore = false, error = null)
            runCatching { discoveryRepository.getDiscoverPage(filter, page = 0) }
                .onSuccess { pageItems ->
                    _uiState.value = _uiState.value.copy(
                        items = pageItems,
                        currentPage = 0,
                        isLoading = false,
                        hasMore = pageItems.isNotEmpty(),
                    )
                }
                .onFailure { err ->
                    if (err is kotlinx.coroutines.CancellationException) throw err
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = err.message ?: "Unable to load Discover catalog",
                    )
                }
        }
    }

    fun loadNextPage() {
        val cur = _uiState.value
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return
        val nextPage = cur.currentPage + 1
        val filter = cur.filter
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
            runCatching { discoveryRepository.getDiscoverPage(filter, page = nextPage) }
                .onSuccess { newItems ->
                    val latest = _uiState.value
                    if (latest.filter != filter) return@onSuccess
                    val existingIds = latest.items.map { it.imdbId ?: it.id }.toSet()
                    val fresh = newItems.filterNot { (it.imdbId ?: it.id) in existingIds }
                    _uiState.value = latest.copy(
                        items = latest.items + fresh,
                        currentPage = nextPage,
                        isLoadingMore = false,
                        hasMore = newItems.isNotEmpty(),
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false)
                }
        }
    }
}

data class DetailUiState(
    val entry: MediaEntryEntity? = null,
    val discoveryItem: DiscoveryItem? = null,
    val episodes: List<MediaEntryEntity> = emptyList(),
    val seasonEpisodes: List<SeasonEpisodeInfo> = emptyList(),
    val selectedSeasonInfo: SeasonInfo? = null,
    val isLoadingSeasonEpisodes: Boolean = false,
    val watchedEpisodeKeys: Set<String> = emptySet(),
    val metadata: MetadataRecord? = null,
    val franchiseItems: List<DiscoveryItem> = emptyList(),
    val similarItems: List<DiscoveryItem> = emptyList(),
    val selectedSeason: Int = 1,
    val selectedEpisode: Int = 1,
    val isFavorite: Boolean = false,
    val isWatched: Boolean = false,
    val isTraktConnected: Boolean = false,
    val lastSubmittedRating: Int? = null,
    val isLoadingMetadata: Boolean = false,
    val isResolvingScrapers: Boolean = false,
    val streamCandidates: List<StreamCandidate> = emptyList(),
    val providerStatusNotes: List<String> = emptyList(),
)

@HiltViewModel
class DetailViewModel @Inject constructor(
    private val catalogDao: CatalogDao,
    private val favoriteDao: FavoriteDao,
    private val watchedDao: WatchedDao,
    private val continueWatchingDao: ContinueWatchingDao,
    private val settingsRepository: AppSettingsRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val traktSyncManager: TraktSyncManager,
    private val discoveryRepository: DiscoveryCatalogRepository,
    private val metadataRepository: MetadataRepository,
    private val scraperRepository: ScraperRepository,
    private val adultPinManager: AdultPinManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    val pendingPostWatchRating: StateFlow<TraktRatingPrompt?> = traktSyncManager.pendingPostWatchRating

    fun dismissPostWatchRating() = traktSyncManager.dismissPostWatchRating()

    fun rateCurrentItem(rating: Int) {
        val current = _uiState.value
        val imdbId = current.metadata?.imdbId ?: current.discoveryItem?.imdbId
        val isSeries = (current.entry?.contentType == ContentType.SERIES_EPISODE.name) ||
            (current.discoveryItem?.contentType == ContentType.SERIES_EPISODE)
        traktSyncManager.submitRatingAsync(imdbId = imdbId, isSeries = isSeries, rating = rating)
        _uiState.value = current.copy(lastSubmittedRating = rating.coerceIn(1, 10))
    }

    fun ratePromptItem(prompt: TraktRatingPrompt, rating: Int) {
        traktSyncManager.submitRatingAsync(imdbId = prompt.imdbId, isSeries = prompt.isSeries, rating = rating)
        traktSyncManager.dismissPostWatchRating()
        if ((_uiState.value.metadata?.imdbId ?: _uiState.value.discoveryItem?.imdbId) == prompt.imdbId) {
            _uiState.value = _uiState.value.copy(lastSubmittedRating = rating.coerceIn(1, 10))
        }
    }

    private var scraperJob: Job? = null
    private var detailLoadJob: Job? = null
    private var seasonEpisodesJob: Job? = null
    private var lastResolvedScraperKey: String? = null
    private var scraperGeneration: Long = 0L
    private var pendingResolveAfterLoad: Boolean = false

    init {
        viewModelScope.launch {
            watchedDao.observeWatchedKeys().collect { keys ->
                _uiState.value = _uiState.value.copy(watchedEpisodeKeys = keys.toSet())
            }
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { s ->
                _uiState.value = _uiState.value.copy(isTraktConnected = s.isTraktConnected)
            }
        }
    }

    fun loadEntry(entryId: Long) {
        if (_uiState.value.entry?.id == entryId) {
            viewModelScope.launch {
                val entry = _uiState.value.entry ?: return@launch
                val favKey = "m3u_${entry.contentKey}"
                _uiState.value = _uiState.value.copy(
                    isFavorite = favoriteDao.getByKey(favKey) != null,
                    isWatched = watchedDao.isWatched(favKey),
                )
            }
            return
        }
        lastResolvedScraperKey = null
        pendingResolveAfterLoad = false
        scraperGeneration++
        detailLoadJob?.cancel()
        seasonEpisodesJob?.cancel()
        scraperJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val flag = if (adultPinManager.isAdultUnlocked.value) 1 else 0
            val entry = catalogDao.getById(entryId, flag) ?: return@launch
            val episodes = if (!entry.seriesKey.isNullOrBlank()) {
                catalogDao.getEpisodesForSeries(entry.seriesKey!!, flag)
            } else {
                emptyList()
            }
            val favKey = "m3u_${entry.contentKey}"
            val isFav = favoriteDao.getByKey(favKey) != null
            val isWatched = watchedDao.isWatched(favKey)

            val directCandidate = StreamCandidate(
                sourceName = "M3U Direct",
                streamUrl = entry.streamUrl,
                headers = buildMap {
                    entry.httpUserAgent?.let { put("User-Agent", it) }
                    entry.httpReferrer?.let { put("Referer", it) }
                },
                isDirectM3u = true,
            )

            _uiState.value = DetailUiState(
                entry = entry,
                episodes = episodes,
                isFavorite = isFav,
                isWatched = isWatched,
                isLoadingMetadata = true,
                streamCandidates = listOf(directCandidate),
            )
            if (pendingResolveAfterLoad) {
                pendingResolveAfterLoad = false
                resolveScraperSources(clearExistingScrapers = true)
            }

            val contentType = runCatching { ContentType.valueOf(entry.contentType) }.getOrDefault(ContentType.MOVIE)
            val meta = metadataRepository.resolveMetadata(
                normalizedTitle = entry.seriesKey ?: entry.searchTitle,
                displayTitle = entry.title,
                year = entry.year,
                contentType = contentType,
            )
            val category = if (contentType == ContentType.MOVIE) DiscoveryCategory.MOVIES else DiscoveryCategory.TV_SERIES
            val franchise = metadataRepository.findFranchiseRelated(
                title = meta?.displayTitle ?: entry.title,
                currentImdbId = meta?.imdbId,
                contentType = contentType,
                category = category,
            )
            discoveryRepository.registerAll(franchise)
            val similar = discoveryRepository.findSimilarItems(
                currentId = favKey,
                currentImdbId = meta?.imdbId,
                category = category,
                genres = meta?.genres.orEmpty(),
                excludeIds = franchise.map { it.id }.toSet(),
            )

            _uiState.value = _uiState.value.copy(
                metadata = meta,
                franchiseItems = franchise,
                similarItems = similar,
                isLoadingMetadata = false,
            )
        }
    }

    fun loadDiscoveryItem(discoveryId: String) {
        if (_uiState.value.discoveryItem?.id == discoveryId) {
            viewModelScope.launch {
                val favKey = "disc_$discoveryId"
                _uiState.value = _uiState.value.copy(
                    isFavorite = favoriteDao.getByKey(favKey) != null,
                    isWatched = watchedDao.isWatched(favKey),
                )
            }
            return
        }
        lastResolvedScraperKey = null
        pendingResolveAfterLoad = false
        scraperGeneration++
        detailLoadJob?.cancel()
        seasonEpisodesJob?.cancel()
        scraperJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val item = discoveryRepository.getItemById(discoveryId)
                ?: favoriteDao.getByKey("disc_$discoveryId")?.let { fav ->
                    DiscoveryItem(
                        id = discoveryId,
                        title = fav.title,
                        posterUrl = fav.posterUrl,
                        backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                        year = fav.year,
                        rating = fav.rating,
                        synopsis = fav.synopsis,
                        contentType = runCatching { ContentType.valueOf(fav.contentType) }.getOrDefault(ContentType.MOVIE),
                        category = runCatching { DiscoveryCategory.valueOf(fav.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                        imdbId = fav.imdbId,
                    )
                }
                ?: continueWatchingDao.getByKey("disc_$discoveryId")?.let { cw ->
                    DiscoveryItem(
                        id = discoveryId,
                        title = cw.title,
                        posterUrl = cw.posterUrl,
                        backdropUrl = cw.backdropUrl ?: cw.posterUrl,
                        year = cw.year,
                        rating = cw.rating,
                        contentType = runCatching { ContentType.valueOf(cw.contentType) }.getOrDefault(ContentType.MOVIE),
                        category = runCatching { DiscoveryCategory.valueOf(cw.category) }.getOrDefault(DiscoveryCategory.MOVIES),
                        imdbId = cw.imdbId,
                    )
                }
                ?: return@launch

            val favKey = "disc_${item.id}"
            val isFav = favoriteDao.getByKey(favKey) != null
            val isWatched = watchedDao.isWatched(favKey) ||
                (item.imdbId?.let { watchedDao.isWatchedByImdbId(it) } == true)
            val savedCw = continueWatchingDao.getByKey(favKey)
            val preselectedSeason = savedCw?.season?.takeIf { it > 0 && item.contentType == ContentType.SERIES_EPISODE } ?: 1
            val preselectedEpisode = savedCw?.episode?.takeIf { it > 0 && item.contentType == ContentType.SERIES_EPISODE } ?: 1

            val normalized = TitleNormalizer.normalizeForSearch(item.title)
            val initialTmdbId = item.id
                .takeIf { it.startsWith("tmdb_") }
                ?.removePrefix("tmdb_movie_")
                ?.removePrefix("tmdb_tv_")
                ?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            val initialMeta = MetadataRecord(
                cacheKey = "$normalized|${item.year ?: 0}|${item.contentType.name}",
                normalizedTitle = normalized,
                year = item.year,
                contentType = item.contentType,
                displayTitle = item.title,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl ?: item.posterUrl,
                rating = item.rating,
                imdbRating = if (item.imdbId != null) item.rating else null,
                genres = item.genres,
                synopsisEn = item.synopsis,
                tvmazeId = item.tvmazeId,
                imdbId = item.imdbId,
                tmdbId = initialTmdbId,
                attribution = item.attribution,
                fetchedAt = System.currentTimeMillis(),
            )

            _uiState.value = DetailUiState(
                discoveryItem = item,
                metadata = initialMeta,
                selectedSeason = preselectedSeason,
                selectedEpisode = preselectedEpisode,
                isFavorite = isFav,
                isWatched = isWatched,
                isLoadingMetadata = true,
                isResolvingScrapers = false,
            )
            if (pendingResolveAfterLoad) {
                pendingResolveAfterLoad = false
                resolveScraperSources(clearExistingScrapers = true)
            }

            // Enrich with IMDb/Cinemeta (IMDb rating, cast, director, writer, runtime, trailer, awards) + Arabic Wikipedia
            val enriched = metadataRepository.resolveMetadata(
                normalizedTitle = normalized,
                displayTitle = item.title,
                year = item.year,
                contentType = item.contentType,
                knownImdbId = item.imdbId,
                knownTmdbId = item.id.takeIf { it.startsWith("tmdb_") },
            )
            val merged = if (enriched != null) {
                initialMeta.copy(
                    posterUrl = initialMeta.posterUrl ?: enriched.posterUrl,
                    backdropUrl = enriched.backdropUrl ?: initialMeta.backdropUrl,
                    rating = enriched.imdbRating ?: enriched.rating ?: initialMeta.rating,
                    imdbRating = enriched.imdbRating ?: initialMeta.imdbRating,
                    genres = enriched.genres.ifEmpty { initialMeta.genres },
                    cast = enriched.cast.ifEmpty { initialMeta.cast },
                    castMembers = enriched.castMembers.ifEmpty { initialMeta.castMembers },
                    director = enriched.director ?: initialMeta.director,
                    writers = enriched.writers.ifEmpty { initialMeta.writers },
                    runtime = enriched.runtime ?: initialMeta.runtime,
                    awards = enriched.awards ?: initialMeta.awards,
                    trailerYoutubeId = enriched.trailerYoutubeId ?: initialMeta.trailerYoutubeId,
                    synopsisAr = enriched.synopsisAr,
                    synopsisEn = enriched.synopsisEn ?: initialMeta.synopsisEn,
                    imdbId = enriched.imdbId ?: initialMeta.imdbId,
                    wikidataId = enriched.wikidataId,
                    tmdbId = enriched.tmdbId ?: initialMeta.tmdbId,
                    totalSeasons = enriched.totalSeasons ?: initialMeta.totalSeasons,
                    seasonEpisodeCounts = enriched.seasonEpisodeCounts.ifEmpty { initialMeta.seasonEpisodeCounts },
                    seasons = enriched.seasons.ifEmpty { initialMeta.seasons },
                    attribution = enriched.attribution.ifBlank { initialMeta.attribution },
                )
            } else {
                initialMeta
            }

            val franchise = metadataRepository.findFranchiseRelated(
                title = merged.displayTitle,
                currentImdbId = merged.imdbId,
                contentType = item.contentType,
                category = item.category,
            )
            discoveryRepository.registerAll(franchise)
            val similar = discoveryRepository.findSimilarItems(
                currentId = item.id,
                currentImdbId = merged.imdbId,
                category = item.category,
                genres = merged.genres,
                excludeIds = franchise.map { it.id }.toSet(),
            )

            val current = _uiState.value
            val maxSeason = merged.totalSeasons?.takeIf { it > 0 }
                ?: merged.seasonEpisodeCounts.keys.maxOrNull()
            val clampedSeason = if (maxSeason != null) {
                current.selectedSeason.coerceIn(1, maxSeason)
            } else {
                current.selectedSeason.coerceAtLeast(1)
            }
            val maxEp = merged.seasonEpisodeCounts[clampedSeason]?.takeIf { it > 0 }
            val clampedEp = if (maxEp != null) {
                current.selectedEpisode.coerceIn(1, maxEp)
            } else {
                current.selectedEpisode.coerceAtLeast(1)
            }

            _uiState.value = current.copy(
                metadata = merged,
                selectedSeason = clampedSeason,
                selectedEpisode = clampedEp,
                selectedSeasonInfo = merged.seasons.firstOrNull { it.seasonNumber == clampedSeason },
                franchiseItems = franchise,
                similarItems = similar,
                isLoadingMetadata = false,
            )

            if (savedCw != null && (savedCw.posterUrl.isNullOrBlank() || savedCw.backdropUrl.isNullOrBlank()) &&
                (!merged.posterUrl.isNullOrBlank() || !merged.backdropUrl.isNullOrBlank())
            ) {
                continueWatchingDao.upsert(
                    savedCw.copy(
                        posterUrl = savedCw.posterUrl ?: merged.posterUrl,
                        backdropUrl = savedCw.backdropUrl ?: merged.backdropUrl ?: merged.posterUrl,
                        rating = savedCw.rating ?: merged.imdbRating ?: merged.rating,
                        imdbId = savedCw.imdbId ?: merged.imdbId,
                    ),
                )
            }

            val savedFav = favoriteDao.getByKey(favKey)
            if (savedFav != null && (savedFav.posterUrl.isNullOrBlank() || savedFav.backdropUrl.isNullOrBlank()) &&
                (!merged.posterUrl.isNullOrBlank() || !merged.backdropUrl.isNullOrBlank())
            ) {
                favoriteDao.upsert(
                    savedFav.copy(
                        posterUrl = savedFav.posterUrl ?: merged.posterUrl,
                        backdropUrl = savedFav.backdropUrl ?: merged.backdropUrl ?: merged.posterUrl,
                        rating = savedFav.rating ?: merged.imdbRating ?: merged.rating,
                        imdbId = savedFav.imdbId ?: merged.imdbId,
                        synopsis = savedFav.synopsis ?: merged.synopsisAr ?: merged.synopsisEn,
                    ),
                )
            }

            if (item.contentType == ContentType.SERIES_EPISODE) {
                val preferArabic = item.category == DiscoveryCategory.ARABIC ||
                    item.title.any { it in '\u0600'..'\u06FF' }
                loadSeasonEpisodes(
                    tmdbId = merged.tmdbId ?: item.id.takeIf { it.startsWith("tmdb_tv_") },
                    season = _uiState.value.selectedSeason,
                    preferArabic = preferArabic,
                )
            }
        }
    }

    fun toggleFavorite() {
        val current = _uiState.value
        val entry = current.entry
        val disc = current.discoveryItem
        if (entry == null && disc == null) return

        viewModelScope.launch {
            val favKey = if (entry != null) "m3u_${entry.contentKey}" else "disc_${disc!!.id}"
            val imdbId = current.metadata?.imdbId ?: disc?.imdbId
            val isSeries = (entry?.contentType == ContentType.SERIES_EPISODE.name) ||
                (disc?.contentType == ContentType.SERIES_EPISODE)
            if (current.isFavorite) {
                favoriteDao.deleteByKey(favKey)
                _uiState.value = _uiState.value.copy(isFavorite = false)
                traktSyncManager.removeWatchlistAsync(imdbId = imdbId, isSeries = isSeries)
            } else {
                val meta = current.metadata
                val favEntity = if (entry != null) {
                    FavoriteItemEntity(
                        favKey = favKey,
                        isDiscovery = false,
                        entryId = entry.id,
                        title = meta?.displayTitle ?: entry.title,
                        posterUrl = meta?.posterUrl ?: entry.logoUrl,
                        backdropUrl = meta?.backdropUrl ?: entry.logoUrl,
                        year = meta?.year ?: entry.year,
                        rating = meta?.imdbRating ?: meta?.rating,
                        imdbId = meta?.imdbId,
                        contentType = entry.contentType,
                        category = entry.groupName,
                        synopsis = meta?.synopsisAr ?: meta?.synopsisEn,
                    )
                } else {
                    val item = disc!!
                    FavoriteItemEntity(
                        favKey = favKey,
                        isDiscovery = true,
                        discoveryId = item.id,
                        title = meta?.displayTitle ?: item.title,
                        posterUrl = meta?.posterUrl ?: item.posterUrl,
                        backdropUrl = meta?.backdropUrl ?: item.backdropUrl,
                        year = meta?.year ?: item.year,
                        rating = meta?.imdbRating ?: meta?.rating ?: item.rating,
                        imdbId = meta?.imdbId ?: item.imdbId,
                        contentType = item.contentType.name,
                        category = item.category.name,
                        synopsis = meta?.synopsisAr ?: meta?.synopsisEn ?: item.synopsis,
                    )
                }
                favoriteDao.upsert(favEntity)
                _uiState.value = _uiState.value.copy(isFavorite = true)
                traktSyncManager.pushWatchlistAsync(imdbId = imdbId, isSeries = isSeries)
            }
            cloudSyncManager.schedulePushAsync()
        }
    }

    fun toggleWatched() {
        val current = _uiState.value
        val entry = current.entry
        val disc = current.discoveryItem
        if (entry == null && disc == null) return

        viewModelScope.launch {
            val itemKey = if (entry != null) "m3u_${entry.contentKey}" else "disc_${disc!!.id}"
            val imdbId = current.metadata?.imdbId ?: disc?.imdbId
            val isSeries = (entry?.contentType == ContentType.SERIES_EPISODE.name) ||
                (disc?.contentType == ContentType.SERIES_EPISODE)
            val userName = settingsRepository.settings.value.signedInUserName
            if (current.isWatched) {
                watchedDao.unmarkWatched(itemKey)
                if (isSeries) {
                    watchedDao.unmarkByPrefix("${itemKey}_S%")
                }
                if (!imdbId.isNullOrBlank()) {
                    watchedDao.unmarkByImdbId(imdbId)
                }
                _uiState.value = _uiState.value.copy(isWatched = false)
                traktSyncManager.removeWatchedAsync(imdbId = imdbId, isSeries = isSeries)
            } else {
                val title = current.metadata?.displayTitle ?: entry?.title ?: disc?.title.orEmpty()
                val now = System.currentTimeMillis()
                val toInsert = buildList {
                    add(
                        WatchedItemEntity(
                            itemKey = itemKey,
                            title = title,
                            imdbId = imdbId,
                            userName = userName,
                            watchedAt = now,
                        ),
                    )
                    if (isSeries) {
                        val seasonCounts = buildSeasonEpisodeCountMap(current)
                        seasonCounts.forEach { (sNum, epCount) ->
                            for (ep in 1..epCount) {
                                add(
                                    WatchedItemEntity(
                                        itemKey = "${itemKey}_S${sNum}E${ep}",
                                        title = "$title S${sNum.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}",
                                        imdbId = imdbId,
                                        userName = userName,
                                        watchedAt = now,
                                    ),
                                )
                            }
                        }
                    }
                }
                watchedDao.markWatchedBatch(toInsert)
                continueWatchingDao.deleteByKey(itemKey)
                if (!imdbId.isNullOrBlank()) continueWatchingDao.deleteByImdbId(imdbId)
                _uiState.value = _uiState.value.copy(isWatched = true)
                traktSyncManager.pushWatchedAsync(imdbId = imdbId, isSeries = isSeries)
            }
            cloudSyncManager.schedulePushAsync()
        }
    }

    private fun buildSeasonEpisodeCountMap(state: DetailUiState): Map<Int, Int> {
        val map = mutableMapOf<Int, Int>()
        state.metadata?.seasons?.forEach { s ->
            if (s.seasonNumber > 0 && s.episodeCount > 0) map[s.seasonNumber] = s.episodeCount
        }
        state.metadata?.seasonEpisodeCounts?.forEach { (sNum, count) ->
            if (sNum > 0 && count > 0) map[sNum] = maxOf(map[sNum] ?: 0, count)
        }
        if (state.seasonEpisodes.isNotEmpty()) {
            val sNum = state.selectedSeason
            val maxEp = state.seasonEpisodes.maxOfOrNull { it.episodeNumber } ?: 0
            if (sNum > 0 && maxEp > 0) map[sNum] = maxOf(map[sNum] ?: 0, maxEp)
        }
        return map
    }

    fun seriesWatchedBaseKey(): String? {
        val current = _uiState.value
        val entry = current.entry
        val disc = current.discoveryItem
        return when {
            entry != null -> "m3u_${entry.contentKey}"
            disc != null -> "disc_${disc.id}"
            else -> null
        }
    }

    fun episodeWatchedKey(season: Int, episode: Int): String? =
        seriesWatchedBaseKey()?.let { "${it}_S${season}E${episode}" }

    fun seasonWatchedFallbackKey(season: Int): String? =
        seriesWatchedBaseKey()?.let { "${it}_S${season}" }

    fun seasonWatchedStats(season: Int): Pair<Int, Int> {
        val current = _uiState.value
        val baseKey = seriesWatchedBaseKey() ?: return 0 to 0
        val epCount = if (season == current.selectedSeason && current.seasonEpisodes.isNotEmpty()) {
            current.seasonEpisodes.size
        } else {
            current.metadata?.seasonEpisodeCounts?.get(season)
                ?: current.metadata?.seasons?.firstOrNull { it.seasonNumber == season }?.episodeCount
                ?: 0
        }
        if (epCount <= 0) {
            val fallbackWatched = "${baseKey}_S${season}" in current.watchedEpisodeKeys || current.isWatched
            return (if (fallbackWatched) 1 else 0) to 0
        }
        if (current.isWatched) return epCount to epCount
        val watchedCount = (1..epCount).count { ep -> "${baseKey}_S${season}E${ep}" in current.watchedEpisodeKeys }
        return watchedCount to epCount
    }

    fun isSeasonWatched(season: Int): Boolean {
        val current = _uiState.value
        if (current.isWatched) return true
        val baseKey = seriesWatchedBaseKey() ?: return false
        val (watched, total) = seasonWatchedStats(season)
        return if (total > 0) watched >= total else "${baseKey}_S${season}" in current.watchedEpisodeKeys
    }

    fun seriesWatchedStats(): Pair<Int, Int> {
        val current = _uiState.value
        val baseKey = seriesWatchedBaseKey() ?: return 0 to 0
        val counts = buildSeasonEpisodeCountMap(current)
        if (counts.isEmpty()) return 0 to 0
        val total = counts.values.sum()
        if (current.isWatched) return total to total
        var watched = 0
        counts.forEach { (sNum, epCount) ->
            watched += (1..epCount).count { ep -> "${baseKey}_S${sNum}E${ep}" in current.watchedEpisodeKeys }
        }
        return watched to total
    }

    fun toggleSeasonWatched(season: Int) {
        val current = _uiState.value
        val baseKey = seriesWatchedBaseKey() ?: return
        val imdbId = current.metadata?.imdbId ?: current.discoveryItem?.imdbId
        val title = current.metadata?.displayTitle ?: current.entry?.title ?: current.discoveryItem?.title.orEmpty()
        val userName = settingsRepository.settings.value.signedInUserName
        val currentlyWatched = isSeasonWatched(season)
        val epCount = if (season == current.selectedSeason && current.seasonEpisodes.isNotEmpty()) {
            current.seasonEpisodes.maxOfOrNull { it.episodeNumber } ?: current.seasonEpisodes.size
        } else {
            current.metadata?.seasonEpisodeCounts?.get(season)
                ?: current.metadata?.seasons?.firstOrNull { it.seasonNumber == season }?.episodeCount
                ?: 0
        }

        viewModelScope.launch {
            if (currentlyWatched) {
                watchedDao.unmarkByPrefix("${baseKey}_S${season}E%")
                watchedDao.unmarkWatched("${baseKey}_S${season}")
                if (current.isWatched) {
                    watchedDao.unmarkWatched(baseKey)
                    _uiState.value = _uiState.value.copy(isWatched = false)
                }
                traktSyncManager.removeWatchedAsync(imdbId = imdbId, isSeries = true, season = season)
            } else {
                val now = System.currentTimeMillis()
                val items = if (epCount > 0) {
                    (1..epCount).map { ep ->
                        WatchedItemEntity(
                            itemKey = "${baseKey}_S${season}E${ep}",
                            title = "$title S${season.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}",
                            imdbId = imdbId,
                            userName = userName,
                            watchedAt = now,
                        )
                    }
                } else {
                    listOf(
                        WatchedItemEntity(
                            itemKey = "${baseKey}_S${season}",
                            title = "$title Season $season",
                            imdbId = imdbId,
                            userName = userName,
                            watchedAt = now,
                        ),
                    )
                }
                watchedDao.markWatchedBatch(items)
                if (epCount > 0) {
                    upsertLocalUpNext(season, epCount)
                }
                // Check if all known seasons of the series are now watched
                val allSeasonCounts = buildSeasonEpisodeCountMap(current)
                if (allSeasonCounts.isNotEmpty()) {
                    val existingKeys = current.watchedEpisodeKeys + items.map { it.itemKey }
                    val allSeriesWatched = allSeasonCounts.all { (sNum, count) ->
                        (1..count).all { ep -> "${baseKey}_S${sNum}E${ep}" in existingKeys }
                    }
                    if (allSeriesWatched) {
                        watchedDao.markWatched(
                            WatchedItemEntity(
                                itemKey = baseKey,
                                title = title,
                                imdbId = imdbId,
                                userName = userName,
                                watchedAt = now,
                            ),
                        )
                        continueWatchingDao.deleteByKey(baseKey)
                        if (!imdbId.isNullOrBlank()) continueWatchingDao.deleteByImdbId(imdbId)
                        _uiState.value = _uiState.value.copy(isWatched = true)
                    }
                }
                traktSyncManager.pushWatchedAsync(imdbId = imdbId, isSeries = true, season = season)
            }
            cloudSyncManager.schedulePushAsync()
        }
    }

    private suspend fun upsertLocalUpNext(completedSeason: Int, completedEpisode: Int) {
        val current = _uiState.value
        val disc = current.discoveryItem ?: return
        val meta = current.metadata
        val maxEpInSeason = meta?.seasonEpisodeCounts?.get(completedSeason)?.takeIf { it > 0 }
        val totalSeasons = meta?.totalSeasons?.takeIf { it > 0 } ?: meta?.seasonEpisodeCounts?.keys?.maxOrNull()
        val (nextSeason, nextEpisode) = when {
            maxEpInSeason != null && completedEpisode < maxEpInSeason -> completedSeason to (completedEpisode + 1)
            totalSeasons != null && completedSeason < totalSeasons -> (completedSeason + 1) to 1
            maxEpInSeason == null -> completedSeason to (completedEpisode + 1)
            else -> return
        }
        val cwKey = "disc_${disc.id}"
        val existing = continueWatchingDao.getByKey(cwKey)
        val hasActivePauseOnNext = existing != null &&
            existing.season == nextSeason &&
            existing.episode == nextEpisode &&
            existing.resumePositionMs > 5_000L
        if (!hasActivePauseOnNext) {
            continueWatchingDao.upsert(
                ContinueWatchingEntity(
                    cwKey = cwKey,
                    isDiscovery = true,
                    discoveryId = disc.id,
                    title = meta?.displayTitle ?: disc.title,
                    posterUrl = meta?.posterUrl ?: disc.posterUrl,
                    backdropUrl = meta?.backdropUrl ?: disc.backdropUrl ?: meta?.posterUrl ?: disc.posterUrl,
                    year = meta?.year ?: disc.year,
                    rating = meta?.imdbRating ?: meta?.rating ?: disc.rating,
                    imdbId = meta?.imdbId ?: disc.imdbId,
                    contentType = ContentType.SERIES_EPISODE.name,
                    category = disc.category.name,
                    season = nextSeason,
                    episode = nextEpisode,
                    resumePositionMs = 0L,
                    durationMs = 0L,
                    lastWatchedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun markEpisodeWatched(season: Int, episode: Int) {
        val key = episodeWatchedKey(season, episode) ?: return
        val current = _uiState.value
        val title = current.metadata?.displayTitle ?: current.entry?.title ?: current.discoveryItem?.title.orEmpty()
        val imdbId = current.metadata?.imdbId ?: current.discoveryItem?.imdbId
        viewModelScope.launch {
            watchedDao.markWatched(
                WatchedItemEntity(
                    itemKey = key,
                    title = "$title S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}",
                    imdbId = imdbId,
                    userName = settingsRepository.settings.value.signedInUserName,
                ),
            )
            upsertLocalUpNext(season, episode)
            traktSyncManager.pushWatchedAsync(imdbId = imdbId, isSeries = true, season = season, episode = episode)
            cloudSyncManager.schedulePushAsync()
        }
    }

    fun toggleEpisodeWatched(season: Int, episode: Int) {
        val key = episodeWatchedKey(season, episode) ?: return
        val currentlyWatched = key in _uiState.value.watchedEpisodeKeys
        val current = _uiState.value
        val imdbId = current.metadata?.imdbId ?: current.discoveryItem?.imdbId
        viewModelScope.launch {
            if (currentlyWatched) {
                watchedDao.unmarkWatched(key)
                val baseKey = seriesWatchedBaseKey()
                if (current.isWatched && baseKey != null) {
                    watchedDao.unmarkWatched(baseKey)
                    _uiState.value = _uiState.value.copy(isWatched = false)
                }
                traktSyncManager.removeWatchedAsync(imdbId = imdbId, isSeries = true, season = season, episode = episode)
            } else {
                val title = current.metadata?.displayTitle ?: current.entry?.title ?: current.discoveryItem?.title.orEmpty()
                watchedDao.markWatched(
                    WatchedItemEntity(
                        itemKey = key,
                        title = "$title S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}",
                        imdbId = imdbId,
                        userName = settingsRepository.settings.value.signedInUserName,
                    ),
                )
                upsertLocalUpNext(season, episode)
                traktSyncManager.pushWatchedAsync(imdbId = imdbId, isSeries = true, season = season, episode = episode)
            }
            cloudSyncManager.schedulePushAsync()
        }
    }

    private fun loadSeasonEpisodes(
        tmdbId: String?,
        season: Int,
        preferArabic: Boolean,
    ) {
        val cleanTmdb = tmdbId?.takeIf { it.isNotBlank() } ?: return
        seasonEpisodesJob?.cancel()
        seasonEpisodesJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingSeasonEpisodes = true)
            val primaryLang = if (preferArabic) "ar-SA" else "en-US"
            var bundle = metadataRepository.fetchSeasonDetails(cleanTmdb, season, primaryLang)
            if (bundle.episodes.isEmpty() && primaryLang != "en-US") {
                bundle = metadataRepository.fetchSeasonDetails(cleanTmdb, season, "en-US")
            } else if (bundle.seasonInfo?.overview.isNullOrBlank() && primaryLang != "en-US") {
                val enBundle = metadataRepository.fetchSeasonDetails(cleanTmdb, season, "en-US")
                if (!enBundle.seasonInfo?.overview.isNullOrBlank()) {
                    bundle = bundle.copy(
                        seasonInfo = bundle.seasonInfo?.copy(
                            overview = enBundle.seasonInfo?.overview,
                            airDate = bundle.seasonInfo?.airDate ?: enBundle.seasonInfo?.airDate,
                            posterUrl = bundle.seasonInfo?.posterUrl ?: enBundle.seasonInfo?.posterUrl,
                            rating = bundle.seasonInfo?.rating ?: enBundle.seasonInfo?.rating,
                        ) ?: enBundle.seasonInfo,
                    )
                }
            }
            val eps = bundle.episodes
            val fetchedSeasonInfo = bundle.seasonInfo
            val cur = _uiState.value
            val maxEpFromList = eps.maxOfOrNull { it.episodeNumber }?.takeIf { it > 0 }
            val updatedMeta = cur.metadata?.let { meta ->
                val updatedCounts = if (maxEpFromList != null) {
                    meta.seasonEpisodeCounts.toMutableMap().apply {
                        if ((this[season] ?: 0) < maxEpFromList) put(season, maxEpFromList)
                    }
                } else {
                    meta.seasonEpisodeCounts
                }
                val updatedTotal = maxOf(meta.totalSeasons ?: 0, season, updatedCounts.keys.maxOrNull() ?: 0)
                    .takeIf { it > 0 }
                val updatedSeasons = if (fetchedSeasonInfo != null) {
                    val existing = meta.seasons.firstOrNull { it.seasonNumber == season }
                    val mergedInfo = if (existing != null) {
                        existing.copy(
                            name = fetchedSeasonInfo.name.ifBlank { existing.name },
                            overview = fetchedSeasonInfo.overview ?: existing.overview,
                            airDate = fetchedSeasonInfo.airDate ?: existing.airDate,
                            episodeCount = maxOf(existing.episodeCount, fetchedSeasonInfo.episodeCount, maxEpFromList ?: 0),
                            posterUrl = fetchedSeasonInfo.posterUrl ?: existing.posterUrl,
                            rating = fetchedSeasonInfo.rating ?: existing.rating,
                        )
                    } else {
                        fetchedSeasonInfo
                    }
                    (meta.seasons.filterNot { it.seasonNumber == season } + mergedInfo).sortedBy { it.seasonNumber }
                } else {
                    meta.seasons
                }
                meta.copy(
                    totalSeasons = updatedTotal,
                    seasonEpisodeCounts = updatedCounts,
                    seasons = updatedSeasons,
                )
            }
            val effectiveMaxEp = updatedMeta?.seasonEpisodeCounts?.get(cur.selectedSeason)?.takeIf { it > 0 }
                ?: maxEpFromList
            val clampedEp = if (cur.selectedSeason == season && effectiveMaxEp != null) {
                cur.selectedEpisode.coerceIn(1, effectiveMaxEp)
            } else {
                cur.selectedEpisode
            }
            val effectiveSeasonInfo = if (cur.selectedSeason == season) {
                updatedMeta?.seasons?.firstOrNull { it.seasonNumber == season } ?: fetchedSeasonInfo
            } else {
                cur.selectedSeasonInfo
            }
            _uiState.value = cur.copy(
                metadata = updatedMeta ?: cur.metadata,
                selectedEpisode = clampedEp,
                selectedSeasonInfo = effectiveSeasonInfo,
                seasonEpisodes = eps,
                isLoadingSeasonEpisodes = false,
            )
        }
    }

    fun selectSeason(season: Int) {
        val current = _uiState.value
        val maxSeason = current.metadata?.totalSeasons?.takeIf { it > 0 }
        val clampedSeason = if (maxSeason != null) season.coerceIn(1, maxSeason) else season.coerceAtLeast(1)
        val maxEpForSeason = current.metadata?.seasonEpisodeCounts?.get(clampedSeason)?.takeIf { it > 0 }
        val clampedEp = if (maxEpForSeason != null) {
            current.selectedEpisode.coerceIn(1, maxEpForSeason)
        } else {
            current.selectedEpisode.coerceAtLeast(1)
        }
        val seasonChanged = clampedSeason != current.selectedSeason
        val seasonInfoFromMeta = current.metadata?.seasons?.firstOrNull { it.seasonNumber == clampedSeason }
        _uiState.value = current.copy(
            selectedSeason = clampedSeason,
            selectedEpisode = clampedEp,
            selectedSeasonInfo = seasonInfoFromMeta ?: if (seasonChanged) null else current.selectedSeasonInfo,
        )
        if (seasonChanged) {
            val disc = current.discoveryItem
            val preferArabic = disc?.category == DiscoveryCategory.ARABIC ||
                (current.metadata?.displayTitle ?: disc?.title.orEmpty()).any { it in '\u0600'..'\u06FF' }
            loadSeasonEpisodes(
                tmdbId = current.metadata?.tmdbId ?: disc?.id?.takeIf { it.startsWith("tmdb_tv_") },
                season = clampedSeason,
                preferArabic = preferArabic,
            )
        }
    }

    fun selectEpisode(episode: Int) {
        val current = _uiState.value
        val maxEp = current.metadata?.seasonEpisodeCounts?.get(current.selectedSeason)?.takeIf { it > 0 }
            ?: current.seasonEpisodes.maxOfOrNull { it.episodeNumber }
        val clampedEp = if (maxEp != null) episode.coerceIn(1, maxEp) else episode.coerceAtLeast(1)
        _uiState.value = current.copy(selectedEpisode = clampedEp)
    }

    fun cancelScraperSources() {
        pendingResolveAfterLoad = false
        val wasActive = scraperJob?.isActive == true || _uiState.value.isResolvingScrapers
        if (!wasActive) return
        scraperGeneration++
        scraperJob?.cancel()
        scraperJob = null
        val cur = _uiState.value
        if (cur.streamCandidates.none { !it.isDirectM3u }) {
            lastResolvedScraperKey = null
        }
        _uiState.value = cur.copy(isResolvingScrapers = false)
    }

    fun resolveScraperSourcesIfNeeded() {
        val current = _uiState.value
        val itemId = current.discoveryItem?.id ?: current.entry?.id?.toString()
        if (itemId == null) {
            pendingResolveAfterLoad = true
            _uiState.value = current.copy(isResolvingScrapers = true)
            return
        }
        val key = "$itemId|S${current.selectedSeason}E${current.selectedEpisode}"
        val hasScraperLinks = current.streamCandidates.any { !it.isDirectM3u }
        val hasActiveJob = scraperJob?.isActive == true
        if (lastResolvedScraperKey == key && (hasScraperLinks || (current.isResolvingScrapers && hasActiveJob))) {
            return
        }
        resolveScraperSources(clearExistingScrapers = true)
    }

    fun resolveScraperSources(
        season: Int? = null,
        episode: Int? = null,
        clearExistingScrapers: Boolean = false,
    ) {
        val currentSettings = settingsRepository.settings.value
        if (!currentSettings.canWatchStreams) {
            pendingResolveAfterLoad = false
            _uiState.value = _uiState.value.copy(
                isResolvingScrapers = false,
                providerStatusNotes = listOf("Sign in or create a free account to watch streams"),
            )
            return
        }
        val current = _uiState.value
        val entry = current.entry
        val disc = current.discoveryItem
        if (entry == null && disc == null) {
            pendingResolveAfterLoad = true
            _uiState.value = current.copy(isResolvingScrapers = true)
            return
        }
        pendingResolveAfterLoad = false

        val effectiveSeason = season ?: entry?.season ?: current.selectedSeason
        val effectiveEpisode = episode ?: entry?.episode ?: current.selectedEpisode
        val itemId = disc?.id ?: entry?.id?.toString().orEmpty()
        lastResolvedScraperKey = "$itemId|S${effectiveSeason}E${effectiveEpisode}"

        val meta = current.metadata ?: run {
            val title = entry?.title ?: disc?.title.orEmpty()
            val year = entry?.year ?: disc?.year
            val contentType = entry?.let { runCatching { ContentType.valueOf(it.contentType) }.getOrDefault(ContentType.MOVIE) }
                ?: disc?.contentType
                ?: ContentType.MOVIE
            val normalized = entry?.seriesKey ?: entry?.searchTitle ?: TitleNormalizer.normalizeForSearch(title)
            MetadataRecord(
                cacheKey = "$normalized|${year ?: 0}|${contentType.name}",
                normalizedTitle = normalized,
                year = year,
                contentType = contentType,
                displayTitle = title,
            )
        }

        val myGen = ++scraperGeneration
        scraperJob?.cancel()
        scraperJob = viewModelScope.launch {
            val baseStreams = if (clearExistingScrapers) {
                _uiState.value.streamCandidates.filter { it.isDirectM3u }
            } else {
                _uiState.value.streamCandidates
            }
            _uiState.value = _uiState.value.copy(
                isResolvingScrapers = true,
                streamCandidates = baseStreams,
                providerStatusNotes = if (clearExistingScrapers) emptyList() else _uiState.value.providerStatusNotes,
            )

            // Guarantee we have real IMDb + TMDB IDs before querying ID-based providers
            val knownTmdbId = meta.tmdbId ?: disc?.id?.takeIf { it.startsWith("tmdb_") }
            val resolvedMeta = if (meta.imdbId.isNullOrBlank() || meta.tmdbId.isNullOrBlank()) {
                val lookedUp = try {
                    metadataRepository.resolveMetadata(
                        normalizedTitle = meta.normalizedTitle,
                        displayTitle = meta.displayTitle,
                        year = meta.year,
                        contentType = meta.contentType,
                        knownImdbId = meta.imdbId ?: disc?.imdbId,
                        knownTmdbId = knownTmdbId,
                    )
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                if (lookedUp != null && (!lookedUp.imdbId.isNullOrBlank() || !lookedUp.tmdbId.isNullOrBlank())) {
                    val mergedMeta = lookedUp.copy(
                        imdbId = lookedUp.imdbId ?: meta.imdbId,
                        tmdbId = lookedUp.tmdbId ?: meta.tmdbId ?: knownTmdbId?.removePrefix("tmdb_movie_")?.removePrefix("tmdb_tv_"),
                    )
                    if (scraperGeneration == myGen) {
                        _uiState.value = _uiState.value.copy(metadata = mergedMeta)
                    }
                    mergedMeta
                } else {
                    meta.copy(
                        tmdbId = meta.tmdbId ?: knownTmdbId?.removePrefix("tmdb_movie_")?.removePrefix("tmdb_tv_"),
                    )
                }
            } else {
                meta
            }

            try {
                runCatching {
                    android.util.Log.i(
                        "GlobeScraper",
                        "START title='${resolvedMeta.displayTitle}' type=${resolvedMeta.contentType} cat=${disc?.category} year=${resolvedMeta.year} imdb=${resolvedMeta.imdbId} tmdb=${resolvedMeta.tmdbId} S${effectiveSeason}E${effectiveEpisode}",
                    )
                }
                val maxProv = settingsRepository.settings.value.maxAllowedProviders
                scraperRepository.resolveForMetadataFlow(
                    metadata = resolvedMeta,
                    season = effectiveSeason,
                    episode = effectiveEpisode,
                    validateLinks = true,
                    category = disc?.category,
                    maxProviders = maxProv,
                ).collect { res ->
                    if (scraperGeneration != myGen) return@collect
                    val curState = _uiState.value
                    when (res) {
                        is ProviderResult.Success -> {
                            runCatching {
                                android.util.Log.i("GlobeScraper", "OK ${res.providerId}: ${res.candidates.size} links -> ${res.candidates.firstOrNull()?.streamUrl?.take(100)}")
                            }
                            val preferArabicSources = settingsRepository.settings.value.subtitleLanguage.equals("Arabic", ignoreCase = true) ||
                                disc?.category in setOf(
                                    DiscoveryCategory.ARABIC,
                                    DiscoveryCategory.TURKISH,
                                    DiscoveryCategory.INDIAN,
                                    DiscoveryCategory.KOREAN_DRAMA,
                                )
                            val merged = com.globeiptv.core.model.StreamSourceRanker.rankCandidates(
                                candidates = curState.streamCandidates + res.candidates,
                                preferArabic = preferArabicSources,
                            )
                            _uiState.value = curState.copy(streamCandidates = merged)
                        }
                        is ProviderResult.Blocked -> {
                            runCatching { android.util.Log.w("GlobeScraper", "BLOCKED ${res.providerId}: ${res.reason}") }
                            _uiState.value = curState.copy(
                                providerStatusNotes = (curState.providerStatusNotes + "${res.providerId}: Blocked (${res.reason})").distinct(),
                            )
                        }
                        is ProviderResult.Error -> {
                            runCatching { android.util.Log.w("GlobeScraper", "ERROR ${res.providerId}: ${res.message}") }
                            _uiState.value = curState.copy(
                                providerStatusNotes = (curState.providerStatusNotes + "${res.providerId}: ${res.message}").distinct(),
                            )
                        }
                        is ProviderResult.Empty -> {
                            runCatching { android.util.Log.d("GlobeScraper", "EMPTY ${res.providerId}") }
                            _uiState.value = curState.copy(
                                providerStatusNotes = (curState.providerStatusNotes + "${res.providerId}: No match").distinct(),
                            )
                        }
                    }
                }
            } finally {
                if (scraperGeneration == myGen) {
                    val cur = _uiState.value
                    runCatching { android.util.Log.i("GlobeScraper", "DONE totalCandidates=${cur.streamCandidates.size}") }
                    if (cur.streamCandidates.none { !it.isDirectM3u }) {
                        lastResolvedScraperKey = null
                    }
                    _uiState.value = cur.copy(isResolvingScrapers = false)
                }
            }
        }
    }
}
