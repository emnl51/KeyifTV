package com.keyif.tv.domain.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import java.util.Locale

enum class SubtitleSourceType(val badgeLabel: String) {
    EXTERNAL_CLOUDSTREAM("Harici · CloudStream"),
    EMBEDDED_STREAM("Gömülü · Akış"),
    LOCAL_FILE("Yerel Dosya")
}

enum class SubtitleTextSizePreset(val label: String, val fractionalSize: Float) {
    SMALL("Küçük", 0.042f),
    NORMAL("Normal", 0.0533f),
    LARGE("Büyük", 0.068f),
    EXTRA_LARGE("Çok Büyük", 0.084f);

    companion object {
        fun fromName(name: String?): SubtitleTextSizePreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NORMAL
    }
}

enum class SubtitleStylePreset(
    val label: String,
    val foregroundArgb: Int,
    val edgeType: Int,
    val edgeColorArgb: Int
) {
    WHITE_OUTLINE("Beyaz (Varsayılan)", 0xFFFFFFFF.toInt(), 1, 0xFF000000.toInt()),
    YELLOW_CLASSIC("Sarı (Klasik)", 0xFFFACC15.toInt(), 1, 0xFF000000.toInt()),
    AMBER_HIGH_CONTRAST("Amber (Kontrast)", 0xFFF59E0B.toInt(), 2, 0xFF000000.toInt());

    companion object {
        fun fromName(name: String?): SubtitleStylePreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WHITE_OUTLINE
    }
}

enum class SubtitleBackgroundOpacity(val label: String, val alphaFraction: Float) {
    TRANSPARENT("Şeffaf (%0)", 0f),
    SOFT("Yumuşak (%35)", 0.35f),
    MEDIUM("Orta (%65)", 0.65f),
    SOLID("Tam (%90)", 0.90f);

    companion object {
        fun fromName(name: String?): SubtitleBackgroundOpacity =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SOFT
    }
}

data class SubtitleAppearanceSettings(
    val textSize: SubtitleTextSizePreset = SubtitleTextSizePreset.NORMAL,
    val stylePreset: SubtitleStylePreset = SubtitleStylePreset.WHITE_OUTLINE,
    val backgroundOpacity: SubtitleBackgroundOpacity = SubtitleBackgroundOpacity.SOFT
)

data class SubtitleSearchResult(
    val id: String,
    val languageCode: String,
    val languageLabel: String,
    val title: String,
    val downloadUrl: String,
    val providerLabel: String,
    val formatHint: String = ""
)

sealed interface SubtitleSearchUiState {
    data object Idle : SubtitleSearchUiState
    data object Loading : SubtitleSearchUiState
    data class Results(
        val items: List<SubtitleSearchResult>,
        val querySummary: String
    ) : SubtitleSearchUiState
    data class Error(val message: String) : SubtitleSearchUiState
}

data class PlayerAudioTrack(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val languageCode: String,
    val displayName: String,
    val channelLayoutLabel: String,
    val codecLabel: String,
    val isSupported: Boolean,
    val isSelected: Boolean,
    val roleLabel: String = "",
    val hasLanguageMetadata: Boolean = languageCode.isNotBlank(),
    val isDefaultFlag: Boolean = false
) {
    val detailSummary: String
        get() = listOf(roleLabel, channelLayoutLabel, codecLabel)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
}

data class PlayerSubtitleTrack(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val languageCode: String,
    val displayName: String,
    val sourceType: SubtitleSourceType,
    val mimeType: String,
    val isSupported: Boolean,
    val unsupportedReason: String? = null,
    val isSelected: Boolean = false,
    val externalUrl: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val canRetryOnError: Boolean = false,
    val formatPendingVerification: Boolean = false
)

data class SeparateDubLinkInfo(
    val linkIndex: Int,
    val label: String,
    val language: String,
    val qualityLabel: String
)

data class PlayerVideoQualityTrack(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val width: Int,
    val height: Int,
    val bitrate: Int,
    val label: String,
    val isSupported: Boolean,
    val isSelected: Boolean
)

data class PlayerTrackState(
    val audioTracks: List<PlayerAudioTrack> = emptyList(),
    val subtitleTracks: List<PlayerSubtitleTrack> = emptyList(),
    val videoQualityTracks: List<PlayerVideoQualityTrack> = emptyList(),
    val isAutoVideoQualitySelected: Boolean = true,
    val subtitlesDisabled: Boolean = false,
    val activeSubtitleError: String? = null,
    val isPlaying: Boolean = true,
    val subtitleOffsetMs: Long = 0L,
    val isAutoAudioSelected: Boolean = true,
    val separateDubLinks: List<SeparateDubLinkInfo> = emptyList(),
    val subtitleLoadingUrl: String? = null,
    val videoQualityLabel: String = ""
) {
    val hasMultipleAudioTracks: Boolean
        get() = audioTracks.size > 1

    val hasMultipleVideoQualities: Boolean
        get() = videoQualityTracks.size > 1

    val hasAudioTracks: Boolean
        get() = audioTracks.isNotEmpty()

    val hasSupportedSubtitles: Boolean
        get() = subtitleTracks.any { it.isSupported }

    val selectedAudioTrack: PlayerAudioTrack?
        get() = audioTracks.firstOrNull { it.isSelected }

    val selectedSubtitleTrack: PlayerSubtitleTrack?
        get() = if (subtitlesDisabled) null else subtitleTracks.firstOrNull { it.isSelected && it.isSupported }
}

object PlayerAutoHidePolicy {
    const val AUTO_HIDE_DELAY_MS = 4_000L
    const val SUBTITLE_SYNC_STEP_MS = 250L

    fun shouldScheduleAutoHide(
        controlsVisible: Boolean,
        activeMenuOpen: Boolean,
        hasError: Boolean,
        isPlaying: Boolean
    ): Boolean = controlsVisible && !activeMenuOpen && !hasError && isPlaying

    fun formatOffsetMs(offsetMs: Long): String = when {
        offsetMs > 0L -> "+$offsetMs ms"
        offsetMs < 0L -> "$offsetMs ms"
        else -> "0 ms"
    }

    fun resolveCloudLinkDubLabel(
        language: String,
        label: String,
        sourceName: String
    ): String? {
        val langLower = language.trim().lowercase(Locale.ROOT)
        val combinedMeta = "${label.trim()} ${sourceName.trim()}".lowercase(Locale.ROOT)
        val langMentionsDub = langLower.contains("dublaj") || Regex("""\bdub(bed)?\b""").containsMatchIn(langLower)
        val metaMentionsDub = combinedMeta.contains("dublaj") || Regex("""\bdub(bed)?\b""").containsMatchIn(combinedMeta)
        return when {
            langMentionsDub -> null // language field already carries dub info
            metaMentionsDub -> "Dublaj"
            langLower.isBlank() && (combinedMeta.contains("altyazı") || combinedMeta.contains("altyazi") || Regex("""\bsub(bed)?\b""").containsMatchIn(combinedMeta)) -> "Altyazılı"
            else -> null
        }
    }
}

/**
 * Pure Kotlin subtitle cue timeline keeping a generous history window so ±250 ms sync shifts
 * evaluate immediately without seeking ExoPlayer.
 */
class SubtitleCueTimeline(
    private val historyWindowUs: Long = DEFAULT_HISTORY_WINDOW_US
) {
    data class Entry(
        val startTimeUs: Long,
        var endTimeUs: Long,
        val cues: List<Cue>
    )

    private val entries = mutableListOf<Entry>()

    @Synchronized
    fun addCues(startTimeUs: Long, durationUs: Long, cues: List<Cue>) {
        if (startTimeUs == C.TIME_UNSET) return

        // Close any previously open-ended cues (e.g., WebVTT/SRT without explicit end in sample)
        for (entry in entries) {
            if (entry.endTimeUs == Long.MAX_VALUE && entry.startTimeUs < startTimeUs) {
                entry.endTimeUs = startTimeUs
            }
        }

        if (cues.isEmpty()) return

        val resolvedEndUs = if (durationUs == C.TIME_UNSET || durationUs < 0L) {
            Long.MAX_VALUE
        } else {
            startTimeUs + durationUs
        }

        val duplicate = entries.any {
            it.startTimeUs == startTimeUs &&
                it.endTimeUs == resolvedEndUs &&
                it.cues == cues
        }
        if (duplicate) return

        entries.add(Entry(startTimeUs = startTimeUs, endTimeUs = resolvedEndUs, cues = cues.toList()))
        entries.sortBy { it.startTimeUs }
    }

    @Synchronized
    fun cuesAt(effectiveTimeUs: Long): List<Cue> {
        if (effectiveTimeUs < 0L || entries.isEmpty()) return emptyList()
        val active = mutableListOf<Cue>()
        for (entry in entries) {
            if (entry.startTimeUs > effectiveTimeUs) break
            if (effectiveTimeUs < entry.endTimeUs) {
                active.addAll(entry.cues)
            }
        }
        return active
    }

    @Synchronized
    fun pruneBefore(referenceTimeUs: Long) {
        val cutoffUs = (referenceTimeUs - historyWindowUs).coerceAtLeast(0L)
        if (cutoffUs <= 0L) return
        entries.removeAll { it.endTimeUs != Long.MAX_VALUE && it.endTimeUs <= cutoffUs }
    }

    @Synchronized
    fun hasEventsAtOrAfter(timeUs: Long): Boolean {
        return entries.any { it.endTimeUs == Long.MAX_VALUE || it.endTimeUs > timeUs }
    }

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_HISTORY_WINDOW_US = 120_000_000L // 120 seconds
    }
}

object Media3TrackInspector {

    const val EXTERNAL_SUBTITLE_ID_PREFIX = "cs_ext_"
    private val EXTERNAL_ID_REGEX = Regex("cs_ext_(\\d+)")
    private val UNKNOWN_LANG_TOKENS = setOf("", "und", "unk", "unknown", "zxx", "mul", "mis", "none")

    private val TURKISH_LANGUAGE_NAMES = mapOf(
        "tr" to "Türkçe",
        "tur" to "Türkçe",
        "en" to "İngilizce",
        "eng" to "İngilizce",
        "de" to "Almanca",
        "deu" to "Almanca",
        "ger" to "Almanca",
        "fr" to "Fransızca",
        "fra" to "Fransızca",
        "fre" to "Fransızca",
        "es" to "İspanyolca",
        "spa" to "İspanyolca",
        "it" to "İtalyanca",
        "ita" to "İtalyanca",
        "pt" to "Portekizce",
        "por" to "Portekizce",
        "ru" to "Rusça",
        "rus" to "Rusça",
        "ja" to "Japonca",
        "jpn" to "Japonca",
        "ko" to "Korece",
        "kor" to "Korece",
        "ar" to "Arapça",
        "ara" to "Arapça",
        "zh" to "Çince",
        "zho" to "Çince",
        "chi" to "Çince",
        "hi" to "Hintçe",
        "hin" to "Hintçe",
        "nl" to "Felemenkçe",
        "nld" to "Felemenkçe",
        "pl" to "Lehçe",
        "pol" to "Lehçe",
        "sv" to "İsveççe",
        "swe" to "İsveççe",
        "no" to "Norveççe",
        "nor" to "Norveççe",
        "da" to "Danca",
        "dan" to "Danca",
        "fi" to "Fince",
        "fin" to "Fince",
        "el" to "Yunanca",
        "ell" to "Yunanca",
        "fa" to "Farsça",
        "fas" to "Farsça",
        "az" to "Azerbaycanca",
        "aze" to "Azerbaycanca"
    )

    fun normalizeLanguageCode(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleaned in UNKNOWN_LANG_TOKENS) return ""
        val primary = cleaned.substringBefore('-').substringBefore('_')
        return if (primary in UNKNOWN_LANG_TOKENS) "" else cleaned
    }

    fun formatLanguageName(languageCode: String, fallbackUnknown: String = "Bilinmeyen Dil"): String {
        val norm = normalizeLanguageCode(languageCode)
        if (norm.isEmpty()) return fallbackUnknown
        val primary = norm.substringBefore('-').substringBefore('_')
        TURKISH_LANGUAGE_NAMES[norm]?.let { return it }
        TURKISH_LANGUAGE_NAMES[primary]?.let { baseName ->
            val region = norm.substringAfter('-', "").uppercase(Locale.ROOT)
            return if (region.isNotEmpty()) "$baseName ($region)" else baseName
        }
        val localeName = Locale.forLanguageTag(norm).getDisplayLanguage(Locale("tr")).trim()
        return if (localeName.isNotBlank() && !localeName.equals(norm, ignoreCase = true)) {
            localeName.replaceFirstChar { it.titlecase(Locale("tr")) }
        } else {
            norm.uppercase(Locale.ROOT)
        }
    }

    fun formatChannelLayout(channelCount: Int): String = when {
        channelCount == 1 -> "Mono"
        channelCount == 2 -> "Stereo"
        channelCount == 6 -> "5.1"
        channelCount == 8 -> "7.1"
        channelCount > 0 -> "${channelCount}ch"
        else -> ""
    }

    fun formatAudioCodec(format: Format): String {
        val mime = format.sampleMimeType.orEmpty().lowercase(Locale.ROOT)
        val codecs = format.codecs.orEmpty().lowercase(Locale.ROOT)
        return when {
            mime == MimeTypes.AUDIO_E_AC3_JOC || (codecs.contains("ec-3") && codecs.contains("joc")) -> "E-AC-3 Atmos"
            mime == MimeTypes.AUDIO_E_AC3 || codecs.startsWith("ec-3") -> "E-AC-3"
            mime == MimeTypes.AUDIO_AC3 || codecs.startsWith("ac-3") -> "AC-3"
            mime == MimeTypes.AUDIO_AC4 || codecs.startsWith("ac-4") -> "AC-4"
            mime == MimeTypes.AUDIO_AAC || codecs.startsWith("mp4a") -> "AAC"
            mime == MimeTypes.AUDIO_OPUS || codecs.contains("opus") -> "Opus"
            mime == MimeTypes.AUDIO_VORBIS || codecs.contains("vorbis") -> "Vorbis"
            mime == MimeTypes.AUDIO_DTS || mime == MimeTypes.AUDIO_DTS_HD || mime == MimeTypes.AUDIO_DTS_X -> "DTS"
            mime == MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            mime == MimeTypes.AUDIO_FLAC -> "FLAC"
            mime == MimeTypes.AUDIO_MPEG -> "MP3"
            else -> ""
        }
    }

    fun formatRoleFlags(roleFlags: Int): String = when {
        roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 -> "Sesli Betimleme"
        roleFlags and C.ROLE_FLAG_COMMENTARY != 0 -> "Yorum"
        roleFlags and C.ROLE_FLAG_DUB != 0 -> "Dublaj"
        roleFlags and C.ROLE_FLAG_ALTERNATE != 0 -> "Alternatif"
        else -> ""
    }

    private fun resolveFormatLabel(format: Format): String {
        val direct = format.label?.trim().orEmpty()
        if (direct.isNotBlank() && direct.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS) {
            return direct
        }
        val fromLabels = format.labels
            .firstOrNull { it.value.isNotBlank() && it.value.trim().lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS }
            ?.value
            ?.trim()
            .orEmpty()
        return fromLabels
    }

    fun formatSubtitleDisplayName(rawLabel: String?, rawLanguage: String?): String {
        val normCode = normalizeLanguageCode(rawLanguage)
        val cleanLabel = rawLabel?.trim().orEmpty()
        val langDisplay = if (normCode.isNotEmpty()) formatLanguageName(normCode) else ""
        return when {
            langDisplay.isNotEmpty() && cleanLabel.isNotBlank() &&
                !cleanLabel.equals(langDisplay, ignoreCase = true) &&
                !cleanLabel.equals(normCode, ignoreCase = true) -> "$langDisplay ($cleanLabel)"
            langDisplay.isNotEmpty() -> langDisplay
            cleanLabel.isNotBlank() && cleanLabel.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS -> cleanLabel
            else -> "Bilinmeyen Dil"
        }
    }

    fun formatResolutionLabel(height: Int): String = when {
        height >= 2160 -> "4K (2160p)"
        height >= 1440 -> "1440p"
        height >= 1080 -> "1080p"
        height >= 720 -> "720p"
        height >= 480 -> "480p"
        height >= 360 -> "360p"
        height > 0 -> "${height}p"
        else -> ""
    }

    fun buildTrackState(
        tracks: Tracks,
        subtitlesDisabledByUser: Boolean,
        supportedExternalSubtitles: List<ResolvedSubtitleTrack>,
        allExternalSubtitles: List<ResolvedSubtitleTrack>,
        subtitleErrorsByUrl: Map<String, String>,
        subtitleDecodeError: String?,
        isPlaying: Boolean,
        subtitleOffsetMs: Long,
        hasAudioOverride: Boolean = false,
        hasVideoOverride: Boolean = false,
        subtitleLoadingUrl: String? = null,
        retryableErrorUrls: Set<String> = emptySet(),
        separateDubLinks: List<SeparateDubLinkInfo> = emptyList()
    ): PlayerTrackState {
        val rawAudioTracks = mutableListOf<PlayerAudioTrack>()
        val rawVideoTracks = mutableListOf<PlayerVideoQualityTrack>()
        val subtitleTracks = mutableListOf<PlayerSubtitleTrack>()
        val matchedExternalUrls = mutableSetOf<String>()
        var detectedVideoHeight = 0

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (trackIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(trackIdx)
                        val isSelected = group.isTrackSelected(trackIdx)
                        if (isSelected && fmt.height > detectedVideoHeight) {
                            detectedVideoHeight = fmt.height
                        }
                        if (fmt.height > 0 && group.isTrackSupported(trackIdx)) {
                            val baseLabel = formatResolutionLabel(fmt.height)
                            rawVideoTracks += PlayerVideoQualityTrack(
                                id = fmt.id?.takeIf { it.isNotBlank() }?.let { "vid_${groupIdx}_${trackIdx}_$it" }
                                    ?: "vid_${groupIdx}_${trackIdx}",
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                width = fmt.width,
                                height = fmt.height,
                                bitrate = fmt.bitrate,
                                label = baseLabel,
                                isSupported = true,
                                isSelected = isSelected
                            )
                        }
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val langCode = normalizeLanguageCode(format.language)
                        val rawLabel = resolveFormatLabel(format)
                        val baseLang = formatLanguageName(langCode, fallbackUnknown = "Bilinmeyen Dil")
                        val displayName = if (
                            rawLabel.isNotBlank() &&
                            !rawLabel.equals(baseLang, ignoreCase = true) &&
                            !rawLabel.equals(langCode, ignoreCase = true) &&
                            rawLabel.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS
                        ) {
                            if (baseLang == "Bilinmeyen Dil") rawLabel else "$baseLang · $rawLabel"
                        } else {
                            baseLang
                        }
                        val stableId = format.id?.takeIf { it.isNotBlank() }?.let { "aud_${groupIdx}_${trackIdx}_$it" }
                            ?: "aud_${groupIdx}_${trackIdx}"
                        rawAudioTracks += PlayerAudioTrack(
                            id = stableId,
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            languageCode = langCode,
                            displayName = displayName,
                            channelLayoutLabel = formatChannelLayout(format.channelCount),
                            codecLabel = formatAudioCodec(format),
                            isSupported = group.isTrackSupported(trackIdx),
                            isSelected = group.isTrackSelected(trackIdx),
                            roleLabel = formatRoleFlags(format.roleFlags),
                            hasLanguageMetadata = langCode.isNotBlank() || rawLabel.isNotBlank(),
                            isDefaultFlag = (format.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0
                        )
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val extMatch = EXTERNAL_ID_REGEX.find(format.id.orEmpty())
                        val extIdx = extMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                        val extTrack = extIdx?.let {
                            allExternalSubtitles.getOrNull(it) ?: supportedExternalSubtitles.getOrNull(it)
                        }
                        if (extTrack != null) {
                            matchedExternalUrls += extTrack.url
                            val loadError = subtitleErrorsByUrl[extTrack.url]
                            val canRetry = extTrack.url in retryableErrorUrls
                            val groupSupported = group.isTrackSupported(trackIdx)
                            val trackSupported = extTrack.isSupported && loadError == null && groupSupported
                            val reason = loadError
                                ?: extTrack.unsupportedReason
                                ?: if (!groupSupported) "Oynatıcı bu harici altyazıyı desteklemiyor" else null
                            val resolvedSourceType = if (extTrack.url.startsWith("local-file://")) {
                                SubtitleSourceType.LOCAL_FILE
                            } else {
                                SubtitleSourceType.EXTERNAL_CLOUDSTREAM
                            }
                            subtitleTracks += PlayerSubtitleTrack(
                                id = "sub_ext_${groupIdx}_${trackIdx}",
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                languageCode = normalizeLanguageCode(extTrack.language.ifBlank { format.language }),
                                displayName = formatSubtitleDisplayName(extTrack.label, extTrack.language),
                                sourceType = resolvedSourceType,
                                mimeType = format.sampleMimeType?.takeIf {
                                    it.isNotBlank() && it != MimeTypes.APPLICATION_MEDIA3_CUES
                                } ?: extTrack.mimeType,
                                isSupported = trackSupported,
                                unsupportedReason = reason,
                                isSelected = !subtitlesDisabledByUser && trackSupported && group.isTrackSelected(trackIdx),
                                externalUrl = extTrack.url,
                                isLoading = subtitleLoadingUrl == extTrack.url,
                                errorMessage = loadError,
                                canRetryOnError = canRetry
                            )
                        } else {
                            val langCode = normalizeLanguageCode(format.language)
                            val groupSupported = group.isTrackSupported(trackIdx)
                            val formatLabel = resolveFormatLabel(format)
                            subtitleTracks += PlayerSubtitleTrack(
                                id = "sub_emb_${groupIdx}_${trackIdx}",
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                languageCode = langCode,
                                displayName = formatSubtitleDisplayName(formatLabel, langCode),
                                sourceType = SubtitleSourceType.EMBEDDED_STREAM,
                                mimeType = format.sampleMimeType.orEmpty().ifBlank { MimeTypes.TEXT_UNKNOWN },
                                isSupported = groupSupported,
                                unsupportedReason = if (groupSupported) null else "Bu gömülü altyazı formatı desteklenmiyor",
                                isSelected = !subtitlesDisabledByUser && groupSupported && group.isTrackSelected(trackIdx)
                            )
                        }
                    }
                }
            }
        }

        // Disambiguate identical audio track names
        val nameCounts = rawAudioTracks.groupingBy { "${it.displayName}|${it.detailSummary}" }.eachCount()
        val seenCounts = mutableMapOf<String, Int>()
        val audioTracks = rawAudioTracks.map { track ->
            val key = "${track.displayName}|${track.detailSummary}"
            if ((nameCounts[key] ?: 0) > 1) {
                val n = (seenCounts[key] ?: 0) + 1
                seenCounts[key] = n
                track.copy(displayName = "${track.displayName} #$n")
            } else {
                track
            }
        }

        // Include external CloudStream subtitles that are pending on-demand load, unsupported, or errored
        allExternalSubtitles.forEachIndexed { idx, sub ->
            if (sub.url in matchedExternalUrls) return@forEachIndexed
            val loadError = subtitleErrorsByUrl[sub.url]
            val canRetry = sub.url in retryableErrorUrls
            val isSelectable = sub.isSupported && (loadError == null || canRetry)
            val reason = loadError ?: sub.unsupportedReason
            val resolvedSourceType = if (sub.url.startsWith("local-file://")) {
                SubtitleSourceType.LOCAL_FILE
            } else {
                SubtitleSourceType.EXTERNAL_CLOUDSTREAM
            }
            subtitleTracks += PlayerSubtitleTrack(
                id = "sub_ext_ext_$idx",
                groupIndex = -1,
                trackIndex = -1,
                languageCode = normalizeLanguageCode(sub.language),
                displayName = formatSubtitleDisplayName(sub.label, sub.language),
                sourceType = resolvedSourceType,
                mimeType = sub.mimeType,
                isSupported = isSelectable,
                unsupportedReason = reason,
                isSelected = false,
                externalUrl = sub.url,
                isLoading = subtitleLoadingUrl == sub.url,
                errorMessage = loadError,
                canRetryOnError = canRetry,
                formatPendingVerification = !sub.formatFromUrlKnown && sub.isSupported && loadError == null
            )
        }

        val activeErr = subtitleDecodeError
            ?: subtitleTracks.firstOrNull { it.isSelected && !it.isSupported }?.unsupportedReason

        val videoQualityLabel = formatResolutionLabel(detectedVideoHeight)
        val heightCounts = rawVideoTracks.groupingBy { it.height }.eachCount()
        val videoQualityTracks = rawVideoTracks
            .sortedWith(compareByDescending<PlayerVideoQualityTrack> { it.height }.thenByDescending { it.bitrate })
            .map { q ->
                if ((heightCounts[q.height] ?: 0) > 1 && q.bitrate > 0) {
                    val mbps = String.format(Locale.US, "%.1f Mbps", q.bitrate / 1_000_000f)
                    q.copy(label = "${q.label} · $mbps")
                } else {
                    q
                }
            }

        return PlayerTrackState(
            audioTracks = audioTracks,
            subtitleTracks = subtitleTracks,
            videoQualityTracks = videoQualityTracks,
            isAutoVideoQualitySelected = !hasVideoOverride,
            subtitlesDisabled = subtitlesDisabledByUser,
            activeSubtitleError = activeErr,
            isPlaying = isPlaying,
            subtitleOffsetMs = subtitleOffsetMs,
            isAutoAudioSelected = !hasAudioOverride,
            separateDubLinks = separateDubLinks,
            subtitleLoadingUrl = subtitleLoadingUrl,
            videoQualityLabel = videoQualityLabel
        )
    }
}
