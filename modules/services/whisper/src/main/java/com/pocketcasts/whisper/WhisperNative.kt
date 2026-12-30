package com.pocketcasts.whisper

import android.util.Log
import java.io.File

private const val TAG = "WhisperNative"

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
    private const val FAST_LIBRARY = "whisper_jni_v8_2"
    private const val BASELINE_LIBRARY = "whisper_jni"

    @Volatile
    private var loadedLibrary: String? = null

    /**
     * Loads the native library: the ARMv8.2 variant on CPUs that support it,
     * otherwise the baseline. Throws [UnsupportedOperationException] on ABIs
     * without a packaged binary.
     */
    fun load() {
        if (loadedLibrary != null) {
            return
        }
        synchronized(this) {
            if (loadedLibrary != null) {
                return
            }
            val cpuInfo = try {
                File("/proc/cpuinfo").readText()
            } catch (error: Exception) {
                ""
            }
            if (supportsArmV82(cpuInfo)) {
                try {
                    System.loadLibrary(FAST_LIBRARY)
                    libraryLoaded(FAST_LIBRARY)
                    return
                } catch (error: UnsatisfiedLinkError) {
                    // Fast library unusable after all; fall back to the baseline.
                }
            }
            try {
                System.loadLibrary(BASELINE_LIBRARY)
                libraryLoaded(BASELINE_LIBRARY)
            } catch (error: UnsatisfiedLinkError) {
                throw UnsupportedOperationException("Whisper native library is not available on this device", error)
            }
        }
    }

    private fun libraryLoaded(name: String) {
        loadedLibrary = name
        Log.i(TAG, "Loaded whisper native library: $name")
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
     * @return newline-delimited TSV rows of `startMs<TAB>endMs<TAB>text`; null when
     * transcription failed or was cancelled, an empty array when no speech was found.
     */
    external fun nativeTranscribe(handle: Long, wavPath: String, language: String?): ByteArray?

    /**
     * Progress (0-100) of the in-flight [nativeTranscribe] call behind [handle],
     * or -1 when no transcription is in flight or no progress has been reported
     * yet. Thread-safe: poll it from another thread while [nativeTranscribe] blocks.
     */
    external fun nativeGetTranscribeProgress(handle: Long): Int

    /**
     * Requests cancellation of the in-flight [nativeTranscribe] call behind
     * [handle]. whisper.cpp aborts the computation at the next encoder step and
     * the call returns null. Thread-safe.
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

// True only if every arm64 core reports fp16 and dotprod support, so the
// ARMv8.2 build is safe on all cores. x86 reports "flags" instead of
// "Features" and therefore selects the baseline by itself.
internal fun supportsArmV82(cpuInfo: String): Boolean {
    val required = setOf("fphp", "asimdhp", "asimddp")
    val featureLines = cpuInfo.lineSequence().filter { it.startsWith("Features") }.toList()
    return featureLines.isNotEmpty() && featureLines.all { line ->
        line.split(' ', '\t').containsAll(required)
    }
}
