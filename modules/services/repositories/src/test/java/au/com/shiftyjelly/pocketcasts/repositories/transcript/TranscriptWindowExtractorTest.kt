package au.com.shiftyjelly.pocketcasts.repositories.transcript

import au.com.shiftyjelly.pocketcasts.models.entity.Transcript
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptStore
import au.com.shiftyjelly.pocketcasts.servers.podcast.TranscriptService
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.CacheControl
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(manifest = Config.NONE)
@RunWith(RobolectricTestRunner::class)
class TranscriptWindowExtractorTest {

    private fun extractor(vtt: String, url: String = "url.vtt", transcriptStore: TranscriptStore = mock()) = TranscriptWindowExtractor(
        transcriptDao = mock {
            on { observeTranscripts(any()) } doReturn flowOf(
                listOf(Transcript(episodeUuid = "episode-id", url = url, type = "text/vtt", isGenerated = true)),
            )
        },
        transcriptService = object : TranscriptService {
            override suspend fun getTranscriptOrThrow(url: String, cacheControl: CacheControl?) = vtt.toResponseBody()

            override suspend fun getTranscriptResponse(url: String) = error("Not used")
        },
        transcriptStore = transcriptStore,
    )

    @Test
    fun `extract window centered on the bookmark time`() = runTest {
        val result = extractor(sampleVtt).extractWindow("episode-id", timeSecs = 25)

        assertEquals(windowAroundTwentyFive, result?.passage)
        assertEquals(25, result?.referenceTimeSecs)
        assertEquals(0, result?.location)
    }

    @Test
    fun `read local whisper transcripts from the store`() = runTest {
        val localUrl = TranscriptStore.localTranscriptUrl("episode-id")
        val transcriptStore = mock<TranscriptStore> {
            on { openLocalTranscript(localUrl) } doReturn Buffer().writeUtf8(sampleVtt)
        }

        val result = extractor(vtt = "", url = localUrl, transcriptStore = transcriptStore).extractWindow("episode-id", timeSecs = 25)

        assertEquals(windowAroundTwentyFive, result?.passage)
        assertEquals(25, result?.referenceTimeSecs)
    }

    @Test
    fun `return null when no generated transcript is stored`() = runTest {
        val extractor = TranscriptWindowExtractor(
            transcriptDao = mock {
                on { observeTranscripts(any()) } doReturn flowOf(emptyList())
            },
            transcriptService = object : TranscriptService {
                override suspend fun getTranscriptOrThrow(url: String, cacheControl: CacheControl?) = error("Not used").let { throw it }
                override suspend fun getTranscriptResponse(url: String) = error("Not used")
            },
            transcriptStore = mock(),
        )

        assertNull(extractor.extractWindow("episode-id", timeSecs = 25))
    }

    private val sampleVtt = """
        |WEBVTT
        |
        |00:00:00.000 --> 00:00:05.000
        |Welcome to the show everyone.
        |
        |00:00:05.000 --> 00:00:10.000
        |Today we are going to discuss artificial intelligence.
        |
        |00:00:10.000 --> 00:00:20.000
        |Let me start by defining what AI actually means in practice.
        |
        |00:00:20.000 --> 00:00:30.000
        |AI is a broad field that includes machine learning, deep learning, and more.
        |
        |00:00:30.000 --> 00:00:40.000
        |The recent advances have been truly remarkable for the industry.
        |
        |00:00:40.000 --> 00:00:50.000
        |Companies are investing billions of dollars into AI research.
        |
        |00:01:00.000 --> 00:01:10.000
        |This is a much later segment about totally different things.
    """.trimMargin()

    private val windowAroundTwentyFive =
        "Welcome to the show everyone. Today we are going to discuss artificial intelligence. " +
            "Let me start by defining what AI actually means in practice. " +
            "AI is a broad field that includes machine learning, deep learning, and more."

    @Test
    fun `extract window from the cues before and up to the center`() {
        val result = TranscriptWindowExtractor.parseVttWindow(sampleVtt, centerSecs = 30)

        assertEquals(
            "Today we are going to discuss artificial intelligence. " +
                "Let me start by defining what AI actually means in practice. " +
                "AI is a broad field that includes machine learning, deep learning, and more. " +
                "The recent advances have been truly remarkable for the industry.",
            result?.passage,
        )
        assertEquals(30, result?.referenceTimeSecs)
        assertEquals("Welcome to the show everyone.".length + 1, result?.location)
    }

    @Test
    fun `clamp the window start at the beginning of the transcript`() {
        val result = TranscriptWindowExtractor.parseVttWindow(sampleVtt, centerSecs = 5)

        assertEquals(
            "Welcome to the show everyone. Today we are going to discuss artificial intelligence.",
            result?.passage,
        )
        assertEquals(0, result?.location)
    }

    @Test
    fun `return null when window has too few words`() {
        val shortVtt = """
            |WEBVTT
            |
            |00:00:00.000 --> 00:00:05.000
            |Just a few words.
        """.trimMargin()

        val result = TranscriptWindowExtractor.parseVttWindow(shortVtt, centerSecs = 2)

        assertNull(result)
    }

    @Test
    fun `return null when no cues in window`() {
        val result = TranscriptWindowExtractor.parseVttWindow(sampleVtt, centerSecs = 300)

        assertNull(result)
    }

    @Test
    fun `extract window from mm-ss-mmm timestamps`() {
        val vtt = """
            |WEBVTT
            |
            |00:00.000 --> 00:05.000
            |Welcome to the show everyone.
            |
            |00:05.000 --> 00:10.000
            |Today we are going to discuss artificial intelligence.
            |
            |00:10.000 --> 00:20.000
            |Let me start by defining what AI actually means in practice.
            |
            |00:20.000 --> 00:30.000
            |AI is a broad field that includes machine learning, deep learning, and more.
        """.trimMargin()

        val result = TranscriptWindowExtractor.parseVttWindow(vtt, centerSecs = 15)

        assertEquals(
            "Welcome to the show everyone. Today we are going to discuss artificial intelligence. " +
                "Let me start by defining what AI actually means in practice.",
            result?.passage,
        )
    }

    @Test
    fun `strip html tags from cue text`() {
        val vttWithTags = """
            |WEBVTT
            |
            |00:00:00.000 --> 00:00:10.000
            |<v Alice>This is a sentence with enough words to pass the minimum threshold for extraction.
        """.trimMargin()

        val result = TranscriptWindowExtractor.parseVttWindow(vttWithTags, centerSecs = 5)

        assertEquals(
            "This is a sentence with enough words to pass the minimum threshold for extraction.",
            result?.passage,
        )
    }

    @Test
    fun `snap the window to whole sentences`() {
        val vtt = """
            |WEBVTT
            |
            |00:00:00.000 --> 00:00:05.000
            |The first sentence starts here and
            |
            |00:00:05.000 --> 00:00:15.000
            |runs into the second cue before it stops.
            |
            |00:00:15.000 --> 00:00:25.000
            |A whole middle sentence lives entirely inside the window without any trouble at all here.
            |
            |00:00:25.000 --> 00:00:35.000
            |The final sentence begins in this cue and
            |
            |00:00:35.000 --> 00:00:45.000
            |then extends beyond the window edge to finish.
        """.trimMargin()

        val result = TranscriptWindowExtractor.parseVttWindow(vtt, centerSecs = 30)

        assertEquals(
            "The first sentence starts here and runs into the second cue before it stops. " +
                "A whole middle sentence lives entirely inside the window without any trouble at all here. " +
                "The final sentence begins in this cue and then extends beyond the window edge to finish.",
            result?.passage,
        )
    }

    @Test
    fun `bound the passage when the transcript has no sentence boundaries`() {
        val filler = "word ".repeat(30).trim()
        val vtt = buildString {
            appendLine("WEBVTT")
            appendLine()
            for (i in 0 until 13) {
                val start = i * 10
                val end = start + 10
                appendLine("00:%02d:%02d.000 --> 00:%02d:%02d.000".format(start / 60, start % 60, end / 60, end % 60))
                appendLine(
                    when (i) {
                        0 -> "zzzstart $filler"
                        12 -> "$filler zzzend"
                        else -> filler
                    },
                )
                appendLine()
            }
        }

        val result = TranscriptWindowExtractor.parseVttWindow(vtt, centerSecs = 60)

        assertNotNull(result)
        assertFalse(result!!.passage.contains("zzzstart"))
        assertFalse(result.passage.contains("zzzend"))
    }

    @Test
    fun `return null when the snapped window is below the minimum words`() {
        val vtt = """
            |WEBVTT
            |
            |00:00:00.000 --> 00:00:05.000
            |Intro sentence here.
            |
            |00:00:05.000 --> 00:00:15.000
            |Short one.
            |
            |00:00:15.000 --> 00:00:25.000
            |Tiny bit.
            |
            |00:00:25.000 --> 00:00:35.000
            |Last short.
            |
            |00:00:35.000 --> 00:00:45.000
            |Beyond the edge.
        """.trimMargin()

        val result = TranscriptWindowExtractor.parseVttWindow(vtt, centerSecs = 30)

        assertNull(result)
    }
}
