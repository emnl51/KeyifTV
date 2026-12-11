package com.keyif.tv.domain.player

import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.model.UserPreferences

sealed interface PlaybackRouteDecision {
    data object UseInternal : PlaybackRouteDecision

    data class AskPlayerChoice(
        val installedPlayers: List<ExternalPlayerDescriptor>,
        val linkCompatibilityWarnings: Map<String, String>
    ) : PlaybackRouteDecision

    data class UseExternal(
        val targetPlayer: ExternalPlayerDescriptor
    ) : PlaybackRouteDecision

    data class ExternalUnavailableFallbackToInternal(
        val reason: String,
        val requiresInternalOnly: Boolean
    ) : PlaybackRouteDecision
}

/**
 * Coordinates playback routing between KeyifTV Internal Player, External Player, and Always Ask
 * while guaranteeing DRM/WebView-only streams and incompatible headers are safely handled.
 */
object PlayerManager {

    fun decideRoute(
        preferences: UserPreferences,
        activeLink: ResolvedCloudStreamLink?,
        isTrailerMode: Boolean,
        forceWebViewFallback: Boolean,
        installedExternalPlayers: List<ExternalPlayerDescriptor>,
        allKnownAndInstalledPlayers: List<ExternalPlayerDescriptor> = installedExternalPlayers
    ): PlaybackRouteDecision {
        val mode = PlayerMode.fromName(preferences.playerMode)
        if (mode == PlayerMode.INTERNAL) {
            return PlaybackRouteDecision.UseInternal
        }

        val linkDirectness = ExternalPlaybackCompatibility.evaluateLinkDirectness(
            link = activeLink,
            isTrailerMode = isTrailerMode,
            forceWebViewFallback = forceWebViewFallback
        )
        if (linkDirectness is ExternalCompatibilityResult.Blocked) {
            return if (mode == PlayerMode.EXTERNAL) {
                PlaybackRouteDecision.ExternalUnavailableFallbackToInternal(
                    reason = linkDirectness.reason,
                    requiresInternalOnly = linkDirectness.requiresInternalOnly
                )
            } else {
                // ALWAYS_ASK still routes trailer/WebView embeds internally without blocking the user
                PlaybackRouteDecision.UseInternal
            }
        }

        val safeLink = activeLink ?: return PlaybackRouteDecision.UseInternal
        val requestPreview = ExternalPlayerRequest(
            title = safeLink.label,
            streamUrl = safeLink.url,
            mimeType = ExternalPlaybackCompatibility.resolveVideoMimeType(safeLink),
            headers = safeLink.headers,
            referer = safeLink.referer,
            cookies = safeLink.cookies,
            hasDrm = safeLink.drmConfig != null,
            isDirectStream = safeLink.isDirectStream
        )

        if (mode == PlayerMode.ALWAYS_ASK) {
            val warnings = linkedMapOf<String, String>()
            installedExternalPlayers.forEach { player ->
                val compat = ExternalPlaybackCompatibility.evaluate(
                    request = requestPreview,
                    capabilities = player.capabilities,
                    playerName = player.displayName
                )
                if (compat is ExternalCompatibilityResult.Blocked) {
                    warnings[player.packageName] = compat.reason
                }
            }
            return PlaybackRouteDecision.AskPlayerChoice(
                installedPlayers = installedExternalPlayers,
                linkCompatibilityWarnings = warnings
            )
        }

        // PlayerMode.EXTERNAL
        val preferredPkg = preferences.preferredExternalPlayerPackage.trim()
        val chosenPlayer = if (preferredPkg.isNotEmpty()) {
            allKnownAndInstalledPlayers.firstOrNull {
                it.packageName.equals(preferredPkg, ignoreCase = true)
            }
        } else {
            installedExternalPlayers.firstOrNull()
        }

        if (chosenPlayer == null || !chosenPlayer.isInstalled) {
            val missingName = chosenPlayer?.displayName
                ?: KnownExternalPlayer.fromPackageName(preferredPkg)?.displayName
                ?: "Seçili harici oynatıcı"
            return PlaybackRouteDecision.ExternalUnavailableFallbackToInternal(
                reason = "$missingName cihazda yüklü değil. Dahili oynatıcı veya başka bir harici oynatıcı kullanabilirsiniz.",
                requiresInternalOnly = false
            )
        }

        return when (
            val compat = ExternalPlaybackCompatibility.evaluate(
                request = requestPreview,
                capabilities = chosenPlayer.capabilities,
                playerName = chosenPlayer.displayName
            )
        ) {
            ExternalCompatibilityResult.Compatible -> PlaybackRouteDecision.UseExternal(chosenPlayer)
            is ExternalCompatibilityResult.Blocked -> PlaybackRouteDecision.ExternalUnavailableFallbackToInternal(
                reason = compat.reason,
                requiresInternalOnly = compat.requiresInternalOnly
            )
        }
    }
}
