package com.cinandro.tv.domain.player

import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.RepoSourceItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedPlayerCatalogTest {

    @Test
    fun `merges enabled repo sources in priority order ahead of built-in sources`() {
        val repoSources = listOf(
            RepoSourceItem(
                sourceId = "s2",
                repoId = "r1",
                repoName = "TestRepo",
                name = "SecondPriority",
                description = "",
                iconUrl = null,
                languagesLabel = "TR",
                tvTypesCsv = "Movie,TvSeries",
                pluginUrl = "https://example.com/p2.cs3",
                derivedSiteUrl = "https://second.example",
                customUrlTemplate = "https://second.example/embed/{id}/{season}/{episode}",
                statusCode = 1,
                isEnabled = true,
                sortOrder = 2
            ),
            RepoSourceItem(
                sourceId = "s1",
                repoId = "r1",
                repoName = "TestRepo",
                name = "FirstStream",
                description = "",
                iconUrl = null,
                languagesLabel = "TR",
                tvTypesCsv = "Movie",
                pluginUrl = "https://cdn.example/video.m3u8",
                derivedSiteUrl = "https://cdn.example/{id}.m3u8",
                customUrlTemplate = "",
                statusCode = 1,
                isEnabled = true,
                sortOrder = 1
            ),
            RepoSourceItem(
                sourceId = "s3",
                repoId = "r1",
                repoName = "TestRepo",
                name = "DisabledSource",
                description = "",
                iconUrl = null,
                languagesLabel = "EN",
                tvTypesCsv = "Movie",
                pluginUrl = "",
                derivedSiteUrl = "https://disabled.example",
                customUrlTemplate = "",
                statusCode = 1,
                isEnabled = false,
                sortOrder = 0
            )
        )

        val tvSources = EmbedPlayerCatalog.getAllTvShowPlayers(
            id = 1396,
            mediaTitle = "Breaking Bad",
            season = 2,
            episode = 5,
            repoSources = repoSources
        )

        assertEquals(18, tvSources.size)
        assertEquals("FirstStream", tvSources[0].title)
        assertTrue(tvSources[0].isFromRepo)
        assertTrue(tvSources[0].isDirectStream)
        assertEquals("https://cdn.example/1396.m3u8", tvSources[0].sourceUrl)

        assertEquals("SecondPriority", tvSources[1].title)
        assertTrue(tvSources[1].isFromRepo)
        assertFalse(tvSources[1].isDirectStream)
        assertEquals("https://second.example/embed/1396/2/5", tvSources[1].sourceUrl)

        assertFalse(tvSources.any { it.title == "DisabledSource" })
        assertFalse(tvSources[2].isFromRepo)
    }

    @Test
    fun `marks binary-only plugin without site domain as requiring template setup`() {
        val repoSources = listOf(
            RepoSourceItem(
                sourceId = "bin1",
                repoId = "r1",
                repoName = "TestRepo",
                name = "BinaryOnly",
                description = "",
                iconUrl = null,
                languagesLabel = "TR",
                tvTypesCsv = "Movie",
                pluginUrl = "https://example.com/plugin.cs3",
                derivedSiteUrl = null,
                customUrlTemplate = "",
                statusCode = 1,
                isEnabled = true,
                sortOrder = 0
            )
        )

        val resolved = EmbedPlayerCatalog.buildRepoPlayerSources(
            repoSources = repoSources,
            id = 550,
            mediaType = MediaType.MOVIE,
            title = "Fight Club",
            season = 0,
            episode = 0
        )

        assertEquals(1, resolved.size)
        assertTrue(resolved[0].requiresTemplateSetup)
        assertEquals("", resolved[0].sourceUrl)
    }
}
