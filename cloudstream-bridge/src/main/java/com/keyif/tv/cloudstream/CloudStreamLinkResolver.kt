package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.Qualities
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

object CloudStreamLinkMapper {

    private data class SubtitleFormatSpec(
        val mimeType: String,
        val isSupported: Boolean,
        val formatFromUrlKnown: Boolean,
        val unsupportedReason: String? = null
    )

    private fun detectSubtitleFormat(url: String): SubtitleFormatSpec {
        val cleanPath = url.substringBefore('#').substringBefore('?').trim().lowercase(Locale.ROOT)
        val ext = cleanPath.substringAfterLast('/', "").substringAfterLast('.', "")
        return when (ext) {
            "vtt", "webvtt" -> SubtitleFormatSpec("text/vtt", isSupported = true, formatFromUrlKnown = true)
            "srt" -> SubtitleFormatSpec("application/x-subrip", isSupported = true, formatFromUrlKnown = true)
            "ass", "ssa" -> SubtitleFormatSpec("text/x-ssa", isSupported = true, formatFromUrlKnown = true)
            "ttml", "dfxp" -> SubtitleFormatSpec("application/ttml+xml", isSupported = true, formatFromUrlKnown = true)
            "xml" -> SubtitleFormatSpec("", isSupported = true, formatFromUrlKnown = false)
            "sub", "idx", "sup", "smi", "sami", "rt", "sbv", "usf" -> SubtitleFormatSpec(
                mimeType = "application/octet-stream",
                isSupported = false,
                formatFromUrlKnown = true,
                unsupportedReason = "Desteklenmeyen altyazı formatı (.${ext.uppercase(Locale.ROOT)})"
            )
            else -> {
                val fullLower = url.lowercase(Locale.ROOT)
                when {
                    Regex("([?&=./])(sub|idx|sup|smi|sami|rt|sbv|usf)([&#=]|$)").containsMatchIn(fullLower) -> {
                        val matched = Regex("([?&=./])(sub|idx|sup|smi|sami|rt|sbv|usf)([&#=]|$)")
                            .find(fullLower)?.groupValues?.getOrNull(2).orEmpty()
                        SubtitleFormatSpec(
                            mimeType = "application/octet-stream",
                            isSupported = false,
                            formatFromUrlKnown = true,
                            unsupportedReason = "Desteklenmeyen altyazı formatı (.${matched.uppercase(Locale.ROOT)})"
                        )
                    }
                    Regex("([?&=./])(vtt|webvtt)([&#=]|$)").containsMatchIn(fullLower) ->
                        SubtitleFormatSpec("text/vtt", isSupported = true, formatFromUrlKnown = true)
                    Regex("([?&=./])srt([&#=]|$)").containsMatchIn(fullLower) ->
                        SubtitleFormatSpec("application/x-subrip", isSupported = true, formatFromUrlKnown = true)
                    Regex("([?&=./])(ass|ssa)([&#=]|$)").containsMatchIn(fullLower) ->
                        SubtitleFormatSpec("text/x-ssa", isSupported = true, formatFromUrlKnown = true)
                    Regex("([?&=./])(ttml|dfxp)([&#=]|$)").containsMatchIn(fullLower) ->
                        SubtitleFormatSpec("application/ttml+xml", isSupported = true, formatFromUrlKnown = true)
                    else ->
                        // Never assume text/vtt for extensionless or tokenized URLs; sniff actual content on download.
                        SubtitleFormatSpec("", isSupported = true, formatFromUrlKnown = false)
                }
            }
        }
    }

    internal fun extractExplicitLinkLanguage(source: String, name: String): String {
        val combined = "$name $source".trim()
        if (combined.isBlank()) return ""
        val lower = combined.lowercase(Locale("tr", "TR"))
        return when {
            Regex("""\b(türkçe|turkce|tr)\s*(dublaj|dub|ses)\b|\bdublaj\s*(tr|türkçe|turkce)\b""").containsMatchIn(lower) ->
                "Türkçe Dublaj"
            Regex("""\b(türkçe|turkce|tr)\s*(altyazı|altyazılı|altyazili|sub)\b|\baltyazı(lı|li)?\s*(tr|türkçe|turkce)\b""").containsMatchIn(lower) ->
                "Türkçe Altyazılı"
            Regex("""\b(ingilizce|english|en|eng)\s*(dublaj|dub|ses|audio)\b""").containsMatchIn(lower) ->
                "İngilizce Dublaj"
            Regex("""\b(ingilizce|english|en|eng)\s*(altyazı|altyazılı|sub)\b""").containsMatchIn(lower) ->
                "İngilizce Altyazılı"
            Regex("""\b(almanca|deutsch|de)\s*(dublaj|dub)\b""").containsMatchIn(lower) ->
                "Almanca Dublaj"
            Regex("""\b(orijinal|original)\s*(dil|ses|audio)\b""").containsMatchIn(lower) ->
                "Orijinal Dil"
            Regex("""\bdual\s*(audio|ses|dil)?\b""").containsMatchIn(lower) ->
                "Çift Ses (Dual)"
            Regex("""\b(dublaj)\b""").containsMatchIn(lower) ->
                "Dublaj"
            Regex("""\b(altyazılı|altyazili)\b""").containsMatchIn(lower) ->
                "Altyazılı"
            else -> ""
        }
    }

    private fun mergeHeadersCaseInsensitive(
        baseHeaders: Map<String, String>,
        overrideHeaders: Map<String, String>,
        fallbackReferer: String,
        fallbackCookies: String?
    ): Triple<Map<String, String>, String, String?> {
        val merged = linkedMapOf<String, String>()
        fun putCaseInsensitive(key: String, value: String) {
            if (key.isBlank() || value.isBlank()) return
            val existingKey = merged.keys.firstOrNull { it.equals(key, ignoreCase = true) }
            if (existingKey != null && existingKey != key) {
                merged.remove(existingKey)
            }
            merged[key] = value
        }

        baseHeaders.forEach { (k, v) -> putCaseInsensitive(k.trim(), v.trim()) }
        overrideHeaders.forEach { (k, v) -> putCaseInsensitive(k.trim(), v.trim()) }

        val resolvedReferer = merged.entries
            .firstOrNull { it.key.equals("referer", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: fallbackReferer.trim()
        if (resolvedReferer.isNotBlank() && merged.keys.none { it.equals("referer", ignoreCase = true) }) {
            merged["Referer"] = resolvedReferer
        }

        val resolvedCookies = merged.entries
            .firstOrNull { it.key.equals("cookie", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: fallbackCookies?.trim()?.takeIf { it.isNotEmpty() }
        if (!resolvedCookies.isNullOrBlank() && merged.keys.none { it.equals("cookie", ignoreCase = true) }) {
            merged["Cookie"] = resolvedCookies
        }

        return Triple(merged.toMap(), resolvedReferer, resolvedCookies)
    }

    private fun mapSubtitlesWithContext(
        rawSubtitles: List<SubtitleFile>,
        inheritedHeaders: Map<String, String>,
        inheritedReferer: String,
        inheritedCookies: String?
    ): List<ResolvedSubtitleTrack> {
        return rawSubtitles
            .filter { CloudStreamRuntimeHost.isSupportedMediaOrWebUrl(it.url) }
            .distinctBy { it.url.trim() }
            .map { sub ->
                val urlClean = sub.url.trim()
                val formatSpec = detectSubtitleFormat(urlClean)
                val (mergedHeaders, resolvedReferer, resolvedCookies) = mergeHeadersCaseInsensitive(
                    baseHeaders = inheritedHeaders,
                    overrideHeaders = sub.headers.orEmpty(),
                    fallbackReferer = inheritedReferer,
                    fallbackCookies = inheritedCookies
                )
                val cleanLang = sub.lang.trim()
                ResolvedSubtitleTrack(
                    url = urlClean,
                    language = cleanLang.ifBlank { "und" },
                    label = cleanLang.ifBlank { "Altyazı" },
                    mimeType = formatSpec.mimeType,
                    headers = mergedHeaders,
                    referer = resolvedReferer,
                    cookies = resolvedCookies,
                    isSupported = formatSpec.isSupported,
                    unsupportedReason = formatSpec.unsupportedReason,
                    formatFromUrlKnown = formatSpec.formatFromUrlKnown
                )
            }
    }

    fun mapLinksAndSubtitles(
        providerId: String,
        providerName: String,
        rawLinks: List<ExtractorLink>,
        rawSubtitles: List<SubtitleFile>
    ): Pair<List<ResolvedCloudStreamLink>, List<ResolvedSubtitleTrack>> {
        val mappedLinks = rawLinks
            .filter { link ->
                link.type != ExtractorLinkType.TORRENT &&
                    link.type != ExtractorLinkType.MAGNET &&
                    link.type != ExtractorLinkType.NONE &&
                    CloudStreamRuntimeHost.isSupportedMediaOrWebUrl(link.url)
            }
            .distinctBy { "${it.url.trim()}|${it.quality}|${it.source}|${it.name}" }
            .mapIndexed { idx, link ->
                val cookieHeader = link.headers.entries
                    .firstOrNull { it.key.equals("cookie", ignoreCase = true) }
                    ?.value

                val isDirect = link.isM3u8 ||
                    link.isDash ||
                    link.type == ExtractorLinkType.M3U8 ||
                    link.type == ExtractorLinkType.DASH ||
                    link.type == ExtractorLinkType.VIDEO

                val streamTypeName = when {
                    link.isM3u8 || link.type == ExtractorLinkType.M3U8 -> "HLS (M3U8)"
                    link.isDash || link.type == ExtractorLinkType.DASH -> "DASH (MPD)"
                    else -> "Doğrudan Video"
                }

                val drmInfo = if (link is DrmExtractorLink && link.licenseUrl.isNotBlank()) {
                    ResolvedDrmInfo(
                        scheme = link.uuid,
                        licenseUrl = link.licenseUrl,
                        headers = link.keyRequestParameters
                    )
                } else {
                    null
                }

                val qualityStr = when {
                    link.quality >= Qualities.P2160.value -> "4K (2160p)"
                    link.quality >= Qualities.P1440.value -> "1440p"
                    link.quality >= Qualities.P1080.value -> "1080p"
                    link.quality >= Qualities.P720.value -> "720p"
                    link.quality >= Qualities.P480.value -> "480p"
                    link.quality >= Qualities.P360.value -> "360p"
                    link.quality > 0 && link.quality != Qualities.Unknown.value -> "${link.quality}p"
                    else -> "Oto"
                }

                val displaySource = link.source.ifBlank { providerName }
                val displayName = link.name.ifBlank { displaySource }
                val explicitLanguage = extractExplicitLinkLanguage(link.source, link.name)
                val linkSubtitles = mapSubtitlesWithContext(
                    rawSubtitles = rawSubtitles,
                    inheritedHeaders = link.headers,
                    inheritedReferer = link.referer,
                    inheritedCookies = cookieHeader
                )

                ResolvedCloudStreamLink(
                    id = "${providerId}_${idx}_${link.url.hashCode()}",
                    providerId = providerId,
                    providerName = providerName,
                    sourceName = displaySource,
                    label = displayName,
                    url = link.url.trim(),
                    referer = link.referer.trim(),
                    headers = link.headers,
                    cookies = cookieHeader,
                    quality = link.quality,
                    qualityLabel = qualityStr,
                    language = explicitLanguage,
                    streamTypeName = streamTypeName,
                    isDirectStream = isDirect,
                    subtitles = linkSubtitles,
                    drmConfig = drmInfo
                )
            }
            .sortedWith(
                compareByDescending<ResolvedCloudStreamLink> { it.isDirectStream }
                    .thenByDescending { it.quality }
                    .thenBy { it.sourceName.lowercase(Locale.ROOT) }
            )

        val primaryLink = mappedLinks.firstOrNull()
        val mappedSubtitles = primaryLink?.subtitles ?: mapSubtitlesWithContext(
            rawSubtitles = rawSubtitles,
            inheritedHeaders = emptyMap(),
            inheritedReferer = "",
            inheritedCookies = null
        )

        return mappedLinks to mappedSubtitles
    }
}

/**
 * Resolves playable links for a single selected `ProviderSearchResult` strictly on demand
 * via `MainAPI.load(url)` and `MainAPI.loadLinks(...)`.
 */
class CloudStreamLinkResolver(
    private val apiLookup: (String) -> MainAPI? = { CloudStreamProviderRegistry.getApiByName(it) },
    private val resolveTimeoutMs: Long = DEFAULT_RESOLVE_TIMEOUT_MS
) {
    private val tag = "CloudStreamLinkResolver"

    suspend fun resolveLinks(candidate: ProviderSearchResult): Result<LinkResolutionResult> {
        val api = apiLookup(candidate.providerId)
            ?: return Result.failure(IllegalStateException("${candidate.providerName} sağlayıcısı yüklü değil"))

        val redactedUrl = CloudStreamRuntimeHost.redactUrlForLogs(candidate.url)
        BridgeLog.d(
            tag,
            "resolveLinks start: provider=${candidate.providerName} target=$redactedUrl " +
                "S${candidate.season}E${candidate.episode}"
        )

        return try {
            val resolved = withTimeout(resolveTimeoutMs) {
                val loadResponse = api.load(candidate.url)
                    ?: error("${candidate.providerName} içerik detayını yükleyemedi")

                val warnings = mutableListOf<String>()
                val targetData = selectPlayableData(
                    loadResponse = loadResponse,
                    targetSeason = candidate.season,
                    targetEpisode = candidate.episode,
                    warnings = warnings
                )

                val collectedLinks = CopyOnWriteArrayList<ExtractorLink>()
                val collectedSubs = CopyOnWriteArrayList<SubtitleFile>()

                val loadedOk = api.loadLinks(
                    data = targetData,
                    isCasting = false,
                    subtitleCallback = { sub -> collectedSubs.add(sub) },
                    callback = { link -> collectedLinks.add(link) }
                )

                val (links, subtitles) = CloudStreamLinkMapper.mapLinksAndSubtitles(
                    providerId = candidate.providerId,
                    providerName = candidate.providerName,
                    rawLinks = collectedLinks.toList(),
                    rawSubtitles = collectedSubs.toList()
                )

                BridgeLog.d(
                    tag,
                    "resolveLinks done: provider=${candidate.providerName} loadedType=${loadResponse.javaClass.simpleName} " +
                        "rawLinks=${collectedLinks.size} mappedLinks=${links.size} subs=${subtitles.size} loadedOk=$loadedOk"
                )

                if (!loadedOk && links.isEmpty()) {
                    error("${candidate.providerName} bu içerik için oynatılabilir bağlantı döndürmedi")
                }

                LinkResolutionResult(
                    providerId = candidate.providerId,
                    providerName = candidate.providerName,
                    loadedTitle = loadResponse.name.ifBlank { candidate.title },
                    targetSeason = candidate.season,
                    targetEpisode = candidate.episode,
                    links = links,
                    subtitles = subtitles,
                    loadResponse = loadResponse,
                    warnings = warnings
                )
            }
            Result.success(resolved)
        } catch (tce: TimeoutCancellationException) {
            BridgeLog.w(tag, "resolveLinks timeout: provider=${candidate.providerName} target=$redactedUrl")
            Result.failure(IllegalStateException("${candidate.providerName} bağlantı çözümleme zaman aşımına uğradı", tce))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            BridgeLog.e(
                tag,
                "resolveLinks error: provider=${candidate.providerName} target=$redactedUrl reason=${t.message?.take(120)}",
                t
            )
            Result.failure(t)
        }
    }

    private fun selectPlayableData(
        loadResponse: LoadResponse,
        targetSeason: Int,
        targetEpisode: Int,
        warnings: MutableList<String>
    ): String {
        return when (loadResponse) {
            is MovieLoadResponse -> loadResponse.dataUrl.ifBlank { loadResponse.url }
            is LiveStreamLoadResponse -> loadResponse.dataUrl.ifBlank { loadResponse.url }
            is TvSeriesLoadResponse -> pickEpisodeData(
                episodes = loadResponse.episodes,
                targetSeason = targetSeason,
                targetEpisode = targetEpisode,
                warnings = warnings
            )
            is AnimeLoadResponse -> {
                val allEpisodes = loadResponse.episodes.values.flatten()
                pickEpisodeData(
                    episodes = allEpisodes,
                    targetSeason = targetSeason,
                    targetEpisode = targetEpisode,
                    warnings = warnings
                )
            }
            else -> loadResponse.url
        }
    }

    private fun pickEpisodeData(
        episodes: List<Episode>,
        targetSeason: Int,
        targetEpisode: Int,
        warnings: MutableList<String>
    ): String {
        if (episodes.isEmpty()) {
            error("Sağlayıcıda oynatılabilir bölüm bulunamadı")
        }
        val validEpisodes = episodes.filter { it.data.isNotBlank() }
        if (validEpisodes.isEmpty()) {
            error("Bölümler için geçerli veri bağlantısı bulunamadı")
        }

        if (targetSeason > 0 && targetEpisode > 0) {
            val exact = validEpisodes.firstOrNull {
                it.season == targetSeason && it.episode == targetEpisode
            }
            if (exact != null) return exact.data
        }

        if (targetEpisode > 0) {
            val epOnly = validEpisodes.firstOrNull {
                (it.season == null || it.season == 1 || it.season == targetSeason) &&
                    it.episode == targetEpisode
            } ?: validEpisodes.firstOrNull { it.episode == targetEpisode }
            if (epOnly != null) return epOnly.data

            val positional = validEpisodes.getOrNull(targetEpisode - 1)
            if (positional != null && targetSeason <= 1) {
                warnings += "Bölüm numarası açıkça eşleşmedi, sıra konumu (B$targetEpisode) kullanıldı."
                return positional.data
            }
        }

        if (targetSeason == 0 && targetEpisode == 0) {
            warnings += "Sezon/bölüm seçilmediği için ilk bölüm açıldı."
            return validEpisodes.first().data
        }

        error("İstenen S${targetSeason}B${targetEpisode} bölümü sağlayıcıda bulunamadı")
    }

    companion object {
        const val DEFAULT_RESOLVE_TIMEOUT_MS = 25_000L
    }
}
