package com.keyif.tv.domain.player

import android.util.Log

enum class AudioDiagnosticEventType {
    NO_AUDIO_GROUPS,
    EMPTY_AUDIO_GROUP,
    UNSUPPORTED_FORMATS,
    MISSING_LANGUAGE_METADATA,
    LANGUAGE_INFERRED_FROM_LABEL,
    MULTIPLE_AUDIO_GROUPS,
    SELECTION_SUCCEEDED,
    SELECTION_FAILED
}

data class AudioDiagnosticEvent(
    val type: AudioDiagnosticEventType,
    val message: String,
    val isWarning: Boolean = false
)

data class AudioDiscoveryDiagnosticsReport(
    val audioGroupCount: Int,
    val totalTrackCount: Int,
    val supportedTrackCount: Int,
    val unsupportedTrackCount: Int,
    val unknownLanguageTrackCount: Int,
    val labelInferredTrackCount: Int,
    val events: List<AudioDiagnosticEvent>
) {
    fun toCompactSummary(): String {
        if (audioGroupCount == 0 || totalTrackCount == 0) {
            return "Ses grubu yok"
        }
        return "Grup: $audioGroupCount · Parça: $totalTrackCount (Desteklenen: $supportedTrackCount)"
    }
}

/**
 * Privacy-safe per-session audio diagnostics tracker.
 * Never logs stream URLs, referers, cookies, or sensitive headers.
 */
class AudioDiagnosticsTracker(
    private val logSink: (isWarning: Boolean, tag: String, message: String) -> Unit = { isWarn, tag, msg ->
        runCatching {
            if (isWarn) Log.w(tag, msg) else Log.d(tag, msg)
        }
    }
) {
    private val loggedSignatures = linkedSetOf<String>()
    private val recordedEvents = mutableListOf<AudioDiagnosticEvent>()

    @Synchronized
    fun recordDiscovery(
        sessionKey: String,
        report: AudioDiscoveryDiagnosticsReport
    ) {
        val safeSession = sessionKey.ifBlank { "default" }
        report.events.forEach { event ->
            val signature = "disc:${safeSession}:${event.type.name}:${event.message}"
            if (loggedSignatures.add(signature)) {
                recordedEvents += event
                logSink(event.isWarning, TAG, "[$safeSession] ${event.type.name}: ${event.message}")
            }
        }
    }

    @Synchronized
    fun recordSelectionOutcome(
        sessionKey: String,
        groupIndex: Int,
        trackIndex: Int,
        languageCode: String,
        succeeded: Boolean,
        reason: String = ""
    ) {
        val safeSession = sessionKey.ifBlank { "default" }
        val langTag = languageCode.ifBlank { "und" }
        val type = if (succeeded) {
            AudioDiagnosticEventType.SELECTION_SUCCEEDED
        } else {
            AudioDiagnosticEventType.SELECTION_FAILED
        }
        val msg = if (succeeded) {
            "Ses seçimi doğrulandı (grup=$groupIndex, parça=$trackIndex, dil=$langTag)"
        } else {
            "Ses seçimi başarısız (grup=$groupIndex, parça=$trackIndex, dil=$langTag): ${reason.ifBlank { "Media3 parçayı etkinleştirmedi" }}"
        }
        val signature = "sel:${safeSession}:${type.name}:$groupIndex:$trackIndex:$succeeded:$reason"
        if (loggedSignatures.add(signature)) {
            val event = AudioDiagnosticEvent(type = type, message = msg, isWarning = !succeeded)
            recordedEvents += event
            logSink(!succeeded, TAG, "[$safeSession] ${type.name}: $msg")
        }
    }

    @Synchronized
    fun recordedEvents(): List<AudioDiagnosticEvent> = recordedEvents.toList()

    @Synchronized
    fun clear() {
        loggedSignatures.clear()
        recordedEvents.clear()
    }

    companion object {
        private const val TAG = "KeyifAudioDiag"
    }
}
