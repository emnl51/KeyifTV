package com.cinandro.tv.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedPlayerCatalogTest {

    @Test
    fun `getMoviePlayers returns all 16 built-in movie embed sources with start time`() {
        val sources = EmbedPlayerCatalog.getMoviePlayers(id = 550, startAtSec = 120)

        assertEquals(16, sources.size)
        assertEquals("VidLink", sources[0].title)
        assertTrue(sources[0].sourceUrl.contains("/movie/550"))
        assertTrue(sources[0].sourceUrl.contains("startAt=120"))
        assertTrue(sources[0].recommended)
    }

    @Test
    fun `getTvShowPlayers returns 16 built-in TV sources and clamps season and episode to 1`() {
        val sources = EmbedPlayerCatalog.getTvShowPlayers(
            id = 1396,
            season = 0,
            episode = 0,
            startAtSec = 45
        )

        assertEquals(16, sources.size)
        assertEquals("VidLink", sources[0].title)
        assertTrue(sources[0].sourceUrl.contains("/tv/1396/1/1"))
        assertTrue(sources[0].sourceUrl.contains("startAt=45"))
    }

    @Test
    fun `getYouTubeTrailerEmbedUrl returns valid autoplay YouTube embed URL`() {
        val url = EmbedPlayerCatalog.getYouTubeTrailerEmbedUrl(" dQw4w9WgXcQ ")
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1&mute=0&rel=0&modestbranding=1&playsinline=1",
            url
        )
    }
}
