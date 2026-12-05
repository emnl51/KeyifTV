package com.cinandro.tv.data.repository

import com.cinandro.tv.data.local.CinandroDao
import com.cinandro.tv.data.local.EpisodeHistoryEntity
import com.cinandro.tv.data.local.FavoritePersonEntity
import com.cinandro.tv.data.local.FeedbackEntity
import com.cinandro.tv.data.local.MediaEntity
import com.cinandro.tv.data.local.MediaPersonCreditEntity
import com.cinandro.tv.data.local.MediaWithCreditsRelation
import com.cinandro.tv.data.local.PersonEntity
import com.cinandro.tv.data.local.UserInteractionEntity
import com.cinandro.tv.data.local.UserPreferencesRepository
import com.cinandro.tv.data.remote.CinandroAiClient
import com.cinandro.tv.data.remote.SupabaseTvClient
import com.cinandro.tv.data.remote.TmdbTvClient
import com.cinandro.tv.data.seed.OfflineCinemaSeed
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
import com.cinandro.tv.domain.model.MediaComment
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
import com.cinandro.tv.domain.model.RottenTomatoesScores
import com.cinandro.tv.domain.model.SupabaseSession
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    val session: SupabaseSession? = null,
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
    private val supabaseClient: SupabaseTvClient,
    private val aiClient: CinandroAiClient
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

    val engineSnapshot: StateFlow<CinandroEngineSnapshot> = combine(
        localDbFlow,
        dao.observeAllFeedback(),
        prefsRepo.preferencesFlow,
        prefsRepo.sessionFlow
    ) { dbBundle, feedbackRel, preferences, session ->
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
            isReady = catalog.isNotEmpty(),
            catalog = catalog,
            allPeople = allPeople,
            interactions = interactions,
            episodeHistories = episodeHistories,
            favorites = favorites,
            feedbackMap = feedbackMap,
            preferences = preferences,
            session = session,
            profile = profile,
            personMediaIndex = personMediaIndex,
            recommendations = recommendations
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CinandroEngineSnapshot()
    )

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (dao.getMediaCount() > 0) return@withContext
        seedOfflineDatabase()
    }

    suspend fun resetAndReseedDatabase() = withContext(Dispatchers.IO) {
        dao.clearAllInteractions()
        dao.clearAllEpisodeHistories()
        dao.clearAllFavorites()
        dao.clearAllFeedback()
        seedOfflineDatabase()
    }

    private suspend fun seedOfflineDatabase() {
        val now = System.currentTimeMillis()
        dao.insertPeople(OfflineCinemaSeed.people.map { PersonEntity.fromDomain(it) })
        dao.insertMediaItems(OfflineCinemaSeed.mediaItems.map { MediaEntity.fromDomain(it, now) })
        dao.insertCredits(OfflineCinemaSeed.credits.map { MediaPersonCreditEntity.fromDomain(it) })
        dao.insertInteractions(
            OfflineCinemaSeed.initialInteractions(now).map { UserInteractionEntity.fromDomain(it) }
        )
        dao.insertFavoritePeople(
            OfflineCinemaSeed.initialFavoritePeople(now).map { FavoritePersonEntity.fromDomain(it) }
        )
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
            } else if (inter.mediaType == MediaType.MOVIE && inter.inWatchlist) {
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

    suspend fun toggleWatched(mediaId: Int, mediaType: MediaType) = withContext(Dispatchers.IO) {
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val nextWatched = !(existing?.isWatched ?: false)
        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = nextWatched,
                inWatchlist = if (nextWatched) false else (existing?.inWatchlist ?: false),
                userRating = if (nextWatched) existing?.userRating else null,
                progressPositionMs = if (nextWatched) 0L else (existing?.progressPositionMs ?: 0L),
                progressDurationMs = existing?.progressDurationMs ?: 0L,
                updatedAtMs = now
            )
        )
        syncInteractionToCloud(mediaId, mediaType, completed = nextWatched, inWatchlist = if (nextWatched) false else (existing?.inWatchlist ?: false))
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
        val session = prefsRepo.sessionFlow.first()
        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain()
        if (session != null && media != null) {
            supabaseClient.upsertWatchlist(prefs.supabaseUrl, prefs.supabaseAnonKey, session, media, nextWatchlist)
        }
    }

    suspend fun setRating(
        mediaId: Int,
        mediaType: MediaType,
        rating: Float,
        review: String? = null
    ) = withContext(Dispatchers.IO) {
        val key = "${mediaType.apiValue}_$mediaId"
        val now = System.currentTimeMillis()
        val existing = dao.getInteraction(key)
        val clamped = rating.coerceIn(1f, 10f)
        val effectiveReview = if (review != null) review.trim().takeIf { it.isNotEmpty() } else existing?.userReview
        dao.upsertInteraction(
            UserInteractionEntity(
                mediaKey = key,
                mediaId = mediaId,
                mediaType = mediaType.apiValue,
                isWatched = true,
                inWatchlist = false,
                userRating = clamped,
                userReview = effectiveReview,
                progressPositionMs = existing?.progressPositionMs ?: 0L,
                progressDurationMs = existing?.progressDurationMs ?: 0L,
                updatedAtMs = now
            )
        )
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain()
        if (session != null && media != null) {
            supabaseClient.upsertRating(prefs.supabaseUrl, prefs.supabaseAnonKey, session, media, clamped, effectiveReview)
        }
        if (prefs.tmdbApiKey.isNotBlank() && prefs.tmdbSessionId.isNotBlank()) {
            tmdbClient.pushTmdbRating(prefs.tmdbApiKey, prefs.tmdbSessionId, mediaId, mediaType, clamped)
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

        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
        if (session != null && media != null) {
            supabaseClient.upsertHistory(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                session = session,
                media = media,
                season = seasonNumber,
                episode = episodeNumber,
                positionMs = positionMs,
                durationMs = durationMs,
                completed = completed
            )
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
        }
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
        if (session != null) {
            supabaseClient.upsertHistory(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                session = session,
                media = media,
                season = seasonNumber,
                episode = episodeNumber,
                positionMs = posMs,
                durationMs = durMs,
                completed = completed
            )
        }
    }

    private suspend fun syncInteractionToCloud(
        mediaId: Int,
        mediaType: MediaType,
        completed: Boolean,
        inWatchlist: Boolean
    ) {
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first() ?: return
        val key = "${mediaType.apiValue}_$mediaId"
        val media = dao.observeMediaWithCredits(key).first()?.media?.toDomain() ?: return
        if (completed) {
            val durMs = media.runtimeMinutes.coerceAtLeast(45) * 60_000L
            supabaseClient.upsertHistory(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                session = session,
                media = media,
                season = 0,
                episode = 0,
                positionMs = durMs,
                durationMs = durMs,
                completed = true
            )
        }
        supabaseClient.upsertWatchlist(prefs.supabaseUrl, prefs.supabaseAnonKey, session, media, inWatchlist)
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
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
        if (session != null) {
            supabaseClient.upsertFavoritePerson(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                session = session,
                personId = person.id,
                name = person.name,
                roleLabel = roleLabel,
                profilePath = person.profilePath,
                add = !exists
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

    suspend fun signInSupabase(email: String, password: String): Result<SupabaseSession> =
        withContext(Dispatchers.IO) {
            val prefs = prefsRepo.preferencesFlow.first()
            val result = supabaseClient.signInWithPassword(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                email = email,
                password = password
            )
            result.onSuccess { session ->
                prefsRepo.saveSession(session)
                syncFromSupabaseIfSignedIn()
            }
            result
        }

    suspend fun signUpSupabase(email: String, password: String, username: String): Result<SupabaseSession?> =
        withContext(Dispatchers.IO) {
            val prefs = prefsRepo.preferencesFlow.first()
            val result = supabaseClient.signUp(
                supabaseUrl = prefs.supabaseUrl,
                anonKey = prefs.supabaseAnonKey,
                email = email,
                password = password,
                username = username
            )
            result.onSuccess { session ->
                if (session != null) {
                    prefsRepo.saveSession(session)
                    syncFromSupabaseIfSignedIn()
                }
            }
            result
        }

    suspend fun signOutSupabase() = withContext(Dispatchers.IO) {
        prefsRepo.saveSession(null)
    }

    suspend fun syncFromSupabaseIfSignedIn(): Result<Int> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
            ?: return@withContext Result.failure(IllegalStateException("Aktif Supabase oturumu yok"))
        val cloud = supabaseClient.fetchCloudState(prefs.supabaseUrl, prefs.supabaseAnonKey, session)
        cloud.onSuccess { payload ->
            val now = System.currentTimeMillis()
            val existingKeys = dao.observeAllMediaWithCredits().first().map { it.media.mediaKey }.toSet()
            val missingMedia = payload.cloudMediaItems.filter { it.mediaKey !in existingKeys }
            if (missingMedia.isNotEmpty()) {
                dao.insertMediaItems(missingMedia.map { MediaEntity.fromDomain(it, now) })
            }
            if (payload.interactions.isNotEmpty()) {
                dao.insertInteractions(payload.interactions.map { UserInteractionEntity.fromDomain(it) })
            }
            if (payload.episodeHistories.isNotEmpty()) {
                dao.insertEpisodeHistories(payload.episodeHistories.map { EpisodeHistoryEntity.fromDomain(it) })
            }
            if (payload.favorites.isNotEmpty()) {
                dao.insertFavoritePeople(payload.favorites.map { FavoritePersonEntity.fromDomain(it) })
            }
            for ((key, action) in payload.feedbackMap) {
                dao.upsertFeedback(FeedbackEntity(mediaKey = key, action = action.name, updatedAtMs = now))
            }
        }
        cloud.map { it.interactions.size + it.favorites.size }
    }

    suspend fun loadComments(mediaId: Int, mediaType: MediaType): Result<List<MediaComment>> =
        withContext(Dispatchers.IO) {
            val prefs = prefsRepo.preferencesFlow.first()
            supabaseClient.fetchComments(prefs.supabaseUrl, prefs.supabaseAnonKey, mediaId, mediaType)
        }

    suspend fun postComment(
        mediaId: Int,
        mediaType: MediaType,
        body: String,
        isSpoiler: Boolean
    ): Result<MediaComment> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
            ?: return@withContext Result.failure(IllegalStateException("Yorum yazmak için Hesabım ekranından giriş yapın."))
        supabaseClient.postComment(
            supabaseUrl = prefs.supabaseUrl,
            anonKey = prefs.supabaseAnonKey,
            session = session,
            mediaId = mediaId,
            mediaType = mediaType,
            body = body,
            isSpoiler = isSpoiler
        )
    }

    suspend fun deleteComment(commentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val session = prefsRepo.sessionFlow.first()
            ?: return@withContext Result.failure(IllegalStateException("Oturum bulunamadı."))
        supabaseClient.deleteComment(prefs.supabaseUrl, prefs.supabaseAnonKey, session, commentId)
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
            val prefs = prefsRepo.preferencesFlow.first()
            aiClient.fetchRottenTomatoesScores(
                apiBaseUrl = prefs.cinandroApiBaseUrl,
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
    ): CinephilePersona = withContext(Dispatchers.IO) {
        val profile = snapshot.profile ?: return@withContext buildOfflinePersona(snapshot)
        val cacheKey = "${profile.analytics.totalWatchedCount}_${profile.personalAffinityPeople.take(3).joinToString { it.id.toString() }}"
        if (!forceRefresh && cachedPersona != null && cachedPersonaKey == cacheKey) {
            return@withContext cachedPersona!!
        }

        val prefs = prefsRepo.preferencesFlow.first()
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

        if (prefs.cinandroApiBaseUrl.isNotBlank()) {
            val remote = aiClient.fetchCinephilePersona(
                apiBaseUrl = prefs.cinandroApiBaseUrl,
                profile = profile,
                positiveMediaTitles = positiveTitles,
                negativeMediaTitles = negativeTitles,
                accessToken = snapshot.session?.accessToken
            ).getOrNull()
            if (remote != null) {
                cachedPersonaKey = cacheKey
                cachedPersona = remote
                return@withContext remote
            }
        }

        val fallback = buildOfflinePersona(snapshot)
        cachedPersonaKey = cacheKey
        cachedPersona = fallback
        fallback
    }

    private fun buildOfflinePersona(snapshot: CinandroEngineSnapshot): CinephilePersona {
        val profile = snapshot.profile
        if (profile == null || profile.analytics.totalWatchedCount == 0) {
            return CinephilePersona(
                archetypeTitle = "Keşfe Açık Sinefil Adayı",
                summary = "İzlediğiniz yapımları ve sevdiğiniz yönetmen/oyuncuları işaretledikçe size özel beğeni DNA profili burada derinleşecek.",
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
        }
        val topGenre = profile.analytics.genreBreakdown.firstOrNull()?.name ?: "Dram"
        val secondGenre = profile.analytics.genreBreakdown.getOrNull(1)?.name ?: "Gerilim"
        val topPerson = profile.personalAffinityPeople.firstOrNull()
        val topDecade = profile.analytics.decadeBreakdown.firstOrNull()?.decade ?: "2010'lar"
        val avgText = profile.analytics.averageRating?.let { String.format("%.1f/10", it) } ?: "Belirgin"

        val archetype = when {
            profile.analytics.roleInfluence.directorPercent >= 42 -> "$topGenre Auteur Avcısı"
            profile.analytics.genreBreakdown.any { it.name.contains("Bilim", ignoreCase = true) } -> "Atmosferik Bilim Kurgu Kaşifi"
            profile.analytics.ratedCount >= 5 && (profile.analytics.averageRating ?: 7.0) >= 8.0 -> "Seçici Eleştirmen Gözü"
            else -> "$topGenre & $secondGenre Küratörü"
        }
        val personPhrase = topPerson?.let {
            " Özellikle ${it.name} (${it.primaryRole.labelTr}) çizgisindeki yapımlara yüksek sadakat gösteriyorsunuz."
        } ?: ""

        return CinephilePersona(
            archetypeTitle = archetype,
            summary = "Şimdiye kadar ${profile.analytics.totalWatchedCount} yapım ve $avgText puan ortalamasıyla $topGenre ile $secondGenre ekseninde güçlü bir imza oluşturdunuz.$personPhrase",
            signatureStyle = "$topDecade ağırlıklı, ${profile.analytics.roleInfluence.dominantAxisLabel.lowercase()} odaklı seçki.",
            strengths = listOf(
                "$topGenre ve $secondGenre türlerinde tutarlı kalite filtresi",
                "${profile.personalAffinityPeople.size} güçlü yaratıcı/oyuncu bağı",
                "${profile.analytics.totalWatchHours} saatlik birikimli izleme disiplini"
            ),
            blindSpots = listOf(
                if (topDecade.contains("2020") || topDecade.contains("2010")) "1990 öncesi klasik dönem başyapıtları" else "Yeni nesil çağdaş festival yapımları",
                "Belgesel ve Uzak Doğu bağımsız anlatıları"
            ),
            source = "heuristic"
        )
    }

    suspend fun loadAiReviewSummary(media: MediaItem): Result<AiReviewSummary> =
        withContext(Dispatchers.IO) {
            val prefs = prefsRepo.preferencesFlow.first()
            val session = prefsRepo.sessionFlow.first()
            aiClient.fetchReviewSummary(
                apiBaseUrl = prefs.cinandroApiBaseUrl,
                mediaId = media.id,
                mediaType = media.mediaType,
                title = media.title,
                originalTitle = media.originalTitle,
                releaseYear = media.releaseYear,
                accessToken = session?.accessToken
            )
        }

    suspend fun sendPasswordReset(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        supabaseClient.sendPasswordResetEmail(prefs.supabaseUrl, prefs.supabaseAnonKey, email)
    }

    suspend fun connectTmdbAccount(username: String, password: String): Result<TmdbAccountSession> =
        withContext(Dispatchers.IO) {
            val prefs = prefsRepo.preferencesFlow.first()
            val result = tmdbClient.loginTmdbAccount(prefs.tmdbApiKey, username, password)
            result.onSuccess { session ->
                prefsRepo.saveTmdbAccountSession(session)
            }
            result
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
        if (prefs.tmdbApiKey.isBlank() || prefs.tmdbSessionId.isBlank() || prefs.tmdbAccountId <= 0) {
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
                    payload.ratedMovies.map { it.media } +
                    payload.ratedTv.map { it.media } +
                    payload.favorites
                ).distinctBy { it.mediaKey }
            if (allMedia.isNotEmpty()) {
                dao.insertMediaItems(allMedia.map { MediaEntity.fromDomain(it, now) })
            }

            val existingMap = dao.observeAllInteractions().first().associateBy { it.mediaKey }
            val toUpsert = mutableListOf<UserInteractionEntity>()

            for (wl in payload.watchlist) {
                val prev = existingMap[wl.mediaKey]
                toUpsert.add(
                    UserInteractionEntity(
                        mediaKey = wl.mediaKey,
                        mediaId = wl.id,
                        mediaType = wl.mediaType.apiValue,
                        isWatched = prev?.isWatched ?: false,
                        inWatchlist = true,
                        userRating = prev?.userRating,
                        userReview = prev?.userReview,
                        progressPositionMs = prev?.progressPositionMs ?: 0L,
                        progressDurationMs = prev?.progressDurationMs ?: 0L,
                        updatedAtMs = now
                    )
                )
            }
            for (rm in payload.ratedMovies) {
                val prev = existingMap[rm.media.mediaKey]
                toUpsert.add(
                    UserInteractionEntity(
                        mediaKey = rm.media.mediaKey,
                        mediaId = rm.media.id,
                        mediaType = MediaType.MOVIE.apiValue,
                        isWatched = true,
                        inWatchlist = false,
                        userRating = rm.userRating,
                        userReview = prev?.userReview,
                        progressPositionMs = 0L,
                        progressDurationMs = prev?.progressDurationMs ?: 0L,
                        updatedAtMs = now
                    )
                )
            }
            for (rt in payload.ratedTv) {
                val prev = existingMap[rt.media.mediaKey]
                toUpsert.add(
                    UserInteractionEntity(
                        mediaKey = rt.media.mediaKey,
                        mediaId = rt.media.id,
                        mediaType = MediaType.TV.apiValue,
                        isWatched = prev?.isWatched ?: false,
                        inWatchlist = prev?.inWatchlist ?: false,
                        userRating = rt.userRating,
                        userReview = prev?.userReview,
                        progressPositionMs = prev?.progressPositionMs ?: 0L,
                        progressDurationMs = prev?.progressDurationMs ?: 0L,
                        updatedAtMs = now
                    )
                )
            }
            if (toUpsert.isNotEmpty()) {
                dao.insertInteractions(toUpsert.distinctBy { it.mediaKey })
            }

            // Push local watchlist & rated items that weren't in TMDB lists
            val tmdbWlKeys = payload.watchlist.map { it.mediaKey }.toSet()
            val tmdbRatedKeys = (payload.ratedMovies.map { it.media.mediaKey } + payload.ratedTv.map { it.media.mediaKey }).toSet()
            var pushedCount = 0
            for (local in existingMap.values) {
                if (local.inWatchlist && local.mediaKey !in tmdbWlKeys) {
                    if (tmdbClient.pushTmdbWatchlist(prefs.tmdbApiKey, prefs.tmdbAccountId, prefs.tmdbSessionId, local.mediaId, MediaType.fromRaw(local.mediaType), true)) {
                        pushedCount++
                    }
                }
                val rating = local.userRating
                if (rating != null && rating > 0f && local.mediaKey !in tmdbRatedKeys) {
                    if (tmdbClient.pushTmdbRating(prefs.tmdbApiKey, prefs.tmdbSessionId, local.mediaId, MediaType.fromRaw(local.mediaType), rating)) {
                        pushedCount++
                    }
                }
            }

            TmdbAccountSyncSummary(
                pulledWatchedCount = payload.ratedMovies.size,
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
}
