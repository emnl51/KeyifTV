package com.keyif.tv.domain.player

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import java.util.Locale

enum class KnownExternalPlayer(
    val id: String,
    val displayName: String,
    val packageName: String,
    val preferredActivityClass: String?,
    val supportsCustomHeaders: Boolean,
    val supportsReferer: Boolean,
    val supportsCookies: Boolean,
    val supportsSubtitles: Boolean,
    val supportsResumePosition: Boolean,
    val supportsReturnResult: Boolean
) {
    JUST_PLAYER(
        id = "just_player",
        displayName = "Just Player",
        packageName = "com.brouken.player",
        preferredActivityClass = "com.brouken.player.PlayerActivity",
        supportsCustomHeaders = true,
        supportsReferer = true,
        supportsCookies = true,
        supportsSubtitles = true,
        supportsResumePosition = true,
        supportsReturnResult = true
    ),
    VLC(
        id = "vlc",
        displayName = "VLC",
        packageName = "org.videolan.vlc",
        preferredActivityClass = "org.videolan.vlc.gui.video.VideoPlayerActivity",
        supportsCustomHeaders = false,
        supportsReferer = false,
        supportsCookies = false,
        supportsSubtitles = true,
        supportsResumePosition = true,
        supportsReturnResult = true
    ),
    MPV(
        id = "mpv",
        displayName = "MPV",
        packageName = "is.xyz.mpv",
        preferredActivityClass = "is.xyz.mpv.MPVActivity",
        supportsCustomHeaders = false,
        supportsReferer = false,
        supportsCookies = false,
        supportsSubtitles = true,
        supportsResumePosition = true,
        supportsReturnResult = true
    ),
    KODI(
        id = "kodi",
        displayName = "Kodi",
        packageName = "org.xbmc.kodi",
        preferredActivityClass = null,
        supportsCustomHeaders = false,
        supportsReferer = false,
        supportsCookies = false,
        supportsSubtitles = false,
        supportsResumePosition = false,
        supportsReturnResult = false
    );

    companion object {
        fun fromPackageName(pkg: String?): KnownExternalPlayer? {
            val clean = pkg?.trim().orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.packageName.equals(clean, ignoreCase = true) }
        }
    }
}

data class ExternalPlayerCapabilities(
    val supportsCustomHeaders: Boolean,
    val supportsReferer: Boolean,
    val supportsCookies: Boolean,
    val supportsSubtitles: Boolean,
    val supportsResumePosition: Boolean,
    val supportsReturnResult: Boolean
)

data class ExternalPlayerDescriptor(
    val packageName: String,
    val displayName: String,
    val activityClassName: String? = null,
    val isInstalled: Boolean,
    val isKnownPreset: Boolean,
    val capabilities: ExternalPlayerCapabilities
)

data class StagedExternalSubtitle(
    val contentUri: Uri,
    val fileName: String,
    val label: String,
    val mimeType: String
)

data class ExternalPlayerRequest(
    val title: String,
    val streamUrl: String,
    val mimeType: String,
    val headers: Map<String, String> = emptyMap(),
    val referer: String = "",
    val cookies: String? = null,
    val startPositionMs: Long = 0L,
    val stagedSubtitle: StagedExternalSubtitle? = null,
    val hasDrm: Boolean = false,
    val isDirectStream: Boolean = true
)

sealed interface ExternalCompatibilityResult {
    data object Compatible : ExternalCompatibilityResult

    data class Blocked(
        val reason: String,
        val requiresInternalOnly: Boolean
    ) : ExternalCompatibilityResult
}

data class ExternalPlaybackReturnResult(
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val completed: Boolean = false,
    val endBy: String? = null
) {
    val hasUsablePosition: Boolean
        get() = (positionMs != null && positionMs >= 0L) || completed
}

sealed interface ExternalPlayerAdapter {
    val descriptor: ExternalPlayerDescriptor

    fun evaluateCompatibility(request: ExternalPlayerRequest): ExternalCompatibilityResult {
        return ExternalPlaybackCompatibility.evaluate(
            request = request,
            capabilities = descriptor.capabilities,
            playerName = descriptor.displayName
        )
    }

    fun buildLaunchIntent(request: ExternalPlayerRequest): Intent
}

object ExternalPlaybackCompatibility {

    fun evaluateLinkDirectness(
        link: ResolvedCloudStreamLink?,
        isTrailerMode: Boolean,
        forceWebViewFallback: Boolean
    ): ExternalCompatibilityResult {
        if (isTrailerMode) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Resmi YouTube fragmanları yalnızca dahili oynatıcıda açılır.",
                requiresInternalOnly = true
            )
        }
        if (forceWebViewFallback || link == null || !link.isDirectStream || link.url.isBlank()) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Bu kaynak doğrudan akış bağlantısı sağlamıyor (WebView oynatıcısı gerekli).",
                requiresInternalOnly = true
            )
        }
        if (link.drmConfig != null) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Bu içerik DRM koruması içerdiği için yalnızca dahili oynatıcıda oynatılabilir.",
                requiresInternalOnly = true
            )
        }
        return ExternalCompatibilityResult.Compatible
    }

    fun evaluate(
        request: ExternalPlayerRequest,
        capabilities: ExternalPlayerCapabilities,
        playerName: String
    ): ExternalCompatibilityResult {
        if (!request.isDirectStream || request.streamUrl.isBlank()) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Bu kaynak doğrudan medya bağlantısı sağlamıyor (WebView oynatıcısı gerekli).",
                requiresInternalOnly = true
            )
        }
        if (request.hasDrm) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Bu akış DRM koruması içerdiği için harici oynatıcıda açılamaz.",
                requiresInternalOnly = true
            )
        }
        val scheme = runCatching { Uri.parse(request.streamUrl).scheme?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (scheme !in setOf("http", "https", "content")) {
            return ExternalCompatibilityResult.Blocked(
                reason = "Bu bağlantı şeması ($scheme) harici oynatıcı ile uyumlu değil.",
                requiresInternalOnly = true
            )
        }

        val hasCookies = !request.cookies.isNullOrBlank() ||
            request.headers.keys.any { it.equals("cookie", ignoreCase = true) }
        val hasReferer = request.referer.isNotBlank() ||
            request.headers.keys.any { it.equals("referer", ignoreCase = true) }
        val hasSensitiveCustomHeaders = request.headers.entries.any { (k, v) ->
            v.isNotBlank() &&
                !k.equals("user-agent", ignoreCase = true) &&
                !k.equals("accept", ignoreCase = true) &&
                !k.equals("accept-encoding", ignoreCase = true) &&
                !k.equals("connection", ignoreCase = true)
        }

        if (hasCookies && !capabilities.supportsCookies) {
            return ExternalCompatibilityResult.Blocked(
                reason = "$playerName oturum çerezi (Cookie) başlıklarını desteklemiyor. Just Player veya dahili oynatıcı kullanın.",
                requiresInternalOnly = false
            )
        }
        if (hasReferer && !capabilities.supportsReferer) {
            return ExternalCompatibilityResult.Blocked(
                reason = "$playerName kaynak Referer başlığını iletemiyor. Just Player veya dahili oynatıcı kullanın.",
                requiresInternalOnly = false
            )
        }
        if (hasSensitiveCustomHeaders && !capabilities.supportsCustomHeaders) {
            return ExternalCompatibilityResult.Blocked(
                reason = "$playerName özel HTTP başlıklarını desteklemiyor. Just Player veya dahili oynatıcı kullanın.",
                requiresInternalOnly = false
            )
        }
        return ExternalCompatibilityResult.Compatible
    }

    fun resolveVideoMimeType(link: ResolvedCloudStreamLink): String {
        val urlLower = link.url.trim().lowercase(Locale.ROOT)
        val typeLower = link.streamTypeName.trim().lowercase(Locale.ROOT)
        return when {
            urlLower.contains(".m3u8") || typeLower.contains("hls") -> "application/x-mpegURL"
            urlLower.contains(".mpd") || typeLower.contains("dash") -> "application/dash+xml"
            urlLower.contains(".mkv") -> "video/x-matroska"
            urlLower.contains(".webm") -> "video/webm"
            urlLower.contains(".mp4") -> "video/mp4"
            else -> "video/*"
        }
    }

    fun buildFlatHeaderArray(request: ExternalPlayerRequest): Array<String> {
        val merged = linkedMapOf<String, String>()
        request.headers.forEach { (k, v) ->
            val ck = k.trim()
            val cv = v.trim()
            if (ck.isNotEmpty() && cv.isNotEmpty()) {
                merged[ck] = cv
            }
        }
        if (request.referer.isNotBlank() && merged.keys.none { it.equals("Referer", ignoreCase = true) }) {
            merged["Referer"] = request.referer.trim()
        }
        if (!request.cookies.isNullOrBlank() && merged.keys.none { it.equals("Cookie", ignoreCase = true) }) {
            merged["Cookie"] = request.cookies.trim()
        }
        val list = ArrayList<String>(merged.size * 2)
        merged.forEach { (k, v) ->
            list.add(k)
            list.add(v)
        }
        return list.toTypedArray()
    }
}

class JustPlayerExternalPlayerAdapter(
    override val descriptor: ExternalPlayerDescriptor
) : ExternalPlayerAdapter {
    override fun buildLaunchIntent(request: ExternalPlayerRequest): Intent {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(request.streamUrl), request.mimeType)
            setPackage(descriptor.packageName)
            if (!descriptor.activityClassName.isNullOrBlank()) {
                component = ComponentName(descriptor.packageName, descriptor.activityClassName)
            }
            putExtra("title", request.title)
            putExtra("return_result", true)
            if (request.startPositionMs > 0L) {
                putExtra("position", request.startPositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            val headerArray = ExternalPlaybackCompatibility.buildFlatHeaderArray(request)
            if (headerArray.isNotEmpty()) {
                putExtra("headers", headerArray)
            }
            request.stagedSubtitle?.let { sub ->
                putExtra("subs", arrayOf<android.os.Parcelable>(sub.contentUri))
                putExtra("subs.name", arrayOf(sub.label))
                putExtra("subs.filename", arrayOf(sub.fileName))
                clipData = ClipData.newRawUri("subtitle", sub.contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return intent
    }
}

class VlcExternalPlayerAdapter(
    override val descriptor: ExternalPlayerDescriptor
) : ExternalPlayerAdapter {
    override fun buildLaunchIntent(request: ExternalPlayerRequest): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndTypeAndNormalize(Uri.parse(request.streamUrl), request.mimeType)
            setPackage(descriptor.packageName)
            if (!descriptor.activityClassName.isNullOrBlank()) {
                component = ComponentName(descriptor.packageName, descriptor.activityClassName)
            }
            putExtra("title", request.title)
            if (request.startPositionMs > 0L) {
                putExtra("from_start", false)
                putExtra("position", request.startPositionMs)
            }
            request.stagedSubtitle?.let { sub ->
                putExtra("subtitles_location", sub.contentUri)
                clipData = ClipData.newRawUri("subtitle", sub.contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}

class MpvExternalPlayerAdapter(
    override val descriptor: ExternalPlayerDescriptor
) : ExternalPlayerAdapter {
    override fun buildLaunchIntent(request: ExternalPlayerRequest): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(request.streamUrl), request.mimeType)
            setPackage(descriptor.packageName)
            if (!descriptor.activityClassName.isNullOrBlank()) {
                component = ComponentName(descriptor.packageName, descriptor.activityClassName)
            }
            putExtra("title", request.title)
            if (request.startPositionMs > 0L) {
                putExtra("position", request.startPositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            request.stagedSubtitle?.let { sub ->
                val uriArray = arrayOf<android.os.Parcelable>(sub.contentUri)
                putExtra("subs", uriArray)
                putExtra("subs.enable", uriArray)
                clipData = ClipData.newRawUri("subtitle", sub.contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}

class KodiExternalPlayerAdapter(
    override val descriptor: ExternalPlayerDescriptor
) : ExternalPlayerAdapter {
    override fun buildLaunchIntent(request: ExternalPlayerRequest): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(request.streamUrl), request.mimeType)
            setPackage(descriptor.packageName)
            if (!descriptor.activityClassName.isNullOrBlank()) {
                component = ComponentName(descriptor.packageName, descriptor.activityClassName)
            }
            putExtra("title", request.title)
        }
    }
}

class GenericExternalPlayerAdapter(
    override val descriptor: ExternalPlayerDescriptor
) : ExternalPlayerAdapter {
    override fun buildLaunchIntent(request: ExternalPlayerRequest): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(request.streamUrl), request.mimeType)
            setPackage(descriptor.packageName)
            if (!descriptor.activityClassName.isNullOrBlank()) {
                component = ComponentName(descriptor.packageName, descriptor.activityClassName)
            }
            putExtra("title", request.title)
        }
    }
}

object ExternalPlayerResultParser {

    fun parse(resultData: Intent?): ExternalPlaybackReturnResult {
        val extras: Bundle = resultData?.extras ?: return ExternalPlaybackReturnResult()
        val endBy = extras.getString("end_by")?.trim()?.takeIf { it.isNotEmpty() }
        val posMs = extractLongOrInt(extras, "position")
            ?: extractLongOrInt(extras, "extra_position")
        val durMs = extractLongOrInt(extras, "duration")
            ?: extractLongOrInt(extras, "extra_duration")
        val completed = endBy.equals("playback_completion", ignoreCase = true) ||
            (posMs != null && durMs != null && durMs > 0L && posMs >= (durMs * 0.90).toLong())

        return ExternalPlaybackReturnResult(
            positionMs = posMs?.coerceAtLeast(0L),
            durationMs = durMs?.takeIf { it > 0L },
            completed = completed,
            endBy = endBy
        )
    }

    private fun extractLongOrInt(bundle: Bundle, key: String): Long? {
        if (!bundle.containsKey(key)) return null
        @Suppress("DEPRECATION")
        return when (val raw = bundle.get(key)) {
            is Long -> raw
            is Int -> raw.toLong()
            is Double -> raw.toLong()
            is Float -> raw.toLong()
            is String -> raw.toLongOrNull()
            else -> null
        }
    }
}
