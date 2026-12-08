package com.keyif.tv.data.repository

import android.content.Context
import com.keyif.tv.data.local.EpisodeHistoryEntity
import com.keyif.tv.data.local.FavoritePersonEntity
import com.keyif.tv.data.local.FeedbackEntity
import com.keyif.tv.data.local.ImageCacheManager
import com.keyif.tv.data.local.KeyifTvDao
import com.keyif.tv.data.local.MediaEntity
import com.keyif.tv.data.local.MediaPersonCreditEntity
import com.keyif.tv.data.local.MediaWithCreditsRelation
import com.keyif.tv.data.local.PersonEntity
import com.keyif.tv.data.local.TmdbResponseCacheEntity
import com.keyif.tv.data.local.UserInteractionEntity
import com.keyif.tv.data.local.UserPreferencesRepository
import com.keyif.tv.cloudstream.TmdbSearchContext
import com.keyif.tv.data.remote.KeyifTvAiClient
import com.keyif.tv.data.remote.RottenTomatoesClient
import com.keyif.tv.data.remote.TmdbReviewEntry
import com.keyif.tv.data.remote.TmdbTvClient
import com.keyif.tv.domain.model.AffinityRecommendation
import com.keyif.tv.domain.model.AiReviewSummary
import com.keyif.tv.domain.model.AppCacheStats
import com.keyif.tv.domain.model.BuiltUserProfile
import com.keyif.tv.domain.model.CinephilePersona
import com.keyif.tv.domain.model.DiscoverEvaluationResult
import com.keyif.tv.domain.model.DiscoverFilterState
import com.keyif.tv.domain.model.DiscoverPagedResult
import com.keyif.tv.domain.model.DiscoverSortOption
import com.keyif.tv.domain.model.DiscoveryMode
import com.keyif.tv.domain.model.EpisodeWatchHistory
import com.keyif.tv.domain.model.FavoritePerson
import com.keyif.tv.domain.model.FeedbackAction
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.GenreEntry
import com.keyif.tv.domain.model.HomeRailsBundle
import com.keyif.tv.domain.model.LocalDatabaseStats
import com.keyif.tv.domain.model.MatchedCreditReason
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.MovieCalendarEntry
import com.keyif.tv.domain.model.PeopleFilterMode
import com.keyif.tv.domain.model.PersonCreditWork
import com.keyif.tv.domain.model.PersonFullDetail
import com.keyif.tv.domain.model.PersonItem
import com.keyif.tv.domain.model.RecommendationPreset
import com.keyif.tv.domain.model.RottenTomatoesScores
import com.keyif.tv.domain.model.TmdbAccountSession
import com.keyif.tv.domain.model.TmdbAccountSyncSummary
import com.keyif.tv.domain.model.TmdbDataCacheStats
import com.keyif.tv.domain.model.TvCalendarEntry
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.UserMediaInteraction
import com.keyif.tv.domain.model.UserPreferences
import com.keyif.tv.domain.recommendation.CandidateScorer
import com.keyif.tv.domain.recommendation.DiscoverRanker
import com.keyif.tv.domain.recommendation.TasteProfiler
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal class InFlightRequestCoalescer(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineContext = Dispatchers.IO
) {
    private class Entry(
        val deferred: Deferred<Any?>,
        var waiters: Int = 0
    )

    private val lock = Any()
    private val entries = HashMap<String, Entry>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> getOrLaunch(
        key: String,
        block: suspend () -> T
    ): T {
        val entry = synchronized(lock) {
            val existing = entries[key]
            if (existing != null && !existing.deferred.isCancelled) {
                existing.waiters += 1
                existing
            } else {
                val created = scope.async(dispatcher, start = CoroutineStart.LAZY) {
                    block()
                }
                val newEntry = Entry(deferred = created, waiters = 1)
                entries[key] = newEntry
                created.invokeOnCompletion {
                    synchronized(lock) {
                        if (entries[key] === newEntry) {
                            entries.remove(key)
                        }
                    }
                }
                newEntry
            }
        }

        return try {
            entry.deferred.await() as T
        } finally {
            val shouldCancelDeferred = synchronized(lock) {
                entry.waiters = (entry.waiters - 1).coerceAtLeast(0)
                if (entry.waiters == 0) {
                    if (entries[key] === entry) {
                        entries.remove(key)
                    }
                    !entry.deferred.isCompleted
                } else {
                    false
                }
            }
            if (shouldCancelDeferred) {
                entry.deferred.cancel()
            }
        }
    }
}

data class ContinueWatchingEntry(
    val media: MediaItem,
    val progressRatio: Float,
    val positionMs: Long,
    val durationMs: Long,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val updatedAtMs: Long = 0L
)

data class KeyifTvEngineSnapshot(
    val isReady: Boolean = false,
    val catalog: List<MediaWithCredits> = emptyList(),
    val allPeople: List<PersonItem> = emptyList(),
    val interactions: List<UserMediaInteraction> = emptyList(),
    val episodeHistories: List<EpisodeWatchHistory> = emptyList(),
    val favorites: List<FavoritePerson> = emptyList(),
    val feedbackMap: Map<String, FeedbackAction> = emptyMap(),
    val preferences: UserPreferences = UserPreferences(),
    val profile: BuiltUserProfile? = null,
    val personMediaIndex: Map<String, List<MatchedCreditReason>> = emptyMap(),
    val recommendations: List<AffinityRecommendation> = emptyList()
) {
    val interactionsByKey: Map<String, UserMediaInteraction> by lazy {
        interactions.associateBy { it.mediaKey }
    }
    val favoritePersonIds: Set<Int> by lazy {
        favorites.map { it.personId }.toSet()
    }
    val continueWatching: List<ContinueWatchingEntry> by lazy {
        val catalogMap = catalog.associateBy { it.media.mediaKey }
        val fromEpisodes = episodeHistories
            .filter { !it.completed && (it.progressRatio > 0.01f || it.positionMs >= 15_000L) }
            .sortedByDescending { it.updatedAtMs }
            .distinctBy { it.mediaKey }
            .map { ep ->
                val media = catalogMap[ep.mediaKey]?.media ?: MediaItem(
                    id = ep.mediaId,
                    mediaType = ep.mediaType,
                    title = ep.title,
                    originalTitle = ep.title,
                    overview = "",
                    posterPath = ep.posterPath,
                    backdropPath = ep.backdropPath,
                    releaseDate = ep.releaseDate,
                    voteAverage = ep.voteAverage,
                    voteCount = 0,
                    popularity = 0.0,
                    runtimeMinutes = (ep.durationMs / 60_000L).toInt().coerceAtLeast(42),
                    originalLanguage = "",
                    originCountry = "",
                    genreIds = emptyList()
                )
                ContinueWatchingEntry(
                    media = media,
                    progressRatio = ep.progressRatio,
                    positionMs = ep.positionMs,
                    durationMs = ep.durationMs,
                    seasonNumber = ep.seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    updatedAtMs = ep.updatedAtMs
                )
            }
        val episodeKeys = fromEpisodes.map { it.media.mediaKey }.toSet()
        val fromMovies = interactions
            .filter {
                !it.isWatched &&
                    it.progressDurationMs > 0L &&
                    (it.progressPositionMs >= 15_000L || it.progressRatio > 0.01f) &&
                    it.mediaKey !in episodeKeys
            }
            .mapNotNull { inter ->
                catalogMap[inter.mediaKey]?.media?.let {
                    ContinueWatchingEntry(
                        media = it,
                        progressRatio = inter.progressRatio,
                        positionMs = inter.progressPositionMs,
                        durationMs = inter.progressDurationMs,
                        seasonNumber = 0,
                        episodeNumber = 0,
                        updatedAtMs = inter.updatedAtMs
                    )
                }
            }
        (fromEpisodes + fromMovies).sortedByDescending { it.updatedAtMs }
    }
}

class KeyifTvRepository(
    private val dao: KeyifTvDao,
    private val prefsRepo: UserPreferencesRepository,
    private val tmdbClient: TmdbTvClient,
    private val aiClient: KeyifTvAiClient,
    private val rottenTomatoesClient: RottenTomatoesClient,
    private val isOnline: () -> Boolean = { true }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val preferencesFlow: Flow<UserPreferences> = prefsRepo.preferencesFlow

    private data class ScoringPreferencesKey(
        val directorWeight: Int,
        val writerWeight: Int,
        val actorWeight: Int,
        val genreWeight: Int,
        val negativePenaltyWeight: Int,
        val discoveryMode: DiscoveryMode,
        val minVoteAverage: Float,
        val minVoteCount: Int,
        val preferredEra: com.keyif.tv.domain.model.PreferredEra,
        val showAnime: Boolean,
        val hiddenGenreIds: Set<Int>
    )

    private data class ScoringInputs(
        val catalogRel: List<MediaWithCreditsRelation>,
        val interactionsRel: List<UserInteractionEntity>,
        val favoritesRel: List<FavoritePersonEntity>,
        val feedbackRel: List<FeedbackEntity>,
        val scoringPrefs: ScoringPreferencesKey,
        val fullPreferencesForScoring: UserPreferences
    )

    private data class ComputedScoringBundle(
        val catalog: List<MediaWithCredits>,
        val interactions: List<UserMediaInteraction>,
        val favorites: List<FavoritePerson>,
        val feedbackMap: Map<String, FeedbackAction>,
        val profile: BuiltUserProfile,
        val personMediaIndex: Map<String, List<MatchedCreditReason>>,
        val recommendations: List<AffinityRecommendation>
    )

    private data class AuxiliaryEngineBundle(
        val allPeopleRel: List<PersonEntity>,
        val episodeHistoriesRel: List<EpisodeHistoryEntity>,
        val preferences: UserPreferences
    )

    private val scoringPrefsFlow: Flow<Pair<ScoringPreferencesKey, UserPreferences>> =
        prefsRepo.preferencesFlow
            .map { prefs ->
                ScoringPreferencesKey(
                    directorWeight = prefs.directorWeight,
                    writerWeight = prefs.writerWeight,
                    actorWeight = prefs.actorWeight,
                    genreWeight = prefs.genreWeight,
                    negativePenaltyWeight = prefs.negativePenaltyWeight,
                    discoveryMode = prefs.discoveryMode,
                    minVoteAverage = prefs.minVoteAverage,
                    minVoteCount = prefs.minVoteCount,
                    preferredEra = prefs.preferredEra,
                    showAnime = prefs.showAnime,
                    hiddenGenreIds = prefs.hiddenGenreIds
                ) to prefs
            }
            .distinctUntilChanged { old, new -> old.first == new.first }

    @OptIn(FlowPreview::class)
    private val computedScoringFlow: Flow<ComputedScoringBundle> = combine(
        dao.observeAllMediaWithCredits(),
        dao.observeAllInteractions(),
        dao.observeFavoritePeople(),
        dao.observeAllFeedback(),
        scoringPrefsFlow
    ) { catalogRel, interactionsRel, favoritesRel, feedbackRel, prefsPair ->
        ScoringInputs(
            catalogRel = catalogRel,
            interactionsRel = interactionsRel,
            favoritesRel = favoritesRel,
            feedbackRel = feedbackRel,
            scoringPrefs = prefsPair.first,
            fullPreferencesForScoring = prefsPair.second
        )
    }
        .debounce(120)
        .map { inputs ->
            val catalog = inputs.catalogRel.map { it.toDomain() }
            val interactions = inputs.interactionsRel.map { it.toDomain() }
            val favorites = inputs.favoritesRel.map { it.toDomain() }
            val feedbackMap = inputs.feedbackRel.associate { it.mediaKey to it.toAction() }
            val preferences = inputs.fullPreferencesForScoring

            val profile = TasteProfiler.buildUserProfile(
                catalog = catalog,
                interactions = interactions,
                favorites = favorites,
                preferences = preferences
            )
            val personMediaIndex = DiscoverRanker.buildPersonMediaIndex(catalog, profile)
            val excludedKeys = interactions
                .filter { it.isWatched || it.inWatchlist }
                .map { it.mediaKey }
                .toSet()

            val recommendations = CandidateScorer.scoreAndRankCandidates(
                catalog = catalog,
                profile = profile,
                preferences = preferences,
                excludedKeys = excludedKeys,
                feedbackMap = feedbackMap
            )

            ComputedScoringBundle(
                catalog = catalog,
                interactions = interactions,
                favorites = favorites,
                feedbackMap = feedbackMap,
                profile = profile,
                personMediaIndex = personMediaIndex,
                recommendations = recommendations
            )
        }

    @OptIn(FlowPreview::class)
    private val auxiliaryBundleFlow: Flow<AuxiliaryEngineBundle> = combine(
        dao.observeAllPeople(),
        dao.observeAllEpisodeHistories(),
        prefsRepo.preferencesFlow
    ) { peopleRel, episodeHistoriesRel, preferences ->
        AuxiliaryEngineBundle(peopleRel, episodeHistoriesRel, preferences)
    }.debounce(80)

    private val baseEngineSnapshotFlow = combine(
        computedScoringFlow,
        auxiliaryBundleFlow
    ) { scored, aux ->
        val allPeople = aux.allPeopleRel.map { it.toDomain() }
        val episodeHistories = aux.episodeHistoriesRel.map { it.toDomain() }
        KeyifTvEngineSnapshot(
            isReady = true,
            catalog = scored.catalog,
            allPeople = allPeople,
            interactions = scored.interactions,
            episodeHistories = episodeHistories,
            favorites = scored.favorites,
            feedbackMap = scored.feedbackMap,
            preferences = aux.preferences,
            profile = scored.profile,
            personMediaIndex = scored.personMediaIndex,
            recommendations = scored.recommendations
        )
    }

    val engineSnapshot: StateFlow<KeyifTvEngineSnapshot> = baseEngineSnapshotFlow.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = KeyifTvEngineSnapshot()
    )

    suspend fun resetLocalDatabase() = withContext(Dispatchers.IO) {
        dao.clearAllInteractions()
        dao.clearAllEpisodeHistories()
        dao.clearAllFavorites()
        dao.clearAllFeedback()
    }

    suspend fun syncWithTmdbIfConfigured(): Result<Int> = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext Result.failure(IllegalStateException("İnternet bağlantısı yok"))
        }
        val prefs = prefsRepo.preferencesFlow.first()
        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("TMDB API anahtarı tanımlı değil"))
        }
        runCatchingCancellable {
            val (mediaWithCredits, people) = tmdbClient.fetchPopularCatalogWithCredits(apiKey)
            cacheMediaWithCredits(mediaWithCredits, people)
            mediaWithCredits.size
        }
    }

    private suspend fun cacheMediaWithCredits(
        mediaWithCredits: List<MediaWithCredits>,
        people: List<PersonItem>
    ) {
        if (people.isNotEmpty()) {
            dao.insertPeople(people.map { PersonEntity.fromDomain(it) })
        }
        if (mediaWithCredits.isNotEmpty()) {
            val now = System.currentTimeMillis()
            dao.insertMediaItems(mediaWithCredits.map { MediaEntity.fromDomain(it.media, now) })
            val creditsToInsert = mediaWithCredits.flatMap { m ->
                m.credits.map { MediaPersonCreditEntity.fromDomain(it) }
            }
            if (creditsToInsert.isNotEmpty()) {
                dao.insertCredits(creditsToInsert)
            }
        }
    }

    private companion object {
        const val TTL_24_HOURS_MS = 24L * 60L * 60L * 1000L
        const val TTL_6_HOURS_MS = 6L * 60L * 60L * 1000L
        const val TTL_2_HOURS_MS = 2L * 60L * 60L * 1000L
        const val PRUNE_INTERVAL_MS = 10L * 60L * 1000L
        const val MAX_CACHED_RESPONSES = 320
        const val KEEP_CACHED_RESPONSES = 240
        const val MAX_CACHE_BYTES = 20L * 1024L * 1024L
        const val MAX_UNPINNED_CATALOG_MEDIA = 350

        const val CAT_DETAIL = "detail"
        const val CAT_SEASON = "season"
        const val CAT_PERSON = "person"
        const val CAT_HOME_RAILS = "home_rails"
        const val CAT_CALENDAR = "calendar"
        const val CAT_CREDIT_RECS = "credit_recs"
        const val CAT_REVIEWS = "reviews"
        const val CAT_SEARCH = "search"
        const val CAT_DISCOVER = "discover"
        const val CAT_GENRES = "genres"
        const val CAT_EXTERNAL_IDS = "external_ids"
    }

    private data class CachedHomeRailsEntry(
        val bundle: HomeRailsBundle,
        val expiresAtMs: Long
    )

    @Serializable
    private data class CachedCalendarPayload(
        val tv: List<TvCalendarEntry>,
        val movies: List<MovieCalendarEntry>
    )

    @Serializable
    private data class CachedSearchPayload(
        val media: List<MediaItem>,
        val people: List<PersonItem>
    )

    @Serializable
    private data class CachedDiscoverPayload(
        val items: List<MediaWithCredits>
    )

    private val cacheJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private data class CachedDiscoverEvalEntry(
        val catalogRef: List<MediaWithCredits>,
        val interactionsRef: List<UserMediaInteraction>,
        val profileRef: BuiltUserProfile,
        val personIndexRef: Map<String, List<MatchedCreditReason>>,
        val minAffinityPercent: Int,
        val showAnime: Boolean,
        val hiddenGenreIds: Set<Int>,
        val filter: DiscoverFilterState,
        val result: DiscoverEvaluationResult
    )

    private val homeRailsCache = ConcurrentHashMap<MediaType, CachedHomeRailsEntry>()
    private val inFlightCoalescer = InFlightRequestCoalescer(scope = scope, dispatcher = Dispatchers.IO)
    private val lastPrunedAtMs = AtomicLong(0L)
    private val discoverEvalLock = Any()
    private val discoverEvalCache = ArrayDeque<CachedDiscoverEvalEntry>(8)
    private var cachedPersonaKey: String? = null
    private var cachedPersona: CinephilePersona? = null
    private var creditHydrationJob: Job? = null

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private suspend fun <T> deduplicated(
        dedupeKey: String,
        block: suspend () -> T
    ): T = inFlightCoalescer.getOrLaunch(dedupeKey, block)

    private suspend inline fun <reified T> readCacheEntry(
        cacheKey: String,
        allowExpired: Boolean = false
    ): T? {
        val entity = dao.getCachedResponse(cacheKey) ?: return null
        val now = System.currentTimeMillis()
        if (!allowExpired && now >= entity.expiresAtMs) {
            return null
        }
        return runCatching { cacheJson.decodeFromString<T>(entity.payloadJson) }.getOrNull()
    }

    private suspend inline fun <reified T> writeCacheEntry(
        cacheKey: String,
        category: String,
        payload: T,
        ttlMs: Long
    ) {
        val now = System.currentTimeMillis()
        val json = cacheJson.encodeToString(payload)
        val bytes = json.toByteArray(Charsets.UTF_8).size.toLong()
        dao.upsertCachedResponse(
            TmdbResponseCacheEntity(
                cacheKey = cacheKey,
                category = category,
                payloadJson = json,
                sizeBytes = bytes,
                createdAtMs = now,
                expiresAtMs = now + ttlMs
            )
        )
        maybePruneExpiredCache(now)
    }

    private suspend fun enforceResponseCacheLimits(nowMs: Long) {
        runCatchingCancellable {
            dao.deleteExpiredCachedResponses(nowMs)
            val count = dao.getCachedResponseCount()
            val bytes = dao.getCachedResponseTotalBytes()
            if (count > MAX_CACHED_RESPONSES || bytes > MAX_CACHE_BYTES) {
                dao.deleteOldestCachedResponsesExcept(KEEP_CACHED_RESPONSES)
            }
            dao.pruneUnpinnedCatalog(MAX_UNPINNED_CATALOG_MEDIA)
        }
    }

    private suspend fun maybePruneExpiredCache(nowMs: Long = System.currentTimeMillis()) {
        val prev = lastPrunedAtMs.get()
        if (nowMs - prev >= PRUNE_INTERVAL_MS && lastPrunedAtMs.compareAndSet(prev, nowMs)) {
            enforceResponseCacheLimits(nowMs)
        }
    }

    suspend fun pruneExpiredCache() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        lastPrunedAtMs.set(now)
        enforceResponseCacheLimits(now)
    }

    fun trimMemoryCaches(aggressive: Boolean) {
        synchronized(discoverEvalLock) {
            if (aggressive) {
                discoverEvalCache.clear()
            } else {
                while (discoverEvalCache.size > 2) {
                    discoverEvalCache.removeFirst()
                }
            }
        }
        if (aggressive) {
            homeRailsCache.clear()
            cachedPersona = null
            cachedPersonaKey = null
            aiClient.clearCache()
            rottenTomatoesClient.clearCache()
        } else {
            val now = System.currentTimeMillis()
            homeRailsCache.entries.removeIf { now >= it.value.expiresAtMs }
            aiClient.trimCache()
            rottenTomatoesClient.trimCache()
        }
    }

    private fun filterHomeRails(bundle: HomeRailsBundle, prefs: UserPreferences): HomeRailsBundle =
        HomeRailsBundle(
            mediaType = bundle.mediaType,
            trendingDay = bundle.trendingDay.filter { isMediaVisible(it, prefs) },
            trendingWeek = bundle.trendingWeek.filter { isMediaVisible(it, prefs) },
            popular = bundle.popular.filter { isMediaVisible(it, prefs) },
            onAirOrNowPlaying = bundle.onAirOrNowPlaying.filter { isMediaVisible(it, prefs) },
            topRated = bundle.topRated.filter { isMediaVisible(it, prefs) },
            upcomingMovies = bundle.upcomingMovies.filter { isMediaVisible(it, prefs) },
            isLive = bundle.isLive
        )

    private fun isMediaVisible(media: MediaItem, prefs: UserPreferences): Boolean {
        if (media.adult || 10767 in media.genreIds) return false
        if (!prefs.showAnime && 16 in media.genreIds && media.originalLanguage.equals("ja", ignoreCase = true)) {
            return false
        }
        if (prefs.hiddenGenreIds.isNotEmpty() && prefs.hiddenGenreIds.any { it in media.genreIds }) {
            return false
        }
        return true
    }

    suspend fun loadHomeRails(
        mediaType: MediaType,
        snapshot: KeyifTvEngineSnapshot,
        forceRefresh: Boolean = false
    ): HomeRailsBundle = withContext(Dispatchers.IO) {
        val cacheKey = "home_rails:${mediaType.apiValue}"
        deduplicated("home_rails:${mediaType.apiValue}:$forceRefresh") {
            val prefs = prefsRepo.preferencesFlow.first()
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                val ramCached = homeRailsCache[mediaType]
                if (ramCached != null && now < ramCached.expiresAtMs && ramCached.bundle.isLive) {
                    return@deduplicated filterHomeRails(ramCached.bundle, prefs)
                }
                val diskCached = readCacheEntry<HomeRailsBundle>(cacheKey)
                if (diskCached != null && diskCached.isLive) {
                    homeRailsCache[mediaType] = CachedHomeRailsEntry(diskCached, now + TTL_6_HOURS_MS)
                    return@deduplicated filterHomeRails(diskCached, prefs)
                }
            }

            val apiKey = prefs.tmdbApiKey.trim()
            if (apiKey.isNotEmpty() && isOnline()) {
                val remote = runCatchingCancellable { tmdbClient.fetchHomeRails(apiKey, mediaType) }.getOrNull()
                if (remote != null && remote.isLive) {
                    val fetchedAt = System.currentTimeMillis()
                    val allMedia = (remote.trendingDay + remote.trendingWeek + remote.popular + remote.onAirOrNowPlaying + remote.topRated + remote.upcomingMovies)
                        .distinctBy { it.mediaKey }
                    if (allMedia.isNotEmpty()) {
                        dao.insertMediaItems(allMedia.map { MediaEntity.fromDomain(it, fetchedAt) })
                    }
                    writeCacheEntry(cacheKey, CAT_HOME_RAILS, remote, TTL_6_HOURS_MS)
                    homeRailsCache[mediaType] = CachedHomeRailsEntry(remote, fetchedAt + TTL_6_HOURS_MS)
                    return@deduplicated filterHomeRails(remote, prefs)
                }
            }

            val stale = readCacheEntry<HomeRailsBundle>(cacheKey, allowExpired = true)
            if (stale != null && stale.isLive) {
                return@deduplicated filterHomeRails(stale, prefs)
            }

            // Offline local catalog fallback
            val pool = snapshot.catalog
                .map { it.media }
                .filter { it.mediaType == mediaType && isMediaVisible(it, prefs) }
            HomeRailsBundle(
                mediaType = mediaType,
                trendingDay = pool.sortedByDescending { it.popularity }.take(12),
                trendingWeek = pool.sortedByDescending { it.popularity * 0.7 + it.voteAverage * 4.0 }.take(12),
                popular = pool.sortedByDescending { it.voteCount }.take(12),
                onAirOrNowPlaying = pool.sortedByDescending { it.releaseYear }.take(12),
                topRated = pool.sortedByDescending { it.voteAverage }.take(12),
                upcomingMovies = if (mediaType == MediaType.MOVIE) pool.sortedByDescending { it.releaseDate }.take(10) else emptyList(),
                isLive = false
            )
        }
    }

    suspend fun loadAllTmdbGenres(forceRefresh: Boolean = false): List<Pair<Int, String>> =
        withContext(Dispatchers.IO) {
            val cacheKey = "genres:tr"
            deduplicated("$cacheKey:$forceRefresh") {
                if (!forceRefresh) {
                    readCacheEntry<List<GenreEntry>>(cacheKey)?.let { cached ->
                        return@deduplicated GenreCatalog.mergeWithRemoteGenres(cached)
                    }
                }
                val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
                if (apiKey.isNotEmpty()) {
                    val remote = runCatchingCancellable { tmdbClient.fetchAllTmdbGenres(apiKey) }.getOrNull()
                    if (!remote.isNullOrEmpty()) {
                        writeCacheEntry(cacheKey, CAT_GENRES, remote, TTL_24_HOURS_MS)
                        return@deduplicated GenreCatalog.mergeWithRemoteGenres(remote)
                    }
                }
                val stale = readCacheEntry<List<GenreEntry>>(cacheKey, allowExpired = true)
                if (!stale.isNullOrEmpty()) {
                    GenreCatalog.mergeWithRemoteGenres(stale)
                } else {
                    GenreCatalog.allTmdbGenres
                }
            }
        }

    suspend fun searchPeopleLive(
        query: String,
        forceRefresh: Boolean = false
    ): List<PersonItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val cacheKey = "search:people:${q.lowercase(Locale.ROOT)}"
        deduplicated("search_people:$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<List<PersonItem>>(cacheKey)?.let { return@deduplicated it }
            }
            val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
            if (apiKey.isNotEmpty()) {
                val remote = runCatchingCancellable { tmdbClient.searchPeopleOnly(apiKey, q) }.getOrNull()
                if (remote != null) {
                    if (remote.isNotEmpty()) {
                        dao.insertPeople(remote.map { PersonEntity.fromDomain(it) })
                    }
                    writeCacheEntry(cacheKey, CAT_SEARCH, remote, TTL_2_HOURS_MS)
                    return@deduplicated remote
                }
            }
            readCacheEntry<List<PersonItem>>(cacheKey, allowExpired = true)
                ?: dao.searchPeople(q).map { it.toDomain() }
        }
    }

    private fun buildDiscoverSignature(
        filter: DiscoverFilterState,
        page: Int,
        effectiveMinVotes: Int,
        effectiveMinRating: Float
    ): String = listOf(
        filter.mediaTypeFilter?.apiValue ?: "all",
        filter.selectedGenreId?.toString() ?: "none",
        filter.selectedPeopleIds.sorted().joinToString(","),
        filter.sortOption.name,
        filter.eraOption.name,
        effectiveMinRating.toString(),
        effectiveMinVotes.toString(),
        filter.languageCode.orEmpty().lowercase(Locale.ROOT),
        page.toString()
    ).joinToString("|")

    suspend fun fetchLiveDiscover(
        filter: DiscoverFilterState,
        page: Int = 1,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val effectiveMinVotes = maxOf(filter.minVotes, prefs.minVoteCount.coerceAtLeast(50))
        val effectiveMinRating = maxOf(filter.minRating, 0f)
        val signature = buildDiscoverSignature(filter, page, effectiveMinVotes, effectiveMinRating)
        val cacheKey = "discover:${buildStableId(signature)}"

        runCatchingCancellable {
            deduplicated("discover:$cacheKey:$forceRefresh") {
                if (!forceRefresh) {
                    readCacheEntry<CachedDiscoverPayload>(cacheKey)?.let { cached ->
                        return@deduplicated cached.items.size
                    }
                }

                val apiKey = prefs.tmdbApiKey.trim()
                if (apiKey.isEmpty()) {
                    val stale = readCacheEntry<CachedDiscoverPayload>(cacheKey, allowExpired = true)
                    if (stale != null) {
                        return@deduplicated stale.items.size
                    }
                    throw IllegalStateException("TMDB API anahtarı tanımlı değil")
                }

                try {
                    val targets = when (filter.mediaTypeFilter) {
                        MediaType.MOVIE -> listOf(MediaType.MOVIE)
                        MediaType.TV -> listOf(MediaType.TV)
                        null -> listOf(MediaType.MOVIE, MediaType.TV)
                    }
                    val selectedGenres = setOfNotNull(filter.selectedGenreId)
                    val collected = coroutineScope {
                        targets.map { t ->
                            async {
                                tmdbClient.fetchDiscover(
                                    apiKey = apiKey,
                                    mediaType = t,
                                    genreIds = selectedGenres,
                                    personIds = filter.selectedPeopleIds,
                                    sortOption = filter.sortOption,
                                    page = page,
                                    yearFrom = filter.eraOption.yearFrom,
                                    yearTo = filter.eraOption.yearTo,
                                    minRating = effectiveMinRating,
                                    minVotes = effectiveMinVotes,
                                    languageCode = filter.languageCode
                                )
                            }
                        }.awaitAll().flatten()
                    }
                    if (collected.isNotEmpty()) {
                        cacheMediaWithCredits(collected, emptyList())
                    }
                    writeCacheEntry(cacheKey, CAT_DISCOVER, CachedDiscoverPayload(collected), TTL_2_HOURS_MS)
                    collected.size
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    val stale = readCacheEntry<CachedDiscoverPayload>(cacheKey, allowExpired = true)
                    if (stale != null) {
                        stale.items.size
                    } else {
                        throw t
                    }
                }
            }
        }
    }

    suspend fun searchUnified(
        query: String,
        forceRefresh: Boolean = false
    ): Pair<List<MediaItem>, List<PersonItem>> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList<MediaItem>() to emptyList()
        val cacheKey = "search:multi:${q.lowercase(Locale.ROOT)}"
        deduplicated("search_multi:$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<CachedSearchPayload>(cacheKey)?.let { cached ->
                    return@deduplicated cached.media to cached.people
                }
            }
            val prefs = prefsRepo.preferencesFlow.first()
            val apiKey = prefs.tmdbApiKey.trim()
            if (apiKey.isNotEmpty()) {
                val remote = runCatchingCancellable { tmdbClient.searchMulti(apiKey, q) }.getOrNull()
                if (remote != null) {
                    val now = System.currentTimeMillis()
                    if (remote.first.isNotEmpty()) {
                        dao.insertMediaItems(remote.first.map { MediaEntity.fromDomain(it, now) })
                    }
                    if (remote.second.isNotEmpty()) {
                        dao.insertPeople(remote.second.map { PersonEntity.fromDomain(it) })
                    }
                    writeCacheEntry(
                        cacheKey,
                        CAT_SEARCH,
                        CachedSearchPayload(remote.first, remote.second),
                        TTL_2_HOURS_MS
                    )
                    return@deduplicated remote
                }
            }
            readCacheEntry<CachedSearchPayload>(cacheKey, allowExpired = true)?.let { stale ->
                return@deduplicated stale.media to stale.people
            }
            searchLocal(q)
        }
    }

    suspend fun loadMediaFullDetail(
        mediaId: Int,
        mediaType: MediaType,
        forceRefresh: Boolean = false
    ): MediaFullDetail? = withContext(Dispatchers.IO) {
        val cacheKey = "detail:${mediaType.apiValue}:$mediaId"
        deduplicated("$cacheKey:$forceRefresh") {
            val mediaKey = "${mediaType.apiValue}_$mediaId"
            val localCached = dao.observeMediaWithCredits(mediaKey).first()?.toDomain()

            if (!forceRefresh) {
                readCacheEntry<MediaFullDetail>(cacheKey)?.let { return@deduplicated it }
            }
            val prefs = prefsRepo.preferencesFlow.first()
            val apiKey = prefs.tmdbApiKey.trim()
            if (apiKey.isNotEmpty() && mediaId < 900_000) {
                val remote = runCatchingCancellable {
                    tmdbClient.fetchMediaFullDetail(apiKey, mediaId, mediaType)
                }.getOrNull()
                if (remote != null) {
                    val now = System.currentTimeMillis()
                    val allMediaToCache = (listOf(remote.media) + remote.relatedMedia).distinctBy { it.mediaKey }
                    dao.insertMediaItems(allMediaToCache.map { MediaEntity.fromDomain(it, now) })
                    if (remote.credits.isNotEmpty()) {
                        dao.insertCredits(remote.credits.map { MediaPersonCreditEntity.fromDomain(it) })
                        dao.insertPeople(
                            remote.credits.distinctBy { it.personId }.map {
                                PersonEntity(
                                    id = it.personId,
                                    name = it.personName,
                                    knownForDepartment = it.jobTitle,
                                    profilePath = it.profilePath,
                                    biography = "",
                                    birthDate = null,
                                    placeOfBirth = null
                                )
                            }
                        )
                    }
                    writeCacheEntry(cacheKey, CAT_DETAIL, remote, TTL_24_HOURS_MS)
                    return@deduplicated remote
                }
            }
            readCacheEntry<MediaFullDetail>(cacheKey, allowExpired = true)?.let { return@deduplicated it }
            val local = localCached ?: return@deduplicated null
            MediaFullDetail(
                media = local.media,
                credits = local.credits
            )
        }
    }

    suspend fun loadTvSeasonEpisodes(
        tvId: Int,
        seasonNumber: Int,
        forceRefresh: Boolean = false
    ): List<TvEpisodeItem> = withContext(Dispatchers.IO) {
        val cacheKey = "season:$tvId:$seasonNumber"
        deduplicated("$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<List<TvEpisodeItem>>(cacheKey)?.let { return@deduplicated it }
            }
            val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
            if (apiKey.isNotEmpty()) {
                val remote = runCatchingCancellable {
                    tmdbClient.fetchTvSeasonEpisodes(apiKey, tvId, seasonNumber)
                }.getOrNull()
                if (remote != null) {
                    if (remote.isNotEmpty()) {
                        writeCacheEntry(cacheKey, CAT_SEASON, remote, TTL_24_HOURS_MS)
                    }
                    return@deduplicated remote
                }
            }
            readCacheEntry<List<TvEpisodeItem>>(cacheKey, allowExpired = true).orEmpty()
        }
    }

    suspend fun loadPersonFullDetail(
        personId: Int,
        forceRefresh: Boolean = false
    ): PersonFullDetail? = withContext(Dispatchers.IO) {
        val cacheKey = "person:$personId"
        deduplicated("$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<PersonFullDetail>(cacheKey)?.let { return@deduplicated it }
            }
            val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
            if (apiKey.isNotEmpty()) {
                val remote = runCatchingCancellable { tmdbClient.fetchPersonFullDetail(apiKey, personId) }.getOrNull()
                if (remote != null) {
                    dao.insertPeople(listOf(PersonEntity.fromDomain(remote.person)))
                    val now = System.currentTimeMillis()
                    if (remote.works.isNotEmpty()) {
                        dao.insertMediaItems(remote.works.map { MediaEntity.fromDomain(it.media, now) })
                    }
                    writeCacheEntry(cacheKey, CAT_PERSON, remote, TTL_24_HOURS_MS)
                    return@deduplicated remote
                }
            }
            readCacheEntry<PersonFullDetail>(cacheKey, allowExpired = true)?.let { return@deduplicated it }
            val localPerson = dao.observePersonById(personId).first()?.toDomain() ?: return@deduplicated null
            val catalog = dao.observeAllMediaWithCredits().first().map { it.toDomain() }
            val works = catalog.mapNotNull { entry ->
                val matched = entry.credits.filter { it.personId == personId }
                if (matched.isEmpty()) return@mapNotNull null
                PersonCreditWork(
                    media = entry.media,
                    rolesLabel = matched.map { it.role.labelTr }.distinct().joinToString(" & "),
                    characterOrJob = matched.first().characterName ?: matched.first().jobTitle
                )
            }
            PersonFullDetail(person = localPerson, works = works)
        }
    }

    suspend fun loadCalendarEntries(
        snapshot: KeyifTvEngineSnapshot,
        forceRefresh: Boolean = false
    ): Pair<List<TvCalendarEntry>, List<MovieCalendarEntry>> = withContext(Dispatchers.IO) {
        val trackedTv = linkedMapOf<Int, String>()
        val trackedMovieIds = mutableListOf<Int>()
        for (inter in snapshot.interactions) {
            if (inter.mediaType == MediaType.TV && (inter.isWatched || inter.inWatchlist || inter.progressPositionMs > 0L)) {
                val label = when {
                    inter.inWatchlist && inter.isWatched -> "Takip Listesi · İzleniyor"
                    inter.inWatchlist -> "Takip Listesi"
                    else -> "İzleniyor"
                }
                trackedTv[inter.mediaId] = label
            } else if (inter.mediaType == MediaType.MOVIE && (inter.isWatched || inter.inWatchlist || inter.progressPositionMs > 0L)) {
                trackedMovieIds.add(inter.mediaId)
            }
        }
        for (ep in snapshot.episodeHistories) {
            if (!trackedTv.containsKey(ep.mediaId)) {
                trackedTv[ep.mediaId] = "İzleniyor"
            }
        }

        if (trackedTv.isEmpty() && trackedMovieIds.isEmpty()) {
            return@withContext emptyList<TvCalendarEntry>() to emptyList()
        }

        val signatureRaw = buildString {
            append(trackedTv.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" })
            append("|")
            append(trackedMovieIds.distinct().sorted().joinToString(","))
        }
        val cacheKey = "calendar:${buildStableId(signatureRaw)}"

        deduplicated("$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<CachedCalendarPayload>(cacheKey)?.let { cached ->
                    return@deduplicated cached.tv to cached.movies
                }
            }

            val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
            if (apiKey.isEmpty() || !isOnline()) {
                return@deduplicated readCacheEntry<CachedCalendarPayload>(cacheKey, allowExpired = true)
                    ?.let { it.tv to it.movies }
                    ?: (emptyList<TvCalendarEntry>() to emptyList())
            }

            val remote = runCatchingCancellable {
                tmdbClient.fetchCalendarEntries(apiKey, trackedTv, trackedMovieIds)
            }.getOrNull()
            if (remote != null) {
                writeCacheEntry(
                    cacheKey,
                    CAT_CALENDAR,
                    CachedCalendarPayload(remote.first, remote.second),
                    TTL_6_HOURS_MS
                )
                return@deduplicated remote
            }

            readCacheEntry<CachedCalendarPayload>(cacheKey, allowExpired = true)
                ?.let { it.tv to it.movies }
                ?: (emptyList<TvCalendarEntry>() to emptyList())
        }
    }

    fun observeEpisodeHistoriesForMedia(mediaKey: String): Flow<List<EpisodeWatchHistory>> =
        dao.observeEpisodeHistoriesForMedia(mediaKey).map { list -> list.map { it.toDomain() } }

    private fun UserPreferences.hasTmdbSession(): Boolean =
        tmdbApiKey.isNotBlank() && tmdbSessionId.isNotBlank() && tmdbAccountId > 0

    suspend fun toggleWatched(mediaId: Int, mediaType: MediaType) = withContext(Dispatchers.IO) {
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val nextWatched = !(existing?.isWatched ?: false)
        val nextWatchlist = if (nextWatched) false else (existing?.inWatchlist ?: false)
        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = nextWatched,
                inWatchlist = nextWatchlist,
                userRating = if (nextWatched) existing?.userRating else null,
                progressPositionMs = if (nextWatched) 0L else (existing?.progressPositionMs ?: 0L),
                progressDurationMs = existing?.progressDurationMs ?: 0L,
                updatedAtMs = now
            )
        )
        val prefs = prefsRepo.preferencesFlow.first()
        if (prefs.hasTmdbSession()) {
            if (nextWatched) {
                if (existing?.inWatchlist == true) {
                    tmdbClient.pushTmdbWatchlist(
                        prefs.tmdbApiKey,
                        prefs.tmdbAccountId,
                        prefs.tmdbSessionId,
                        mediaId,
                        mediaType,
                        false
                    )
                }
                if (mediaType == MediaType.MOVIE) {
                    tmdbClient.pushTmdbWatchedMovie(
                        prefs.tmdbApiKey,
                        prefs.tmdbAccountId,
                        prefs.tmdbSessionId,
                        mediaId,
                        true
                    )
                }
            } else {
                if (existing?.userRating != null) {
                    tmdbClient.deleteTmdbRating(
                        prefs.tmdbApiKey,
                        prefs.tmdbSessionId,
                        mediaId,
                        mediaType
                    )
                }
                if (mediaType == MediaType.MOVIE) {
                    tmdbClient.pushTmdbWatchedMovie(
                        prefs.tmdbApiKey,
                        prefs.tmdbAccountId,
                        prefs.tmdbSessionId,
                        mediaId,
                        false
                    )
                }
            }
        }
    }

    suspend fun toggleWatchlist(mediaId: Int, mediaType: MediaType) = withContext(Dispatchers.IO) {
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val nextWatchlist = !(existing?.inWatchlist ?: false)
        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = existing?.isWatched ?: false,
                inWatchlist = nextWatchlist,
                userRating = existing?.userRating,
                progressPositionMs = existing?.progressPositionMs ?: 0L,
                progressDurationMs = existing?.progressDurationMs ?: 0L,
                updatedAtMs = now
            )
        )
        val prefs = prefsRepo.preferencesFlow.first()
        if (prefs.hasTmdbSession()) {
            tmdbClient.pushTmdbWatchlist(
                prefs.tmdbApiKey,
                prefs.tmdbAccountId,
                prefs.tmdbSessionId,
                mediaId,
                mediaType,
                nextWatchlist
            )
        }
    }

    suspend fun setRating(
        mediaId: Int,
        mediaType: MediaType,
        rating: Float
    ) = withContext(Dispatchers.IO) {
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val clamped = rating.coerceIn(1f, 10f)
        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = true,
                inWatchlist = false,
                userRating = clamped,
                progressPositionMs = existing?.progressPositionMs ?: 0L,
                progressDurationMs = existing?.progressDurationMs ?: 0L,
                updatedAtMs = now
            )
        )
        val prefs = prefsRepo.preferencesFlow.first()
        if (prefs.hasTmdbSession()) {
            tmdbClient.pushTmdbRating(prefs.tmdbApiKey, prefs.tmdbSessionId, mediaId, mediaType, clamped)
            if (existing?.inWatchlist == true) {
                tmdbClient.pushTmdbWatchlist(
                    prefs.tmdbApiKey,
                    prefs.tmdbAccountId,
                    prefs.tmdbSessionId,
                    mediaId,
                    mediaType,
                    false
                )
            }
            if (mediaType == MediaType.MOVIE) {
                tmdbClient.pushTmdbWatchedMovie(
                    prefs.tmdbApiKey,
                    prefs.tmdbAccountId,
                    prefs.tmdbSessionId,
                    mediaId,
                    true
                )
            }
        }
    }

    suspend fun saveWatchProgress(
        mediaId: Int,
        mediaType: MediaType,
        positionMs: Long,
        durationMs: Long,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0
    ) = withContext(Dispatchers.IO) {
        if (durationMs <= 0L) return@withContext
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val ratio = positionMs.toFloat() / durationMs.toFloat()
        val completed = ratio >= 0.90f

        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = completed || (existing?.isWatched == true),
                inWatchlist = if (completed) false else (existing?.inWatchlist ?: false),
                userRating = existing?.userRating,
                progressPositionMs = if (completed) 0L else positionMs.coerceAtLeast(0L),
                progressDurationMs = durationMs,
                updatedAtMs = now
            )
        )

        val resolvedMedia = dao.observeMediaWithCredits(key).first()?.media?.toDomain()
            ?: readCacheEntry<MediaFullDetail>(
                "detail:${mediaType.apiValue}:$mediaId",
                allowExpired = true
            )?.media?.also { cachedMedia ->
                dao.insertMediaItems(listOf(MediaEntity.fromDomain(cachedMedia, now)))
            }
        if (mediaType == MediaType.TV && seasonNumber > 0 && episodeNumber > 0) {
            val existingEp = dao.getEpisodeHistory(key, seasonNumber, episodeNumber)
            dao.upsertEpisodeHistory(
                EpisodeHistoryEntity(
                    mediaKey = key,
                    mediaId = mediaId,
                    mediaType = mediaType.apiValue,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    positionMs = if (completed) durationMs else positionMs.coerceAtLeast(0L),
                    durationMs = durationMs,
                    completed = completed,
                    title = resolvedMedia?.title ?: existingEp?.title ?: "Dizi #$mediaId",
                    posterPath = resolvedMedia?.posterPath ?: existingEp?.posterPath,
                    backdropPath = resolvedMedia?.backdropPath ?: existingEp?.backdropPath,
                    releaseDate = resolvedMedia?.releaseDate ?: existingEp?.releaseDate.orEmpty(),
                    voteAverage = resolvedMedia?.voteAverage ?: existingEp?.voteAverage ?: 0.0,
                    updatedAtMs = now
                )
            )
        }

        if (completed) {
            val prefs = prefsRepo.preferencesFlow.first()
            if (prefs.hasTmdbSession()) {
                if (existing?.inWatchlist == true) {
                    tmdbClient.pushTmdbWatchlist(
                        prefs.tmdbApiKey,
                        prefs.tmdbAccountId,
                        prefs.tmdbSessionId,
                        mediaId,
                        mediaType,
                        false
                    )
                }
                if (mediaType == MediaType.MOVIE) {
                    tmdbClient.pushTmdbWatchedMovie(
                        prefs.tmdbApiKey,
                        prefs.tmdbAccountId,
                        prefs.tmdbSessionId,
                        mediaId,
                        true
                    )
                }
            }
        }
    }

    suspend fun markEpisodeCompleted(
        mediaId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        completed: Boolean
    ) = withContext(Dispatchers.IO) {
        val key = "tv_$mediaId"
        val now = System.currentTimeMillis()
        val existingEp = dao.getEpisodeHistory(key, seasonNumber, episodeNumber)
        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain()
            ?: readCacheEntry<MediaFullDetail>(
                "detail:${MediaType.TV.apiValue}:$mediaId",
                allowExpired = true
            )?.media?.also { cachedMedia ->
                dao.insertMediaItems(listOf(MediaEntity.fromDomain(cachedMedia, now)))
            }
        val durMs = existingEp?.durationMs
            ?: ((media?.runtimeMinutes ?: 42).coerceAtLeast(42) * 60_000L)
        val posMs = if (completed) durMs else 0L

        dao.upsertEpisodeHistory(
            EpisodeHistoryEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = MediaType.TV.apiValue,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                positionMs = posMs,
                durationMs = durMs,
                completed = completed,
                title = media?.title ?: existingEp?.title ?: "Dizi #$mediaId",
                posterPath = media?.posterPath ?: existingEp?.posterPath,
                backdropPath = media?.backdropPath ?: existingEp?.backdropPath,
                releaseDate = media?.releaseDate ?: existingEp?.releaseDate.orEmpty(),
                voteAverage = media?.voteAverage ?: existingEp?.voteAverage ?: 0.0,
                updatedAtMs = now
            )
        )
        if (completed) {
            val inter = dao.getInteraction(key)
            dao.upsertInteraction(
                UserInteractionEntity(
                    mediaKey = key,
                    mediaId = mediaId,
                    mediaType = MediaType.TV.apiValue,
                    isWatched = true,
                    inWatchlist = false,
                    userRating = inter?.userRating,
                    progressPositionMs = 0L,
                    progressDurationMs = durMs,
                    updatedAtMs = now
                )
            )
            val prefs = prefsRepo.preferencesFlow.first()
            if (prefs.hasTmdbSession() && inter?.inWatchlist == true) {
                tmdbClient.pushTmdbWatchlist(
                    prefs.tmdbApiKey,
                    prefs.tmdbAccountId,
                    prefs.tmdbSessionId,
                    mediaId,
                    MediaType.TV,
                    false
                )
            }
        }
    }

    suspend fun toggleFavoritePerson(person: PersonItem, roleLabel: String) = withContext(Dispatchers.IO) {
        val current = dao.observeFavoritePeople().first()
        val exists = current.any { it.personId == person.id }
        if (exists) {
            dao.deleteFavoritePerson(person.id)
        } else {
            dao.upsertFavoritePerson(
                FavoritePersonEntity(
                    personId = person.id,
                    name = person.name,
                    primaryRoleLabel = roleLabel,
                    profilePath = person.profilePath,
                    addedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun setFeedback(mediaKey: String, action: FeedbackAction?) = withContext(Dispatchers.IO) {
        if (action == null) {
            dao.deleteFeedback(mediaKey)
        } else {
            dao.upsertFeedback(
                FeedbackEntity(
                    mediaKey = mediaKey,
                    action = action.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun loadDetailCreditRecommendations(
        mediaId: Int,
        mediaType: MediaType,
        credits: List<MediaCredit>,
        snapshot: KeyifTvEngineSnapshot,
        forceRefresh: Boolean = false
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val seedSignature = credits.take(6).joinToString(",") { it.personId.toString() }
        val cacheKey = "credit_recs:${mediaType.apiValue}:$mediaId:${buildStableId(seedSignature)}"

        deduplicated("$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<List<MediaItem>>(cacheKey)?.let { cached ->
                    return@deduplicated cached.filter { isMediaVisible(it, prefs) }
                }
            }

            val apiKey = prefs.tmdbApiKey.trim()
            if (apiKey.isNotEmpty() && credits.isNotEmpty()) {
                val remote = runCatchingCancellable {
                    tmdbClient.fetchDetailCreditRecommendations(apiKey, mediaId, mediaType, credits)
                }.getOrNull()
                if (!remote.isNullOrEmpty()) {
                    val now = System.currentTimeMillis()
                    dao.insertMediaItems(remote.map { MediaEntity.fromDomain(it, now) })
                    writeCacheEntry(cacheKey, CAT_CREDIT_RECS, remote, TTL_24_HOURS_MS)
                    return@deduplicated remote.filter { isMediaVisible(it, prefs) }
                }
            }

            readCacheEntry<List<MediaItem>>(cacheKey, allowExpired = true)
                ?.filter { isMediaVisible(it, prefs) }
                ?.takeIf { it.isNotEmpty() }
                ?.let { return@deduplicated it }

            val personIds = credits.take(6).map { it.personId }.toSet()
            snapshot.catalog
                .filter { entry ->
                    !(entry.media.id == mediaId && entry.media.mediaType == mediaType) &&
                        isMediaVisible(entry.media, prefs) &&
                        entry.credits.any { it.personId in personIds }
                }
                .map { it.media }
                .sortedByDescending { it.voteAverage }
                .take(12)
        }
    }

    suspend fun loadRottenTomatoes(media: MediaItem): Result<RottenTomatoesScores> =
        withContext(Dispatchers.IO) {
            rottenTomatoesClient.fetchScores(
                mediaId = media.id,
                mediaType = media.mediaType,
                title = media.title,
                originalTitle = media.originalTitle,
                releaseYear = media.releaseYear
            )
        }

    suspend fun loadCinephilePersona(
        snapshot: KeyifTvEngineSnapshot,
        forceRefresh: Boolean = false
    ): Result<CinephilePersona> = withContext(Dispatchers.IO) {
        val profile = snapshot.profile
        if (profile == null || profile.analytics.totalWatchedCount == 0) {
            return@withContext Result.success(buildEmptyBaselinePersona())
        }

        val cacheKey = "${profile.analytics.totalWatchedCount}_${profile.analytics.ratedCount}_${profile.personalAffinityPeople.take(3).joinToString { it.id.toString() }}"
        if (!forceRefresh && cachedPersona != null && cachedPersonaKey == cacheKey) {
            return@withContext Result.success(cachedPersona!!)
        }

        val catalogByKey = snapshot.catalog.associateBy { it.media.mediaKey }
        val positiveTitles = snapshot.interactions
            .filter { (it.userRating ?: 0f) >= 7f || (it.isWatched && it.userRating == null) }
            .sortedByDescending { it.userRating ?: 7.5f }
            .mapNotNull { inter ->
                catalogByKey[inter.mediaKey]?.media?.title?.let { it to inter.userRating }
            }
        val negativeTitles = snapshot.interactions
            .filter { (it.userRating ?: 10f) <= 5.5f }
            .mapNotNull { inter ->
                catalogByKey[inter.mediaKey]?.media?.title?.let { it to inter.userRating }
            }

        val result = aiClient.fetchCinephilePersona(
            profile = profile,
            positiveMediaTitles = positiveTitles,
            negativeMediaTitles = negativeTitles
        )
        result.onSuccess { generated ->
            cachedPersonaKey = cacheKey
            cachedPersona = generated
        }
        result
    }

    private fun buildEmptyBaselinePersona(): CinephilePersona = CinephilePersona(
        archetypeTitle = "Keşfe Açık Sinefil Adayı",
        summary = "İzlediğiniz yapımları ve sevdiğiniz yönetmen/oyuncuları işaretledikçe size özel Gemini AI Sinefil DNA profili burada oluşturulacak.",
        signatureStyle = "Dengeli anlatı ve yüksek puanlı çağdaş seçkiler.",
        strengths = listOf(
            "Farklı dönem ve ülkelere açık keşif potansiyeli",
            "Künye merkezli akıllı öneri altyapısı",
            "Hızlı öğrenen kişisel beğeni motoru"
        ),
        blindSpots = listOf(
            "90'lar öncesi klasik dünya sineması",
            "Bağımsız festival belgeselleri"
        ),
        source = "baseline"
    )

    suspend fun loadAiReviewSummary(
        media: MediaItem,
        credits: List<MediaCredit> = emptyList(),
        forceRefresh: Boolean = false
    ): Result<AiReviewSummary> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val resolvedCredits = if (credits.isNotEmpty()) {
            credits
        } else {
            dao.observeAllMediaWithCredits().first()
                .firstOrNull { it.media.mediaKey == media.mediaKey }
                ?.credits
                ?.map { it.toDomain() }
                .orEmpty()
        }
        val reviewsCacheKey = "reviews:${media.mediaType.apiValue}:${media.id}"
        val reviews = if (!forceRefresh) {
            readCacheEntry<List<TmdbReviewEntry>>(reviewsCacheKey)
        } else {
            null
        } ?: if (prefs.tmdbApiKey.isNotBlank()) {
            val fetched = runCatchingCancellable {
                tmdbClient.fetchMediaReviews(
                    apiKey = prefs.tmdbApiKey,
                    mediaId = media.id,
                    mediaType = media.mediaType
                )
            }.getOrNull()
            if (fetched != null) {
                writeCacheEntry(reviewsCacheKey, CAT_REVIEWS, fetched, TTL_24_HOURS_MS)
                fetched
            } else {
                readCacheEntry<List<TmdbReviewEntry>>(reviewsCacheKey, allowExpired = true).orEmpty()
            }
        } else {
            readCacheEntry<List<TmdbReviewEntry>>(reviewsCacheKey, allowExpired = true).orEmpty()
        }
        aiClient.fetchReviewSummary(
            media = media,
            credits = resolvedCredits,
            reviews = reviews,
            forceRefresh = forceRefresh
        )
    }

    suspend fun connectTmdbAccount(
        username: String,
        password: String
    ): Result<Pair<TmdbAccountSession, TmdbAccountSyncSummary?>> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val loginResult = tmdbClient.loginTmdbAccount(prefs.tmdbApiKey, username, password)
        loginResult.map { session ->
            prefsRepo.saveTmdbAccountSession(session)
            val syncSummary = syncTmdbAccountData().getOrNull()
            session to syncSummary
        }
    }

    suspend fun disconnectTmdbAccount() = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        if (prefs.tmdbApiKey.isNotBlank() && prefs.tmdbSessionId.isNotBlank()) {
            tmdbClient.logoutTmdbSession(prefs.tmdbApiKey, prefs.tmdbSessionId)
        }
        prefsRepo.saveTmdbAccountSession(null)
    }

    suspend fun syncTmdbAccountData(): Result<TmdbAccountSyncSummary> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        if (!prefs.hasTmdbSession()) {
            return@withContext Result.failure(IllegalStateException("Önce TMDB.org hesabınızı bağlayın."))
        }
        val remoteRes = tmdbClient.fetchTmdbAccountLists(
            apiKey = prefs.tmdbApiKey,
            accountId = prefs.tmdbAccountId,
            sessionId = prefs.tmdbSessionId
        )
        remoteRes.map { payload ->
            val now = System.currentTimeMillis()
            val allMedia = (
                payload.watchlist +
                    payload.watchedMovies +
                    payload.ratedMovies.map { it.media } +
                    payload.ratedTv.map { it.media } +
                    payload.favorites
                ).distinctBy { it.mediaKey }
            if (allMedia.isNotEmpty()) {
                allMedia.map { MediaEntity.fromDomain(it, now) }
                    .chunked(250)
                    .forEach { dao.insertMediaItems(it) }
            }

            // Hydrate missing credits for synced media (immediate batch + gentle background completion)
            val existingWithCredits = dao.observeAllMediaWithCredits().first().associateBy { it.media.mediaKey }
            val ratedOrderMap = (payload.ratedMovies + payload.ratedTv).associate { it.media.mediaKey to it.userRating }
            val needsCredits = allMedia
                .filter { m -> existingWithCredits[m.mediaKey]?.credits.isNullOrEmpty() }
                .sortedByDescending { ratedOrderMap[it.mediaKey] ?: 0f }

            val immediateCreditsBatch = needsCredits.take(24)
            if (immediateCreditsBatch.isNotEmpty()) {
                coroutineScope {
                    immediateCreditsBatch.chunked(6).forEach { chunk ->
                        val hydrated = chunk.map { m ->
                            async { tmdbClient.fetchMediaCreditsAndPeople(prefs.tmdbApiKey, m.id, m.mediaType) }
                        }.awaitAll()
                        val allPeople = hydrated.flatMap { it.second }.distinctBy { it.id }
                        val allCredits = hydrated.flatMap { it.first }
                        if (allPeople.isNotEmpty()) {
                            dao.insertPeople(allPeople.map { PersonEntity.fromDomain(it) })
                        }
                        if (allCredits.isNotEmpty()) {
                            dao.insertCredits(allCredits.map { MediaPersonCreditEntity.fromDomain(it) })
                        }
                    }
                }
            }

            val remainingCredits = needsCredits.drop(24)
            if (remainingCredits.isNotEmpty()) {
                creditHydrationJob?.cancel()
                val apiKeySnapshot = prefs.tmdbApiKey
                creditHydrationJob = scope.launch(Dispatchers.IO) {
                    remainingCredits.chunked(4).forEach { chunk ->
                        val hydrated = chunk.map { m ->
                            async { tmdbClient.fetchMediaCreditsAndPeople(apiKeySnapshot, m.id, m.mediaType) }
                        }.awaitAll()
                        val allPeople = hydrated.flatMap { it.second }.distinctBy { it.id }
                        val allCredits = hydrated.flatMap { it.first }
                        if (allPeople.isNotEmpty()) {
                            dao.insertPeople(allPeople.map { PersonEntity.fromDomain(it) })
                        }
                        if (allCredits.isNotEmpty()) {
                            dao.insertCredits(allCredits.map { MediaPersonCreditEntity.fromDomain(it) })
                        }
                        delay(180L)
                    }
                }
            }

            val existingMap = dao.observeAllInteractions().first().associateBy { it.mediaKey }
            val merged = LinkedHashMap<String, UserInteractionEntity>()

            for (wl in payload.watchlist) {
                val prev = existingMap[wl.mediaKey]
                val alreadyWatched = prev?.isWatched == true
                merged[wl.mediaKey] = UserInteractionEntity(
                    mediaKey = wl.mediaKey,
                    mediaId = wl.id,
                    mediaType = wl.mediaType.apiValue,
                    isWatched = alreadyWatched,
                    inWatchlist = !alreadyWatched,
                    userRating = prev?.userRating,
                    progressPositionMs = prev?.progressPositionMs ?: 0L,
                    progressDurationMs = prev?.progressDurationMs ?: 0L,
                    updatedAtMs = now
                )
            }

            for (wm in payload.watchedMovies) {
                val prev = merged[wm.mediaKey] ?: existingMap[wm.mediaKey]
                merged[wm.mediaKey] = UserInteractionEntity(
                    mediaKey = wm.mediaKey,
                    mediaId = wm.id,
                    mediaType = MediaType.MOVIE.apiValue,
                    isWatched = true,
                    inWatchlist = false,
                    userRating = prev?.userRating,
                    progressPositionMs = 0L,
                    progressDurationMs = prev?.progressDurationMs ?: 0L,
                    updatedAtMs = now
                )
            }

            for (rm in payload.ratedMovies) {
                val prev = merged[rm.media.mediaKey] ?: existingMap[rm.media.mediaKey]
                merged[rm.media.mediaKey] = UserInteractionEntity(
                    mediaKey = rm.media.mediaKey,
                    mediaId = rm.media.id,
                    mediaType = MediaType.MOVIE.apiValue,
                    isWatched = true,
                    inWatchlist = false,
                    userRating = rm.userRating,
                    progressPositionMs = 0L,
                    progressDurationMs = prev?.progressDurationMs ?: 0L,
                    updatedAtMs = now
                )
            }

            for (rt in payload.ratedTv) {
                val prev = merged[rt.media.mediaKey] ?: existingMap[rt.media.mediaKey]
                merged[rt.media.mediaKey] = UserInteractionEntity(
                    mediaKey = rt.media.mediaKey,
                    mediaId = rt.media.id,
                    mediaType = MediaType.TV.apiValue,
                    isWatched = true,
                    inWatchlist = false,
                    userRating = rt.userRating,
                    progressPositionMs = prev?.progressPositionMs ?: 0L,
                    progressDurationMs = prev?.progressDurationMs ?: 0L,
                    updatedAtMs = now
                )
            }

            if (merged.isNotEmpty()) {
                merged.values.toList()
                    .chunked(250)
                    .forEach { dao.insertInteractions(it) }
            }

            if (payload.ratedEpisodes.isNotEmpty()) {
                val mediaById = allMedia.filter { it.mediaType == MediaType.TV }.associateBy { it.id }
                val epEntities = payload.ratedEpisodes.mapNotNull { ep ->
                    val tvKey = "tv_${ep.tvId}"
                    val existingEp = dao.getEpisodeHistory(tvKey, ep.seasonNumber, ep.episodeNumber)
                    if (existingEp?.completed == true) return@mapNotNull null
                    val tvMedia = mediaById[ep.tvId]
                    val durMs = (existingEp?.durationMs ?: ((tvMedia?.runtimeMinutes ?: 45).coerceAtLeast(42) * 60_000L))
                    EpisodeHistoryEntity(
                        mediaKey = tvKey,
                        mediaId = ep.tvId,
                        mediaType = MediaType.TV.apiValue,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber,
                        positionMs = durMs,
                        durationMs = durMs,
                        completed = true,
                        title = tvMedia?.title ?: existingEp?.title ?: "Dizi #${ep.tvId}",
                        posterPath = tvMedia?.posterPath ?: existingEp?.posterPath,
                        backdropPath = tvMedia?.backdropPath ?: existingEp?.backdropPath,
                        releaseDate = tvMedia?.releaseDate ?: existingEp?.releaseDate ?: "",
                        voteAverage = tvMedia?.voteAverage ?: existingEp?.voteAverage ?: 0.0,
                        updatedAtMs = now
                    )
                }
                if (epEntities.isNotEmpty()) {
                    epEntities.chunked(250).forEach { dao.insertEpisodeHistories(it) }
                }
            }

            // Push local watchlist, watched movies, and ratings back to TMDB
            val tmdbWlKeys = payload.watchlist.map { it.mediaKey }.toSet()
            val tmdbWatchedMovieKeys = payload.watchedMovies.map { it.mediaKey }.toSet()
            val tmdbRatedMap = (payload.ratedMovies + payload.ratedTv).associate { it.media.mediaKey to it.userRating }
            var pushedCount = 0

            for (local in existingMap.values) {
                val type = MediaType.fromRaw(local.mediaType)
                if (local.inWatchlist && !local.isWatched && local.mediaKey !in tmdbWlKeys) {
                    if (tmdbClient.pushTmdbWatchlist(prefs.tmdbApiKey, prefs.tmdbAccountId, prefs.tmdbSessionId, local.mediaId, type, true)) {
                        pushedCount++
                    }
                }
                val rating = local.userRating
                val remoteRating = tmdbRatedMap[local.mediaKey]
                if (rating != null && rating > 0f && (remoteRating == null || kotlin.math.abs(remoteRating - rating) > 0.1f)) {
                    if (tmdbClient.pushTmdbRating(prefs.tmdbApiKey, prefs.tmdbSessionId, local.mediaId, type, rating)) {
                        pushedCount++
                    }
                }
                if (local.isWatched && type == MediaType.MOVIE && local.mediaKey !in tmdbWatchedMovieKeys && local.mediaKey !in tmdbRatedMap) {
                    if (tmdbClient.pushTmdbWatchedMovie(prefs.tmdbApiKey, prefs.tmdbAccountId, prefs.tmdbSessionId, local.mediaId, true)) {
                        pushedCount++
                    }
                }
            }

            val pulledWatchedTotal = (payload.watchedMovies.map { it.mediaKey } +
                payload.ratedMovies.map { it.media.mediaKey } +
                payload.ratedTv.map { it.media.mediaKey }).distinct().size

            TmdbAccountSyncSummary(
                pulledWatchedCount = pulledWatchedTotal,
                pulledWatchlistCount = payload.watchlist.size,
                pulledRatedCount = payload.ratedMovies.size + payload.ratedTv.size,
                pushedCount = pushedCount,
                syncedAtMs = now
            )
        }
    }

    suspend fun getLocalDatabaseStats(): LocalDatabaseStats = withContext(Dispatchers.IO) {
        LocalDatabaseStats(
            mediaCount = dao.getMediaCount(),
            peopleCount = dao.getPeopleCount(),
            episodeHistoryCount = dao.getEpisodeHistoryCount(),
            favoritePeopleCount = dao.getFavoritesCount(),
            watchedCount = dao.getWatchedCount(),
            watchlistCount = dao.getWatchlistCount()
        )
    }

    suspend fun getAppCacheStats(context: Context): AppCacheStats = withContext(Dispatchers.IO) {
        val imageStats = ImageCacheManager.getStats(context)
        val totalRecords = dao.getCachedResponseCount()
        val totalBytes = dao.getCachedResponseTotalBytes()
        val countsByCategory = dao.getCachedResponseCategoryCounts().associate { it.category to it.count }
        val tmdbDataStats = TmdbDataCacheStats(
            totalRecords = totalRecords,
            totalBytes = totalBytes,
            detailCount = (countsByCategory[CAT_DETAIL] ?: 0) +
                (countsByCategory[CAT_CREDIT_RECS] ?: 0) +
                (countsByCategory[CAT_REVIEWS] ?: 0),
            personCount = countsByCategory[CAT_PERSON] ?: 0,
            seasonCount = countsByCategory[CAT_SEASON] ?: 0,
            homeAndCalendarCount = (countsByCategory[CAT_HOME_RAILS] ?: 0) +
                (countsByCategory[CAT_CALENDAR] ?: 0),
            queryCount = (countsByCategory[CAT_SEARCH] ?: 0) +
                (countsByCategory[CAT_DISCOVER] ?: 0) +
                (countsByCategory[CAT_GENRES] ?: 0)
        )
        AppCacheStats(
            imageCache = imageStats,
            tmdbDataCache = tmdbDataStats
        )
    }

    suspend fun clearImageCache(context: Context): AppCacheStats = withContext(Dispatchers.IO) {
        ImageCacheManager.clearCache(context)
        getAppCacheStats(context)
    }

    suspend fun clearTmdbDataCache(context: Context): AppCacheStats = withContext(Dispatchers.IO) {
        dao.clearAllCachedResponses()
        trimMemoryCaches(aggressive = true)
        getAppCacheStats(context)
    }

    suspend fun applyRecommendationPreset(preset: RecommendationPreset) {
        prefsRepo.updatePreferences { prefs ->
            when (preset) {
                RecommendationPreset.BALANCED -> prefs.copy(
                    directorWeight = 85,
                    writerWeight = 75,
                    actorWeight = 60,
                    genreWeight = 80,
                    negativePenaltyWeight = 75,
                    discoveryMode = DiscoveryMode.BALANCED,
                    minDiscoverAffinityPercent = 78,
                    minVoteAverage = 6.2f,
                    minVoteCount = 100
                )
                RecommendationPreset.AUTEUR -> prefs.copy(
                    directorWeight = 100,
                    writerWeight = 92,
                    actorWeight = 45,
                    genreWeight = 65,
                    negativePenaltyWeight = 80,
                    discoveryMode = DiscoveryMode.FOCUSED,
                    minDiscoverAffinityPercent = 82,
                    minVoteAverage = 6.6f,
                    minVoteCount = 80
                )
                RecommendationPreset.HIDDEN_GEMS -> prefs.copy(
                    directorWeight = 82,
                    writerWeight = 80,
                    actorWeight = 55,
                    genreWeight = 85,
                    negativePenaltyWeight = 70,
                    discoveryMode = DiscoveryMode.ADVENTUROUS,
                    minDiscoverAffinityPercent = 72,
                    minVoteAverage = 6.8f,
                    minVoteCount = 50
                )
                RecommendationPreset.ACCLAIMED -> prefs.copy(
                    directorWeight = 80,
                    writerWeight = 75,
                    actorWeight = 65,
                    genreWeight = 75,
                    negativePenaltyWeight = 85,
                    discoveryMode = DiscoveryMode.BALANCED,
                    minDiscoverAffinityPercent = 80,
                    minVoteAverage = 7.4f,
                    minVoteCount = 400
                )
            }
        }
    }

    suspend fun searchLocal(query: String): Pair<List<MediaItem>, List<PersonItem>> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext emptyList<MediaItem>() to emptyList()
            val media = dao.searchMedia(q).map { it.toDomain() }
            val people = dao.searchPeople(q).map { it.toDomain() }
            media to people
        }

    fun evaluateDiscover(
        snapshot: KeyifTvEngineSnapshot,
        filter: DiscoverFilterState
    ): DiscoverEvaluationResult {
        val profile = snapshot.profile ?: return DiscoverEvaluationResult(emptyList(), 0, 0)
        val minAffinity = snapshot.preferences.minDiscoverAffinityPercent
        val showAnime = snapshot.preferences.showAnime
        val hiddenGenres = snapshot.preferences.hiddenGenreIds

        synchronized(discoverEvalLock) {
            val cached = discoverEvalCache.firstOrNull { entry ->
                entry.catalogRef === snapshot.catalog &&
                    entry.interactionsRef === snapshot.interactions &&
                    entry.profileRef === profile &&
                    entry.personIndexRef === snapshot.personMediaIndex &&
                    entry.minAffinityPercent == minAffinity &&
                    entry.showAnime == showAnime &&
                    entry.hiddenGenreIds == hiddenGenres &&
                    entry.filter == filter
            }
            if (cached != null) {
                return cached.result
            }
        }

        val filteredByType = if (filter.mediaTypeFilter == null) {
            snapshot.catalog
        } else {
            snapshot.catalog.filter { it.media.mediaType == filter.mediaTypeFilter }
        }
        val excludedKeys = if (filter.onlyUnwatched) {
            snapshot.interactions
                .filter { it.isWatched || it.inWatchlist }
                .map { it.mediaKey }
                .toSet()
        } else {
            emptySet()
        }

        val computed = DiscoverRanker.rankAndFilterDiscover(
            catalog = filteredByType,
            profile = profile,
            personMediaIndex = snapshot.personMediaIndex,
            selectedGenreIds = setOfNotNull(filter.selectedGenreId),
            selectedPeopleIds = filter.selectedPeopleIds,
            peopleFilterMode = filter.peopleFilterMode,
            sortOption = filter.sortOption,
            minAffinityPercent = minAffinity,
            excludedKeys = excludedKeys,
            minVoteAverage = maxOf(filter.minRating, 0f),
            minVoteCount = filter.minVotes,
            yearFrom = filter.eraOption.yearFrom,
            yearTo = filter.eraOption.yearTo,
            languageCode = filter.languageCode,
            showAnime = showAnime,
            hiddenGenreIds = hiddenGenres
        )

        synchronized(discoverEvalLock) {
            if (discoverEvalCache.size >= 8) {
                discoverEvalCache.removeFirst()
            }
            discoverEvalCache.addLast(
                CachedDiscoverEvalEntry(
                    catalogRef = snapshot.catalog,
                    interactionsRef = snapshot.interactions,
                    profileRef = profile,
                    personIndexRef = snapshot.personMediaIndex,
                    minAffinityPercent = minAffinity,
                    showAnime = showAnime,
                    hiddenGenreIds = hiddenGenres,
                    filter = filter,
                    result = computed
                )
            )
        }
        return computed
    }

    fun evaluateDiscoverPage(
        snapshot: KeyifTvEngineSnapshot,
        filter: DiscoverFilterState,
        page: Int,
        pageSize: Int = DiscoverRanker.DEFAULT_PAGE_SIZE
    ): DiscoverPagedResult {
        val full = evaluateDiscover(snapshot = snapshot, filter = filter)
        return DiscoverRanker.paginateEvaluation(
            evaluation = full,
            page = page,
            pageSize = pageSize
        )
    }

    suspend fun loadImdbExternalId(
        mediaId: Int,
        mediaType: MediaType,
        forceRefresh: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        val cacheKey = "external_ids:${mediaType.apiValue}:$mediaId"
        deduplicated("$cacheKey:$forceRefresh") {
            if (!forceRefresh) {
                readCacheEntry<String>(cacheKey)?.takeIf { it.isNotBlank() }?.let { return@deduplicated it }
            }
            val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
            if (apiKey.isNotEmpty() && isOnline()) {
                val imdbId = tmdbClient.fetchImdbExternalId(apiKey, mediaId, mediaType)
                if (!imdbId.isNullOrBlank()) {
                    writeCacheEntry(cacheKey, CAT_EXTERNAL_IDS, imdbId, TTL_24_HOURS_MS)
                    return@deduplicated imdbId
                }
            }
            readCacheEntry<String>(cacheKey, allowExpired = true)?.takeIf { it.isNotBlank() }
        }
    }

    suspend fun buildTmdbSearchContext(
        mediaId: Int,
        mediaType: MediaType,
        season: Int = 0,
        episode: Int = 0
    ): TmdbSearchContext? {
        val detail = loadMediaFullDetail(mediaId, mediaType)
        val fallbackLocal = dao.observeMediaWithCredits("${mediaType.apiValue}_$mediaId").first()?.toDomain()?.media
        val media = detail?.media ?: fallbackLocal ?: return null
        val imdbId = loadImdbExternalId(mediaId, mediaType)
        return TmdbSearchContext(
            tmdbId = media.id,
            imdbId = imdbId,
            mediaTypeRaw = media.mediaType.apiValue,
            title = media.title,
            originalTitle = media.originalTitle.ifBlank { media.title },
            releaseYear = media.releaseYear,
            season = season,
            episode = episode
        )
    }

    suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        prefsRepo.updatePreferences(transform)
    }

    private fun buildStableId(raw: String): String {
        val normalized = raw.trim().lowercase()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
