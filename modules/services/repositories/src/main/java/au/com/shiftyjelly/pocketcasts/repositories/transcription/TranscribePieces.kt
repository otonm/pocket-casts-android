package au.com.shiftyjelly.pocketcasts.repositories.transcription

/**
 * Transcribes an episode in pieces: extract a range, run whisper on it, save
 * the progress after every piece, and continue at the saved start position.
 *
 * A piece can end in the middle of a sentence. When the last segment starts at
 * or after the middle of the piece it is probably cut off, so it is dropped and
 * the next piece starts there; otherwise the whole piece is kept.
 *
 * Plain Kotlin without Android classes so the loop is testable on its own.
 *
 * @param saved progress of an interrupted run, or null for a fresh one.
 * @param extract decodes the range from [startMs] to a WAV file.
 * @param transcribe runs whisper on the extracted audio in [language] (null to auto-detect).
 * @param save persists the progress after every piece.
 * @return all segments on the episode timeline and the detected language.
 */
internal suspend fun transcribePieces(
    saved: PartialTranscript?,
    extract: suspend (startMs: Long) -> ExtractedAudio,
    transcribe: suspend (audio: ExtractedAudio, language: String?) -> TranscriptionResult,
    save: suspend (PartialTranscript) -> Unit,
): TranscriptionResult {
    var segments = saved?.segments.orEmpty().toMutableList()
    var startMs = saved?.nextStartMs ?: 0L
    // The language stays null until a piece with segments reported one.
    var language = saved?.language

    while (true) {
        val audio = extract(startMs)
        if (audio.endMs <= startMs) {
            break
        }
        val result = transcribe(audio, language)
        val shifted = result.segments.map { segment ->
            segment.copy(
                startMs = segment.startMs + audio.startMs,
                endMs = minOf(segment.endMs + audio.startMs, audio.endMs),
            )
        }
        if (result.segments.isNotEmpty() && result.language != null) {
            language = result.language
        }

        if (audio.isEndOfFile) {
            segments += shifted
            save(PartialTranscript(segments.toList(), audio.endMs, language))
            return TranscriptionResult(segments.toList(), language)
        }

        val pieceMiddleMs = audio.startMs + (audio.endMs - audio.startMs) / 2
        if (shifted.size >= 2 && shifted.last().startMs >= pieceMiddleMs) {
            val cutOff = shifted.last()
            segments += shifted.dropLast(1)
            startMs = cutOff.startMs
        } else {
            segments += shifted
            startMs = audio.endMs
        }
        save(PartialTranscript(segments.toList(), startMs, language))
    }

    return TranscriptionResult(segments, language)
}
