package com.keyif.tv.domain.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import java.util.Locale

data class AudioDiscoveryResult(
    val tracks: List<PlayerAudioTrack>,
    val diagnosticsReport: AudioDiscoveryDiagnosticsReport
)

object AudioTrackDiscovery {

    fun discover(tracks: Tracks): AudioDiscoveryResult {
        val discovered = mutableListOf<PlayerAudioTrack>()
        val events = mutableListOf<AudioDiagnosticEvent>()
        var audioGroupCount = 0
        var emptyGroupCount = 0
        var unsupportedCount = 0
        var unknownLanguageCount = 0
        var labelInferredCount = 0

        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            audioGroupCount++

            if (group.length == 0) {
                emptyGroupCount++
                events += AudioDiagnosticEvent(
                    type = AudioDiagnosticEventType.EMPTY_AUDIO_GROUP,
                    message = "Ses grubu #$groupIdx boş (parça içermiyor).",
                    isWarning = true
                )
                return@forEachIndexed
            }

            for (trackIdx in 0 until group.length) {
                val format = group.getTrackFormat(trackIdx)
                val rawLabel = AudioMetadataResolver.resolveFormatLabel(format)
                val resolution = AudioMetadataResolver.resolveLanguage(format, rawLabel)
                val displayName = AudioMetadataResolver.buildDisplayName(resolution, rawLabel)
                val isSupported = group.isTrackSupported(trackIdx)
                val isSelected = group.isTrackSelected(trackIdx)
                val rawTrackId = format.id?.trim().orEmpty()
                val stableId = if (rawTrackId.isNotEmpty()) {
                    "aud_${groupIdx}_${trackIdx}_$rawTrackId"
                } else {
                    "aud_${groupIdx}_${trackIdx}"
                }

                if (!isSupported) unsupportedCount++
                if (!resolution.hasReliableLanguage) unknownLanguageCount++
                if (resolution.source == AudioLanguageSource.LABEL_INFERRED) labelInferredCount++

                discovered += PlayerAudioTrack(
                    id = stableId,
                    groupIndex = groupIdx,
                    trackIndex = trackIdx,
                    languageCode = resolution.normalizedCode,
                    displayName = displayName,
                    channelLayoutLabel = AudioMetadataResolver.formatChannelLayout(format.channelCount),
                    codecLabel = AudioMetadataResolver.formatAudioCodec(format),
                    isSupported = isSupported,
                    isSelected = isSelected,
                    roleLabel = AudioMetadataResolver.formatRoleFlags(format.roleFlags),
                    hasLanguageMetadata = resolution.hasReliableLanguage,
                    isDefaultFlag = (format.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                    rawLanguage = resolution.rawLanguage,
                    rawLabel = rawLabel,
                    trackId = rawTrackId,
                    mimeType = format.sampleMimeType.orEmpty(),
                    channelCount = format.channelCount,
                    bitrate = format.bitrate,
                    languageSource = resolution.source
                )
            }
        }

        if (audioGroupCount == 0) {
            events += AudioDiagnosticEvent(
                type = AudioDiagnosticEventType.NO_AUDIO_GROUPS,
                message = "Media3 mevcut akışta hiç ses grubu bildirmedi.",
                isWarning = false
            )
        }
        if (audioGroupCount > 1) {
            events += AudioDiagnosticEvent(
                type = AudioDiagnosticEventType.MULTIPLE_AUDIO_GROUPS,
                message = "Akışta $audioGroupCount ayrı ses grubu tespit edildi (toplam ${discovered.size} parça).",
                isWarning = false
            )
        }
        if (unsupportedCount > 0) {
            events += AudioDiagnosticEvent(
                type = AudioDiagnosticEventType.UNSUPPORTED_FORMATS,
                message = "$unsupportedCount ses parçası cihaz/Media3 tarafından desteklenmiyor.",
                isWarning = true
            )
        }
        if (unknownLanguageCount > 0) {
            events += AudioDiagnosticEvent(
                type = AudioDiagnosticEventType.MISSING_LANGUAGE_METADATA,
                message = "$unknownLanguageCount ses parçası için geçerli dil metadatası bulunamadı.",
                isWarning = false
            )
        }
        if (labelInferredCount > 0) {
            events += AudioDiagnosticEvent(
                type = AudioDiagnosticEventType.LANGUAGE_INFERRED_FROM_LABEL,
                message = "$labelInferredCount ses parçası için dil bilgisi parça etiketinden çıkarıldı.",
                isWarning = false
            )
        }

        val supportedCount = discovered.count { it.isSupported }
        return AudioDiscoveryResult(
            tracks = discovered,
            diagnosticsReport = AudioDiscoveryDiagnosticsReport(
                audioGroupCount = audioGroupCount,
                totalTrackCount = discovered.size,
                supportedTrackCount = supportedCount,
                unsupportedTrackCount = unsupportedCount,
                unknownLanguageTrackCount = unknownLanguageCount,
                labelInferredTrackCount = labelInferredCount,
                events = events
            )
        )
    }
}

object AudioTrackCatalog {

    /**
     * Catalogs discovered Media3 tracks while strictly preserving every distinct
     * `(groupIndex, trackIndex)` entry. Replaces ambiguous `#1`/`#2` numbering with
     * meaningful metadata cues (bitrate, trackId, or Media3 group/track location).
     */
    fun catalog(rawTracks: List<PlayerAudioTrack>): List<PlayerAudioTrack> {
        if (rawTracks.size <= 1) return rawTracks

        val collisionGroups = rawTracks.groupBy { "${it.displayName}|${it.detailSummary}" }
        return rawTracks.map { track ->
            val key = "${track.displayName}|${track.detailSummary}"
            val peers = collisionGroups[key].orEmpty()
            if (peers.size <= 1) {
                track
            } else {
                val cue = resolveDisambiguationCue(track, peers)
                track.copy(displayName = "${track.displayName} · $cue")
            }
        }
    }

    private fun resolveDisambiguationCue(
        track: PlayerAudioTrack,
        peers: List<PlayerAudioTrack>
    ): String {
        val validBitrates = peers.map { it.bitrate }.filter { it > 0 }
        if (track.bitrate > 0 && validBitrates.size == peers.size && validBitrates.distinct().size > 1) {
            return "${(track.bitrate / 1000).coerceAtLeast(1)} kbps"
        }

        val validIds = peers.map { it.trackId }.filter { it.isNotBlank() }
        if (track.trackId.isNotBlank() && validIds.size == peers.size && validIds.distinct().size > 1) {
            return "ID ${track.trackId}"
        }

        val distinctGroups = peers.map { it.groupIndex }.distinct().size
        return if (distinctGroups > 1) {
            "Grup ${track.groupIndex + 1} · Parça ${track.trackIndex + 1}"
        } else {
            "Parça ${track.trackIndex + 1}"
        }
    }
}

sealed interface AudioSelectionCommandResult {
    data class ValidTarget(
        val group: Tracks.Group,
        val track: PlayerAudioTrack
    ) : AudioSelectionCommandResult

    data class Rejected(
        val userMessage: String,
        val diagnosticReason: String
    ) : AudioSelectionCommandResult
}

sealed interface AudioSelectionVerification {
    data object Verified : AudioSelectionVerification
    data object TargetMissing : AudioSelectionVerification
    data object UnsupportedFormat : AudioSelectionVerification
    data class NotSelected(val selectedDescription: String) : AudioSelectionVerification
}

object AudioTrackSelector {

    fun validateSelectionTarget(
        tracks: Tracks,
        track: PlayerAudioTrack
    ): AudioSelectionCommandResult {
        val group = tracks.groups.getOrNull(track.groupIndex)
            ?: return AudioSelectionCommandResult.Rejected(
                userMessage = "Seçilen ses parçası artık mevcut akışta bulunmuyor.",
                diagnosticReason = "groupIndex=${track.groupIndex} tracks.groups sınırları dışında"
            )
        if (group.type != C.TRACK_TYPE_AUDIO) {
            return AudioSelectionCommandResult.Rejected(
                userMessage = "Seçilen parça geçerli bir ses grubu değil.",
                diagnosticReason = "groupIndex=${track.groupIndex} türü=${group.type}"
            )
        }
        if (track.trackIndex !in 0 until group.length) {
            return AudioSelectionCommandResult.Rejected(
                userMessage = "Seçilen ses parçası indeksi geçersiz.",
                diagnosticReason = "trackIndex=${track.trackIndex}, group.length=${group.length}"
            )
        }
        if (!group.isTrackSupported(track.trackIndex)) {
            return AudioSelectionCommandResult.Rejected(
                userMessage = "Bu ses formatı (${track.codecLabel.ifBlank { track.displayName }}) cihaz tarafından desteklenmiyor.",
                diagnosticReason = "isTrackSupported=false (grup=${track.groupIndex}, parça=${track.trackIndex}, mime=${track.mimeType})"
            )
        }
        return AudioSelectionCommandResult.ValidTarget(group = group, track = track)
    }

    fun verifySelectedInTracks(
        tracks: Tracks,
        targetGroupIndex: Int,
        targetTrackIndex: Int
    ): AudioSelectionVerification {
        val group = tracks.groups.getOrNull(targetGroupIndex)
            ?: return AudioSelectionVerification.TargetMissing
        if (group.type != C.TRACK_TYPE_AUDIO || targetTrackIndex !in 0 until group.length) {
            return AudioSelectionVerification.TargetMissing
        }
        if (!group.isTrackSupported(targetTrackIndex)) {
            return AudioSelectionVerification.UnsupportedFormat
        }
        if (group.isTrackSelected(targetTrackIndex)) {
            return AudioSelectionVerification.Verified
        }
        val activeDesc = tracks.groups.mapIndexedNotNull { gIdx, grp ->
            if (grp.type != C.TRACK_TYPE_AUDIO) return@mapIndexedNotNull null
            val selIdx = (0 until grp.length).firstOrNull { grp.isTrackSelected(it) } ?: return@mapIndexedNotNull null
            "grup=$gIdx/parça=$selIdx"
        }.joinToString(",").ifBlank { "seçili yok" }
        return AudioSelectionVerification.NotSelected(selectedDescription = activeDesc)
    }

    /**
     * Selects the best supported track matching [preferredLanguageCode] without ambiguous cross-language guesses.
     * Priority: exact normalized tag match -> safe primary subtag family match (`tr-TR` <-> `tr`).
     * Never forces an unrelated track when no matching supported track exists.
     */
    fun findPreferredAudioTrack(
        tracks: List<PlayerAudioTrack>,
        preferredLanguageCode: String?
    ): PlayerAudioTrack? {
        val normPref = AudioMetadataResolver.normalizeLanguageCode(preferredLanguageCode)
        if (normPref.isEmpty()) return null
        val prefPrimary = AudioMetadataResolver.extractPrimaryLanguage(normPref)

        val supportedWithLanguage = tracks.filter {
            it.isSupported && it.languageCode.isNotBlank()
        }
        if (supportedWithLanguage.isEmpty()) return null

        val exactMatches = supportedWithLanguage.filter {
            it.languageCode.equals(normPref, ignoreCase = true)
        }
        val candidates = if (exactMatches.isNotEmpty()) {
            exactMatches
        } else {
            supportedWithLanguage.filter {
                AudioMetadataResolver.extractPrimaryLanguage(it.languageCode) == prefPrimary
            }
        }
        if (candidates.isEmpty()) return null

        return candidates.sortedWith(
            compareBy<PlayerAudioTrack>(
                { sourcePriorityRank(it.languageSource) },
                { if (it.isDefaultFlag) 0 else 1 },
                { roleSuitabilityRank(it.roleLabel) },
                { -(if (it.channelCount > 0) it.channelCount else 0) },
                { -(if (it.bitrate > 0) it.bitrate else 0) },
                { it.groupIndex },
                { it.trackIndex }
            )
        ).firstOrNull()
    }

    private fun sourcePriorityRank(source: AudioLanguageSource): Int = when (source) {
        AudioLanguageSource.STREAM_LANGUAGE -> 0
        AudioLanguageSource.FORMAT_METADATA -> 1
        AudioLanguageSource.LABEL_INFERRED -> 2
        AudioLanguageSource.UNKNOWN -> 3
    }

    private fun roleSuitabilityRank(roleLabel: String): Int = when (roleLabel.lowercase(Locale.ROOT)) {
        "yorum", "sesli betimleme" -> 2
        "alternatif" -> 1
        else -> 0
    }
}
