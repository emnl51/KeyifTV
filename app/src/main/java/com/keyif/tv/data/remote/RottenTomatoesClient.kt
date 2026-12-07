package com.keyif.tv.data.remote

import android.util.Log
import com.keyif.tv.config.ProjectApiConfig
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.RottenTomatoesScores
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import com.keyif.tv.domain.cache.BoundedLruCache
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

private const val RT_TAG = "RottenTomatoesClient"
private const val RT_BASE_URL = ProjectApiConfig.ROTTEN_TOMATOES_BASE_URL

class RottenTomatoesClient(
    sharedClient: HttpClient? = null
) {

    private val client = sharedClient ?: HttpClient(OkHttp) {
        followRedirects = true
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 8_000
        }
    }

    private val cache = BoundedLruCache<String, RottenTomatoesScores>(maxEntries = 72)

    fun clearCache() {
        cache.clear()
    }

    fun trimCache() {
        cache.trimTo(24)
    }

    suspend fun fetchScores(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        originalTitle: String,
        releaseYear: Int
    ): Result<RottenTomatoesScores> {
        val cacheKey = "${mediaType.apiValue}_$mediaId"
        cache[cacheKey]?.let { return Result.success(it) }

        return try {
            val candidateUrls = buildCandidateUrls(
                mediaType = mediaType,
                title = title,
                originalTitle = originalTitle,
                releaseYear = releaseYear
            )

            for (url in candidateUrls) {
                val parsed = fetchAndParseDetailPage(url, releaseYear)
                if (parsed != null && parsed.found) {
                    cache.put(cacheKey, parsed)
                    return Result.success(parsed)
                }
            }

            // Fall back to Rotten Tomatoes search page using original title first, then local title
            val searchQueries = listOfNotNull(
                originalTitle.trim().takeIf { it.isNotBlank() },
                title.trim().takeIf { it.isNotBlank() }
            ).distinct()

            for (query in searchQueries) {
                val searchMatchUrl = searchBestMatchUrl(
                    query = query,
                    mediaType = mediaType,
                    releaseYear = releaseYear
                ) ?: continue

                val parsed = fetchAndParseDetailPage(searchMatchUrl, releaseYear)
                if (parsed != null && parsed.found) {
                    cache.put(cacheKey, parsed)
                    return Result.success(parsed)
                }
            }

            val notFound = RottenTomatoesScores(found = false)
            cache.put(cacheKey, notFound)
            Result.success(notFound)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(RT_TAG, "Rotten Tomatoes lookup failed for $title", e)
            Result.failure(e)
        }
    }

    private fun buildCandidateUrls(
        mediaType: MediaType,
        title: String,
        originalTitle: String,
        releaseYear: Int
    ): List<String> {
        val prefix = if (mediaType == MediaType.TV) "tv" else "m"
        val titles = listOfNotNull(
            originalTitle.trim().takeIf { it.isNotBlank() },
            title.trim().takeIf { it.isNotBlank() }
        ).distinct()

        val urls = linkedSetOf<String>()
        for (candidateTitle in titles) {
            val slug = toRottenTomatoesSlug(candidateTitle)
            if (slug.isBlank()) continue
            if (mediaType == MediaType.MOVIE && releaseYear > 1900) {
                urls.add("$RT_BASE_URL/$prefix/${slug}_$releaseYear")
                urls.add("$RT_BASE_URL/$prefix/$slug")
            } else {
                urls.add("$RT_BASE_URL/$prefix/$slug")
                if (releaseYear > 1900) {
                    urls.add("$RT_BASE_URL/$prefix/${slug}_$releaseYear")
                }
            }
        }
        return urls.toList()
    }

    private suspend fun fetchAndParseDetailPage(
        url: String,
        expectedYear: Int
    ): RottenTomatoesScores? {
        val response = runCatching {
            client.get(url) {
                header(
                    HttpHeaders.UserAgent,
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                header(HttpHeaders.Accept, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
            }
        }.getOrNull() ?: return null

        if (!response.status.isSuccess()) return null
        val html = response.bodyAsText()
        if (html.isBlank()) return null

        // Avoid wrong-year homonym hits when RT redirects/serves a different remake year
        if (expectedYear > 1900 && !url.endsWith("_$expectedYear")) {
            val detectedYear = extractReleaseYear(html)
            if (detectedYear != null && abs(detectedYear - expectedYear) > 2) {
                return null
            }
        }

        return parseDetailHtml(html, url)
    }

    private suspend fun searchBestMatchUrl(
        query: String,
        mediaType: MediaType,
        releaseYear: Int
    ): String? {
        val response = runCatching {
            client.get("$RT_BASE_URL/search") {
                parameter("search", query)
                header(
                    HttpHeaders.UserAgent,
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                header(HttpHeaders.Accept, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
            }
        }.getOrNull() ?: return null

        if (!response.status.isSuccess()) return null
        val html = response.bodyAsText()
        if (html.isBlank()) return null

        val pathPrefix = if (mediaType == MediaType.TV) "/tv/" else "/m/"
        val rowRegex = Regex(
            "<search-page-media-row([^>]*)>(.*?)</search-page-media-row>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val hrefRegex = Regex("""href=["']((?:https?://www\.rottentomatoes\.com)?$pathPrefix[^"'?#]+)["']""")
        val yearAttrRegex = Regex("""releaseyear=["'](\d{4})["']""", RegexOption.IGNORE_CASE)

        val candidates = mutableListOf<Pair<Int, String>>()
        for (match in rowRegex.findAll(html)) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            val rawHref = hrefRegex.find(body)?.groupValues?.get(1) ?: continue
            val fullUrl = if (rawHref.startsWith("http")) rawHref else "$RT_BASE_URL$rawHref"
            val rowYear = yearAttrRegex.find(attrs)?.groupValues?.get(1)?.toIntOrNull()
            val score = when {
                releaseYear > 1900 && rowYear == releaseYear -> 100
                releaseYear > 1900 && rowYear != null && abs(rowYear - releaseYear) <= 1 -> 80
                releaseYear > 1900 && rowYear != null && abs(rowYear - releaseYear) > 2 -> 0
                else -> 50
            }
            if (score > 0) {
                candidates.add(score to fullUrl)
            }
        }

        if (candidates.isNotEmpty()) {
            return candidates.maxByOrNull { it.first }?.second
        }

        // Fallback: direct anchor scan for /m/... or /tv/...
        val directHref = hrefRegex.find(html)?.groupValues?.get(1) ?: return null
        return if (directHref.startsWith("http")) directHref else "$RT_BASE_URL$directHref"
    }

    private fun parseDetailHtml(html: String, url: String): RottenTomatoesScores? {
        val criticsScore = extractScore(
            html,
            listOf(
                Regex(""""criticsScore"\s*:\s*\{[^}]*"score"\s*:\s*"?(\d{1,3})"?"""),
                Regex(""""criticsAll"\s*:\s*\{[^}]*"score"\s*:\s*(\d{1,3})"""),
                Regex("""tomatometerscore=["'](\d{1,3})["']""", RegexOption.IGNORE_CASE),
                Regex("""<rt-text[^>]*slot=["']criticsScore["'][^>]*>\s*(\d{1,3})%?\s*</rt-text>""", RegexOption.IGNORE_CASE),
                Regex("""data-qa=["']tomatometer["'][^>]*>\s*(\d{1,3})%""", RegexOption.IGNORE_CASE)
            )
        )

        val audienceScore = extractScore(
            html,
            listOf(
                Regex(""""audienceScore"\s*:\s*\{[^}]*"score"\s*:\s*"?(\d{1,3})"?"""),
                Regex(""""audienceAll"\s*:\s*\{[^}]*"score"\s*:\s*(\d{1,3})"""),
                Regex("""audiencescore=["'](\d{1,3})["']""", RegexOption.IGNORE_CASE),
                Regex("""<rt-text[^>]*slot=["']audienceScore["'][^>]*>\s*(\d{1,3})%?\s*</rt-text>""", RegexOption.IGNORE_CASE),
                Regex("""data-qa=["']audience-score["'][^>]*>\s*(\d{1,3})%""", RegexOption.IGNORE_CASE)
            )
        )

        if (criticsScore == null && audienceScore == null) {
            return null
        }

        val certified = Regex(""""criticsScore"\s*:\s*\{[^}]*"certified"\s*:\s*true""").containsMatchIn(html) ||
            Regex("""tomatometerstate=["']certified[-_ ]fresh["']""", RegexOption.IGNORE_CASE).containsMatchIn(html)
        val criticsState = when {
            certified -> "certified_fresh"
            criticsScore != null && criticsScore >= 60 -> "fresh"
            criticsScore != null -> "rotten"
            else -> null
        }

        val consensus = extractConsensus(html)

        return RottenTomatoesScores(
            found = true,
            criticsScore = criticsScore,
            criticsState = criticsState,
            audienceScore = audienceScore,
            consensus = consensus,
            url = url
        )
    }

    private fun extractScore(html: String, patterns: List<Regex>): Int? {
        for (regex in patterns) {
            val raw = regex.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (raw != null && raw in 0..100) {
                return raw
            }
        }
        return null
    }

    private fun extractConsensus(html: String): String? {
        val jsonPatterns = listOf(
            Regex(""""criticsConsensus"\s*:\s*"((?:[^"\\]|\\.)+)""""),
            Regex("""<div[^>]*id=["']critics-consensus["'][^>]*>.*?<p[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)),
            Regex("""<p[^>]*data-qa=["']critics-consensus["'][^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        )
        for (regex in jsonPatterns) {
            val raw = regex.find(html)?.groupValues?.getOrNull(1) ?: continue
            val cleaned = cleanHtmlText(raw)
            if (cleaned.length >= 12) {
                return cleaned
            }
        }
        return null
    }

    private fun extractReleaseYear(html: String): Int? {
        val patterns = listOf(
            Regex(""""datePublished"\s*:\s*"(\d{4})"""),
            Regex("""<title>[^<]*\((\d{4})\)[^<]*</title>""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val year = regex.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (year != null && year in 1900..2035) return year
        }
        return null
    }

    private fun cleanHtmlText(raw: String): String {
        val unescapedJson = raw
            .replace("\\u003C", "<")
            .replace("\\u003E", ">")
            .replace("\\u0027", "'")
            .replace("\\\"", "\"")
            .replace("\\n", " ")
        return unescapedJson
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&rsquo;", "'")
            .replace("&lsquo;", "'")
            .replace("&ldquo;", "\"")
            .replace("&rdquo;", "\"")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun toRottenTomatoesSlug(title: String): String {
        val normalized = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
            .replace("ı", "i")
            .replace("&", " and ")
            .replace("'", "")
            .replace("’", "")
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return normalized
    }
}
