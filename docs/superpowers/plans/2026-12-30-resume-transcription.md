# Resumable transcription

**Goal:** an interrupted transcription (charger unplugged, background time limit, app killed, Stop) continues where it stopped.

**Design**
- An episode is transcribed in pieces of 5 minutes. For each piece only that range is decoded to WAV, then whisper.cpp runs on it.
- Finding the start of a piece: `MediaExtractor.advance()` without decoding, not `seekTo`, because seeking in VBR MP3 gives wrong timestamps and would break tap-to-seek.
- A piece can end in the middle of a sentence. Its last segment is dropped and the next piece starts there, unless that would step back more than half a piece.
- After each piece the segments, the next start position and the language go to a small file in the cache directory. It is ignored when the audio file changed, and deleted once the transcript is saved.
- The native call returns null on failure and an empty array when there was no speech, so a silent piece does not fail an episode and a failure is not skipped silently.

**Tasks**
1. Native null result, rebuilt libraries; `AudioPcmExtractor` decodes a range.
2. Piece loop and saved progress in `WhisperTranscriber`.
3. Progress and time left across pieces and after a resume; settings text.
