package com.cinandro.tv.domain.model

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreCatalogTest {

    @Test
    fun `allTmdbGenres contains all 27 official TMDB movie and tv genre IDs`() {
        val officialIds = setOf(
            28, 12, 16, 35, 80, 99, 18, 10751, 14, 36, 27, 10402, 9648,
            10749, 878, 10770, 53, 10752, 37,
            10759, 10762, 10763, 10764, 10765, 10766, 10767, 10768
        )
        assertEquals(27, officialIds.size)
        val catalogIds = GenreCatalog.allTmdbGenres.map { it.first }.toSet()
        assertEquals(officialIds, catalogIds)
        assertEquals(GenreCatalog.allTmdbGenres, GenreCatalog.filterableGenres)
    }

    @Test
    fun `allTmdbGenres is sorted in Turkish alphabetical order`() {
        val collator = Collator.getInstance(Locale("tr", "TR")).apply {
            strength = Collator.PRIMARY
        }
        val names = GenreCatalog.allTmdbGenres.map { it.second }
        val sorted = names.sortedWith { a, b -> collator.compare(a, b) }
        assertEquals(sorted, names)
    }

    @Test
    fun `mergeWithRemoteGenres preserves curated Turkish labels and adds new dynamic genres`() {
        val remote = listOf(
            GenreEntry(id = 878, name = "Sci-Fi Override Attempt"),
            GenreEntry(id = 99991, name = "Biyografi"),
            GenreEntry(id = 99992, name = "   ")
        )
        val merged = GenreCatalog.mergeWithRemoteGenres(remote)
        val mergedMap = merged.toMap()

        assertEquals("Bilim Kurgu", mergedMap[878])
        assertEquals("Biyografi", mergedMap[99991])
        assertTrue(!mergedMap.containsKey(99992))
        assertEquals(28, merged.size)
    }
}
