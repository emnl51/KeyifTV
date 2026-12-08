package com.lagradost.cloudstream3.utils

import android.util.Log
import com.keyif.tv.cloudstream.CloudStreamExtractorRegistry
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

enum class ExtractorLinkType {
    VIDEO,
    M3U8,
    DASH,
    TORRENT,
    MAGNET,
    NONE
}

val INFER_TYPE: ExtractorLinkType? = null

object DRMSystems {
    const val widevine = "widevine"
    const val playready = "playready"
    const val clearkey = "clearkey"
}

open class ExtractorLink(
    open var source: String,
    open var name: String,
    open var url: String,
    open var referer: String,
    open var quality: Int,
    open var type: ExtractorLinkType = ExtractorLinkType.VIDEO,
    open var headers: Map<String, String> = mapOf(),
    open var extractorData: String? = null
) {
    val isM3u8: Boolean
        get() = type == ExtractorLinkType.M3U8 || url.contains(".m3u8", ignoreCase = true)
    val isDash: Boolean
        get() = type == ExtractorLinkType.DASH || url.contains(".mpd", ignoreCase = true)
}

data class DrmExtractorLink(
    override var source: String,
    override var name: String,
    override var url: String,
    override var referer: String,
    override var quality: Int,
    override var type: ExtractorLinkType = ExtractorLinkType.DASH,
    override var headers: Map<String, String> = emptyMap(),
    override var extractorData: String? = null,
    val kid: String? = null,
    val key: String? = null,
    val uuid: String = DRMSystems.widevine,
    val kty: String = "oct",
    val keyRequestParameters: HashMap<String, String> = hashMapOf(),
    val licenseUrl: String = ""
) : ExtractorLink(
    source = source,
    name = name,
    url = url,
    referer = referer,
    quality = quality,
    type = type,
    headers = headers,
    extractorData = extractorData
)

class ExtractorLinkBuilder(
    var source: String,
    var name: String,
    var url: String,
    var type: ExtractorLinkType
) {
    var referer: String = ""
    var quality: Int = Qualities.Unknown.value
    var headers: Map<String, String> = emptyMap()
    var extractorData: String? = null

    fun build(): ExtractorLink = ExtractorLink(
        source = source,
        name = name,
        url = url,
        referer = referer,
        quality = quality,
        type = type,
        headers = headers,
        extractorData = extractorData
    )
}

class DrmExtractorLinkBuilder(
    var source: String,
    var name: String,
    var url: String,
    var type: ExtractorLinkType,
    var uuid: String
) {
    var referer: String = ""
    var quality: Int = Qualities.Unknown.value
    var headers: Map<String, String> = emptyMap()
    var extractorData: String? = null
    var kid: String? = null
    var key: String? = null
    var kty: String = "oct"
    var keyRequestParameters: HashMap<String, String> = hashMapOf()
    var licenseUrl: String = ""

    fun build(): DrmExtractorLink = DrmExtractorLink(
        source = source,
        name = name,
        url = url,
        referer = referer,
        quality = quality,
        type = type,
        headers = headers,
        extractorData = extractorData,
        kid = kid,
        key = key,
        uuid = uuid,
        kty = kty,
        keyRequestParameters = keyRequestParameters,
        licenseUrl = licenseUrl
    )
}

fun inferLinkTypeFromUrl(url: String): ExtractorLinkType {
    val lower = url.lowercase()
    return when {
        lower.startsWith("magnet:") -> ExtractorLinkType.MAGNET
        lower.contains(".torrent") -> ExtractorLinkType.TORRENT
        lower.contains(".mpd") -> ExtractorLinkType.DASH
        lower.contains(".m3u8") || lower.contains("hls") -> ExtractorLinkType.M3U8
        else -> ExtractorLinkType.VIDEO
    }
}

fun getQualityFromName(quality: String?): Int = Qualities.getQualityFromName(quality)

suspend fun newExtractorLink(
    source: String,
    name: String,
    url: String,
    type: ExtractorLinkType? = null,
    initializer: suspend ExtractorLink.() -> Unit = {}
): ExtractorLink {
    val resolvedType = type ?: inferLinkTypeFromUrl(url)
    return ExtractorLink(
        source = source,
        name = name,
        url = url,
        referer = "",
        quality = Qualities.Unknown.value,
        type = resolvedType
    ).apply { initializer() }
}

suspend fun newDrmExtractorLink(
    source: String,
    name: String,
    url: String,
    type: ExtractorLinkType,
    uuid: String = DRMSystems.widevine,
    initializer: suspend DrmExtractorLink.() -> Unit = {}
): DrmExtractorLink {
    return DrmExtractorLink(
        source = source,
        name = name,
        url = url,
        referer = "",
        quality = Qualities.Unknown.value,
        type = type,
        uuid = uuid
    ).apply { initializer() }
}

abstract class ExtractorApi {
    open val name: String = "NONE"
    open val mainUrl: String = "NONE"
    open val requiresReferer: Boolean = false

    open suspend fun getUrl(
        url: String,
        referer: String? = null,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        getUrl(url, referer)?.forEach(callback)
    }

    open suspend fun getUrl(url: String, referer: String? = null): List<ExtractorLink>? = emptyList()

    open fun getExtractorUrl(id: String): String = "$mainUrl/$id"
}

val extractorApis: MutableList<ExtractorApi>
    get() = CloudStreamExtractorRegistry.mutableView()

suspend fun loadExtractor(
    url: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean = loadExtractor(
    url = url,
    referer = null,
    subtitleCallback = subtitleCallback,
    callback = callback
)

suspend fun loadExtractor(
    url: String,
    referer: String? = null,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    val cleanUrl = url.trim()
    if (cleanUrl.isEmpty()) return false
    var matchedAny = false
    val extractors = CloudStreamExtractorRegistry.allExtractors()
    for (extractor in extractors) {
        val base = extractor.mainUrl.trimEnd('/')
        if (base.isNotBlank() && base != "NONE" && cleanUrl.startsWith(base, ignoreCase = true)) {
            matchedAny = true
            try {
                extractor.getUrl(cleanUrl, referer, subtitleCallback, callback)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("CloudStreamExtractor", "Extractor ${extractor.name} failed", t)
            }
        }
    }
    return matchedAny
}

object Coroutines {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ioSafe(work: suspend CoroutineScope.() -> Unit): Job = ioScope.launch {
        try {
            work()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("CloudStreamCoroutines", "ioSafe caught error", t)
        }
    }
}

fun httpsify(url: String): String =
    when {
        url.startsWith("//") -> "https:$url"
        else -> url
    }

suspend fun getAndUnpack(url: String): String {
    val text = runCatching {
        com.lagradost.cloudstream3.app.get(url).text
    }.getOrDefault("")
    return JsUnpacker(text).unpack() ?: text
}

class JsUnpacker(private val packedJs: String?) {
    private val evalRegex = Regex(
        """eval\(function\(p,a,c,k,e,[rd]\)\{.*?return p\}\('(.*?)',(\d+),(\d+),'(.*?)'\.split\('\|'\)""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    fun detect(): Boolean = packedJs?.contains("eval(function(p,a,c,k,e,") == true

    fun unpack(): String? {
        val raw = packedJs ?: return null
        val match = evalRegex.find(raw) ?: return null
        val payload = match.groupValues[1]
        val radix = match.groupValues[2].toIntOrNull() ?: return null
        val count = match.groupValues[3].toIntOrNull() ?: return null
        val symtab = match.groupValues[4].split('|')
        if (symtab.size < count) return null

        val wordRegex = Regex("\\b\\w+\\b")
        return wordRegex.replace(payload) { mr ->
            val token = mr.value
            val idx = token.toIntOrNull(radix)
            if (idx != null && idx in symtab.indices && symtab[idx].isNotEmpty()) {
                symtab[idx]
            } else {
                token
            }
        }
    }
}

class M3u8Helper {
    companion object {
        suspend fun generateM3u8(
            source: String,
            streamUrl: String,
            referer: String,
            quality: Int? = null,
            headers: Map<String, String> = mapOf(),
            name: String = source
        ): List<ExtractorLink> {
            return listOf(
                newExtractorLink(
                    source = source,
                    name = name,
                    url = streamUrl,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = referer
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = headers
                }
            )
        }
    }
}
