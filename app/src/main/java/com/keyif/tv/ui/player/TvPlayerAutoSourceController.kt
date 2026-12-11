package com.keyif.tv.ui.player

import android.util.Log
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamProviderRegistry
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.ProviderResultMatcher
import com.keyif.tv.cloudstream.ProviderSearchEvent
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.TmdbSearchContext
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackQualityRange
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.domain.player.ResolvedPlaybackSession
import com.lagradost.cloudstream3.MainAPI
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AutoSourceScanPhase {
    data object Idle : AutoSourceScanPhase

    data class Scanning(
        val totalProviders: Int,
        val matchedCount: Int,
        val resolvingLinks: Boolean,
        val activeProviderName: String? = null,
        val statusHint: String = ""
    ) : AutoSourceScanPhase

    data class Ready(
        val session: ResolvedPlaybackSession,
        val activeLink: ResolvedCloudStreamLink,
        val activeLinkIndex: Int,
        val usedRange: PlaybackQualityRange,
        val fallbackNotice: String? = null,
        val isBackgroundScanActive: Boolean = false
    ) : AutoSourceScanPhase

    data class Failed(
        val title: String = "Uygun kaynak bulunamadı",
        val message: String,
        val qualityFilteredOut: Boolean = false,
        val qualityRangeLabel: String = "",
        val usedRange: PlaybackQualityRange? = null
    ) : AutoSourceScanPhase
}

data class AutoScanRequestKey(
    val mediaId: Int,
    val mediaType: MediaType,
    val season: Int,
    val episode: Int,
    val retryNonce: Int
)

/**
 * Coordinates automatic CloudStream provider discovery, confident candidate ranking,
 * sequential load/loadLinks verification, quality-range filtering, and Media3 error fallback
 * directly inside TvPlayerScreen without persisting transient stream URLs.
 *
 * Once [AUTO_SCAN_EARLY_START_THRESHOLD] confident matches are discovered (or when provider
 * search completes if fewer total matches exist), playback resolution starts immediately while
 * remaining provider searches continue silently in the background to populate Kaynaklar and
 * the automatic fallback pool.
 */
class TvPlayerAutoSourceController(
    private val mediaId: Int,
    private val mediaType: MediaType,
    private val searchCoordinator: CloudStreamSearchCoordinator,
    private val linkResolver: CloudStreamLinkResolver,
    private val playbackSessionStore: PlaybackSessionStore,
    private val pluginManager: CloudStreamPluginManager? = null,
    private val repository: KeyifTvRepository? = null,
    private val compatibleProvidersSupplier: () -> List<MainAPI> = {
        CloudStreamProviderRegistry.allApis().filter {
            ProviderResultMatcher.isProviderCompatible(it, mediaType.apiValue)
        }
    },
    private val qualityRangeSupplier: suspend () -> PlaybackQualityRange = {
        val prefs = repository?.let { runCatching { it.preferencesFlow.first() }.getOrNull() }
        PlaybackQualityFilter.normalizeRange(
            minQuality = prefs?.minPlaybackQuality ?: PlaybackQualityFilter.DEFAULT_MIN_QUALITY,
            maxQuality = prefs?.maxPlaybackQuality ?: PlaybackQualityFilter.DEFAULT_MAX_QUALITY
        )
    },
    private val searchContextBuilder: suspend (season: Int, episode: Int) -> TmdbSearchContext = { season, episode ->
        repository?.buildTmdbSearchContext(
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
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val tag = "TvPlayerAutoSource"

    private val _phase = MutableStateFlow<AutoSourceScanPhase>(AutoSourceScanPhase.Idle)
    val phase: StateFlow<AutoSourceScanPhase> = _phase.asStateFlow()

    private var activeJob: Job? = null
    private var backgroundSearchJob: Job? = null
    private var lastStartedKey: AutoScanRequestKey? = null
    private var activeSessionId: String? = null

    private val candidateLock = Any()
    private val scanProgressVersion = MutableStateFlow(0L)
    private var searchCompleted: Boolean = false
    private var totalCompatibleProviders: Int = 0

    private var currentSeason: Int = 0
    private var currentEpisode: Int = 0
    private var currentRange: PlaybackQualityRange = PlaybackQualityRange(
        PlaybackQualityFilter.DEFAULT_MIN_QUALITY,
        PlaybackQualityFilter.DEFAULT_MAX_QUALITY
    )
    private val collectedCandidates = mutableListOf<ProviderSearchResult>()
    private var allFoundCandidates: List<ProviderSearchResult> = emptyList()
    private var rankedAutoCandidates: List<ProviderSearchResult> = emptyList()
    private val attemptedCandidateKeys = LinkedHashSet<String>()
    private var currentActiveCandidate: ProviderSearchResult? = null
    private var currentCandidateFilteredLinks: List<ResolvedCloudStreamLink> = emptyList()
    private var currentCandidateLinkIndex: Int = -1
    private var sawAnyLinksBeforeQualityFilter: Boolean = false
    private val triedLinkKeys = LinkedHashSet<String>()
    private var fallbackAttemptCount: Int = 0

    fun startIfNeeded(
        scope: CoroutineScope,
        season: Int,
        episode: Int,
        retryNonce: Int
    ) {
        val key = AutoScanRequestKey(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            retryNonce = retryNonce
        )
        if (lastStartedKey == key && _phase.value !is AutoSourceScanPhase.Idle) {
            return
        }
        lastStartedKey = key
        startScanInternal(scope = scope, season = season, episode = episode)
    }

    fun retry(scope: CoroutineScope, season: Int, episode: Int, retryNonce: Int) {
        lastStartedKey = AutoScanRequestKey(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            retryNonce = retryNonce
        )
        startScanInternal(scope = scope, season = season, episode = episode)
    }

    private fun startScanInternal(
        scope: CoroutineScope,
        season: Int,
        episode: Int
    ) {
        cancelAllJobs()
        resetSessionTracking(season = season, episode = episode)

        activeJob = scope.launch {
            try {
                _phase.value = AutoSourceScanPhase.Scanning(
                    totalProviders = 0,
                    matchedCount = 0,
                    resolvingLinks = false
                )

                if (pluginManager != null && !pluginManager.isInitialized()) {
                    withContext(ioDispatcher) {
                        runCatching { pluginManager.ensureInitialized() }
                            .onFailure { Log.w(tag, "Plugin initialization failed during auto-scan: ${it.message}") }
                    }
                }

                val compatibleProviders = compatibleProvidersSupplier()
                if (compatibleProviders.isEmpty()) {
                    synchronized(candidateLock) {
                        searchCompleted = true
                        scanProgressVersion.value += 1
                    }
                    _phase.value = AutoSourceScanPhase.Failed(
                        message = "Etkin ve uyumlu CloudStream sağlayıcısı bulunamadı."
                    )
                    return@launch
                }

                val qualityRange = qualityRangeSupplier()
                currentRange = qualityRange
                val context = searchContextBuilder(season, episode)
                val totalProviders = compatibleProviders.size
                totalCompatibleProviders = totalProviders

                _phase.value = AutoSourceScanPhase.Scanning(
                    totalProviders = totalProviders,
                    matchedCount = 0,
                    resolvingLinks = false
                )

                val searchId = UUID.randomUUID().toString()
                backgroundSearchJob = scope.launch {
                    try {
                        searchCoordinator.searchProgressively(searchId, context).collect { event ->
                            when (event) {
                                is ProviderSearchEvent.ResultFound -> {
                                    onBackgroundCandidatesDiscovered(
                                        newResults = listOf(event.result),
                                        totalProviders = totalProviders
                                    )
                                }
                                is ProviderSearchEvent.MultipleResults -> {
                                    onBackgroundCandidatesDiscovered(
                                        newResults = event.results,
                                        totalProviders = totalProviders
                                    )
                                }
                                is ProviderSearchEvent.Error -> {
                                    Log.w(tag, "Provider search error (${event.providerName}): ${event.errorMessage}")
                                }
                                else -> Unit
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.w(tag, "Background provider scan error: ${t.message}")
                    } finally {
                        synchronized(candidateLock) {
                            searchCompleted = true
                            scanProgressVersion.value += 1
                            val currentPhase = _phase.value
                            if (currentPhase is AutoSourceScanPhase.Ready) {
                                val updatedSession = activeSessionId?.let { id ->
                                    playbackSessionStore.updateSessionCandidates(id, allFoundCandidates)
                                } ?: currentPhase.session.copy(providerCandidates = allFoundCandidates)
                                _phase.value = currentPhase.copy(
                                    session = updatedSession,
                                    fallbackNotice = null,
                                    isBackgroundScanActive = false
                                )
                            }
                        }
                    }
                }

                // Wait until we hit the early-start threshold of confident matches OR search finishes.
                while (true) {
                    val (confidentCount, done, version) = synchronized(candidateLock) {
                        Triple(rankedAutoCandidates.size, searchCompleted, scanProgressVersion.value)
                    }
                    if (confidentCount >= AUTO_SCAN_EARLY_START_THRESHOLD || done) {
                        break
                    }
                    awaitNextScanProgress(version)
                }

                // Resolve candidates sequentially; if early candidates fail while background search
                // is still running, wait for newly discovered confident candidates before failing.
                while (true) {
                    val attemptVersion = synchronized(candidateLock) { scanProgressVersion.value }
                    val found = resolveNextWorkingCandidate(
                        totalProviders = totalProviders,
                        qualityRange = qualityRange,
                        fallbackNotice = null
                    )
                    if (found) {
                        break
                    }

                    val done = synchronized(candidateLock) { searchCompleted }
                    if (done) {
                        val (anyConfident, totalFoundCount) = synchronized(candidateLock) {
                            rankedAutoCandidates.isNotEmpty() to allFoundCandidates.size
                        }
                        if (!anyConfident) {
                            val msg = if (totalFoundCount > 0) {
                                "Otomatik oynatma için yeterince güvenilir eşleşme bulunamadı ($totalFoundCount belirsiz sonuç manuel seçimde görüntülenebilir)."
                            } else {
                                "Bu içerik için uygun CloudStream kaynağı bulunamadı."
                            }
                            _phase.value = AutoSourceScanPhase.Failed(
                                message = msg,
                                usedRange = qualityRange
                            )
                        } else {
                            emitExhaustedFailure(
                                qualityRange = qualityRange,
                                lastPlaybackError = null
                            )
                        }
                        break
                    }
                    awaitNextScanProgress(attemptVersion)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(tag, "Auto-scan failed unexpectedly", t)
                _phase.value = AutoSourceScanPhase.Failed(
                    message = t.message?.takeIf { it.isNotBlank() } ?: "Kaynak taraması sırasında hata oluştu.",
                    usedRange = currentRange
                )
            }
        }
    }

    private fun onBackgroundCandidatesDiscovered(
        newResults: List<ProviderSearchResult>,
        totalProviders: Int
    ) {
        if (newResults.isEmpty()) return
        synchronized(candidateLock) {
            collectedCandidates.addAll(newResults)
            allFoundCandidates = collectedCandidates.distinctBy { it.stableKey }
            rankedAutoCandidates = PlaybackQualityFilter.rankAutoPlayCandidates(allFoundCandidates)
            val confidentCount = rankedAutoCandidates.size
            scanProgressVersion.value += 1

            when (val currentPhase = _phase.value) {
                is AutoSourceScanPhase.Scanning -> {
                    _phase.value = currentPhase.copy(
                        totalProviders = totalProviders,
                        matchedCount = confidentCount
                    )
                }
                is AutoSourceScanPhase.Ready -> {
                    val updatedSession = activeSessionId?.let { id ->
                        playbackSessionStore.updateSessionCandidates(id, allFoundCandidates)
                    } ?: currentPhase.session.copy(providerCandidates = allFoundCandidates)
                    _phase.value = currentPhase.copy(
                        session = updatedSession,
                        fallbackNotice = null,
                        isBackgroundScanActive = !searchCompleted
                    )
                }
                else -> Unit
            }
        }
    }

    private suspend fun awaitNextScanProgress(knownVersion: Long) {
        scanProgressVersion.first { version ->
            version > knownVersion || synchronized(candidateLock) { searchCompleted }
        }
    }

    /**
     * Handles a Media3 playback error for an automatically selected link.
     * Returns true if fallback handling was initiated, false if caller should handle normally.
     */
    fun handlePlaybackFailure(
        scope: CoroutineScope,
        errorMessage: String
    ): Boolean {
        if (_phase.value !is AutoSourceScanPhase.Ready) return false
        if (fallbackAttemptCount >= MAX_AUTO_FALLBACK_ATTEMPTS) {
            emitExhaustedFailure(currentRange, errorMessage)
            return true
        }
        fallbackAttemptCount += 1

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                // 1. Try next untried quality-filtered link from the current provider first.
                val remainingLinks = currentCandidateFilteredLinks
                    .withIndex()
                    .drop((currentCandidateLinkIndex + 1).coerceAtLeast(0))
                    .firstOrNull { (_, link) -> linkKey(link) !in triedLinkKeys }

                if (remainingLinks != null) {
                    val nextIdx = remainingLinks.index
                    val nextLink = remainingLinks.value
                    currentCandidateLinkIndex = nextIdx
                    triedLinkKeys.add(linkKey(nextLink))

                    synchronized(candidateLock) {
                        val sessionId = activeSessionId
                        val updatedSession = if (!sessionId.isNullOrBlank()) {
                            playbackSessionStore.updateSessionCandidates(sessionId, allFoundCandidates)
                            playbackSessionStore.updateActiveLinkIndex(sessionId, nextIdx)
                        } else {
                            null
                        }
                        val currentCandidate = currentActiveCandidate
                        val session = updatedSession ?: createOrReplaceSessionLocked(
                            providerName = currentCandidate?.providerName ?: nextLink.providerName,
                            loadedTitle = nextLink.label.ifBlank { currentCandidate?.title.orEmpty() },
                            links = currentCandidateFilteredLinks,
                            selectedIndex = nextIdx
                        )
                        _phase.value = AutoSourceScanPhase.Ready(
                            session = session,
                            activeLink = nextLink,
                            activeLinkIndex = nextIdx,
                            usedRange = currentRange,
                            fallbackNotice = "${nextLink.providerName} · sıradaki ${nextLink.qualityLabel} bağlantı deneniyor",
                            isBackgroundScanActive = !searchCompleted
                        )
                    }
                    return@launch
                }

                // 2. Move sequentially to the next ranked non-ambiguous provider candidate,
                // waiting if background provider scan is still discovering additional candidates.
                while (true) {
                    val attemptVersion = synchronized(candidateLock) { scanProgressVersion.value }
                    val providerCount = synchronized(candidateLock) {
                        totalCompatibleProviders.coerceAtLeast(rankedAutoCandidates.size)
                    }
                    val foundNextProvider = resolveNextWorkingCandidate(
                        totalProviders = providerCount,
                        qualityRange = currentRange,
                        fallbackNotice = "Önceki kaynak başarısız oldu, sıradaki sağlayıcıya geçildi"
                    )
                    if (foundNextProvider) {
                        break
                    }
                    val done = synchronized(candidateLock) { searchCompleted }
                    if (done) {
                        emitExhaustedFailure(
                            qualityRange = currentRange,
                            lastPlaybackError = errorMessage
                        )
                        break
                    }
                    awaitNextScanProgress(attemptVersion)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(tag, "Auto-fallback failed", t)
                emitExhaustedFailure(
                    qualityRange = currentRange,
                    lastPlaybackError = errorMessage
                )
            }
        }
        return true
    }

    fun cancel() {
        cancelAllJobs()
    }

    fun disableForManualOverride() {
        cancelAllJobs()
        _phase.value = AutoSourceScanPhase.Idle
    }

    fun cleanupSession() {
        cancelAllJobs()
        activeSessionId?.let { id ->
            playbackSessionStore.removeSession(id)
        }
        activeSessionId = null
    }

    private fun cancelAllJobs() {
        activeJob?.cancel()
        activeJob = null
        backgroundSearchJob?.cancel()
        backgroundSearchJob = null
    }

    private suspend fun resolveNextWorkingCandidate(
        totalProviders: Int,
        qualityRange: PlaybackQualityRange,
        fallbackNotice: String?
    ): Boolean {
        while (true) {
            val (candidate, matchedCount) = synchronized(candidateLock) {
                val next = rankedAutoCandidates.firstOrNull { it.stableKey !in attemptedCandidateKeys }
                if (next != null) {
                    attemptedCandidateKeys.add(next.stableKey)
                }
                next to rankedAutoCandidates.size
            }
            if (candidate == null) {
                return false
            }

            _phase.value = AutoSourceScanPhase.Scanning(
                totalProviders = totalProviders,
                matchedCount = matchedCount,
                resolvingLinks = true,
                activeProviderName = candidate.providerName,
                statusHint = fallbackNotice.orEmpty()
            )

            val targetCandidate = if (mediaType == MediaType.TV && currentSeason > 0 && currentEpisode > 0) {
                candidate.copy(season = currentSeason, episode = currentEpisode)
            } else {
                candidate
            }

            val outcome = linkResolver.resolveLinks(targetCandidate)
            val resolved = outcome.getOrElse { err ->
                Log.w(
                    tag,
                    "Candidate resolution skipped: provider=${candidate.providerName}, reason=${err.message}"
                )
                null
            } ?: continue

            if (resolved.links.isEmpty()) {
                Log.d(tag, "Candidate produced no links: provider=${candidate.providerName}")
                continue
            }

            sawAnyLinksBeforeQualityFilter = true
            val matchingLinks = PlaybackQualityFilter.filterAndRankAutoLinks(
                links = resolved.links,
                minQuality = qualityRange.minQuality,
                maxQuality = qualityRange.maxQuality
            ).filter { linkKey(it) !in triedLinkKeys }

            if (matchingLinks.isEmpty()) {
                Log.d(
                    tag,
                    "Candidate links did not match quality range ${qualityRange.formattedRange}: provider=${candidate.providerName}"
                )
                continue
            }

            val chosenLink = matchingLinks.first()
            currentActiveCandidate = candidate
            currentCandidateFilteredLinks = matchingLinks
            currentCandidateLinkIndex = 0
            triedLinkKeys.add(linkKey(chosenLink))

            synchronized(candidateLock) {
                val session = createOrReplaceSessionLocked(
                    providerName = resolved.providerName,
                    loadedTitle = resolved.loadedTitle,
                    links = matchingLinks,
                    selectedIndex = 0
                )
                _phase.value = AutoSourceScanPhase.Ready(
                    session = session,
                    activeLink = chosenLink,
                    activeLinkIndex = 0,
                    usedRange = qualityRange,
                    fallbackNotice = fallbackNotice,
                    isBackgroundScanActive = !searchCompleted
                )
            }
            return true
        }
    }

    private fun createOrReplaceSessionLocked(
        providerName: String,
        loadedTitle: String,
        links: List<ResolvedCloudStreamLink>,
        selectedIndex: Int
    ): ResolvedPlaybackSession {
        val candidatesSnapshot = allFoundCandidates.toList()
        val existingId = activeSessionId
        if (!existingId.isNullOrBlank()) {
            val updated = playbackSessionStore.updateSessionLinks(
                sessionId = existingId,
                providerName = providerName,
                loadedTitle = loadedTitle,
                links = links,
                selectedIndex = selectedIndex,
                providerCandidates = candidatesSnapshot
            )
            if (updated != null) return updated
        }
        val created = playbackSessionStore.createSession(
            mediaId = mediaId,
            mediaType = mediaType,
            season = currentSeason,
            episode = currentEpisode,
            providerName = providerName,
            loadedTitle = loadedTitle,
            links = links,
            selectedIndex = selectedIndex,
            providerCandidates = candidatesSnapshot
        )
        activeSessionId = created.sessionId
        return created
    }

    private fun emitExhaustedFailure(
        qualityRange: PlaybackQualityRange,
        lastPlaybackError: String?
    ) {
        val (message, filteredOut) = if (!lastPlaybackError.isNullOrBlank()) {
            "Denenen uygun kaynaklarda oynatma başlatılamadı ($lastPlaybackError)." to false
        } else if (sawAnyLinksBeforeQualityFilter) {
            "Tercih ettiğiniz ${qualityRange.formattedRange} aralığında oynatılabilir kaynak bulunamadı." to true
        } else {
            "Bulunan eşleşmelerden oynatılabilir kaynak bağlantısı alınamadı." to false
        }
        _phase.value = AutoSourceScanPhase.Failed(
            title = "Uygun kaynak bulunamadı",
            message = message,
            qualityFilteredOut = filteredOut,
            qualityRangeLabel = qualityRange.formattedRange,
            usedRange = qualityRange
        )
    }

    private fun resetSessionTracking(season: Int, episode: Int) {
        currentSeason = season
        currentEpisode = episode
        synchronized(candidateLock) {
            searchCompleted = false
            totalCompatibleProviders = 0
            scanProgressVersion.value = 0L
            collectedCandidates.clear()
            allFoundCandidates = emptyList()
            rankedAutoCandidates = emptyList()
            attemptedCandidateKeys.clear()
        }
        currentActiveCandidate = null
        currentCandidateFilteredLinks = emptyList()
        currentCandidateLinkIndex = -1
        sawAnyLinksBeforeQualityFilter = false
        triedLinkKeys.clear()
        fallbackAttemptCount = 0
    }

    private fun linkKey(link: ResolvedCloudStreamLink): String =
        "${link.providerId}|${link.url.trim()}"

    companion object {
        const val MAX_AUTO_FALLBACK_ATTEMPTS = 12
        const val AUTO_SCAN_EARLY_START_THRESHOLD = 10
    }
}
