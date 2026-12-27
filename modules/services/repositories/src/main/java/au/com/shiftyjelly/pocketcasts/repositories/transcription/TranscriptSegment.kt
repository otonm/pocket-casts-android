package au.com.shiftyjelly.pocketcasts.repositories.transcription

/**
 * One Whisper output segment: [startMs]/[endMs] are playback positions in
 * milliseconds, [text] is the whitespace-compacted transcript text.
 */
data class TranscriptSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)
