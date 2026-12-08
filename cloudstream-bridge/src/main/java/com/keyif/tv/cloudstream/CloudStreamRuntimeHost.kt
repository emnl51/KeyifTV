package com.keyif.tv.cloudstream

import android.content.Context
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Shared runtime host bridging KeyifTV's memory-capped OkHttpClient to CloudStream's
 * `app` (`Requests`) client, managing an isolated in-memory CookieJar for provider
 * redirects/sessions, and enforcing URL / sensitive-header hygiene.
 */
object CloudStreamRuntimeHost {

    const val HOST_API_VERSION: Int = 1

    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val sensitiveHeaderKeys = setOf(
        "authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "proxy-authorization",
        "token"
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var configuredBaseOkHttp: OkHttpClient? = null

    @Volatile
    private var configuredCloudStreamOkHttp: OkHttpClient? = null

    @Volatile
    private var cachedRequests: Requests? = null

    private val inMemoryCookieJar = InMemoryCookieJar()

    val jacksonMapper: ObjectMapper by lazy {
        jacksonObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL, true)
    }

    private val responseParser = object : ResponseParser {
        override fun <T : Any> parse(text: String, kClass: KClass<T>): T {
            return jacksonMapper.readValue(text, kClass.java)
        }

        override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? {
            return runCatching { jacksonMapper.readValue(text, kClass.java) }.getOrNull()
        }

        override fun writeValueAsString(obj: Any): String {
            return jacksonMapper.writeValueAsString(obj)
        }
    }

    val okHttpClient: OkHttpClient
        get() = configuredCloudStreamOkHttp ?: configuredBaseOkHttp ?: OkHttpClient.Builder()
            .cookieJar(inMemoryCookieJar)
            .build()

    val niceHttpClient: Requests
        get() = cachedRequests ?: synchronized(this) {
            cachedRequests ?: buildRequests(okHttpClient).also { cachedRequests = it }
        }

    fun bindContext(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext ?: context
        }
    }

    fun getContextOrNull(): Context? = appContext

    fun clearCookies() {
        inMemoryCookieJar.clear()
    }

    @Synchronized
    fun initialize(sharedOkHttpClient: OkHttpClient) {
        if (configuredBaseOkHttp === sharedOkHttpClient && cachedRequests != null) return
        configuredBaseOkHttp = sharedOkHttpClient
        val csClient = if (sharedOkHttpClient.cookieJar === CookieJar.NO_COOKIES) {
            sharedOkHttpClient.newBuilder()
                .cookieJar(inMemoryCookieJar)
                .build()
        } else {
            sharedOkHttpClient
        }
        configuredCloudStreamOkHttp = csClient
        cachedRequests = buildRequests(csClient)
    }

    private fun buildRequests(client: OkHttpClient): Requests {
        val cookieEnabledClient = if (client.cookieJar === CookieJar.NO_COOKIES) {
            client.newBuilder()
                .cookieJar(inMemoryCookieJar)
                .build()
        } else {
            client
        }
        return Requests(
            baseClient = cookieEnabledClient,
            defaultHeaders = mapOf(
                "User-Agent" to DEFAULT_USER_AGENT,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,application/json;q=0.8,*/*;q=0.7",
                "Accept-Language" to "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7"
            ),
            responseParser = responseParser
        )
    }

    fun isSafeHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    fun isSupportedMediaOrWebUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
    }

    fun redactHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        return headers.mapValues { (k, v) ->
            if (k.trim().lowercase(Locale.ROOT) in sensitiveHeaderKeys) {
                "[REDACTED]"
            } else if (v.length > 64 && (k.contains("auth", true) || k.contains("token", true))) {
                "[REDACTED]"
            } else {
                v
            }
        }
    }

    fun redactUrlForLogs(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return "[invalid-url]"
        val query = uri.rawQuery
        return if (query.isNullOrBlank()) {
            "${uri.scheme}://${uri.host}${uri.rawPath.orEmpty()}"
        } else {
            "${uri.scheme}://${uri.host}${uri.rawPath.orEmpty()}?[query-redacted]"
        }
    }

    private class InMemoryCookieJar : CookieJar {
        private val cookiesByKey = ConcurrentHashMap<String, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                val key = cookieKey(cookie)
                if (cookie.expiresAt < now || cookie.value.isEmpty() && cookie.expiresAt <= now) {
                    cookiesByKey.remove(key)
                } else {
                    cookiesByKey[key] = cookie
                }
            }
            pruneExpired(now)
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val matching = mutableListOf<Cookie>()
            val iterator = cookiesByKey.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val cookie = entry.value
                if (cookie.expiresAt < now) {
                    iterator.remove()
                } else if (cookie.matches(url)) {
                    matching += cookie
                }
            }
            return matching
        }

        fun clear() {
            cookiesByKey.clear()
        }

        private fun pruneExpired(now: Long) {
            if (cookiesByKey.size <= MAX_CACHED_COOKIES) return
            val iterator = cookiesByKey.entries.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().value.expiresAt < now) {
                    iterator.remove()
                }
            }
        }

        private fun cookieKey(cookie: Cookie): String =
            "${cookie.domain.lowercase(Locale.ROOT)}|${cookie.path}|${cookie.name}"

        companion object {
            private const val MAX_CACHED_COOKIES = 512
        }
    }
}
