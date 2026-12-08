package com.keyif.tv.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamProviderRegistry
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.LinkResolutionResult
import com.keyif.tv.cloudstream.ProviderSearchEvent
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ProviderSearchStatus
import com.keyif.tv.cloudstream.TmdbSearchContext
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.EmbedPlayerSource
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlaybackSessionStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProviderRowUiState(
    val providerId: String,
    val providerName: String,
    val providerLang: String,
    val status: ProviderSearchStatus = ProviderSearchStatus.PENDING,
    val results: List<ProviderSearchResult> = emptyList(),
    val isAmbiguous: Boolean = false,
    val errorMessage: String? = null,
    val latencyMs: Long = 0L
)

sealed interface LinkResolutionUiState {
    data object Idle : LinkResolutionUiState
    data class Resolving(val candidate: ProviderSearchResult) : LinkResolutionUiState
    data class Loaded(
        val candidate: ProviderSearchResult,
        val result: LinkResolutionResult
    ) : LinkResolutionUiState

    data class Error(
        val candidate: ProviderSearchResult,
        val message: String
    ) : LinkResolutionUiState
}

data class SourceSelectionUiState(
    val mediaId: Int,
    val mediaType: MediaType,
    val season: Int,
    val episode: Int,
    val mediaTitle: String = "",
    val tmdbContext: TmdbSearchContext? = null,
    val isSearchingProviders: Boolean = false,
    val hasActiveProviders: Boolean = false,
    val providerRows: List<ProviderRowUiState> = emptyList(),
    val linkResolution: LinkResolutionUiState = LinkResolutionUiState.Idle,
    val builtInSources: List<EmbedPlayerSource> = emptyList()
)

class SourceSelectionViewModel(
    private val mediaId: Int,
    private val mediaType: MediaType,
    private val season: Int,
    private val episode: Int,
    private val repository: KeyifTvRepository,
    private val searchCoordinator: CloudStreamSearchCoordinator,
    private val linkResolver: CloudStreamLinkResolver,
    private val playbackSessionStore: PlaybackSessionStore,
    private val pluginManager: CloudStreamPluginManager? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SourceSelectionUiState(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            builtInSources = loadBuiltInEmbeds()
        )
    )
    val uiState: StateFlow<SourceSelectionUiState> = _uiState.asStateFlow()

    private var activeSearchId: String = ""
    private var searchJob: Job? = null
    private var resolveJob: Job? = null

    init {
        startProviderSearch()
    }

    private fun loadBuiltInEmbeds(): List<EmbedPlayerSource> {
        return if (mediaType == MediaType.TV) {
            EmbedPlayerCatalog.getTvShowPlayers(
                id = mediaId,
                season = season.coerceAtLeast(1),
                episode = episode.coerceAtLeast(1)
            )
        } else {
            EmbedPlayerCatalog.getMoviePlayers(id = mediaId)
        }
    }

    fun startProviderSearch() {
        searchJob?.cancel()
        resolveJob?.cancel()
        val searchId = UUID.randomUUID().toString()
        activeSearchId = searchId

        searchJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSearchingProviders = pluginManager != null && !pluginManager.isInitialized(),
                linkResolution = LinkResolutionUiState.Idle
            )
            if (pluginManager != null && !pluginManager.isInitialized()) {
                withContext(Dispatchers.IO) {
                    runCatching { pluginManager.ensureInitialized() }
                }
            }

            val activeApis = CloudStreamProviderRegistry.allApis()
            val initialRows = activeApis.map { api ->
                ProviderRowUiState(
                    providerId = api.name,
                    providerName = api.name,
                    providerLang = api.lang,
                    status = ProviderSearchStatus.PENDING
                )
            }
            _uiState.value = _uiState.value.copy(
                hasActiveProviders = activeApis.isNotEmpty(),
                isSearchingProviders = activeApis.isNotEmpty(),
                providerRows = initialRows,
                linkResolution = LinkResolutionUiState.Idle
            )

            val context = repository.buildTmdbSearchContext(
                mediaId = mediaId,
                mediaType = mediaType,
                season = season,
                episode = episode
            ) ?: TmdbSearchContext(
                tmdbId = mediaId,
                mediaTypeRaw = mediaType.apiValue,
                title = "TMDB #$mediaId",
                originalTitle = "",
                releaseYear = 0,
                season = season,
                episode = episode
            )

            _uiState.value = _uiState.value.copy(
                mediaTitle = context.title,
                tmdbContext = context
            )

            if (activeApis.isEmpty()) {
                _uiState.value = _uiState.value.copy(isSearchingProviders = false)
                return@launch
            }

            searchCoordinator.searchProgressively(searchId, context).collect { event ->
                if (event.searchId != activeSearchId) return@collect
                applySearchEvent(event)
            }

            if (searchId == activeSearchId) {
                _uiState.value = _uiState.value.copy(isSearchingProviders = false)
            }
        }
    }

    fun retryProvider(providerName: String) {
        val context = _uiState.value.tmdbContext ?: return
        val searchId = activeSearchId.ifBlank { UUID.randomUUID().toString() }
        activeSearchId = searchId

        viewModelScope.launch {
            searchCoordinator.retrySingleProvider(searchId, providerName, context).collect { event ->
                if (event.searchId != activeSearchId) return@collect
                applySearchEvent(event)
            }
        }
    }

    fun selectCandidate(candidate: ProviderSearchResult) {
        resolveJob?.cancel()
        _uiState.value = _uiState.value.copy(linkResolution = LinkResolutionUiState.Resolving(candidate))
        resolveJob = viewModelScope.launch {
            val outcome = linkResolver.resolveLinks(candidate)
            _uiState.value = _uiState.value.copy(
                linkResolution = outcome.fold(
                    onSuccess = { res -> LinkResolutionUiState.Loaded(candidate, res) },
                    onFailure = { err ->
                        LinkResolutionUiState.Error(
                            candidate = candidate,
                            message = err.message ?: "Bağlantı çözümlenemedi"
                        )
                    }
                )
            )
        }
    }

    fun dismissResolvedLinks() {
        resolveJob?.cancel()
        _uiState.value = _uiState.value.copy(linkResolution = LinkResolutionUiState.Idle)
    }

    fun createPlaybackSessionForLink(linkIndex: Int): String? {
        val loaded = _uiState.value.linkResolution as? LinkResolutionUiState.Loaded ?: return null
        if (loaded.result.links.isEmpty()) return null
        val candidates = _uiState.value.providerRows
            .flatMap { it.results }
            .distinctBy { it.stableKey }
        val session = playbackSessionStore.createSession(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            providerName = loaded.candidate.providerName,
            loadedTitle = loaded.result.loadedTitle,
            links = loaded.result.links,
            selectedIndex = linkIndex,
            providerCandidates = candidates
        )
        return session.sessionId
    }

    private fun applySearchEvent(event: ProviderSearchEvent) {
        val currentRows = _uiState.value.providerRows.toMutableList()
        val idx = currentRows.indexOfFirst { it.providerId == event.providerId }
        val baseRow = if (idx >= 0) {
            currentRows[idx]
        } else {
            ProviderRowUiState(
                providerId = event.providerId,
                providerName = event.providerName,
                providerLang = ""
            )
        }

        val updatedRow = when (event) {
            is ProviderSearchEvent.Started -> baseRow.copy(
                status = ProviderSearchStatus.SEARCHING,
                errorMessage = null
            )
            is ProviderSearchEvent.ResultFound -> baseRow.copy(
                status = ProviderSearchStatus.MATCHED,
                results = listOf(event.result),
                isAmbiguous = false,
                latencyMs = event.latencyMs,
                errorMessage = null
            )
            is ProviderSearchEvent.MultipleResults -> baseRow.copy(
                status = ProviderSearchStatus.MULTIPLE_RESULTS,
                results = event.results,
                isAmbiguous = event.ambiguous,
                latencyMs = event.latencyMs,
                errorMessage = null
            )
            is ProviderSearchEvent.Empty -> baseRow.copy(
                status = ProviderSearchStatus.EMPTY,
                results = emptyList(),
                isAmbiguous = false,
                latencyMs = event.latencyMs,
                errorMessage = null
            )
            is ProviderSearchEvent.Error -> baseRow.copy(
                status = ProviderSearchStatus.ERROR,
                results = emptyList(),
                isAmbiguous = false,
                latencyMs = event.latencyMs,
                errorMessage = event.errorMessage
            )
            is ProviderSearchEvent.Completed -> baseRow
        }

        if (idx >= 0) {
            currentRows[idx] = updatedRow
        } else {
            currentRows.add(updatedRow)
        }

        _uiState.value = _uiState.value.copy(providerRows = currentRows)
    }

    override fun onCleared() {
        searchJob?.cancel()
        resolveJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val mediaId: Int,
        private val mediaType: MediaType,
        private val season: Int,
        private val episode: Int,
        private val repository: KeyifTvRepository,
        private val searchCoordinator: CloudStreamSearchCoordinator,
        private val linkResolver: CloudStreamLinkResolver,
        private val playbackSessionStore: PlaybackSessionStore,
        private val pluginManager: CloudStreamPluginManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SourceSelectionViewModel(
                mediaId = mediaId,
                mediaType = mediaType,
                season = season,
                episode = episode,
                repository = repository,
                searchCoordinator = searchCoordinator,
                linkResolver = linkResolver,
                playbackSessionStore = playbackSessionStore,
                pluginManager = pluginManager
            ) as T
        }
    }
}
