package com.lagradost.cloudstream3

import java.util.Locale

enum class TvType {
    Movie,
    AnimeMovie,
    TvSeries,
    Cartoon,
    Anime,
    OVA,
    Torrent,
    Documentary,
    AsianDrama,
    Live,
    Others,
    NSFW,
    Audio,
    AudioBook,
    CustomMedia,
    Podcast
}

enum class DubStatus(val id: Int) {
    None(-1),
    Dubbed(1),
    Subbed(0)
}

enum class ShowStatus {
    Completed,
    Ongoing
}

enum class SearchQuality {
    Cam,
    CamRip,
    HdCam,
    Telesync,
    Workprint,
    Telecine,
    HQ,
    HD,
    HDR,
    BlueRay,
    DVD,
    SD,
    FourK,
    UHD,
    WebRip
}

enum class Qualities(val value: Int) {
    Unknown(400),
    P144(144),
    P240(240),
    P360(360),
    P480(480),
    P720(720),
    P1080(1080),
    P1440(1440),
    P2160(2160);

    companion object {
        fun getQualityFromName(quality: String?): Int {
            val norm = quality?.trim()?.lowercase(Locale.ROOT) ?: return Unknown.value
            return when {
                norm.contains("2160") || norm.contains("4k") || norm.contains("uhd") -> P2160.value
                norm.contains("1440") || norm.contains("2k") -> P1440.value
                norm.contains("1080") || norm.contains("fhd") -> P1080.value
                norm.contains("720") || norm.contains("hd") -> P720.value
                norm.contains("480") -> P480.value
                norm.contains("360") -> P360.value
                norm.contains("240") -> P240.value
                norm.contains("144") -> P144.value
                else -> Unknown.value
            }
        }
    }
}

fun getQualityFromName(quality: String?): Int = Qualities.getQualityFromName(quality)

class Score private constructor(val raw: Int) {
    fun toDouble(): Double = raw / 1000.0
    fun toFloat(): Float = raw / 1000f

    override fun equals(other: Any?): Boolean = other is Score && other.raw == raw
    override fun hashCode(): Int = raw
    override fun toString(): String = toDouble().toString()

    companion object {
        fun from10(value: Double?): Score? =
            value?.takeIf { !it.isNaN() }?.let { Score((it * 1000).toInt()) }

        fun from10(value: Float?): Score? =
            value?.takeIf { !it.isNaN() }?.let { Score((it.toDouble() * 1000).toInt()) }

        fun from10(value: Int?): Score? =
            value?.let { Score(it * 1000) }

        fun from10(value: String?): Score? =
            value?.trim()?.replace(',', '.')?.toDoubleOrNull()?.let { d: Double -> from10(d) }

        fun from100(value: Double?): Score? =
            value?.takeIf { !it.isNaN() }?.let { Score((it * 100).toInt()) }

        fun from100(value: Float?): Score? =
            value?.takeIf { !it.isNaN() }?.let { Score((it.toDouble() * 100).toInt()) }

        fun from100(value: Int?): Score? =
            value?.let { Score(it * 100) }

        fun from100(value: String?): Score? =
            value?.trim()?.replace(',', '.')?.toDoubleOrNull()?.let { d: Double -> from100(d) }

        fun from(value: Number?, max: Number = 10): Score? {
            if (value == null) return null
            val ratio = value.toDouble() / max.toDouble().coerceAtLeast(1.0)
            return Score((ratio * 10_000).toInt())
        }
    }
}

class ErrorLoadingException(message: String? = null) : Exception(message)

data class Actor(
    val name: String,
    val image: String? = null
)

data class ActorData(
    val actor: Actor,
    val role: ActorRole? = null,
    val roleString: String? = null,
    val voiceActor: Actor? = null
)

enum class ActorRole {
    Main,
    Supporting,
    Background
}

enum class VPNStatus {
    None,
    MightBeNeeded,
    Torrent
}

enum class ProviderType {
    MetaProvider,
    CustomMedia
}

interface SearchResponse {
    var name: String
    var url: String
    var apiName: String
    var type: TvType?
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var id: Int?
    var quality: SearchQuality?
    var score: Score?
}

data class MovieSearchResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType? = TvType.Movie,
    override var posterUrl: String? = null,
    var year: Int? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class TvSeriesSearchResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType? = TvType.TvSeries,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var episodes: Map<DubStatus, Int>? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class AnimeSearchResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType? = TvType.Anime,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var dubStatus: EnumSetWrapper? = null,
    var episodes: Map<DubStatus, Int>? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    var otherName: String? = null,
    override var score: Score? = null
) : SearchResponse {
    class EnumSetWrapper(val set: Set<DubStatus>)
}

data class LiveSearchResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType? = TvType.Live,
    override var posterUrl: String? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    var lang: String? = null,
    override var score: Score? = null
) : SearchResponse

data class SearchResponseList(
    val items: List<SearchResponse>,
    val hasNext: Boolean = false
) : List<SearchResponse> by items

data class MainPageData(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

fun mainPageOf(vararg pairs: Pair<String, String>): List<MainPageData> =
    pairs.map { MainPageData(name = it.second, data = it.first) }

data class HomePageList(
    val name: String,
    val list: List<SearchResponse>,
    val isHorizontalImages: Boolean = false
)

data class HomePageResponse(
    val items: List<HomePageList>,
    val hasNext: Boolean = false
)

fun newHomePageResponse(
    name: String,
    list: List<SearchResponse>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(
    items = listOf(HomePageList(name = name, list = list)),
    hasNext = hasNext
)

fun newHomePageResponse(
    list: HomePageList,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(
    items = listOf(list),
    hasNext = hasNext
)

fun newHomePageResponse(
    list: List<HomePageList>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(
    items = list,
    hasNext = hasNext
)

data class NextAiring(
    val episode: Int,
    val unixTime: Long,
    val season: Int? = null
)

interface LoadResponse {
    var name: String
    var url: String
    var apiName: String
    var type: TvType
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var backgroundPosterUrl: String?
    var year: Int?
    var plot: String?
    var score: Score?
    var tags: List<String>?
    var duration: Int?
    var trailers: MutableList<TrailerData>
    var recommendations: List<SearchResponse>?
    var actors: List<ActorData>?
    var comingSoon: Boolean
    var contentRating: String?
    var syncData: MutableMap<String, String>
    var uniqueUrl: String

    companion object {
        private val imdbRegex = Regex("(tt\\d{5,})")

        fun LoadResponse.addImdbId(id: String?) {
            val match = id?.let { imdbRegex.find(it)?.groupValues?.getOrNull(1) ?: it.trim() }
            if (!match.isNullOrBlank()) {
                syncData["imdb"] = match
            }
        }

        fun LoadResponse.getImdbId(): String? = syncData["imdb"]?.takeIf { it.isNotBlank() }

        fun LoadResponse.addTMDbId(id: String?) {
            if (!id.isNullOrBlank()) {
                syncData["tmdb"] = id.trim()
            }
        }

        fun LoadResponse.getTMDbId(): String? = syncData["tmdb"]?.takeIf { it.isNotBlank() }

        fun LoadResponse.addAniListId(id: Int?) {
            if (id != null && id > 0) syncData["anilist"] = id.toString()
        }

        fun LoadResponse.addMalId(id: Int?) {
            if (id != null && id > 0) syncData["mal"] = id.toString()
        }

        suspend fun LoadResponse.addTrailer(
            url: String?,
            referer: String? = null,
            raw: Boolean = false
        ) {
            if (!url.isNullOrBlank()) {
                trailers.add(TrailerData(url, referer = referer, raw = raw, headers = emptyMap()))
            }
        }

        suspend fun LoadResponse.addTrailer(urls: List<String>?) {
            (urls as? List<*>)?.forEach { item ->
                when (item) {
                    is String -> addTrailer(item)
                    is TrailerData -> trailers.add(item)
                }
            }
        }

        private fun parseActorData(item: Any?): ActorData? = when (item) {
            null -> null
            is ActorData -> item
            is Actor -> ActorData(actor = item)
            is String -> item.trim().takeIf { it.isNotEmpty() }?.let { ActorData(Actor(it)) }
            is Pair<*, *> -> {
                val actor = when (val first = item.first) {
                    is Actor -> first
                    is String -> first.trim().takeIf { it.isNotEmpty() }?.let { Actor(it) }
                    else -> null
                }
                if (actor == null) {
                    null
                } else {
                    when (val second = item.second) {
                        is ActorRole -> ActorData(actor = actor, role = second)
                        is String -> ActorData(actor = actor, roleString = second)
                        is Actor -> ActorData(actor = actor, voiceActor = second)
                        else -> ActorData(actor = actor, roleString = second?.toString())
                    }
                }
            }
            else -> null
        }

        @JvmName("addActors")
        fun LoadResponse.addActors(actorsList: List<Pair<Actor, String?>>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        @JvmName("addActorNames")
        fun LoadResponse.addActors(actorsList: List<String>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        @JvmName("addActorsRole")
        fun LoadResponse.addActors(actorsList: List<Pair<Actor, ActorRole?>>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        @JvmName("addActorsOnly")
        fun LoadResponse.addActors(actorsList: List<Actor>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        @JvmName("addActorsData")
        fun LoadResponse.addActors(actorsList: List<ActorData>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        @JvmName("addActorsStringPair")
        fun LoadResponse.addActors(actorsList: List<Pair<String, String?>>?) {
            if (actorsList != null) {
                actors = (actorsList as List<*>).mapNotNull(::parseActorData)
            }
        }

        fun LoadResponse.addDuration(input: String?) {
            val mins = getDurationFromString(input)
            if (mins != null) duration = mins
        }

        fun LoadResponse.addScore(value: Score?) {
            if (value != null) score = value
        }

        fun LoadResponse.addRating(rating: String?) {
            if (!rating.isNullOrBlank()) contentRating = rating
        }
    }
}

data class TrailerData(
    val extractorUrl: String,
    val referer: String? = null,
    val raw: Boolean = false,
    val headers: Map<String, String> = emptyMap()
)

data class Episode(
    var data: String,
    var name: String? = null,
    var season: Int? = null,
    var episode: Int? = null,
    var posterUrl: String? = null,
    var score: Score? = null,
    var rating: Int? = null,
    var description: String? = null,
    var date: Long? = null,
    var runTime: Int? = null
)

data class MovieLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.Movie,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var contentRating: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var backgroundPosterUrl: String? = null,
    override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var uniqueUrl: String = url
) : LoadResponse

data class TvSeriesLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.TvSeries,
    var episodes: List<Episode> = emptyList(),
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    var showStatus: ShowStatus? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var contentRating: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var backgroundPosterUrl: String? = null,
    var nextAiring: NextAiring? = null,
    override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var uniqueUrl: String = url
) : LoadResponse

data class AnimeLoadResponse(
    var engName: String? = null,
    var japName: String? = null,
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.Anime,
    var episodes: MutableMap<DubStatus, List<Episode>> = mutableMapOf(),
    var showStatus: ShowStatus? = null,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var contentRating: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var backgroundPosterUrl: String? = null,
    var nextAiring: NextAiring? = null,
    override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var uniqueUrl: String = url
) : LoadResponse

data class LiveStreamLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var type: TvType = TvType.Live,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var contentRating: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var backgroundPosterUrl: String? = null,
    override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var uniqueUrl: String = url
) : LoadResponse

data class SubtitleFile(
    var lang: String,
    var url: String,
    var headers: Map<String, String>? = null
)

fun imdbUrlToId(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return Regex("(tt\\d{5,})").find(url)?.groupValues?.getOrNull(1)
}

fun getDurationFromString(duration: String?): Int? {
    val raw = duration?.trim() ?: return null
    val num = Regex("(\\d+)").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
    return if (raw.contains("hr", ignoreCase = true) || raw.contains("saat", ignoreCase = true)) {
        num * 60
    } else {
        num
    }
}

fun SearchResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
    this.posterUrl = url
    this.posterHeaders = headers
}

fun LoadResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
    this.posterUrl = url
    this.posterHeaders = headers
}
