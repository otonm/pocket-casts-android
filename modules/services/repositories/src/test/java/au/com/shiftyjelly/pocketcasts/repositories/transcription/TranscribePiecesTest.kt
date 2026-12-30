package au.com.shiftyjelly.pocketcasts.repositories.transcription

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscribePiecesTest {

    @Test
    fun `transcribes several pieces and shifts segment times to the episode timeline`() = runTest {
        val pieces = listOf(
            ExtractedAudio(startMs = 0, endMs = 300_000, isEndOfFile = false, durationMs = 600_000),
            ExtractedAudio(startMs = 300_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000),
        )
        var pieceIndex = 0
        val extractStarts = mutableListOf<Long>()
        val saved = mutableListOf<PartialTranscript>()
        val result = transcribePieces(
            saved = null,
            extract = { startMs ->
                extractStarts += startMs
                pieces[pieceIndex++]
            },
            transcribe = { _, _ ->
                TranscriptionResult(segments = listOf(TranscriptSegment(0, 1000, "text")), language = "en")
            },
            save = { saved += it },
        )

        assertEquals(listOf(0L, 300_000L), extractStarts)
        assertEquals(
            listOf(
                TranscriptSegment(0, 1000, "text"),
                TranscriptSegment(300_000, 301_000, "text"),
            ),
            result.segments,
        )
        assertEquals("en", result.language)
        assertEquals(2, saved.size)
        assertEquals(600_000L, saved.last().nextStartMs)
    }

    @Test
    fun `drops the cut last segment and continues at its start`() = runTest {
        val pieces = listOf(
            ExtractedAudio(startMs = 0, endMs = 300_000, isEndOfFile = false, durationMs = 600_000),
            ExtractedAudio(startMs = 200_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000),
        )
        var pieceIndex = 0
        val extractStarts = mutableListOf<Long>()
        val saved = mutableListOf<PartialTranscript>()
        val result = transcribePieces(
            saved = null,
            extract = { startMs ->
                extractStarts += startMs
                pieces[pieceIndex++]
            },
            transcribe = { audio, _ ->
                if (audio.startMs == 0L) {
                    // The last segment starts at or after the middle of the piece.
                    TranscriptionResult(
                        segments = listOf(
                            TranscriptSegment(0, 100_000, "first"),
                            TranscriptSegment(200_000, 300_000, "cut off"),
                        ),
                        language = "en",
                    )
                } else {
                    TranscriptionResult(segments = listOf(TranscriptSegment(0, 5000, "continues")), language = "en")
                }
            },
            save = { saved += it },
        )

        assertEquals(listOf(0L, 200_000L), extractStarts)
        assertEquals(
            listOf(
                TranscriptSegment(0, 100_000, "first"),
                TranscriptSegment(200_000, 205_000, "continues"),
            ),
            result.segments,
        )
        assertEquals(200_000L, saved.first().nextStartMs)
        assertEquals(listOf(TranscriptSegment(0, 100_000, "first")), saved.first().segments)
        assertEquals(600_000L, saved.last().nextStartMs)
    }

    @Test
    fun `keeps a single long segment and continues at the piece end`() = runTest {
        val pieces = listOf(
            ExtractedAudio(startMs = 0, endMs = 300_000, isEndOfFile = false, durationMs = 600_000),
            ExtractedAudio(startMs = 300_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000),
        )
        var pieceIndex = 0
        val extractStarts = mutableListOf<Long>()
        val result = transcribePieces(
            saved = null,
            extract = { startMs ->
                extractStarts += startMs
                pieces[pieceIndex++]
            },
            transcribe = { _, _ ->
                TranscriptionResult(segments = listOf(TranscriptSegment(0, 250_000, "one long segment")), language = "en")
            },
            save = {},
        )

        assertEquals(listOf(0L, 300_000L), extractStarts)
        assertEquals(
            listOf(
                TranscriptSegment(0, 250_000, "one long segment"),
                TranscriptSegment(300_000, 550_000, "one long segment"),
            ),
            result.segments,
        )
    }

    @Test
    fun `a silent piece continues and its language is not adopted`() = runTest {
        val pieces = listOf(
            ExtractedAudio(startMs = 0, endMs = 300_000, isEndOfFile = false, durationMs = 600_000),
            ExtractedAudio(startMs = 300_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000),
        )
        var pieceIndex = 0
        val extractStarts = mutableListOf<Long>()
        val transcribeLanguages = mutableListOf<String?>()
        val saved = mutableListOf<PartialTranscript>()
        val result = transcribePieces(
            saved = null,
            extract = { startMs ->
                extractStarts += startMs
                pieces[pieceIndex++]
            },
            transcribe = { audio, language ->
                transcribeLanguages += language
                if (audio.startMs == 0L) {
                    // A silent piece reports nothing; its language must not stick.
                    TranscriptionResult(segments = emptyList(), language = "de")
                } else {
                    TranscriptionResult(segments = listOf(TranscriptSegment(0, 1000, "text")), language = null)
                }
            },
            save = { saved += it },
        )

        assertEquals(listOf(0L, 300_000L), extractStarts)
        assertEquals(listOf(null, null), transcribeLanguages)
        assertEquals(listOf(TranscriptSegment(300_000, 301_000, "text")), result.segments)
        assertNull(result.language)
        assertTrue(saved.first().segments.isEmpty())
    }

    @Test
    fun `resumes from the saved state with its start, segments and language`() = runTest {
        val savedState = PartialTranscript(
            segments = listOf(TranscriptSegment(0, 1000, "old")),
            nextStartMs = 300_000,
            language = "fr",
        )
        val extractStarts = mutableListOf<Long>()
        val transcribeLanguages = mutableListOf<String?>()
        val result = transcribePieces(
            saved = savedState,
            extract = { startMs ->
                extractStarts += startMs
                ExtractedAudio(startMs = 300_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000)
            },
            transcribe = { _, language ->
                transcribeLanguages += language
                TranscriptionResult(segments = listOf(TranscriptSegment(0, 500, "new")), language = "fr")
            },
            save = {},
        )

        assertEquals(listOf(300_000L), extractStarts)
        assertEquals(listOf("fr"), transcribeLanguages)
        assertEquals(
            listOf(
                TranscriptSegment(0, 1000, "old"),
                TranscriptSegment(300_000, 300_500, "new"),
            ),
            result.segments,
        )
        assertEquals("fr", result.language)
    }

    @Test
    fun `an exception in a later piece leaves the earlier pieces saved`() = runTest {
        val saved = mutableListOf<PartialTranscript>()
        var extractCalls = 0

        val outcome = runCatching {
            transcribePieces(
                saved = null,
                extract = { startMs ->
                    extractCalls++
                    if (extractCalls == 1) {
                        ExtractedAudio(startMs = 0, endMs = 300_000, isEndOfFile = false, durationMs = 600_000)
                    } else {
                        throw IOException("boom")
                    }
                },
                transcribe = { audio, _ ->
                    TranscriptionResult(
                        segments = listOf(TranscriptSegment(audio.startMs, audio.startMs + 1000, "text")),
                        language = "en",
                    )
                },
                save = { saved += it },
            )
        }

        val error = outcome.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals("boom", error?.message)
        assertEquals(
            listOf(PartialTranscript(listOf(TranscriptSegment(0, 1000, "text")), 300_000, "en")),
            saved,
        )
    }

    @Test
    fun `finishes at once when the saved state is already at the end`() = runTest {
        val savedState = PartialTranscript(listOf(TranscriptSegment(0, 1000, "old")), 600_000, "en")
        var transcribeCalls = 0
        var saveCalls = 0
        val extractStarts = mutableListOf<Long>()

        val result = transcribePieces(
            saved = savedState,
            extract = { startMs ->
                extractStarts += startMs
                ExtractedAudio(startMs = 600_000, endMs = 600_000, isEndOfFile = true, durationMs = 600_000)
            },
            transcribe = { _, _ ->
                transcribeCalls++
                TranscriptionResult(segments = emptyList(), language = null)
            },
            save = { saveCalls++ },
        )

        assertEquals(listOf(600_000L), extractStarts)
        assertEquals(0, transcribeCalls)
        assertEquals(0, saveCalls)
        assertEquals(savedState.segments, result.segments)
        assertEquals("en", result.language)
    }
}
