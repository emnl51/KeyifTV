@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.ui.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Message
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Util
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.text.SubtitleDecoderFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.extractor.text.CueDecoder
import androidx.media3.extractor.text.SubtitleDecoder
import androidx.media3.extractor.text.SubtitleDecoderException
import androidx.media3.extractor.text.SubtitleInputBuffer
import com.keyif.tv.domain.player.SubtitleCueTimeline

/**
 * Custom Media3 text renderer built around [SubtitleCueTimeline] so ±250 ms subtitle sync shifts
 * take effect immediately—even when paused—for both external CloudStream and embedded subtitles
 * without calling `exoPlayer.seekTo()`.
 */
class SyncAwareTextRenderer(
    private val output: TextOutput,
    outputLooper: Looper?,
    initialOffsetMs: Long = 0L,
    private val decoderFactory: SubtitleDecoderFactory = SubtitleDecoderFactory.DEFAULT,
    private val onSubtitleError: (String) -> Unit = {}
) : BaseRenderer(C.TRACK_TYPE_TEXT), Handler.Callback {

    private val outputHandler: Handler? = outputLooper?.let { Util.createHandler(it, this) }
    private val timeline = SubtitleCueTimeline()
    private val cueDecoder = CueDecoder()
    private val cueInputBuffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
    private val formatHolder = FormatHolder()

    private var streamFormat: Format? = null
    private var subtitleDecoder: SubtitleDecoder? = null
    private var nextSubtitleInputBuffer: SubtitleInputBuffer? = null
    private var inputStreamEnded = false
    private var outputStreamEnded = false

    private var offsetUs: Long = initialOffsetMs * 1_000L
    private var lastPositionUs: Long = C.TIME_UNSET
    private var lastDecodedTimeUs: Long = C.TIME_UNSET
    private var lastDispatchedCues: List<Cue>? = null

    override fun getName(): String = "SyncAwareTextRenderer"

    override fun supportsFormat(format: Format): Int {
        return when {
            format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES ||
                decoderFactory.supportsFormat(format) -> {
                RendererCapabilities.create(
                    if (format.cryptoType == C.CRYPTO_TYPE_NONE) {
                        C.FORMAT_HANDLED
                    } else {
                        C.FORMAT_UNSUPPORTED_DRM
                    }
                )
            }
            MimeTypes.isText(format.sampleMimeType) ->
                RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
            else ->
                RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        }
    }

    override fun isReady(): Boolean = true

    override fun isEnded(): Boolean = outputStreamEnded

    override fun onStreamChanged(
        formats: Array<out Format>,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId
    ) {
        val nextFormat = formats.firstOrNull()
        val formatChanged = nextFormat != streamFormat
        streamFormat = nextFormat
        if (formatChanged) {
            releaseSubtitleDecoder()
            if (nextFormat != null && nextFormat.sampleMimeType != MimeTypes.APPLICATION_MEDIA3_CUES) {
                initSubtitleDecoder(nextFormat)
            }
        }
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean) {
        clearOutput()
        timeline.clear()
        inputStreamEnded = false
        outputStreamEnded = false
        lastPositionUs = positionUs
        lastDecodedTimeUs = C.TIME_UNSET
        nextSubtitleInputBuffer = null
        cueInputBuffer.clear()
        runCatching { subtitleDecoder?.flush() }
    }

    override fun onDisabled() {
        streamFormat = null
        clearOutput()
        timeline.clear()
        lastPositionUs = C.TIME_UNSET
        lastDecodedTimeUs = C.TIME_UNSET
        inputStreamEnded = false
        outputStreamEnded = false
        cueInputBuffer.clear()
        releaseSubtitleDecoder()
    }

    override fun handleMessage(messageType: Int, message: Any?) {
        if (messageType == MSG_SET_SUBTITLE_OFFSET_MS) {
            val newOffsetMs = (message as? Number)?.toLong() ?: return
            val newOffsetUs = newOffsetMs * 1_000L
            if (newOffsetUs != offsetUs) {
                offsetUs = newOffsetUs
                val currentPos = lastPositionUs
                if (currentPos != C.TIME_UNSET) {
                    val effectiveTimeUs = (currentPos - offsetUs).coerceAtLeast(0L)
                    drainUpstream(effectiveTimeUs + LOOKAHEAD_WINDOW_US)
                    evaluateAndDispatchCues(positionUs = currentPos, force = true)
                }
            }
            return
        }
        super.handleMessage(messageType, message)
    }

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        if (streamFormat == null) return
        lastPositionUs = positionUs
        val effectiveTimeUs = (positionUs - offsetUs).coerceAtLeast(0L)

        drainUpstream(effectiveTimeUs + LOOKAHEAD_WINDOW_US)
        timeline.pruneBefore(minOf(positionUs, effectiveTimeUs))
        evaluateAndDispatchCues(positionUs = positionUs, force = false)

        if (inputStreamEnded && !timeline.hasEventsAtOrAfter(effectiveTimeUs)) {
            outputStreamEnded = true
        } else if (!inputStreamEnded) {
            outputStreamEnded = false
        }
    }

    private fun drainUpstream(targetHorizonUs: Long) {
        val format = streamFormat ?: return
        if (format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) {
            drainMedia3Cues(targetHorizonUs)
        } else {
            drainLegacySubtitles(format, targetHorizonUs)
        }
    }

    private fun drainMedia3Cues(targetHorizonUs: Long) {
        var iterations = 0
        while (!inputStreamEnded &&
            iterations < MAX_SAMPLES_PER_PASS &&
            (lastDecodedTimeUs == C.TIME_UNSET || lastDecodedTimeUs <= targetHorizonUs)
        ) {
            iterations++
            cueInputBuffer.clear()
            when (readSource(formatHolder, cueInputBuffer, 0)) {
                C.RESULT_FORMAT_READ -> {
                    streamFormat = formatHolder.format
                    return
                }
                C.RESULT_BUFFER_READ -> {
                    if (cueInputBuffer.isEndOfStream) {
                        inputStreamEnded = true
                        return
                    }
                    cueInputBuffer.flip()
                    val data = cueInputBuffer.data ?: continue
                    try {
                        val decoded = if (data.hasArray()) {
                            cueDecoder.decode(
                                cueInputBuffer.timeUs,
                                data.array(),
                                data.arrayOffset() + data.position(),
                                data.remaining()
                            )
                        } else {
                            val bytes = ByteArray(data.remaining())
                            data.get(bytes)
                            cueDecoder.decode(cueInputBuffer.timeUs, bytes, 0, bytes.size)
                        }
                        timeline.addCues(decoded.startTimeUs, decoded.durationUs, decoded.cues)
                        if (lastDecodedTimeUs == C.TIME_UNSET || decoded.startTimeUs > lastDecodedTimeUs) {
                            lastDecodedTimeUs = decoded.startTimeUs
                        }
                    } catch (t: Throwable) {
                        notifySubtitleFailure("Altyazı verisi çözümlenemedi (${t.javaClass.simpleName})")
                    }
                }
                else -> return
            }
        }
    }

    private fun drainLegacySubtitles(format: Format, targetHorizonUs: Long) {
        var decoder = subtitleDecoder
        if (decoder == null) {
            decoder = initSubtitleDecoder(format) ?: return
        }

        // First collect any decoded output buffers
        try {
            while (true) {
                val outBuffer = decoder.dequeueOutputBuffer() ?: break
                try {
                    val count = outBuffer.eventTimeCount
                    for (i in 0 until count) {
                        val startUs = outBuffer.getEventTime(i)
                        val cues = outBuffer.getCues(startUs)
                        val durationUs = if (i + 1 < count) {
                            (outBuffer.getEventTime(i + 1) - startUs).coerceAtLeast(0L)
                        } else {
                            C.TIME_UNSET
                        }
                        timeline.addCues(startUs, durationUs, cues)
                        if (lastDecodedTimeUs == C.TIME_UNSET || startUs > lastDecodedTimeUs) {
                            lastDecodedTimeUs = startUs
                        }
                    }
                    if (outBuffer.isEndOfStream) {
                        inputStreamEnded = true
                    }
                } finally {
                    outBuffer.release()
                }
            }
        } catch (e: SubtitleDecoderException) {
            notifySubtitleFailure("Altyazı akışı çözümlenemedi (${e.javaClass.simpleName})")
            clearOutput()
            runCatching { decoder.flush() }
            nextSubtitleInputBuffer = null
            return
        }

        var iterations = 0
        while (!inputStreamEnded &&
            iterations < MAX_SAMPLES_PER_PASS &&
            (lastDecodedTimeUs == C.TIME_UNSET || lastDecodedTimeUs <= targetHorizonUs)
        ) {
            iterations++
            val inputBuffer = nextSubtitleInputBuffer ?: try {
                decoder.dequeueInputBuffer()
            } catch (e: SubtitleDecoderException) {
                notifySubtitleFailure("Altyazı tamponu hazırlanamadı (${e.javaClass.simpleName})")
                return
            } ?: return

            nextSubtitleInputBuffer = inputBuffer
            inputBuffer.clear()
            when (readSource(formatHolder, inputBuffer, 0)) {
                C.RESULT_FORMAT_READ -> {
                    val newFormat = formatHolder.format
                    streamFormat = newFormat
                    nextSubtitleInputBuffer = null
                    if (newFormat != null && newFormat != format) {
                        releaseSubtitleDecoder()
                        initSubtitleDecoder(newFormat)
                    }
                    return
                }
                C.RESULT_BUFFER_READ -> {
                    if (inputBuffer.isEndOfStream) {
                        inputStreamEnded = true
                        try {
                            decoder.queueInputBuffer(inputBuffer)
                        } catch (_: SubtitleDecoderException) {
                        }
                        nextSubtitleInputBuffer = null
                        return
                    }
                    inputBuffer.subsampleOffsetUs = format.subsampleOffsetUs
                    inputBuffer.flip()
                    try {
                        decoder.queueInputBuffer(inputBuffer)
                    } catch (e: SubtitleDecoderException) {
                        notifySubtitleFailure("Altyazı örneği çözümlenemedi (${e.javaClass.simpleName})")
                    }
                    nextSubtitleInputBuffer = null
                }
                else -> return
            }
        }

        // Collect immediately decoded output if decoder finished synchronously
        try {
            while (true) {
                val outBuffer = decoder.dequeueOutputBuffer() ?: break
                try {
                    val count = outBuffer.eventTimeCount
                    for (i in 0 until count) {
                        val startUs = outBuffer.getEventTime(i)
                        val cues = outBuffer.getCues(startUs)
                        val durationUs = if (i + 1 < count) {
                            (outBuffer.getEventTime(i + 1) - startUs).coerceAtLeast(0L)
                        } else {
                            C.TIME_UNSET
                        }
                        timeline.addCues(startUs, durationUs, cues)
                        if (lastDecodedTimeUs == C.TIME_UNSET || startUs > lastDecodedTimeUs) {
                            lastDecodedTimeUs = startUs
                        }
                    }
                    if (outBuffer.isEndOfStream) {
                        inputStreamEnded = true
                    }
                } finally {
                    outBuffer.release()
                }
            }
        } catch (e: SubtitleDecoderException) {
            notifySubtitleFailure("Altyazı çözümlenemedi (${e.javaClass.simpleName})")
        }
    }

    private fun initSubtitleDecoder(format: Format): SubtitleDecoder? {
        return try {
            decoderFactory.createDecoder(format).also {
                subtitleDecoder = it
            }
        } catch (t: Throwable) {
            notifySubtitleFailure("Altyazı çözücü başlatılamadı (${t.javaClass.simpleName})")
            null
        }
    }

    private fun releaseSubtitleDecoder() {
        nextSubtitleInputBuffer = null
        runCatching { subtitleDecoder?.release() }
        subtitleDecoder = null
    }

    private fun evaluateAndDispatchCues(positionUs: Long, force: Boolean) {
        val effectiveTimeUs = (positionUs - offsetUs).coerceAtLeast(0L)
        val activeCues = timeline.cuesAt(effectiveTimeUs)
        if (!force && activeCues == lastDispatchedCues) return
        lastDispatchedCues = activeCues
        val presentationUs = if (positionUs != C.TIME_UNSET) {
            (positionUs - streamOffsetUs).coerceAtLeast(0L)
        } else {
            0L
        }
        updateOutput(CueGroup(activeCues, presentationUs))
    }

    private fun clearOutput() {
        lastDispatchedCues = emptyList()
        updateOutput(CueGroup.EMPTY_TIME_ZERO)
    }

    private fun updateOutput(cueGroup: CueGroup) {
        if (outputHandler != null) {
            outputHandler.obtainMessage(MSG_UPDATE_OUTPUT, cueGroup).sendToTarget()
        } else {
            invokeUpdateOutputInternal(cueGroup)
        }
    }

    override fun handleMessage(msg: Message): Boolean {
        if (msg.what == MSG_UPDATE_OUTPUT) {
            val cueGroup = msg.obj as? CueGroup ?: return true
            invokeUpdateOutputInternal(cueGroup)
            return true
        }
        return false
    }

    private fun invokeUpdateOutputInternal(cueGroup: CueGroup) {
        @Suppress("DEPRECATION")
        output.onCues(cueGroup.cues)
        output.onCues(cueGroup)
    }

    private fun notifySubtitleFailure(message: String) {
        if (outputHandler != null) {
            outputHandler.post { onSubtitleError(message) }
        } else {
            onSubtitleError(message)
        }
    }

    companion object {
        const val MSG_SET_SUBTITLE_OFFSET_MS = 10_001
        private const val MSG_UPDATE_OUTPUT = 1
        private const val LOOKAHEAD_WINDOW_US = 15_000_000L // 15 seconds ahead for negative offsets
        private const val MAX_SAMPLES_PER_PASS = 32
    }
}

class SyncAwareRenderersFactory(
    context: Context,
    private val initialOffsetMsProvider: () -> Long,
    private val onTextRendererCreated: (SyncAwareTextRenderer) -> Unit,
    private val onSubtitleError: (String) -> Unit
) : DefaultRenderersFactory(context) {

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        val renderer = SyncAwareTextRenderer(
            output = output,
            outputLooper = outputLooper,
            initialOffsetMs = initialOffsetMsProvider(),
            onSubtitleError = onSubtitleError
        )
        onTextRendererCreated(renderer)
        out.add(renderer)
    }
}
