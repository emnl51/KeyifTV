package com.keyif.tv.domain.player

import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.model.MediaType
import java.util.UUID

data class ResolvedPlaybackSession(
    val sessionId: String,
    val mediaId: Int,
    val mediaType: MediaType,
    val season: Int,
    val episode: Int,
    val providerName: String,
    val loadedTitle: String,
    val links: List<ResolvedCloudStreamLink>,
    val activeLinkIndex: Int = 0,
    val providerCandidates: List<ProviderSearchResult> = emptyList()
) {
    val activeLink: ResolvedCloudStreamLink?
        get() = links.getOrNull(activeLinkIndex) ?: links.firstOrNull()
}

/**
 * In-memory bounded session store holding transient expiring stream URLs, headers, cookies,
 * subtitles, and DRM license info. Intentionally never written to Room or disk preferences.
 */
class PlaybackSessionStore(
    private val maxEntries: Int = DEFAULT_CAPACITY
) {
    private val sessions = object : LinkedHashMap<String, ResolvedPlaybackSession>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolvedPlaybackSession>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun createSession(
        mediaId: Int,
        mediaType: MediaType,
        season: Int,
        episode: Int,
        providerName: String,
        loadedTitle: String,
        links: List<ResolvedCloudStreamLink>,
        selectedIndex: Int = 0,
        providerCandidates: List<ProviderSearchResult> = emptyList()
    ): ResolvedPlaybackSession {
        require(links.isNotEmpty()) { "Oturum oluşturmak için en az bir bağlantı gereklidir" }
        val sessionId = UUID.randomUUID().toString()
        val safeIdx = selectedIndex.coerceIn(0, links.lastIndex)
        val session = ResolvedPlaybackSession(
            sessionId = sessionId,
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            providerName = providerName,
            loadedTitle = loadedTitle,
            links = links.toList(),
            activeLinkIndex = safeIdx,
            providerCandidates = providerCandidates.toList()
        )
        sessions[sessionId] = session
        return session
    }

    @Synchronized
    fun getSession(sessionId: String?): ResolvedPlaybackSession? {
        val clean = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return sessions[clean]
    }

    @Synchronized
    fun updateActiveLinkIndex(sessionId: String, index: Int): ResolvedPlaybackSession? {
        val existing = sessions[sessionId] ?: return null
        if (existing.links.isEmpty()) return existing
        val safeIdx = index.coerceIn(0, existing.links.lastIndex)
        val updated = existing.copy(activeLinkIndex = safeIdx)
        sessions[sessionId] = updated
        return updated
    }

    @Synchronized
    fun updateSessionLinks(
        sessionId: String,
        providerName: String,
        loadedTitle: String,
        links: List<ResolvedCloudStreamLink>,
        selectedIndex: Int = 0,
        providerCandidates: List<ProviderSearchResult>? = null
    ): ResolvedPlaybackSession? {
        val existing = sessions[sessionId] ?: return null
        if (links.isEmpty()) return existing
        val safeIdx = selectedIndex.coerceIn(0, links.lastIndex)
        val updated = existing.copy(
            providerName = providerName,
            loadedTitle = loadedTitle,
            links = links.toList(),
            activeLinkIndex = safeIdx,
            providerCandidates = providerCandidates?.distinctBy { it.stableKey } ?: existing.providerCandidates
        )
        sessions[sessionId] = updated
        return updated
    }

    @Synchronized
    fun updateSessionCandidates(
        sessionId: String,
        providerCandidates: List<ProviderSearchResult>
    ): ResolvedPlaybackSession? {
        val existing = sessions[sessionId] ?: return null
        val merged = providerCandidates.distinctBy { it.stableKey }
        if (existing.providerCandidates == merged) return existing
        val updated = existing.copy(providerCandidates = merged)
        sessions[sessionId] = updated
        return updated
    }

    @Synchronized
    fun removeSession(sessionId: String?) {
        val clean = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        sessions.remove(clean)
    }

    @Synchronized
    fun size(): Int = sessions.size

    @Synchronized
    fun clearAll() {
        sessions.clear()
    }

    companion object {
        const val DEFAULT_CAPACITY = 16
    }
}
