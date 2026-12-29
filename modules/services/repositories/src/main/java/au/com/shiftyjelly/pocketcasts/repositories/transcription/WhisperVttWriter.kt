package au.com.shiftyjelly.pocketcasts.repositories.transcription

import java.util.Locale

/**
 * Renders Whisper [TranscriptSegment]s as a WebVTT document that the existing
 * [WebVttParser] (Media3) can read back, so local transcripts flow through the
 * same parse/sanitise pipeline as publisher transcripts.
 */
internal object WhisperVttWriter {

    fun write(segments: List<TranscriptSegment>): String = buildString {
        append("WEBVTT\n\n")
        segments.filter { it.text.isNotBlank() }.forEach { segment ->
            append(formatTimestamp(segment.startMs))
            append(" --> ")
            append(formatTimestamp(segment.endMs))
            append('\n')
            append(escapeMarkup(segment.text))
            append("\n\n")
        }
    }

    // WebVTT treats & and < as markup; unescaped, the Media3 parser drops text
    // such as "Q&A" or "AT&T".
    private fun escapeMarkup(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun formatTimestamp(milliseconds: Long): String {
        val safe = milliseconds.coerceAtLeast(0)
        val hours = safe / 3_600_000
        val minutes = (safe % 3_600_000) / 60_000
        val seconds = (safe % 60_000) / 1_000
        val millis = safe % 1_000
        // Locale.ROOT: the default locale would write non-ASCII digits (e.g. Arabic-Indic).
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }
}
