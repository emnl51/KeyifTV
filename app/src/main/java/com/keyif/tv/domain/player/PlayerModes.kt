package com.keyif.tv.domain.player

import java.util.Locale
import kotlin.math.abs

enum class PlayerMode(
    val label: String,
    val description: String
) {
    INTERNAL(
        label = "Dahili Oynatıcı",
        description = "KeyifTV içerisinde gömülü Media3 / WebView oynatıcıyı kullan"
    ),
    EXTERNAL(
        label = "Harici Oynatıcı",
        description = "Uyumlu bağlantıları seçili harici Android oynatıcıda başlat"
    ),
    ALWAYS_ASK(
        label = "Her Zaman Sor",
        description = "Her içerik başlatmada dahili veya harici oynatıcı seçimi sor"
    );

    companion object {
        fun fromName(raw: String?): PlayerMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INTERNAL
    }
}

enum class PlayerResizeMode(
    val label: String,
    val shortLabel: String
) {
    FIT(
        label = "Sığdır (Fit)",
        shortLabel = "Sığdır"
    ),
    FILL(
        label = "Doldur (Fill)",
        shortLabel = "Doldur"
    ),
    ZOOM(
        label = "Yakınlaştır (Zoom)",
        shortLabel = "Zoom"
    ),
    ORIGINAL(
        label = "Orijinal Boyut",
        shortLabel = "Orijinal"
    ),
    RATIO_16_9(
        label = "16:9 Oran",
        shortLabel = "16:9"
    );

    fun next(): PlayerResizeMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromName(raw: String?): PlayerResizeMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: FIT
    }
}

object PlaybackSpeedPreset {
    val SUPPORTED_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    fun normalizeSpeed(raw: Float): Float {
        if (!raw.isFinite() || raw <= 0f) return 1.0f
        val clamped = raw.coerceIn(0.5f, 2.0f)
        return SUPPORTED_SPEEDS.minByOrNull { abs(it - clamped) } ?: 1.0f
    }

    fun formatLabel(speed: Float): String {
        val norm = normalizeSpeed(speed)
        return when {
            abs(norm - 0.5f) < 0.01f -> "0.5x"
            abs(norm - 0.75f) < 0.01f -> "0.75x"
            abs(norm - 1.0f) < 0.01f -> "1.0x"
            abs(norm - 1.25f) < 0.01f -> "1.25x"
            abs(norm - 1.5f) < 0.01f -> "1.5x"
            abs(norm - 1.75f) < 0.01f -> "1.75x"
            abs(norm - 2.0f) < 0.01f -> "2.0x"
            else -> String.format(Locale.US, "%.2gx", norm)
        }
    }
}
