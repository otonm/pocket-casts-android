package au.com.shiftyjelly.pocketcasts.repositories.transcript

import au.com.shiftyjelly.pocketcasts.models.db.dao.TranscriptDao
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptStore
import au.com.shiftyjelly.pocketcasts.servers.podcast.TranscriptService
import java.text.BreakIterator
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.CacheControl
import okio.Buffer
import timber.log.Timber

data class TranscriptWindow(
    val passage: String,
    val location: Int,
    val referenceTimeSecs: Int,
)

@Singleton
class TranscriptWindowExtractor @Inject constructor(
    private val transcriptDao: TranscriptDao,
    private val transcriptService: TranscriptService,
    private val transcriptStore: TranscriptStore,
) {
    suspend fun extractWindow(episodeUuid: String, timeSecs: Int): TranscriptWindow? {
        return try {
            val transcripts = withTimeoutOrNull(1.minutes) {
                transcriptDao.observeTranscripts(episodeUuid)
                    .filter { it.isNotEmpty() }
                    .firstOrNull()
            }
            val generated = transcripts?.firstOrNull { it.isGenerated } ?: return null

            // Whisper timestamps are playback positions; no reference-time mapping needed.
            val centerSecs = timeSecs

            val vttContent = if (TranscriptStore.isFileUrl(generated.url)) {
                transcriptStore.openLocalTranscript(generated.url).use { it.readUtf8() }
            } else {
                runCatching { transcriptService.getTranscriptOrThrow(generated.url) }
                    .recoverCatching { transcriptService.getTranscriptOrThrow(generated.url, CacheControl.FORCE_CACHE) }
                    .getOrNull()
                    ?.use { it.string() }
                    ?: return null
            }

            parseVttWindow(vttContent, centerSecs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to extract transcript window for episode $episodeUuid")
            null
        }
    }

    companion object {
        private const val MIN_WORDS = 10
        private const val BACKWARD_WINDOW_SECS = 25
        private const val FORWARD_WINDOW_SECS = 5
        private const val MAX_SNAP_EXPANSION = 300
        private val WORD_SEPARATOR = "\\s+".toRegex()

        internal fun parseVttWindow(content: String, centerSecs: Int): TranscriptWindow? {
            val entries = WebVttParser().parse(Buffer().writeUtf8(content)).getOrNull() ?: return null
            return windowText(entries, centerSecs)
        }

        private fun windowText(entries: List<TranscriptEntry>, centerSecs: Int): TranscriptWindow? {
            val windowStartMs = (centerSecs - BACKWARD_WINDOW_SECS).coerceAtLeast(0) * 1000L
            val windowEndMs = (centerSecs + FORWARD_WINDOW_SECS) * 1000L

            val texts = entries.filterIsInstance<TranscriptEntry.Text>()
            val inWindow = texts.filter { it.startTimeMs >= 0 && it.startTimeMs < windowEndMs && it.endTimeMs > windowStartMs }
            if (inWindow.isEmpty()) return null

            val fullText = texts.joinToString(" ") { it.value.trim() }
            val firstIndex = texts.indexOfFirst { it === inWindow.first() }
            val windowStart = texts.take(firstIndex).sumOf { it.value.trim().length + 1 }
            val windowPassage = inWindow.joinToString(" ") { it.value.trim() }.trim()

            val (start, end) = snapToSentences(fullText, windowStart, windowStart + windowPassage.length)
                ?.takeIf { (snapStart, snapEnd) -> wordCount(fullText.substring(snapStart, snapEnd)) >= MIN_WORDS }
                ?: return null
            val raw = fullText.substring(start, end)
            val location = start + (raw.length - raw.trimStart().length)
            return TranscriptWindow(passage = raw.trim(), location = location, referenceTimeSecs = centerSecs)
        }

        private fun snapToSentences(text: String, start: Int, end: Int): Pair<Int, Int>? {
            val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
            iterator.setText(text)
            val snappedStart = if (isSentenceStart(iterator, text, start)) {
                start
            } else {
                iterator.preceding(start).takeIf { it != BreakIterator.DONE && start - it <= MAX_SNAP_EXPANSION } ?: start
            }
            val snappedEnd = if (isSentenceEnd(iterator, text, end)) {
                end
            } else {
                iterator.following(end).takeIf { it != BreakIterator.DONE && it - end <= MAX_SNAP_EXPANSION } ?: end
            }
            if (snappedStart >= snappedEnd) {
                return null
            }
            return snappedStart to snappedEnd
        }

        private fun isSentenceStart(iterator: BreakIterator, text: String, position: Int): Boolean {
            if (iterator.isBoundary(position)) return true
            val previous = iterator.preceding(position)
            return previous != BreakIterator.DONE && text.substring(previous, position).isBlank()
        }

        private fun isSentenceEnd(iterator: BreakIterator, text: String, position: Int): Boolean {
            if (iterator.isBoundary(position)) return true
            val next = iterator.following(position)
            return next != BreakIterator.DONE && text.substring(position, next).isBlank()
        }

        private fun wordCount(text: String) = text.trim().split(WORD_SEPARATOR).count { it.isNotEmpty() }
    }
}
