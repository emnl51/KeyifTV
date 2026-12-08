package com.keyif.tv.cloudstream

import android.content.Context
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import java.net.URI
import java.util.Locale
import kotlin.reflect.KClass
import okhttp3.OkHttpClient

/**
 * Shared runtime host bridging KeyifTV's memory-capped OkHttpClient to CloudStream's
 * `app` (`Requests`) client and enforcing URL / sensitive-header hygiene.
 */
object CloudStreamRuntimeHost {

    const val HOST_API_VERSION: Int = 1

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
    private var configuredOkHttp: OkHttpClient? = null

    @Volatile
    private var cachedRequests: Requests? = null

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
        get() = configuredOkHttp ?: OkHttpClient()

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

    @Synchronized
    fun initialize(sharedOkHttpClient: OkHttpClient) {
        if (configuredOkHttp === sharedOkHttpClient && cachedRequests != null) return
        configuredOkHttp = sharedOkHttpClient
        cachedRequests = buildRequests(sharedOkHttpClient)
    }

    private fun buildRequests(client: OkHttpClient): Requests {
        return Requests(
            baseClient = client,
            defaultHeaders = mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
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
}
