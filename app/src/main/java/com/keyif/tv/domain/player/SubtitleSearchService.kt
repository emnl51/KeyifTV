package com.keyif.tv.domain.player

import android.util.Log
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.data.remote.NetworkClientProvider
import com.keyif.tv.domain.model.MediaType
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class OpenSubtitlesAddonResponse(
    val subtitles: List<OpenSubtitlesAddonEntry> = emptyList()
)

@Serializable
private data class OpenSubtitlesAddonEntry(
    val id: String = "",
    val url: String = "",
    val lang: String = ""
)

object SubtitleSearchService {

    private const val TAG = "SubtitleSearch"
    private const val OPENSUBTITLES_ADDON_BASE = "https://opensubtitles-v3.strem.io/subtitles"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun searchSubtitles(
        mediaType: MediaType,
        imdbId: String?,
        mediaTitle: String,
        season: Int,
        episode: Int,
        providerName: String,
        sessionSubtitles: List<ResolvedSubtitleTrack>,
        languageFilterCode: String = "",
        customQuery: String = "",
        httpClient: OkHttpClient = NetworkClientProvider.sharedOkHttp
    ): SubtitleSearchUiState = withContext(Dispatchers.IO) {
        val collected = linkedMapOf<String, SubtitleSearchResult>()

        // 1. Always include matching subtitles already supplied by the active CloudStream provider/links
        sessionSubtitles.filter { it.isSupported }.forEachIndexed { idx, track ->
            val normLang = Media3TrackInspector.normalizeLanguageCode(track.language)
            val displayLang = Media3TrackInspector.formatLanguageName(normLang, fallbackUnknown = track.label.ifBlank { "Bilinmeyen Dil" })
            val item = SubtitleSearchResult(
                id = "cs_${idx}_${track.url.hashCode()}",
                languageCode = normLang,
                languageLabel = displayLang,
                title = track.label.ifBlank { displayLang },
                downloadUrl = track.url,
                providerLabel = providerName.ifBlank { "CloudStream" },
                formatHint = shortFormatFromMime(track.mimeType)
            )
            collected[track.url] = item
        }

        val cleanImdb = imdbId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
        var remoteFailureMessage: String? = null

        // 2. Query public OpenSubtitles v3 addon catalog by real IMDB ID + season/episode
        if (cleanImdb != null) {
            val typeSegment = if (mediaType == MediaType.TV) "series" else "movie"
            val itemIdSegment = if (mediaType == MediaType.TV && season > 0 && episode > 0) {
                "$cleanImdb:$season:$episode"
            } else {
                cleanImdb
            }
            val requestUrl = "$OPENSUBTITLES_ADDON_BASE/$typeSegment/$itemIdSegment.json"
            try {
                val request = Request.Builder()
                    .url(requestUrl)
                    .get()
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        remoteFailureMessage = "Harici altyazı kataloğu yanıt vermedi (HTTP ${resp.code})"
                    } else {
                        val bodyText = resp.body?.string().orEmpty()
                        if (bodyText.isNotBlank()) {
                            val parsed = runCatching {
                                json.decodeFromString<OpenSubtitlesAddonResponse>(bodyText)
                            }.getOrNull()
                            parsed?.subtitles.orEmpty().forEachIndexed { idx, entry ->
                                val cleanUrl = entry.url.trim()
                                if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                                    return@forEachIndexed
                                }
                                if (collected.containsKey(cleanUrl)) return@forEachIndexed
                                val normLang = Media3TrackInspector.normalizeLanguageCode(entry.lang)
                                val displayLang = Media3TrackInspector.formatLanguageName(
                                    normLang,
                                    fallbackUnknown = entry.lang.ifBlank { "Bilinmeyen Dil" }
                                )
                                val titleText = buildString {
                                    append(mediaTitle.ifBlank { cleanImdb })
                                    if (mediaType == MediaType.TV && season > 0 && episode > 0) {
                                        append(" S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}")
                                    }
                                    if (entry.id.isNotBlank()) {
                                        append(" · #${entry.id.takeLast(6)}")
                                    }
                                }
                                collected[cleanUrl] = SubtitleSearchResult(
                                    id = "os_${idx}_${cleanUrl.hashCode()}",
                                    languageCode = normLang,
                                    languageLabel = displayLang,
                                    title = titleText,
                                    downloadUrl = cleanUrl,
                                    providerLabel = "OpenSubtitles",
                                    formatHint = inferFormatHintFromUrl(cleanUrl)
                                )
                            }
                        }
                    }
                }
            } catch (ioe: IOException) {
                Log.w(TAG, "Subtitle catalog request failed: ${ioe.javaClass.simpleName}")
                remoteFailureMessage = "Altyazı araması ağ hatası nedeniyle tamamlanamadı"
            }
        }

        val normalizedLangFilter = Media3TrackInspector.normalizeLanguageCode(languageFilterCode)
        val normalizedQuery = customQuery.trim().lowercase(Locale("tr", "TR"))

        val filtered = collected.values.filter { item ->
            val langMatches = if (normalizedLangFilter.isEmpty()) {
                true
            } else {
                matchesLanguageFamily(item.languageCode, normalizedLangFilter)
            }
            val queryMatches = if (normalizedQuery.isEmpty()) {
                true
            } else {
                item.title.lowercase(Locale("tr", "TR")).contains(normalizedQuery) ||
                    item.languageLabel.lowercase(Locale("tr", "TR")).contains(normalizedQuery) ||
                    item.providerLabel.lowercase(Locale("tr", "TR")).contains(normalizedQuery)
            }
            langMatches && queryMatches
        }.sortedWith(
            compareBy<SubtitleSearchResult> { priorityRank(it.languageCode) }
                .thenBy { it.providerLabel == "OpenSubtitles" }
                .thenBy { it.languageLabel }
        )

        val failureMsg = remoteFailureMessage
        if (filtered.isEmpty() && failureMsg != null) {
            return@withContext SubtitleSearchUiState.Error(failureMsg)
        }
        if (filtered.isEmpty() && cleanImdb == null && sessionSubtitles.isEmpty()) {
            return@withContext SubtitleSearchUiState.Error(
                "Harici altyazı araması için IMDB kimliği veya sağlayıcı altyazısı bulunamadı."
            )
        }

        val contextSummary = buildString {
            append(mediaTitle.ifBlank { "İçerik" })
            if (mediaType == MediaType.TV && season > 0 && episode > 0) {
                append(" · S${season.toString().padStart(2, '0')}B${episode.toString().padStart(2, '0')}")
            }
            if (cleanImdb != null) {
                append(" · $cleanImdb")
            }
            if (providerName.isNotBlank()) {
                append(" · $providerName")
            }
        }

        SubtitleSearchUiState.Results(
            items = filtered,
            querySummary = contextSummary
        )
    }

    private fun matchesLanguageFamily(candidateCode: String, targetCode: String): Boolean {
        if (candidateCode == targetCode) return true
        val trSet = setOf("tr", "tur")
        val enSet = setOf("en", "eng")
        return (candidateCode in trSet && targetCode in trSet) ||
            (candidateCode in enSet && targetCode in enSet)
    }

    private fun priorityRank(code: String): Int = when (code) {
        "tr", "tur" -> 0
        "en", "eng" -> 1
        else -> 2
    }

    private fun shortFormatFromMime(mime: String): String = when {
        mime.contains("subrip", ignoreCase = true) -> "SRT"
        mime.contains("vtt", ignoreCase = true) -> "WebVTT"
        mime.contains("ssa", ignoreCase = true) -> "ASS/SSA"
        mime.contains("ttml", ignoreCase = true) -> "TTML"
        else -> ""
    }

    private fun inferFormatHintFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            clean.endsWith(".srt") -> "SRT"
            clean.endsWith(".vtt") || clean.endsWith(".webvtt") -> "WebVTT"
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> "ASS/SSA"
            clean.endsWith(".ttml") -> "TTML"
            else -> ""
        }
    }
}
