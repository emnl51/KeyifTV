package com.lagradost.cloudstream3.utils

enum class Qualities(val value: Int) {
    Unknown(400),
    P144(144),
    P240(240),
    P360(360),
    P480(480),
    P720(720),
    P1080(1080),
    P1440(1440),
    P2160(2160);

    companion object {
        fun getQualityFromName(quality: String?): Int =
            com.lagradost.cloudstream3.Qualities.getQualityFromName(quality)
    }
}
