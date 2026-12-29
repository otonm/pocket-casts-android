package com.pocketcasts.whisper

/**
 * JNI bindings for the bundled whisper.cpp library.
 *
 * The native binaries are built out-of-tree by `build-native.sh` (see README.md
 * for the pinned whisper.cpp version and toolchain). Only arm64-v8a and x86_64
 * are packaged, so the library is loaded lazily on first use: devices without a
 * packaged ABI never fail at startup, they fail (cleanly) when transcription is
 * actually attempted.
 *
 * Not thread-safe: a whisper_context cannot run twice at once, so all calls
 * must happen on a single thread (the transcription worker, which serializes
 * episodes with a mutex), except [nativeGetTranscribeProgress] and
 * [nativeRequestCancelTranscribe], which are safe to call from any thread
 * (mutex + atomics in the native layer) so progress can be polled and cancel
 * requested while [nativeTranscribe] blocks.
 */
object WhisperNative {
    @Volatile
    private var libraryLoaded = false

    /** Loads the native library. Throws [UnsupportedOperationException] on ABIs without a packaged binary. */
    fun load() {
        if (libraryLoaded) {
            return
        }
        synchronized(this) {
            if (!libraryLoaded) {
                try {
                    System.loadLibrary("whisper_jni")
                } catch (error: UnsatisfiedLinkError) {
                    throw UnsupportedOperationException("Whisper native library is not available on this device", error)
                }
                libraryLoaded = true
            }
        }
    }

    /**
     * Loads a ggml model from [modelPath].
     *
     * @return an opaque context handle, or 0 if the model failed to load.
     */
    external fun nativeLoadModel(modelPath: String): Long

    /**
     * Transcribes a 16 kHz mono PCM s16le WAV file with the model behind [handle].
     *
     * Returns raw UTF-8 bytes rather than a String because transcripts may contain
     * supplementary-plane characters that NewStringUTF's modified UTF-8 cannot carry.
     *
     * @param language whisper language code such as "en" or "fr", or null to auto-detect.
     * @return newline-delimited TSV rows of `startMs<TAB>endMs<TAB>text`, or an empty
     * array if transcription failed or was cancelled.
     */
    external fun nativeTranscribe(handle: Long, wavPath: String, language: String?): ByteArray

    /**
     * Progress (0-100) of the in-flight [nativeTranscribe] call behind [handle],
     * or -1 when no transcription is in flight or no progress has been reported
     * yet. Thread-safe: poll it from another thread while [nativeTranscribe] blocks.
     */
    external fun nativeGetTranscribeProgress(handle: Long): Int

    /**
     * Requests cancellation of the in-flight [nativeTranscribe] call behind
     * [handle]. whisper.cpp aborts the computation at the next encoder step and
     * the call returns an empty array. Thread-safe.
     */
    external fun nativeRequestCancelTranscribe(handle: Long)

    /**
     * The language code detected during the most recent [nativeTranscribe] call,
     * or an empty string when nothing was detected or the handle is invalid.
     */
    external fun nativeGetDetectedLanguage(handle: Long): String

    /** Frees the context behind [handle]. Safe to call with 0. */
    external fun nativeReleaseModel(handle: Long)
}
