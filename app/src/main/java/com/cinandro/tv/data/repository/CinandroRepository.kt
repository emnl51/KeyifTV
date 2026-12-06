package com.cinandro.tv.data.repository

import com.cinandro.tv.data.local.CinandroDao
import com.cinandro.tv.data.local.EpisodeHistoryEntity
import com.cinandro.tv.data.local.FavoritePersonEntity
import com.cinandro.tv.data.local.FeedbackEntity
import com.cinandro.tv.data.local.MediaEntity
import com.cinandro.tv.data.local.MediaPersonCreditEntity
import com.cinandro.tv.data.local.MediaWithCreditsRelation
import com.cinandro.tv.data.local.PersonEntity
import com.cinandro.tv.data.local.RepoSourceEntity
import com.cinandro.tv.data.local.SourceRepositoryEntity
import com.cinandro.tv.data.local.UserInteractionEntity
import com.cinandro.tv.data.local.UserPreferencesRepository
import com.cinandro.tv.data.remote.CinandroAiClient
import com.cinandro.tv.data.remote.CloudStreamRepoClient
import com.cinandro.tv.data.remote.RottenTomatoesClient
import com.cinandro.tv.data.remote.TmdbTvClient
import com.cinandro.tv.domain.model.AffinityRecommendation
import com.cinandro.tv.domain.model.AiReviewSummary
import com.cinandro.tv.domain.model.BuiltUserProfile
import com.cinandro.tv.domain.model.CinephilePersona
import com.cinandro.tv.domain.model.DiscoverEvaluationResult
import com.cinandro.tv.domain.model.DiscoverFilterState
import com.cinandro.tv.domain.model.DiscoverSortOption
import com.cinandro.tv.domain.model.DiscoveryMode
import com.cinandro.tv.domain.model.EpisodeWatchHistory
import com.cinandro.tv.domain.model.FavoritePerson
import com.cinandro.tv.domain.model.FeedbackAction
import com.cinandro.tv.domain.model.HomeRailsBundle
import com.cinandro.tv.domain.model.LocalDatabaseStats
import com.cinandro.tv.domain.model.MatchedCreditReason
import com.cinandro.tv.domain.model.MediaCredit
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.MediaWithCredits
import com.cinandro.tv.domain.model.MovieCalendarEntry
import com.cinandro.tv.domain.model.PeopleFilterMode
import com.cinandro.tv.domain.model.PersonCreditWork
import com.cinandro.tv.domain.model.PersonFullDetail
import com.cinandro.tv.domain.model.PersonItem
import com.cinandro.tv.domain.model.RecommendationPreset
import com.cinandro.tv.domain.model.RepoSourceItem
import com.cinandro.tv.domain.model.RottenTomatoesScores
import com.cinandro.tv.domain.model.SourceRepository
import com.cinandro.tv.domain.model.TmdbAccountSession
import com.cinandro.tv.domain.model.TmdbAccountSyncSummary
import com.cinandro.tv.domain.model.TvCalendarEntry
import com.cinandro.tv.domain.model.TvEpisodeItem
import com.cinandro.tv.domain.model.UserMediaInteraction
import com.cinandro.tv.domain.model.UserPreferences
import com.cinandro.tv.domain.recommendation.CandidateScorer
import com.cinandro.tv.domain.recommendation.DiscoverRanker
import com.cinandro.tv.domain.recommendation.TasteProfiler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ContinueWatchingEntry(
    val media: MediaItem,
    val progressRatio: Float,
    val positionMs: Long,
    val durationMs: Long,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val updatedAtMs: Long = 0L
)

data class CinandroEngineSnapshot(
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
    val recommendations: List<AffinityRecommendation> = emptyList(),
    val repositories: List<SourceRepository> = emptyList(),
    val repoSources: List<RepoSourceItem> = emptyList()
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
            .filter { !it.completed && it.progressRatio > 0.01f }
            .mapNotNull { ep ->
                val media = catalogMap[ep.mediaKey]?.media ?: return@mapNotNull null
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
                    it.progressPositionMs > 0L &&
                    it.progressDurationMs > 0L &&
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

class CinandroRepository(
    private val dao: CinandroDao,
    private val prefsRepo: UserPreferencesRepository,
    private val tmdbClient: TmdbTvClient,
    private val aiClient: CinandroAiClient,
    private val rottenTomatoesClient: RottenTomatoesClient,
    private val cloudStreamRepoClient: CloudStreamRepoClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val preferencesFlow: Flow<UserPreferences> = prefsRepo.preferencesFlow

    private val localDbFlow = combine(
        dao.observeAllMediaWithCredits(),
        dao.observeAllPeople(),
        dao.observeAllInteractions(),
        dao.observeAllEpisodeHistories(),
        dao.observeFavoritePeople()
    ) { a, b, c, d, e ->
        LocalDbBundle(a, b, c, d, e)
    }

    private data class LocalDbBundle(
        val catalogRel: List<MediaWithCreditsRelation>,
        val peopleRel: List<PersonEntity>,
        val interactionsRel: List<UserInteractionEntity>,
        val episodeHistoriesRel: List<EpisodeHistoryEntity>,
        val favoritesRel: List<FavoritePersonEntity>
    )

    private val repoConfigFlow = combine(
        dao.observeSourceRepositories(),
        dao.observeAllRepoSources()
    ) { repos, sources ->
        repos to sources
    }

    private val baseEngineSnapshotFlow = combine(
        localDbFlow,
        dao.observeAllFeedback(),
        prefsRepo.preferencesFlow
    ) { dbBundle, feedbackRel, preferences ->
        val catalog = dbBundle.catalogRel.map { it.toDomain() }
        val allPeople = dbBundle.peopleRel.map { it.toDomain() }
        val interactions = dbBundle.interactionsRel.map { it.toDomain() }
        val episodeHistories = dbBundle.episodeHistoriesRel.map { it.toDomain() }
        val favorites = dbBundle.favoritesRel.map { it.toDomain() }
        val feedbackMap = feedbackRel.associate { it.mediaKey to it.toAction() }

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

        CinandroEngineSnapshot(
            isReady = true,
            catalog = catalog,
            allPeople = allPeople,
            interactions = interactions,
            episodeHistories = episodeHistories,
            favorites = favorites,
            feedbackMap = feedbackMap,
            preferences = preferences,
            profile = profile,
            personMediaIndex = personMediaIndex,
            recommendations = recommendations
        )
    }

    val engineSnapshot: StateFlow<CinandroEngineSnapshot> = combine(
        baseEngineSnapshotFlow,
        repoConfigFlow
    ) { base, (repoEntities, sourceEntities) ->
        base.copy(
            repositories = repoEntities.map { it.toDomain() },
            repoSources = sourceEntities.map { it.toDomain() }
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CinandroEngineSnapshot()
    )

    suspend fun resetLocalDatabase() = withContext(Dispatchers.IO) {
        dao.clearAllInteractions()
        dao.clearAllEpisodeHistories()
        dao.clearAllFavorites()
        dao.clearAllFeedback()
    }

    suspend fun syncWithTmdbIfConfigured(): Result<Int> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("TMDB API anahtarı tanımlı değil"))
        }
        runCatching {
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
            dao.insertCredits(
                mediaWithCredits.flatMap { m ->
                    m.credits.map { MediaPersonCreditEntity.fromDomain(it) }
                }
            )
        }
    }

    private val homeRailsCache = mutableMapOf<MediaType, HomeRailsBundle>()
    private var cachedPersonaKey: String? = null
    private var cachedPersona: CinephilePersona? = null
    private var creditHydrationJob: Job? = null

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
        snapshot: CinandroEngineSnapshot,
        forceRefresh: Boolean = false
    ): HomeRailsBundle = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val cached = homeRailsCache[mediaType]
        if (!forceRefresh && cached != null && cached.isLive) {
            return@withContext HomeRailsBundle(
                mediaType = mediaType,
                trendingDay = cached.trendingDay.filter { isMediaVisible(it, prefs) },
                trendingWeek = cached.trendingWeek.filter { isMediaVisible(it, prefs) },
                popular = cached.popular.filter { isMediaVisible(it, prefs) },
                onAirOrNowPlaying = cached.onAirOrNowPlaying.filter { isMediaVisible(it, prefs) },
                topRated = cached.topRated.filter { isMediaVisible(it, prefs) },
                upcomingMovies = cached.upcomingMovies.filter { isMediaVisible(it, prefs) },
                isLive = true
            )
        }

        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isNotEmpty()) {
            val remote = runCatching { tmdbClient.fetchHomeRails(apiKey, mediaType) }.getOrNull()
            if (remote != null && remote.isLive) {
                val now = System.currentTimeMillis()
                val allMedia = (remote.trendingDay + remote.trendingWeek + remote.popular + remote.onAirOrNowPlaying + remote.topRated + remote.upcomingMovies)
                    .distinctBy { it.mediaKey }
                if (allMedia.isNotEmpty()) {
                    dao.insertMediaItems(allMedia.map { MediaEntity.fromDomain(it, now) })
                }
                homeRailsCache[mediaType] = remote
                return@withContext HomeRailsBundle(
                    mediaType = mediaType,
                    trendingDay = remote.trendingDay.filter { isMediaVisible(it, prefs) },
                    trendingWeek = remote.trendingWeek.filter { isMediaVisible(it, prefs) },
                    popular = remote.popular.filter { isMediaVisible(it, prefs) },
                    onAirOrNowPlaying = remote.onAirOrNowPlaying.filter { isMediaVisible(it, prefs) },
                    topRated = remote.topRated.filter { isMediaVisible(it, prefs) },
                    upcomingMovies = remote.upcomingMovies.filter { isMediaVisible(it, prefs) },
                    isLive = true
                )
            }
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

    suspend fun searchPeopleLive(query: String): List<PersonItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
        if (apiKey.isNotEmpty()) {
            val remote = tmdbClient.searchPeopleOnly(apiKey, q)
            if (remote.isNotEmpty()) {
                dao.insertPeople(remote.map { PersonEntity.fromDomain(it) })
                return@withContext remote
            }
        }
        dao.searchPeople(q).map { it.toDomain() }
    }

    suspend fun fetchLiveDiscover(
        filter: DiscoverFilterState,
        page: Int = 1
    ): Result<Int> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("TMDB API anahtarı tanımlı değil"))
        }
        runCatching {
            val targets = when (filter.mediaTypeFilter) {
                MediaType.MOVIE -> listOf(MediaType.MOVIE)
                MediaType.TV -> listOf(MediaType.TV)
                null -> listOf(MediaType.MOVIE, MediaType.TV)
            }
            val selectedGenres = setOfNotNull(filter.selectedGenreId)
            val effectiveMinVotes = maxOf(filter.minVotes, prefs.minVoteCount.coerceAtLeast(50))
            val effectiveMinRating = maxOf(filter.minRating, 0f)
            var totalAdded = 0
            for (t in targets) {
                val fetched = tmdbClient.fetchDiscover(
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
                cacheMediaWithCredits(fetched, emptyList())
                totalAdded += fetched.size
            }
            totalAdded
        }
    }

    suspend fun searchUnified(query: String): Pair<List<MediaItem>, List<PersonItem>> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext emptyList<MediaItem>() to emptyList()
            val prefs = prefsRepo.preferencesFlow.first()
            val apiKey = prefs.tmdbApiKey.trim()
            if (apiKey.isNotEmpty()) {
                val remote = runCatching { tmdbClient.searchMulti(apiKey, q) }.getOrNull()
                if (remote != null && (remote.first.isNotEmpty() || remote.second.isNotEmpty())) {
                    val now = System.currentTimeMillis()
                    if (remote.first.isNotEmpty()) {
                        dao.insertMediaItems(remote.first.map { MediaEntity.fromDomain(it, now) })
                    }
                    if (remote.second.isNotEmpty()) {
                        dao.insertPeople(remote.second.map { PersonEntity.fromDomain(it) })
                    }
                    return@withContext remote
                }
            }
            searchLocal(q)
        }

    suspend fun loadMediaFullDetail(
        mediaId: Int,
        mediaType: MediaType
    ): MediaFullDetail? = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isNotEmpty()) {
            val remote = runCatching {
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
                return@withContext remote
            }
        }
        val mediaKey = "${mediaType.apiValue}_$mediaId"
        val local = dao.observeMediaWithCredits(mediaKey).first()?.toDomain() ?: return@withContext null
        MediaFullDetail(
            media = local.media,
            credits = local.credits
        )
    }

    suspend fun loadTvSeasonEpisodes(
        tvId: Int,
        seasonNumber: Int
    ): List<TvEpisodeItem> = withContext(Dispatchers.IO) {
        val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
        if (apiKey.isEmpty()) return@withContext emptyList()
        runCatching { tmdbClient.fetchTvSeasonEpisodes(apiKey, tvId, seasonNumber) }
            .getOrDefault(emptyList())
    }

    suspend fun loadPersonFullDetail(personId: Int): PersonFullDetail? = withContext(Dispatchers.IO) {
        val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
        if (apiKey.isNotEmpty()) {
            val remote = runCatching { tmdbClient.fetchPersonFullDetail(apiKey, personId) }.getOrNull()
            if (remote != null) {
                dao.insertPeople(listOf(PersonEntity.fromDomain(remote.person)))
                val now = System.currentTimeMillis()
                if (remote.works.isNotEmpty()) {
                    dao.insertMediaItems(remote.works.map { MediaEntity.fromDomain(it.media, now) })
                }
                return@withContext remote
            }
        }
        val localPerson = dao.observePersonById(personId).first()?.toDomain() ?: return@withContext null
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

    suspend fun loadCalendarEntries(
        snapshot: CinandroEngineSnapshot
    ): Pair<List<TvCalendarEntry>, List<MovieCalendarEntry>> = withContext(Dispatchers.IO) {
        val apiKey = prefsRepo.preferencesFlow.first().tmdbApiKey.trim()
        if (apiKey.isEmpty()) return@withContext emptyList<TvCalendarEntry>() to emptyList()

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

        runCatching {
            tmdbClient.fetchCalendarEntries(apiKey, trackedTv, trackedMovieIds)
        }.getOrDefault(emptyList<TvCalendarEntry>() to emptyList())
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

        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain()
        if (mediaType == MediaType.TV && seasonNumber > 0 && episodeNumber > 0 && media != null) {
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
                    title = media.title,
                    posterPath = media.posterPath,
                    backdropPath = media.backdropPath,
                    releaseDate = media.releaseDate,
                    voteAverage = media.voteAverage,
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
        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain() ?: return@withContext
        val durMs = (existingEp?.durationMs ?: (media.runtimeMinutes.coerceAtLeast(42) * 60_000L))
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
                title = media.title,
                posterPath = media.posterPath,
                backdropPath = media.backdropPath,
                releaseDate = media.releaseDate,
                voteAverage = media.voteAverage,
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
        snapshot: CinandroEngineSnapshot
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val apiKey = prefs.tmdbApiKey.trim()
        if (apiKey.isNotEmpty() && credits.isNotEmpty()) {
            val remote = tmdbClient.fetchDetailCreditRecommendations(apiKey, mediaId, mediaType, credits)
                .filter { isMediaVisible(it, prefs) }
            if (remote.isNotEmpty()) {
                val now = System.currentTimeMillis()
                dao.insertMediaItems(remote.map { MediaEntity.fromDomain(it, now) })
                return@withContext remote
            }
        }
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
        snapshot: CinandroEngineSnapshot,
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
        val reviews = if (prefs.tmdbApiKey.isNotBlank()) {
            tmdbClient.fetchMediaReviews(
                apiKey = prefs.tmdbApiKey,
                mediaId = media.id,
                mediaType = media.mediaType
            )
        } else {
            emptyList()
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
        snapshot: CinandroEngineSnapshot,
        filter: DiscoverFilterState
    ): DiscoverEvaluationResult {
        val profile = snapshot.profile ?: return DiscoverEvaluationResult(emptyList(), 0, 0)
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

        return DiscoverRanker.rankAndFilterDiscover(
            catalog = filteredByType,
            profile = profile,
            personMediaIndex = snapshot.personMediaIndex,
            selectedGenreIds = setOfNotNull(filter.selectedGenreId),
            selectedPeopleIds = filter.selectedPeopleIds,
            peopleFilterMode = filter.peopleFilterMode,
            sortOption = filter.sortOption,
            minAffinityPercent = snapshot.preferences.minDiscoverAffinityPercent,
            excludedKeys = excludedKeys,
            minVoteAverage = maxOf(filter.minRating, 0f),
            minVoteCount = filter.minVotes,
            yearFrom = filter.eraOption.yearFrom,
            yearTo = filter.eraOption.yearTo,
            languageCode = filter.languageCode,
            showAnime = snapshot.preferences.showAnime,
            hiddenGenreIds = snapshot.preferences.hiddenGenreIds
        )
    }

    suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        prefsRepo.updatePreferences(transform)
    }

    suspend fun addCloudStreamRepository(rawInput: String): Result<SourceRepository> =
        withContext(Dispatchers.IO) {
            val fetched = cloudStreamRepoClient.fetchRepository(rawInput)
                .getOrElse { return@withContext Result.failure(it) }

            val now = System.currentTimeMillis()
            val repoId = buildStableId(fetched.resolvedRepoUrl)
            val existingSources = dao.getRepoSourcesForRepoOnce(repoId)
                .associateBy { it.sourceId }
            var nextSortOrder = dao.getMaxRepoSourceSortOrder() + 1

            val repoEntity = SourceRepositoryEntity(
                repoId = repoId,
                inputOrShortcode = rawInput.trim(),
                resolvedRepoUrl = fetched.resolvedRepoUrl,
                name = fetched.name,
                description = fetched.description,
                lastSyncedAtMs = now,
                lastError = null
            )

            val sourceEntities = fetched.plugins.map { plugin ->
                val sourceId = "${repoId}_${buildStableId(plugin.internalKey)}"
                val existing = existingSources[sourceId]
                val order = existing?.sortOrder ?: nextSortOrder++
                RepoSourceEntity(
                    sourceId = sourceId,
                    repoId = repoId,
                    repoName = fetched.name,
                    name = plugin.name,
                    description = plugin.description,
                    iconUrl = plugin.iconUrl,
                    languagesLabel = plugin.languagesLabel,
                    tvTypesCsv = plugin.tvTypesCsv,
                    pluginUrl = plugin.pluginUrl,
                    derivedSiteUrl = plugin.derivedSiteUrl,
                    customUrlTemplate = existing?.customUrlTemplate.orEmpty(),
                    statusCode = plugin.statusCode,
                    isEnabled = existing?.isEnabled ?: (plugin.statusCode != 0),
                    sortOrder = order
                )
            }

            dao.upsertSourceRepository(repoEntity)
            dao.deleteRepoSourcesByRepo(repoId)
            dao.upsertRepoSources(sourceEntities)
            Result.success(repoEntity.toDomain())
        }

    suspend fun refreshCloudStreamRepository(repoId: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val existingRepo = dao.getSourceRepositoryById(repoId)
                ?: return@withContext Result.failure(IllegalStateException("Repo bulunamadı."))

            val result = cloudStreamRepoClient.fetchRepository(existingRepo.resolvedRepoUrl)
            result.fold(
                onSuccess = { fetched ->
                    val now = System.currentTimeMillis()
                    val existingSources = dao.getRepoSourcesForRepoOnce(repoId)
                        .associateBy { it.sourceId }
                    var nextSortOrder = dao.getMaxRepoSourceSortOrder() + 1

                    val updatedRepo = existingRepo.copy(
                        name = fetched.name,
                        description = fetched.description,
                        lastSyncedAtMs = now,
                        lastError = null
                    )
                    val updatedSources = fetched.plugins.map { plugin ->
                        val sourceId = "${repoId}_${buildStableId(plugin.internalKey)}"
                        val old = existingSources[sourceId]
                        val order = old?.sortOrder ?: nextSortOrder++
                        RepoSourceEntity(
                            sourceId = sourceId,
                            repoId = repoId,
                            repoName = fetched.name,
                            name = plugin.name,
                            description = plugin.description,
                            iconUrl = plugin.iconUrl,
                            languagesLabel = plugin.languagesLabel,
                            tvTypesCsv = plugin.tvTypesCsv,
                            pluginUrl = plugin.pluginUrl,
                            derivedSiteUrl = plugin.derivedSiteUrl,
                            customUrlTemplate = old?.customUrlTemplate.orEmpty(),
                            statusCode = plugin.statusCode,
                            isEnabled = old?.isEnabled ?: (plugin.statusCode != 0),
                            sortOrder = order
                        )
                    }
                    dao.upsertSourceRepository(updatedRepo)
                    dao.deleteRepoSourcesByRepo(repoId)
                    dao.upsertRepoSources(updatedSources)
                    Result.success(updatedSources.size)
                },
                onFailure = { err ->
                    dao.upsertSourceRepository(
                        existingRepo.copy(lastError = err.message ?: "Yenileme başarısız")
                    )
                    Result.failure(err)
                }
            )
        }

    suspend fun removeCloudStreamRepository(repoId: String) = withContext(Dispatchers.IO) {
        dao.deleteRepoSourcesByRepo(repoId)
        dao.deleteSourceRepository(repoId)
    }

    suspend fun toggleRepoSource(sourceId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.updateRepoSourceEnabled(sourceId, enabled)
    }

    suspend fun setAllRepoSourcesEnabled(repoId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.updateAllRepoSourcesEnabledForRepo(repoId, enabled)
    }

    suspend fun moveRepoSourcePriority(sourceId: String, moveUp: Boolean) = withContext(Dispatchers.IO) {
        val ordered = dao.getAllRepoSourcesOnce()
            .sortedWith(compareBy<RepoSourceEntity> { it.sortOrder }.thenBy { it.name })
        val index = ordered.indexOfFirst { it.sourceId == sourceId }
        if (index < 0) return@withContext
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in ordered.indices) return@withContext

        val mutable = ordered.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(targetIndex, moved)
        val reindexed = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        dao.upsertRepoSources(reindexed)
    }

    suspend fun updateRepoSourceTemplate(sourceId: String, template: String) = withContext(Dispatchers.IO) {
        dao.updateRepoSourceTemplate(sourceId, template.trim())
    }

    private fun buildStableId(raw: String): String {
        val normalized = raw.trim().lowercase()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
