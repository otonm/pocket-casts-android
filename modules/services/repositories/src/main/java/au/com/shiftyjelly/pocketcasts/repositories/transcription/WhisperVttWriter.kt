package au.com.shiftyjelly.pocketcasts.repositories.transcription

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
            append(segment.text)
            append("\n\n")
        }
    }

    private fun formatTimestamp(milliseconds: Long): String {
        val safe = milliseconds.coerceAtLeast(0)
        val hours = safe / 3_600_000
        val minutes = (safe % 3_600_000) / 60_000
        val seconds = (safe % 60_000) / 1_000
        val millis = safe % 1_000
        return "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, millis)
    }
}
