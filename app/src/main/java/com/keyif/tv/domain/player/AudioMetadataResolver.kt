package com.keyif.tv.domain.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import java.util.Locale

enum class AudioLanguageSource {
    STREAM_LANGUAGE,
    FORMAT_METADATA,
    LABEL_INFERRED,
    UNKNOWN
}

data class AudioLanguageResolution(
    val normalizedCode: String,
    val rawLanguage: String,
    val source: AudioLanguageSource,
    val displayLanguageName: String,
    val hasReliableLanguage: Boolean
)

object AudioMetadataResolver {

    private val UNKNOWN_LANG_TOKENS = setOf(
        "", "und", "unk", "unknown", "zxx", "mul", "mis", "none", "null", "n/a", "na", "other", "unspecified"
    )

    private val ISO_3_TO_1_MAP = mapOf(
        "tur" to "tr",
        "eng" to "en",
        "deu" to "de",
        "ger" to "de",
        "fra" to "fr",
        "fre" to "fr",
        "spa" to "es",
        "ita" to "it",
        "por" to "pt",
        "rus" to "ru",
        "jpn" to "ja",
        "kor" to "ko",
        "ara" to "ar",
        "zho" to "zh",
        "chi" to "zh",
        "hin" to "hi",
        "nld" to "nl",
        "dut" to "nl",
        "pol" to "pl",
        "swe" to "sv",
        "nor" to "no",
        "nob" to "no",
        "nno" to "no",
        "dan" to "da",
        "fin" to "fi",
        "ell" to "el",
        "gre" to "el",
        "fas" to "fa",
        "per" to "fa",
        "aze" to "az",
        "ukr" to "uk",
        "ron" to "ro",
        "rum" to "ro",
        "ces" to "cs",
        "cze" to "cs",
        "hun" to "hu",
        "heb" to "he",
        "ind" to "id",
        "tha" to "th",
        "vie" to "vi"
    )

    private val TURKISH_LANGUAGE_NAMES = mapOf(
        "tr" to "Türkçe",
        "en" to "İngilizce",
        "de" to "Almanca",
        "fr" to "Fransızca",
        "es" to "İspanyolca",
        "it" to "İtalyanca",
        "pt" to "Portekizce",
        "ru" to "Rusça",
        "ja" to "Japonca",
        "ko" to "Korece",
        "ar" to "Arapça",
        "zh" to "Çince",
        "hi" to "Hintçe",
        "nl" to "Felemenkçe",
        "pl" to "Lehçe",
        "sv" to "İsveççe",
        "no" to "Norveççe",
        "da" to "Danca",
        "fi" to "Fince",
        "el" to "Yunanca",
        "fa" to "Farsça",
        "az" to "Azerbaycanca",
        "uk" to "Ukraynaca",
        "ro" to "Rumence",
        "cs" to "Çekçe",
        "hu" to "Macarca",
        "he" to "İbranice",
        "id" to "Endonezce",
        "th" to "Tayca",
        "vi" to "Vietnamca"
    )

    private data class LabelLanguagePattern(
        val code: String,
        val regex: Regex
    )

    private val LABEL_LANGUAGE_PATTERNS: List<LabelLanguagePattern> = listOf(
        LabelLanguagePattern("tr", Regex("""(?:^|[\s\-_./(\[])(türkçe|turkce|turkish|türkce|tr)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("en", Regex("""(?:^|[\s\-_./(\[])(english|ingilizce|eng|en)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("de", Regex("""(?:^|[\s\-_./(\[])(german|deutsch|almanca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("fr", Regex("""(?:^|[\s\-_./(\[])(french|français|francais|fransızca|fransizca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("es", Regex("""(?:^|[\s\-_./(\[])(spanish|español|espanol|ispanyolca|castellano|latino)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("it", Regex("""(?:^|[\s\-_./(\[])(italian|italiano|italyanca|italyan)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("pt", Regex("""(?:^|[\s\-_./(\[])(portuguese|português|portugues|portekizce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("ru", Regex("""(?:^|[\s\-_./(\[])(russian|русский|rusça|rusca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("ja", Regex("""(?:^|[\s\-_./(\[])(japanese|日本語|japonca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("ko", Regex("""(?:^|[\s\-_./(\[])(korean|한국어|korece)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("ar", Regex("""(?:^|[\s\-_./(\[])(arabic|العربية|arapça|arapca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("zh", Regex("""(?:^|[\s\-_./(\[])(chinese|mandarin|cantonese|çince|cince)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("hi", Regex("""(?:^|[\s\-_./(\[])(hindi|hintçe|hintce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("nl", Regex("""(?:^|[\s\-_./(\[])(dutch|nederlands|felemenkçe|felemenkce|hollandaca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("pl", Regex("""(?:^|[\s\-_./(\[])(polish|polski|lehçe|lehce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("sv", Regex("""(?:^|[\s\-_./(\[])(swedish|svenska|isveççe|isvecce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("no", Regex("""(?:^|[\s\-_./(\[])(norwegian|norsk|norveççe|norvecce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("da", Regex("""(?:^|[\s\-_./(\[])(danish|dansk|danca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("fi", Regex("""(?:^|[\s\-_./(\[])(finnish|suomi|fince)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("el", Regex("""(?:^|[\s\-_./(\[])(greek|yunanca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("fa", Regex("""(?:^|[\s\-_./(\[])(persian|farsi|farsça|farsca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("az", Regex("""(?:^|[\s\-_./(\[])(azerbaijani|azerbaycanca|azerice)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("uk", Regex("""(?:^|[\s\-_./(\[])(ukrainian|ukraynaca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("ro", Regex("""(?:^|[\s\-_./(\[])(romanian|română|rumence)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("cs", Regex("""(?:^|[\s\-_./(\[])(czech|čeština|çekçe|cekce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("hu", Regex("""(?:^|[\s\-_./(\[])(hungarian|magyar|macarca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("he", Regex("""(?:^|[\s\-_./(\[])(hebrew|ibranice)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("id", Regex("""(?:^|[\s\-_./(\[])(indonesian|bahasa indonesia|endonezce)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("th", Regex("""(?:^|[\s\-_./(\[])(thai|tayca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE)),
        LabelLanguagePattern("vi", Regex("""(?:^|[\s\-_./(\[])(vietnamese|tiếng việt|vietnamca)(?:$|[\s\-_./)\]])""", RegexOption.IGNORE_CASE))
    )

    private val VALID_SUBTAG_REGEX = Regex("^[a-z]{2,3}$")
    private val VALID_SCRIPT_REGEX = Regex("^[A-Za-z]{4}$")
    private val VALID_REGION_REGEX = Regex("^(?:[A-Za-z]{2}|\\d{3})$")

    fun normalizeLanguageCode(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return ""
        val lowered = cleaned.lowercase(Locale.ROOT)
        if (lowered in UNKNOWN_LANG_TOKENS) return ""

        val subtags = cleaned.replace('_', '-')
            .split('-')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (subtags.isEmpty()) return ""

        val primaryRaw = subtags.first().lowercase(Locale.ROOT)
        if (primaryRaw in UNKNOWN_LANG_TOKENS) return ""
        if (!VALID_SUBTAG_REGEX.matches(primaryRaw)) return ""

        val canonicalPrimary = ISO_3_TO_1_MAP[primaryRaw] ?: run {
            if (primaryRaw.length == 2 || primaryRaw in TURKISH_LANGUAGE_NAMES) primaryRaw else primaryRaw
        }
        if (canonicalPrimary in UNKNOWN_LANG_TOKENS) return ""

        val remaining = mutableListOf<String>()
        for (i in 1 until subtags.size) {
            val part = subtags[i]
            when {
                VALID_SCRIPT_REGEX.matches(part) -> {
                    val script = part.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
                    remaining += script
                }
                VALID_REGION_REGEX.matches(part) -> {
                    remaining += part.uppercase(Locale.ROOT)
                }
            }
        }
        return if (remaining.isEmpty()) {
            canonicalPrimary
        } else {
            "$canonicalPrimary-${remaining.joinToString("-")}"
        }
    }

    fun extractPrimaryLanguage(languageCode: String?): String {
        val norm = normalizeLanguageCode(languageCode)
        if (norm.isEmpty()) return ""
        return norm.substringBefore('-').lowercase(Locale.ROOT)
    }

    fun formatLanguageName(
        languageCode: String,
        fallbackUnknown: String = "Bilinmeyen Dil"
    ): String {
        val norm = normalizeLanguageCode(languageCode)
        if (norm.isEmpty()) return fallbackUnknown
        val primary = extractPrimaryLanguage(norm)
        val regionOrScript = norm.substringAfter('-', "")
        TURKISH_LANGUAGE_NAMES[primary]?.let { baseName ->
            return if (regionOrScript.isNotEmpty()) "$baseName ($regionOrScript)" else baseName
        }
        val locale = Locale.forLanguageTag(norm)
        val localeName = locale.getDisplayLanguage(Locale("tr")).trim()
        return if (localeName.isNotBlank() && !localeName.equals(norm, ignoreCase = true) && !localeName.equals(primary, ignoreCase = true)) {
            val base = localeName.replaceFirstChar { it.titlecase(Locale("tr")) }
            if (regionOrScript.isNotEmpty()) "$base ($regionOrScript)" else base
        } else {
            norm.uppercase(Locale.ROOT)
        }
    }

    fun resolveFormatLabel(format: Format): String {
        val direct = format.label?.trim().orEmpty()
        if (direct.isNotBlank() && direct.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS) {
            return direct
        }
        return format.labels
            .firstOrNull {
                val trimmed = it.value.trim()
                trimmed.isNotBlank() && trimmed.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS
            }
            ?.value
            ?.trim()
            .orEmpty()
    }

    fun inferLanguageFromLabel(label: String?): String {
        val clean = label?.trim().orEmpty()
        if (clean.isBlank() || clean.lowercase(Locale.ROOT) in UNKNOWN_LANG_TOKENS) return ""
        for (pattern in LABEL_LANGUAGE_PATTERNS) {
            if (pattern.regex.containsMatchIn(clean)) {
                return pattern.code
            }
        }
        return ""
    }

    fun resolveLanguage(format: Format, resolvedLabel: String = resolveFormatLabel(format)): AudioLanguageResolution {
        val rawFormatLang = format.language?.trim().orEmpty()

        // Priority 1: Valid Format.language
        val normPrimary = normalizeLanguageCode(rawFormatLang)
        if (normPrimary.isNotEmpty()) {
            return AudioLanguageResolution(
                normalizedCode = normPrimary,
                rawLanguage = rawFormatLang,
                source = AudioLanguageSource.STREAM_LANGUAGE,
                displayLanguageName = formatLanguageName(normPrimary),
                hasReliableLanguage = true
            )
        }

        // Priority 2: Other reliable metadata fields on Format (Format.labels[i].language)
        val labelMetadataMatch = format.labels
            .asSequence()
            .mapNotNull { entry ->
                val rawMetaLang = entry.language?.trim().orEmpty()
                val normMeta = normalizeLanguageCode(rawMetaLang)
                if (normMeta.isNotEmpty()) rawMetaLang to normMeta else null
            }
            .firstOrNull()
        if (labelMetadataMatch != null) {
            val (rawMetaLang, normMeta) = labelMetadataMatch
            return AudioLanguageResolution(
                normalizedCode = normMeta,
                rawLanguage = rawFormatLang.ifBlank { rawMetaLang },
                source = AudioLanguageSource.FORMAT_METADATA,
                displayLanguageName = formatLanguageName(normMeta),
                hasReliableLanguage = true
            )
        }

        // Priority 3: Infer from track label text (distinguished from stream-provided metadata)
        val labelCandidates = buildList {
            if (resolvedLabel.isNotBlank()) add(resolvedLabel)
            format.labels.forEach { if (it.value.isNotBlank()) add(it.value.trim()) }
        }.distinct()
        for (candidate in labelCandidates) {
            val inferred = inferLanguageFromLabel(candidate)
            if (inferred.isNotEmpty()) {
                return AudioLanguageResolution(
                    normalizedCode = inferred,
                    rawLanguage = rawFormatLang,
                    source = AudioLanguageSource.LABEL_INFERRED,
                    displayLanguageName = formatLanguageName(inferred),
                    hasReliableLanguage = true
                )
            }
        }

        // Priority 4: Preserve unknown without fabricating
        return AudioLanguageResolution(
            normalizedCode = "",
            rawLanguage = rawFormatLang,
            source = AudioLanguageSource.UNKNOWN,
            displayLanguageName = "Bilinmeyen Dil",
            hasReliableLanguage = false
        )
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
            mime == MimeTypes.AUDIO_DTS_X || codecs.contains("dtsx") -> "DTS:X"
            mime == MimeTypes.AUDIO_DTS_HD || codecs.contains("dtsh") -> "DTS-HD"
            mime == MimeTypes.AUDIO_DTS || codecs.startsWith("dts") -> "DTS"
            mime == MimeTypes.AUDIO_TRUEHD || codecs.contains("mlpa") -> "TrueHD"
            mime == MimeTypes.AUDIO_FLAC || codecs.contains("flac") -> "FLAC"
            mime == MimeTypes.AUDIO_ALAC || codecs.contains("alac") -> "ALAC"
            mime == MimeTypes.AUDIO_MPEG -> "MP3"
            mime.startsWith("audio/raw") -> "PCM"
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

    fun buildDisplayName(
        resolution: AudioLanguageResolution,
        rawLabel: String
    ): String {
        val cleanLabel = rawLabel.trim()
        val baseLang = resolution.displayLanguageName
        return if (
            cleanLabel.isNotBlank() &&
            cleanLabel.lowercase(Locale.ROOT) !in UNKNOWN_LANG_TOKENS &&
            !cleanLabel.equals(baseLang, ignoreCase = true) &&
            !cleanLabel.equals(resolution.normalizedCode, ignoreCase = true) &&
            !cleanLabel.equals(resolution.rawLanguage, ignoreCase = true)
        ) {
            if (!resolution.hasReliableLanguage) cleanLabel else "$baseLang · $cleanLabel"
        } else {
            baseLang
        }
    }
}
