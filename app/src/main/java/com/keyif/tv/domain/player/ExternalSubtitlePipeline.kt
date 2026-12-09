@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.domain.player

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.data.remote.NetworkClientProvider
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class ValidatedSubtitlePayload(
    val cacheKey: String,
    val memoryUri: Uri,
    val sourceUrl: String,
    val mimeType: String,
    val language: String,
    val label: String,
    val normalizedUtf8Bytes: ByteArray,
    val detectedCharsetName: String,
    val hadBom: Boolean,
    val cueCount: Int
)

sealed interface SubtitleLoadOutcome {
    data class Success(val payload: ValidatedSubtitlePayload) : SubtitleLoadOutcome

    data class DownloadError(
        val message: String,
        val httpStatus: Int? = null,
        val technicalDetail: String = ""
    ) : SubtitleLoadOutcome

    data class UnsupportedFormat(
        val message: String,
        val technicalDetail: String = ""
    ) : SubtitleLoadOutcome

    data class ParseError(
        val message: String,
        val technicalDetail: String = ""
    ) : SubtitleLoadOutcome
}

/**
 * Ephemeral in-memory subtitle payload store serving `keyif-sub://` URIs directly to Media3
 * without persisting temporary stream/subtitle URLs or cookies to disk or Room.
 */
class InMemorySubtitleStore(
    private val maxEntries: Int = 12
) {
    private val payloads = object : LinkedHashMap<String, ValidatedSubtitlePayload>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ValidatedSubtitlePayload>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun put(payload: ValidatedSubtitlePayload) {
        payloads[payload.memoryUri.toString()] = payload
    }

    @Synchronized
    fun get(uri: Uri?): ValidatedSubtitlePayload? {
        if (uri == null) return null
        return payloads[uri.toString()]
    }

    @Synchronized
    fun clear() {
        payloads.clear()
    }
}

class InMemorySubtitleDataSource(
    private val store: InMemorySubtitleStore
) : BaseDataSource(/* isNetwork = */ false) {

    private var dataSpec: DataSpec? = null
    private var bytes: ByteArray? = null
    private var readPosition: Int = 0
    private var bytesRemaining: Int = 0
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)
        val payload = store.get(dataSpec.uri)
            ?: throw IOException("Doğrulanmış altyazı verisi bellekte bulunamadı")
        val sourceBytes = payload.normalizedUtf8Bytes
        val position = dataSpec.position.toInt().coerceAtLeast(0)
        if (position > sourceBytes.size) {
            throw IOException("Geçersiz altyazı okuma konumu")
        }
        bytes = sourceBytes
        readPosition = position
        val available = sourceBytes.size - position
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(available, dataSpec.length.toInt().coerceAtLeast(0))
        } else {
            available
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0) return C.RESULT_END_OF_INPUT
        val data = bytes ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length, bytesRemaining)
        System.arraycopy(data, readPosition, buffer, offset, toRead)
        readPosition += toRead
        bytesRemaining -= toRead
        bytesTransferred(toRead)
        return toRead
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        bytes = null
        dataSpec = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(
        private val store: InMemorySubtitleStore
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = InMemorySubtitleDataSource(store)
    }
}

class RoutingMediaDataSourceFactory(
    private val remoteFactory: DataSource.Factory,
    private val memorySubtitleFactory: DataSource.Factory
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val remote = remoteFactory.createDataSource()
        val memory = memorySubtitleFactory.createDataSource()
        return object : DataSource {
            private var active: DataSource? = null

            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                remote.addTransferListener(transferListener)
                memory.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val chosen = if (dataSpec.uri.scheme == MEMORY_SUBTITLE_SCHEME) memory else remote
                active = chosen
                return chosen.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
            }

            override fun getUri(): Uri? = active?.uri

            override fun getResponseHeaders(): Map<String, List<String>> {
                return active?.responseHeaders ?: emptyMap()
            }

            override fun close() {
                active?.close()
                active = null
            }
        }
    }

    companion object {
        const val MEMORY_SUBTITLE_SCHEME = "keyif-sub"
    }
}

object ExternalSubtitleProcessor {

    private const val TAG = "ExternalSubtitle"
    private const val MAX_REDIRECTS = 5
    private const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024 // 5 MB safety cap
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val TURKISH_FALLBACK_CHARSET: Charset = runCatching {
        Charset.forName("windows-1254")
    }.getOrElse { StandardCharsets.ISO_8859_1 }

    private val SRT_TIMING_REGEX = Regex(
        """(?m)^\s*(?:\d{1,2}:)?\d{2}:\d{2},\d{1,3}\s*-->\s*(?:\d{1,2}:)?\d{2}:\d{2},\d{1,3}"""
    )
    private val VTT_TIMING_REGEX = Regex(
        """(?m)^\s*(?:\d{1,2}:)?\d{2}:\d{2}\.\d{1,3}\s*-->\s*(?:\d{1,2}:)?\d{2}:\d{2}\.\d{1,3}"""
    )
    private val MICRODVD_REGEX = Regex("""^\s*\{\d+\}\{\d+\}""")
    private val SBV_REGEX = Regex("""^\s*\d+:\d{2}:\d{2}\.\d{3},\d+:\d{2}:\d{2}\.\d{3}""")
    private val ASS_MARKER_REGEX = Regex(
        """(?im)^\s*(\[script info\]|\[v4\+?\s*styles\]|dialogue:\s*\d+\s*,\s*\d+:\d{2}:\d{2}\.)"""
    )

    suspend fun downloadAndValidate(
        track: ResolvedSubtitleTrack,
        httpClient: OkHttpClient = NetworkClientProvider.sharedOkHttp,
        parserFactory: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    ): SubtitleLoadOutcome = withContext(Dispatchers.IO) {
        val redactedUrl = CloudStreamRuntimeHost.redactUrlForLogs(track.url)
        val initialHttpUrl = track.url.toHttpUrlOrNull()
            ?: return@withContext SubtitleLoadOutcome.DownloadError(
                message = "Geçersiz altyazı adresi",
                technicalDetail = "Malformed URL: $redactedUrl"
            )

        val noRedirectClient = httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        var currentUrl: HttpUrl = initialHttpUrl
        var currentReferer: String = track.referer.ifBlank {
            track.headers.entries.firstOrNull { it.key.equals("referer", ignoreCase = true) }?.value.orEmpty()
        }
        val cookieBag = linkedMapOf<String, String>()
        parseCookieHeaderInto(
            track.cookies ?: track.headers.entries.firstOrNull { it.key.equals("cookie", ignoreCase = true) }?.value,
            cookieBag
        )

        var responseBytes: ByteArray? = null
        var responseContentType = ""
        var finalHttpUrl = initialHttpUrl

        for (hop in 0..MAX_REDIRECTS) {
            val reqBuilder = Request.Builder().url(currentUrl).get()
            var hasUserAgent = false
            var hasAccept = false
            track.headers.forEach { (k, v) ->
                val cleanK = k.trim()
                val cleanV = v.trim()
                if (cleanK.isEmpty() || cleanV.isEmpty()) return@forEach
                when {
                    cleanK.equals("cookie", ignoreCase = true) -> Unit
                    cleanK.equals("referer", ignoreCase = true) -> Unit
                    cleanK.equals("host", ignoreCase = true) -> Unit
                    else -> {
                        if (cleanK.equals("user-agent", ignoreCase = true)) hasUserAgent = true
                        if (cleanK.equals("accept", ignoreCase = true)) hasAccept = true
                        reqBuilder.header(cleanK, cleanV)
                    }
                }
            }
            if (!hasUserAgent) {
                reqBuilder.header("User-Agent", DEFAULT_USER_AGENT)
            }
            if (!hasAccept) {
                reqBuilder.header("Accept", "text/vtt, application/x-subrip, text/plain, */*")
            }
            if (currentReferer.isNotBlank()) {
                reqBuilder.header("Referer", currentReferer)
            }
            if (cookieBag.isNotEmpty()) {
                val cookieValue = cookieBag.entries.joinToString("; ") { "${it.key}=${it.value}" }
                reqBuilder.header("Cookie", cookieValue)
            }

            try {
                noRedirectClient.newCall(reqBuilder.build()).execute().use { resp ->
                    resp.headers("Set-Cookie").forEach { setCookie ->
                        val nameValue = setCookie.substringBefore(';').trim()
                        val eqIdx = nameValue.indexOf('=')
                        if (eqIdx > 0) {
                            cookieBag[nameValue.substring(0, eqIdx).trim()] =
                                nameValue.substring(eqIdx + 1).trim()
                        }
                    }

                    val code = resp.code
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        val location = resp.header("Location")?.trim().orEmpty()
                        val nextUrl = if (location.isNotEmpty()) currentUrl.resolve(location) else null
                        if (nextUrl == null || (nextUrl.scheme != "http" && nextUrl.scheme != "https")) {
                            Log.w(TAG, "Subtitle redirect target invalid: target=$redactedUrl code=$code")
                            return@withContext SubtitleLoadOutcome.DownloadError(
                                message = "Altyazı yönlendirmesi geçersiz bir adrese çıktı (HTTP $code)",
                                httpStatus = code,
                                technicalDetail = "Invalid redirect target at hop=$hop"
                            )
                        }
                        if (hop == MAX_REDIRECTS) {
                            Log.w(TAG, "Subtitle exceeded max redirects: target=$redactedUrl")
                            return@withContext SubtitleLoadOutcome.DownloadError(
                                message = "Altyazı sunucusu çok fazla yönlendirme yaptı",
                                httpStatus = code,
                                technicalDetail = "Exceeded $MAX_REDIRECTS redirects"
                            )
                        }
                        if (currentReferer.isBlank()) {
                            currentReferer = currentUrl.toString()
                        }
                        currentUrl = nextUrl
                        return@use
                    }

                    if (!resp.isSuccessful) {
                        Log.w(TAG, "Subtitle HTTP failure: target=$redactedUrl status=$code")
                        return@withContext SubtitleLoadOutcome.DownloadError(
                            message = "Altyazı indirilemedi (HTTP $code)",
                            httpStatus = code,
                            technicalDetail = "HTTP $code ${resp.message}"
                        )
                    }

                    responseContentType = resp.header("Content-Type").orEmpty()
                    finalHttpUrl = resp.request.url
                    val body = resp.body ?: run {
                        Log.w(TAG, "Subtitle empty body: target=$redactedUrl")
                        return@withContext SubtitleLoadOutcome.DownloadError(
                            message = "Altyazı dosyası boş yanıt döndürdü",
                            httpStatus = code,
                            technicalDetail = "Null response body"
                        )
                    }
                    val contentLen = body.contentLength()
                    if (contentLen > MAX_SUBTITLE_BYTES) {
                        return@withContext SubtitleLoadOutcome.DownloadError(
                            message = "Altyazı dosyası beklenenden çok büyük",
                            httpStatus = code,
                            technicalDetail = "Content-Length=$contentLen exceeds limit"
                        )
                    }

                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var total = 0
                    body.byteStream().use { input ->
                        while (true) {
                            val read = input.read(chunk)
                            if (read < 0) break
                            total += read
                            if (total > MAX_SUBTITLE_BYTES) {
                                return@withContext SubtitleLoadOutcome.DownloadError(
                                    message = "Altyazı dosyası boyut sınırını aşıyor",
                                    httpStatus = code,
                                    technicalDetail = "Stream exceeded $MAX_SUBTITLE_BYTES bytes"
                                )
                            }
                            buffer.write(chunk, 0, read)
                        }
                    }
                    responseBytes = buffer.toByteArray()
                }
            } catch (ioe: IOException) {
                Log.w(TAG, "Subtitle network download error: target=$redactedUrl reason=${ioe.javaClass.simpleName}")
                return@withContext SubtitleLoadOutcome.DownloadError(
                    message = "Altyazı indirilemedi: ağ bağlantısı veya zaman aşımı",
                    technicalDetail = "${ioe.javaClass.simpleName}: ${ioe.message.orEmpty()}"
                )
            }

            if (responseBytes != null) break
        }

        val rawBytes = responseBytes ?: return@withContext SubtitleLoadOutcome.DownloadError(
            message = "Altyazı indirilemedi (yönlendirme tamamlanamadı)"
        )

        validateAndNormalizeBytes(
            rawBytes = rawBytes,
            contentTypeHeader = responseContentType,
            sourceUrl = track.url,
            finalUrl = finalHttpUrl.toString(),
            urlHintMimeType = track.mimeType.takeIf { track.formatFromUrlKnown },
            language = track.language,
            label = track.label,
            parserFactory = parserFactory
        )
    }

    fun validateAndNormalizeBytes(
        rawBytes: ByteArray,
        contentTypeHeader: String,
        sourceUrl: String,
        finalUrl: String = sourceUrl,
        urlHintMimeType: String? = null,
        language: String = "und",
        label: String = "Altyazı",
        parserFactory: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    ): SubtitleLoadOutcome {
        val redactedUrl = CloudStreamRuntimeHost.redactUrlForLogs(sourceUrl)
        if (rawBytes.isEmpty()) {
            Log.w(TAG, "Empty subtitle payload: target=$redactedUrl")
            return SubtitleLoadOutcome.DownloadError(
                message = "Altyazı dosyası boş döndü",
                technicalDetail = "0 bytes"
            )
        }

        val decoded = decodeTextWithBomAndCharset(rawBytes, contentTypeHeader)
        if (decoded == null) {
            Log.w(TAG, "Binary or undecodable subtitle payload: target=$redactedUrl")
            return SubtitleLoadOutcome.UnsupportedFormat(
                message = "Desteklenmeyen ikili (binary) altyazı dosyası",
                technicalDetail = "Binary NUL bytes detected"
            )
        }

        val normalizedText = decoded.text
            .replace("\uFEFF", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trimStart('\n', ' ', '\t')

        if (normalizedText.isBlank()) {
            Log.w(TAG, "Whitespace-only subtitle payload: target=$redactedUrl")
            return SubtitleLoadOutcome.DownloadError(
                message = "Altyazı içeriği boş döndü",
                technicalDetail = "Blank text after decode"
            )
        }

        if (looksLikeHtmlPage(normalizedText, contentTypeHeader)) {
            Log.w(TAG, "HTML response returned instead of subtitle: target=$redactedUrl ct=$contentTypeHeader")
            return SubtitleLoadOutcome.DownloadError(
                message = "Altyazı adresi altyazı yerine HTML hata veya koruma sayfası döndürdü",
                technicalDetail = "Content-Type='$contentTypeHeader', prefix='${normalizedText.take(64)}'"
            )
        }

        // Check known unsupported text/binary subtitle formats BEFORE assuming SRT/VTT
        detectExplicitUnsupportedTextFormat(normalizedText, finalUrl)?.let { unsupportedMsg ->
            Log.w(TAG, "Unsupported subtitle format rejected: target=$redactedUrl reason=$unsupportedMsg")
            return SubtitleLoadOutcome.UnsupportedFormat(
                message = unsupportedMsg,
                technicalDetail = "Matched unsupported text signature"
            )
        }

        val sniffedMime = sniffSubtitleMimeType(
            normalizedText = normalizedText,
            contentTypeHeader = contentTypeHeader,
            urlHintMimeType = urlHintMimeType
        )
        if (sniffedMime == null) {
            Log.w(TAG, "Unrecognized subtitle format: target=$redactedUrl ct=$contentTypeHeader")
            return SubtitleLoadOutcome.UnsupportedFormat(
                message = "Desteklenmeyen veya tanınmayan altyazı formatı",
                technicalDetail = "Content-Type='$contentTypeHeader', prefix='${normalizedText.take(48)}'"
            )
        }

        val cleanTextForMedia3 = prepareTextForMimeParser(normalizedText, sniffedMime)
        val cleanUtf8Bytes = cleanTextForMedia3.toByteArray(StandardCharsets.UTF_8)

        val format = Format.Builder()
            .setSampleMimeType(sniffedMime)
            .setLanguage(language)
            .setLabel(label)
            .build()

        if (!parserFactory.supportsFormat(format)) {
            return SubtitleLoadOutcome.UnsupportedFormat(
                message = "Oynatıcı bu altyazı biçimini desteklemiyor ($sniffedMime)",
                technicalDetail = "SubtitleParser.Factory.supportsFormat=false"
            )
        }

        var cueCount = 0
        try {
            val parser = parserFactory.create(format)
            parser.parse(
                cleanUtf8Bytes,
                0,
                cleanUtf8Bytes.size,
                SubtitleParser.OutputOptions.allCues()
            ) { cuesWithTiming ->
                if (cuesWithTiming.cues.isNotEmpty()) {
                    cueCount++
                }
            }
        } catch (t: Throwable) {
            val parserCause = findParserException(t) ?: t
            Log.e(
                TAG,
                "Media3 ParserException validating subtitle: target=$redactedUrl mime=$sniffedMime reason=${parserCause.message}",
                parserCause
            )
            return SubtitleLoadOutcome.ParseError(
                message = "Altyazı ayrıştırılamadı (ParserException): geçersiz $sniffedMime sözdizimi",
                technicalDetail = "${parserCause.javaClass.simpleName}: ${parserCause.message.orEmpty()}"
            )
        }

        if (cueCount == 0) {
            Log.w(TAG, "Subtitle parsed 0 cues: target=$redactedUrl mime=$sniffedMime")
            return SubtitleLoadOutcome.ParseError(
                message = "Altyazı ayrıştırılamadı (ParserException): zamanlanmış replik bulunamadı",
                technicalDetail = "0 cues parsed for $sniffedMime"
            )
        }

        val cacheKey = "${sourceUrl.hashCode()}_${sniffedMime.hashCode()}"
        val memoryUri = Uri.parse("${RoutingMediaDataSourceFactory.MEMORY_SUBTITLE_SCHEME}://$cacheKey")
        return SubtitleLoadOutcome.Success(
            ValidatedSubtitlePayload(
                cacheKey = cacheKey,
                memoryUri = memoryUri,
                sourceUrl = sourceUrl,
                mimeType = sniffedMime,
                language = language,
                label = label,
                normalizedUtf8Bytes = cleanUtf8Bytes,
                detectedCharsetName = decoded.charsetName,
                hadBom = decoded.hadBom,
                cueCount = cueCount
            )
        )
    }

    private data class DecodedTextResult(
        val text: String,
        val charsetName: String,
        val hadBom: Boolean
    )

    private fun decodeTextWithBomAndCharset(rawBytes: ByteArray, contentTypeHeader: String): DecodedTextResult? {
        // 1. Check BOM first
        if (rawBytes.size >= 4 &&
            rawBytes[0] == 0x00.toByte() && rawBytes[1] == 0x00.toByte() &&
            rawBytes[2] == 0xFE.toByte() && rawBytes[3] == 0xFF.toByte()
        ) {
            return DecodedTextResult(
                text = String(rawBytes, 4, rawBytes.size - 4, Charset.forName("UTF-32BE")),
                charsetName = "UTF-32BE",
                hadBom = true
            )
        }
        if (rawBytes.size >= 4 &&
            rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xFE.toByte() &&
            rawBytes[2] == 0x00.toByte() && rawBytes[3] == 0x00.toByte()
        ) {
            return DecodedTextResult(
                text = String(rawBytes, 4, rawBytes.size - 4, Charset.forName("UTF-32LE")),
                charsetName = "UTF-32LE",
                hadBom = true
            )
        }
        if (rawBytes.size >= 3 &&
            rawBytes[0] == 0xEF.toByte() && rawBytes[1] == 0xBB.toByte() && rawBytes[2] == 0xBF.toByte()
        ) {
            return DecodedTextResult(
                text = String(rawBytes, 3, rawBytes.size - 3, StandardCharsets.UTF_8),
                charsetName = "UTF-8",
                hadBom = true
            )
        }
        if (rawBytes.size >= 2 && rawBytes[0] == 0xFE.toByte() && rawBytes[1] == 0xFF.toByte()) {
            return DecodedTextResult(
                text = String(rawBytes, 2, rawBytes.size - 2, StandardCharsets.UTF_16BE),
                charsetName = "UTF-16BE",
                hadBom = true
            )
        }
        if (rawBytes.size >= 2 && rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xFE.toByte()) {
            return DecodedTextResult(
                text = String(rawBytes, 2, rawBytes.size - 2, StandardCharsets.UTF_16LE),
                charsetName = "UTF-16LE",
                hadBom = true
            )
        }

        // Reject binary payloads containing NUL bytes when there is no UTF-16/32 BOM
        val sampleLimit = minOf(rawBytes.size, 512)
        for (i in 0 until sampleLimit) {
            if (rawBytes[i] == 0x00.toByte()) return null
        }

        // 2. Check explicit Content-Type charset
        val headerCharset = extractCharsetFromContentType(contentTypeHeader)
        if (headerCharset != null) {
            return DecodedTextResult(
                text = String(rawBytes, headerCharset),
                charsetName = headerCharset.name(),
                hadBom = false
            )
        }

        // 3. Strict UTF-8 check; fall back to Windows-1254 (Turkish) if invalid UTF-8 sequences exist
        val strictUtf8 = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            val decoded = strictUtf8.decode(ByteBuffer.wrap(rawBytes)).toString()
            DecodedTextResult(decoded, "UTF-8", hadBom = false)
        } catch (_: CharacterCodingException) {
            DecodedTextResult(
                text = String(rawBytes, TURKISH_FALLBACK_CHARSET),
                charsetName = TURKISH_FALLBACK_CHARSET.name(),
                hadBom = false
            )
        }
    }

    private fun extractCharsetFromContentType(contentTypeHeader: String): Charset? {
        val match = Regex("""charset\s*=\s*"?([A-Za-z0-9_\-]+)"?""", RegexOption.IGNORE_CASE)
            .find(contentTypeHeader) ?: return null
        val name = match.groupValues[1].trim()
        return runCatching { Charset.forName(name) }.getOrNull()
    }

    private fun looksLikeHtmlPage(normalizedText: String, contentTypeHeader: String): Boolean {
        val ctLower = contentTypeHeader.lowercase(Locale.ROOT)
        val preview = normalizedText.take(1024).lowercase(Locale.ROOT)
        // TTML XML must never be mistaken for HTML
        if (preview.contains("<tt") && (preview.contains("ttml") || preview.contains("xmlns"))) {
            return false
        }
        if (ctLower.contains("text/html") || ctLower.contains("application/xhtml+xml")) {
            return true
        }
        return preview.startsWith("<!doctype html") ||
            preview.startsWith("<html") ||
            preview.startsWith("<head") ||
            preview.startsWith("<body") ||
            preview.startsWith("<script") ||
            (preview.contains("<html") && (preview.contains("<body") || preview.contains("<title")))
    }

    private fun detectExplicitUnsupportedTextFormat(normalizedText: String, url: String): String? {
        val preview = normalizedText.take(1024)
        val previewLower = preview.lowercase(Locale.ROOT)
        return when {
            MICRODVD_REGEX.containsMatchIn(preview) ->
                "Desteklenmeyen altyazı formatı (MicroDVD .SUB)"
            previewLower.startsWith("<sami") || previewLower.contains("<sync start=") ->
                "Desteklenmeyen altyazı formatı (SAMI)"
            SBV_REGEX.containsMatchIn(preview) && !previewLower.startsWith("webvtt") ->
                "Desteklenmeyen altyazı formatı (SBV)"
            Regex("""\.sub([?#]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(url) &&
                !SRT_TIMING_REGEX.containsMatchIn(preview) &&
                !previewLower.startsWith("webvtt") ->
                "Desteklenmeyen altyazı formatı (.SUB)"
            else -> null
        }
    }

    private fun sniffSubtitleMimeType(
        normalizedText: String,
        contentTypeHeader: String,
        urlHintMimeType: String?
    ): String? {
        val firstLine = normalizedText.lineSequence().firstOrNull()?.trim().orEmpty()
        val preview = normalizedText.take(4096)
        val previewLower = preview.lowercase(Locale.ROOT)
        val ctLower = contentTypeHeader.substringBefore(';').trim().lowercase(Locale.ROOT)

        return when {
            firstLine == "WEBVTT" || firstLine.startsWith("WEBVTT ") ||
                firstLine.startsWith("WEBVTT\t") || firstLine.startsWith("WEBVTT-") ->
                MimeTypes.TEXT_VTT
            (previewLower.startsWith("<?xml") || previewLower.startsWith("<tt")) &&
                (previewLower.contains("<tt>") || previewLower.contains("<tt ") ||
                    previewLower.contains("http://www.w3.org/ns/ttml")) ->
                MimeTypes.APPLICATION_TTML
            ASS_MARKER_REGEX.containsMatchIn(preview) ->
                MimeTypes.TEXT_SSA
            SRT_TIMING_REGEX.containsMatchIn(preview) ->
                MimeTypes.APPLICATION_SUBRIP
            // Fallback only if Content-Type or explicit URL extension named a supported parser format
            // (so Media3 parser runs and produces a genuine ParserException when content is corrupt):
            ctLower == MimeTypes.TEXT_VTT || urlHintMimeType == MimeTypes.TEXT_VTT ->
                MimeTypes.TEXT_VTT
            ctLower == MimeTypes.APPLICATION_SUBRIP || ctLower == "text/srt" ||
                urlHintMimeType == MimeTypes.APPLICATION_SUBRIP ->
                MimeTypes.APPLICATION_SUBRIP
            ctLower == MimeTypes.TEXT_SSA || ctLower == "text/x-ass" ||
                urlHintMimeType == MimeTypes.TEXT_SSA ->
                MimeTypes.TEXT_SSA
            ctLower == MimeTypes.APPLICATION_TTML || urlHintMimeType == MimeTypes.APPLICATION_TTML ->
                MimeTypes.APPLICATION_TTML
            // Missing WEBVTT header on VTT-style timestamps -> surface ParserException under text/vtt
            VTT_TIMING_REGEX.containsMatchIn(preview) ->
                MimeTypes.TEXT_VTT
            else -> null
        }
    }

    private fun prepareTextForMimeParser(normalizedText: String, mimeType: String): String {
        return when (mimeType) {
            MimeTypes.APPLICATION_SUBRIP -> {
                if (normalizedText.endsWith("\n")) normalizedText else "$normalizedText\n"
            }
            MimeTypes.TEXT_VTT -> {
                if (normalizedText.endsWith("\n")) normalizedText else "$normalizedText\n"
            }
            else -> normalizedText
        }
    }

    private fun findParserException(t: Throwable): ParserException? {
        var cur: Throwable? = t
        var depth = 0
        while (cur != null && depth < 8) {
            if (cur is ParserException) return cur
            cur = cur.cause
            depth++
        }
        return null
    }

    private fun parseCookieHeaderInto(rawCookie: String?, target: MutableMap<String, String>) {
        if (rawCookie.isNullOrBlank()) return
        rawCookie.split(';').forEach { part ->
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val k = trimmed.substring(0, eqIdx).trim()
                val v = trimmed.substring(eqIdx + 1).trim()
                if (k.isNotEmpty()) target[k] = v
            }
        }
    }
}
