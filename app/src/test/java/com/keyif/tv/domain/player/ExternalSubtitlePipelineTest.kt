@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.domain.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalSubtitlePipelineTest {

    @Test
    fun `CloudStream SRT subtitle via extensionless URL is sniffed, parsed with Media3, and yields cues`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Merhaba Dünya

            2
            00:00:04,000 --> 00:00:06,000
            İkinci satır
        """.trimIndent()

        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = srt.toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "application/octet-stream",
            sourceUrl = "https://cdn.example.com/sub?id=42&sig=xyz",
            urlHintMimeType = null,
            language = "tr",
            label = "Türkçe"
        )

        assertTrue("Expected Success, got $outcome", outcome is SubtitleLoadOutcome.Success)
        val payload = (outcome as SubtitleLoadOutcome.Success).payload
        assertEquals(MimeTypes.APPLICATION_SUBRIP, payload.mimeType)
        assertEquals(2, payload.cueCount)
    }

    @Test
    fun `WebVTT subtitle validates and parses cleanly into Media3 cues`() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:03.000
            Hello World

            00:00:04.250 --> 00:00:06.500
            Second cue
        """.trimIndent()

        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = vtt.toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "text/vtt; charset=utf-8",
            sourceUrl = "https://cdn.example.com/en.vtt",
            urlHintMimeType = MimeTypes.TEXT_VTT,
            language = "en",
            label = "İngilizce"
        )

        assertTrue("Expected Success, got $outcome", outcome is SubtitleLoadOutcome.Success)
        val payload = (outcome as SubtitleLoadOutcome.Success).payload
        assertEquals(MimeTypes.TEXT_VTT, payload.mimeType)
        assertEquals(2, payload.cueCount)
    }

    @Test
    fun `ASS and SSA subtitle validates cleanly with Media3 SsaParser`() {
        val ass = """
            [Script Info]
            Title: KeyifTV Test
            ScriptType: v4.00+

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.50,Default,,0,0,0,,Merhaba ASS altyazı
            Dialogue: 0,0:00:04.00,0:00:07.00,Default,,0,0,0,,İkinci ASS satırı
        """.trimIndent()

        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = ass.toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "text/plain",
            sourceUrl = "https://cdn.example.com/sub?fmt=ass",
            urlHintMimeType = null,
            language = "tr",
            label = "Türkçe ASS"
        )

        assertTrue("Expected Success, got $outcome", outcome is SubtitleLoadOutcome.Success)
        val payload = (outcome as SubtitleLoadOutcome.Success).payload
        assertEquals(MimeTypes.TEXT_SSA, payload.mimeType)
        assertEquals(2, payload.cueCount)
    }

    @Test
    fun `TTML subtitle validates cleanly with Media3 TtmlParser`() {
        val ttml = """
            <?xml version="1.0" encoding="utf-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="tr">
              <body>
                <div>
                  <p begin="00:00:01.000" end="00:00:03.000">TTML Merhaba</p>
                  <p begin="00:00:04.000" end="00:00:06.000">TTML İkinci</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = ttml.toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "application/xml",
            sourceUrl = "https://cdn.example.com/sub.xml",
            urlHintMimeType = null,
            language = "tr",
            label = "Türkçe TTML"
        )

        assertTrue("Expected Success, got $outcome", outcome is SubtitleLoadOutcome.Success)
        val payload = (outcome as SubtitleLoadOutcome.Success).payload
        assertEquals(MimeTypes.APPLICATION_TTML, payload.mimeType)
        assertEquals(2, payload.cueCount)
    }

    @Test
    fun `UTF-8 BOM on WebVTT and SRT and Windows-1254 Turkish encoding normalize cleanly without ParserException`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val vttWithBom = bom + "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nŞehir ışıkları".toByteArray(StandardCharsets.UTF_8)
        val vttOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = vttWithBom,
            contentTypeHeader = "text/vtt",
            sourceUrl = "https://cdn.example.com/bom.vtt",
            urlHintMimeType = MimeTypes.TEXT_VTT
        )
        assertTrue("BOM WebVTT should succeed, got $vttOutcome", vttOutcome is SubtitleLoadOutcome.Success)
        val vttPayload = (vttOutcome as SubtitleLoadOutcome.Success).payload
        assertTrue(vttPayload.hadBom)
        val cleanVttText = String(vttPayload.normalizedUtf8Bytes, StandardCharsets.UTF_8)
        assertTrue(cleanVttText.startsWith("WEBVTT"))
        assertFalse(cleanVttText.contains("\uFEFF"))

        val srtWin1254 = "1\r\n00:00:02,000 --> 00:00:05,000\r\nİstanbul akşamları güzeldir\r\n"
            .toByteArray(Charset.forName("windows-1254"))
        val srtOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = srtWin1254,
            contentTypeHeader = "application/x-subrip",
            sourceUrl = "https://cdn.example.com/tr1254.srt",
            urlHintMimeType = MimeTypes.APPLICATION_SUBRIP
        )
        assertTrue("Windows-1254 SRT should succeed, got $srtOutcome", srtOutcome is SubtitleLoadOutcome.Success)
        val srtPayload = (srtOutcome as SubtitleLoadOutcome.Success).payload
        val cleanSrtText = String(srtPayload.normalizedUtf8Bytes, StandardCharsets.UTF_8)
        assertTrue(cleanSrtText.contains("İstanbul akşamları güzeldir"))
    }

    @Test
    fun `HTML error page, empty response, unsupported MicroDVD, and corrupt SRT report distinct outcomes without SRT fallback`() {
        val htmlBytes = "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>Cloudflare</body></html>"
            .toByteArray(StandardCharsets.UTF_8)
        val htmlOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = htmlBytes,
            contentTypeHeader = "text/html; charset=utf-8",
            sourceUrl = "https://cdn.example.com/sub.srt",
            urlHintMimeType = MimeTypes.APPLICATION_SUBRIP
        )
        assertTrue("HTML must fail as DownloadError, got $htmlOutcome", htmlOutcome is SubtitleLoadOutcome.DownloadError)

        val emptyOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = ByteArray(0),
            contentTypeHeader = "text/vtt",
            sourceUrl = "https://cdn.example.com/empty.vtt"
        )
        assertTrue("Empty must fail as DownloadError, got $emptyOutcome", emptyOutcome is SubtitleLoadOutcome.DownloadError)

        val microDvdOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = "{100}{200}MicroDVD satırı".toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "text/plain",
            sourceUrl = "https://cdn.example.com/movie.sub"
        )
        assertTrue("MicroDVD must fail as UnsupportedFormat, got $microDvdOutcome", microDvdOutcome is SubtitleLoadOutcome.UnsupportedFormat)

        val corruptVttOutcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = "NOT_A_WEBVTT_HEADER\n00:00:01.000 --> 00:00:02.000\nKırık VTT".toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "text/vtt",
            sourceUrl = "https://cdn.example.com/broken.vtt",
            urlHintMimeType = MimeTypes.TEXT_VTT
        )
        assertTrue("Broken WebVTT must surface ParseError (ParserException), got $corruptVttOutcome", corruptVttOutcome is SubtitleLoadOutcome.ParseError)
        assertTrue((corruptVttOutcome as SubtitleLoadOutcome.ParseError).message.contains("ParserException"))
    }

    @Test
    fun `downloadAndValidate preserves Referer, Cookie, Set-Cookie, and custom headers across HTTP 302 redirect and classifies HTTP errors`() = runTest {
        val capturedHeaders = CopyOnWriteArrayList<Map<String, String>>()
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort

        val serverThread = Thread {
            try {
                // Accept up to 3 requests: hop1 -> 302 redirect, hop2 -> BOM WebVTT, req3 -> HTTP 403
                repeat(3) {
                    server.accept().use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                        val requestLine = reader.readLine().orEmpty()
                        val path = requestLine.split(" ").getOrNull(1).orEmpty()
                        val headers = linkedMapOf<String, String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            val colon = line.indexOf(':')
                            if (colon > 0) {
                                headers[line.substring(0, colon).trim().lowercase()] =
                                    line.substring(colon + 1).trim()
                            }
                        }
                        capturedHeaders += headers

                        val out = socket.getOutputStream()
                        when (path) {
                            "/redirect-sub" -> {
                                val resp = (
                                    "HTTP/1.1 302 Found\r\n" +
                                        "Location: http://127.0.0.1:$port/final-sub\r\n" +
                                        "Set-Cookie: hop_token=cookie_hop2; Path=/\r\n" +
                                        "Content-Length: 0\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray(StandardCharsets.US_ASCII)
                                out.write(resp)
                            }
                            "/final-sub" -> {
                                val vttBody = "\uFEFFWEBVTT\n\n00:00:01.000 --> 00:00:03.000\nYönlendirme başarılı\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                                val respHeader = (
                                    "HTTP/1.1 200 OK\r\n" +
                                        "Content-Type: text/vtt; charset=utf-8\r\n" +
                                        "Content-Length: ${vttBody.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray(StandardCharsets.US_ASCII)
                                out.write(respHeader)
                                out.write(vttBody)
                            }
                            else -> {
                                val errBody = "<html>Forbidden</html>".toByteArray(StandardCharsets.UTF_8)
                                val respHeader = (
                                    "HTTP/1.1 403 Forbidden\r\n" +
                                        "Content-Type: text/html\r\n" +
                                        "Content-Length: ${errBody.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray(StandardCharsets.US_ASCII)
                                out.write(respHeader)
                                out.write(errBody)
                            }
                        }
                        out.flush()
                    }
                }
            } catch (_: Exception) {
                // Socket closed cleanly after test
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val redirectOutcome = ExternalSubtitleProcessor.downloadAndValidate(
                ResolvedSubtitleTrack(
                    url = "http://127.0.0.1:$port/redirect-sub",
                    language = "tr",
                    label = "Türkçe",
                    mimeType = "",
                    formatFromUrlKnown = false,
                    isSupported = true,
                    referer = "https://origin-player.example.com/",
                    cookies = "cf_clearance=initial_cookie",
                    headers = mapOf("X-Sub-Token" to "secret_tok")
                )
            )

            assertTrue("Expected redirect Success, got $redirectOutcome", redirectOutcome is SubtitleLoadOutcome.Success)
            val payload = (redirectOutcome as SubtitleLoadOutcome.Success).payload
            assertEquals(MimeTypes.TEXT_VTT, payload.mimeType)
            assertEquals(1, payload.cueCount)

            assertEquals(2, capturedHeaders.size)
            val hop1Headers = capturedHeaders[0]
            assertEquals("https://origin-player.example.com/", hop1Headers["referer"])
            assertTrue(hop1Headers["cookie"]?.contains("cf_clearance=initial_cookie") == true)
            assertEquals("secret_tok", hop1Headers["x-sub-token"])

            val hop2Headers = capturedHeaders[1]
            assertEquals("https://origin-player.example.com/", hop2Headers["referer"])
            assertTrue(hop2Headers["cookie"]?.contains("cf_clearance=initial_cookie") == true)
            assertTrue(hop2Headers["cookie"]?.contains("hop_token=cookie_hop2") == true)
            assertEquals("secret_tok", hop2Headers["x-sub-token"])

            // 403 error classified strictly as DownloadError with HTTP 403
            val errorOutcome = ExternalSubtitleProcessor.downloadAndValidate(
                ResolvedSubtitleTrack(
                    url = "http://127.0.0.1:$port/forbidden",
                    language = "tr",
                    label = "Türkçe",
                    mimeType = "",
                    formatFromUrlKnown = false,
                    isSupported = true
                )
            )
            assertTrue("Expected DownloadError for 403, got $errorOutcome", errorOutcome is SubtitleLoadOutcome.DownloadError)
            assertEquals(403, (errorOutcome as SubtitleLoadOutcome.DownloadError).httpStatus)
        } finally {
            server.close()
            serverThread.join(2_000L)
        }
    }

    @Test
    fun `InMemorySubtitleStore and RoutingMediaDataSourceFactory serve keyif-sub URIs cleanly`() {
        val store = InMemorySubtitleStore()
        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = "1\n00:00:01,000 --> 00:00:02,000\nBellek testi".toByteArray(StandardCharsets.UTF_8),
            contentTypeHeader = "application/x-subrip",
            sourceUrl = "https://cdn.example.com/mem.srt",
            urlHintMimeType = MimeTypes.APPLICATION_SUBRIP
        ) as SubtitleLoadOutcome.Success

        store.put(outcome.payload)
        assertNotNull(store.get(outcome.payload.memoryUri))

        val dummyRemote = object : BaseDataSource(false) {
            override fun open(dataSpec: DataSpec): Long = throw AssertionError("Should route keyif-sub to memory!")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
            override fun getUri(): Uri? = null
            override fun close() = Unit
        }
        val factory = RoutingMediaDataSourceFactory(
            remoteFactory = DataSource.Factory { dummyRemote },
            memorySubtitleFactory = InMemorySubtitleDataSource.Factory(store)
        )
        val ds = factory.createDataSource()
        val len = ds.open(DataSpec(outcome.payload.memoryUri))
        assertEquals(outcome.payload.normalizedUtf8Bytes.size.toLong(), len)
        val readBuf = ByteArray(len.toInt())
        val n = ds.read(readBuf, 0, readBuf.size)
        assertEquals(readBuf.size, n)
        assertTrue(String(readBuf, StandardCharsets.UTF_8).contains("Bellek testi"))
        ds.close()
    }
}
