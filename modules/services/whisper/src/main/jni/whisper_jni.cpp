#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#include "whisper.h"

#define LOG_TAG "whisper_jni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kExpectedSampleRate = 16000;
constexpr int kExpectedChannels = 1;
constexpr int kExpectedBits = 16;

// Minimal RIFF/WAVE reader for the 16 kHz mono PCM s16le files the Kotlin
// AudioPcmExtractor writes. Strict on purpose: the writer is ours, so anything
// else means a bug upstream rather than a file to be lenient about.
bool readWavSamples(const char *path, std::vector<float> &out) {
    std::FILE *file = std::fopen(path, "rb");
    if (file == nullptr) {
        LOGE("cannot open wav: %s", path);
        return false;
    }

    auto readU32 = [&file](uint32_t &value) {
        unsigned char bytes[4];
        if (std::fread(bytes, 1, 4, file) != 4) {
            return false;
        }
        value = static_cast<uint32_t>(bytes[0]) | (static_cast<uint32_t>(bytes[1]) << 8) |
                (static_cast<uint32_t>(bytes[2]) << 16) | (static_cast<uint32_t>(bytes[3]) << 24);
        return true;
    };
    auto readFourCc = [&file](char out[5]) {
        if (std::fread(out, 1, 4, file) != 4) {
            return false;
        }
        out[4] = '\0';
        return true;
    };

    char riff[5];
    uint32_t riffSize;
    char wave[5];
    if (!readFourCc(riff) || std::strcmp(riff, "RIFF") != 0 || !readU32(riffSize) ||
        !readFourCc(wave) || std::strcmp(wave, "WAVE") != 0) {
        std::fclose(file);
        LOGE("not a RIFF/WAVE file: %s", path);
        return false;
    }

    bool haveFormat = false;
    bool haveData = false;
    uint16_t audioFormat = 0;
    uint16_t channels = 0;
    uint32_t sampleRate = 0;
    uint16_t bitsPerSample = 0;

    while (!haveData) {
        char id[5];
        uint32_t size;
        if (!readFourCc(id) || !readU32(size)) {
            break;
        }
        if (std::strcmp(id, "fmt ") == 0) {
            if (size < 16) {
                std::fclose(file);
                return false;
            }
            uint8_t fmt[16];
            if (std::fread(fmt, 1, 16, file) != 16) {
                std::fclose(file);
                return false;
            }
            audioFormat = static_cast<uint16_t>(fmt[0] | (fmt[1] << 8));
            channels = static_cast<uint16_t>(fmt[2] | (fmt[3] << 8));
            sampleRate = static_cast<uint32_t>(fmt[4]) | (static_cast<uint32_t>(fmt[5]) << 8) |
                         (static_cast<uint32_t>(fmt[6]) << 16) | (static_cast<uint32_t>(fmt[7]) << 24);
            bitsPerSample = static_cast<uint16_t>(fmt[14] | (fmt[15] << 8));
            haveFormat = true;
            if (size > 16) {
                std::fseek(file, static_cast<long>(size - 16), SEEK_CUR);
            }
        } else if (std::strcmp(id, "data") == 0) {
            if (!haveFormat || audioFormat != 1 || channels != kExpectedChannels ||
                sampleRate != kExpectedSampleRate || bitsPerSample != kExpectedBits) {
                LOGE("unexpected wav format: fmt=%u channels=%u rate=%u bits=%u (want pcm/1/%d/16)",
                     static_cast<unsigned>(audioFormat), static_cast<unsigned>(channels), sampleRate,
                     static_cast<unsigned>(bitsPerSample), kExpectedSampleRate);
                std::fclose(file);
                return false;
            }
            // Convert in chunks so a long file never holds both the full int16
            // buffer and the full float buffer at once.
            const size_t sampleCount = size / 2;
            out.reserve(sampleCount);
            constexpr size_t kChunkSamples = 65536;
            std::vector<int16_t> chunk(kChunkSamples);
            size_t converted = 0;
            while (converted < sampleCount) {
                const size_t wanted = std::min(kChunkSamples, sampleCount - converted);
                const size_t read = std::fread(chunk.data(), 2, wanted, file);
                for (size_t i = 0; i < read; i++) {
                    out.push_back(static_cast<float>(chunk[i]) / 32768.0f);
                }
                converted += read;
                if (read < wanted) {
                    break; // truncated file: keep whatever could be read
                }
            }
            haveData = true;
            if (size % 2 != 0) {
                std::fseek(file, 1, SEEK_CUR);
            }
        } else {
            std::fseek(file, static_cast<long>(size + (size % 2)), SEEK_CUR);
        }
    }

    std::fclose(file);
    return haveData && !out.empty();
}

// Appends segment text to `out` with all whitespace compacted to single spaces
// and trimmed, so the TSV output stays one row per segment.
void appendCompactText(const char *text, std::string &out) {
    if (text == nullptr) {
        return;
    }
    bool lastWasSpace = true; // starts true so leading whitespace is skipped
    for (const char *p = text; *p != '\0'; p++) {
        const char c = *p;
        const bool isSpace = c == ' ' || c == '\t' || c == '\n' || c == '\r';
        if (isSpace) {
            if (!lastWasSpace) {
                out.push_back(' ');
                lastWasSpace = true;
            }
        } else {
            out.push_back(c);
            lastWasSpace = false;
        }
    }
    if (!out.empty() && out.back() == ' ') {
        out.pop_back();
    }
}

int transcribeThreadCount() {
    const unsigned hardware = std::thread::hardware_concurrency();
    const int threads = hardware > 0 ? static_cast<int>(hardware) / 2 : 1;
    return threads < 1 ? 1 : threads;
}

// Per-handle transcription state: progress reporting + cooperative cancel.
// State is keyed by handle, but only one transcription is ever in flight: a
// single whisper_context cannot run twice at once, so the Kotlin caller
// (WhisperTranscriber) serializes episodes with a mutex. progress == -1 means
// "started, no callback yet" (indeterminate).
struct TranscribeState {
    std::atomic<int> progress{-1};
    std::atomic<bool> cancelRequested{false};
};

std::mutex g_stateMutex;
std::unordered_map<int64_t, std::shared_ptr<TranscribeState>> g_states;

// Returns a new byte array holding `data`, or nullptr if the allocation failed
// (a Java OutOfMemory exception is then already pending).
jbyteArray newBytes(JNIEnv *env, const std::string &data) {
    jbyteArray array = env->NewByteArray(static_cast<jsize>(data.size()));
    if (array == nullptr) {
        return nullptr;
    }
    env->SetByteArrayRegion(array, 0, static_cast<jsize>(data.size()),
                            reinterpret_cast<const jbyte *>(data.data()));
    return array;
}

// Installs a fresh state for `handle`, clearing progress/cancel from any
// previous run that reused the handle.
void resetTranscribeState(int64_t handle) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_states[handle] = std::make_shared<TranscribeState>();
}

void removeTranscribeState(int64_t handle) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_states.erase(handle);
}

bool cancelWasRequested(int64_t handle) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    auto it = g_states.find(handle);
    return it != g_states.end() && it->second->cancelRequested.load();
}

// whisper.cpp callbacks; the handle travels as user_data. Both run on the
// whisper decoding thread and only touch the registry under the mutex.
void progressCallback(whisper_context *, whisper_state *, int progress, void *user_data) {
    const auto handle = static_cast<int64_t>(reinterpret_cast<intptr_t>(user_data));
    std::lock_guard<std::mutex> lock(g_stateMutex);
    auto it = g_states.find(handle);
    if (it != g_states.end()) {
        it->second->progress.store(progress);
    }
}

// Returning false aborts whisper_full's computation (whisper.h: "If it returns
// false, the computation is aborted"), which is how cancel takes effect.
bool encoderBeginCallback(whisper_context *, whisper_state *, void *user_data) {
    const auto handle = static_cast<int64_t>(reinterpret_cast<intptr_t>(user_data));
    std::lock_guard<std::mutex> lock(g_stateMutex);
    auto it = g_states.find(handle);
    return it == g_states.end() || !it->second->cancelRequested.load();
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeLoadModel(JNIEnv *env, jclass, jstring modelPath) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path, params);
    if (ctx == nullptr) {
        LOGE("failed to load whisper model: %s", path);
    }
    env->ReleaseStringUTFChars(modelPath, path);
    return ctx == nullptr ? 0 : static_cast<jlong>(reinterpret_cast<intptr_t>(ctx));
}

JNIEXPORT jbyteArray JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeTranscribe(JNIEnv *env, jclass, jlong handle, jstring wavPath,
                                                            jstring language) {
    auto *ctx = reinterpret_cast<whisper_context *>(static_cast<intptr_t>(handle));
    if (ctx == nullptr) {
        return newBytes(env, "");
    }

    const char *wav = env->GetStringUTFChars(wavPath, nullptr);
    std::vector<float> samples;
    const bool wavOk = readWavSamples(wav, samples);
    env->ReleaseStringUTFChars(wavPath, wav);
    if (!wavOk) {
        return newBytes(env, "");
    }

    // nullptr language makes whisper.cpp auto-detect.
    const char *lang = language == nullptr ? nullptr : env->GetStringUTFChars(language, nullptr);
    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = transcribeThreadCount();
    params.language = lang;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.translate = false;

    const int64_t handleKey = static_cast<int64_t>(handle);
    resetTranscribeState(handleKey);
    params.progress_callback = progressCallback;
    params.progress_callback_user_data = reinterpret_cast<void *>(static_cast<intptr_t>(handle));
    params.encoder_begin_callback = encoderBeginCallback;
    params.encoder_begin_callback_user_data = reinterpret_cast<void *>(static_cast<intptr_t>(handle));

    const int result = whisper_full(ctx, params, samples.data(), static_cast<int>(samples.size()));
    // whisper_full returns 0 even when the encoder callback aborts it, so check
    // the cancel flag before the state is removed, to drop partial transcripts.
    const bool cancelled = cancelWasRequested(handleKey);
    removeTranscribeState(handleKey);
    if (lang != nullptr) {
        env->ReleaseStringUTFChars(language, lang);
    }
    if (result != 0) {
        LOGE("whisper_full failed with result %d", result);
    }
    if (cancelled || result != 0) {
        return newBytes(env, "");
    }

    std::string tsv;
    const int segmentCount = whisper_full_n_segments(ctx);
    tsv.reserve(static_cast<size_t>(segmentCount) * 64);
    for (int i = 0; i < segmentCount; i++) {
        // Segment times are in units of 10 ms (whisper.cpp's to_timestamp does msec = t * 10).
        const int64_t startMs = whisper_full_get_segment_t0(ctx, i) * 10;
        const int64_t endMs = whisper_full_get_segment_t1(ctx, i) * 10;
        tsv += std::to_string(startMs);
        tsv += '\t';
        tsv += std::to_string(endMs);
        tsv += '\t';
        appendCompactText(whisper_full_get_segment_text(ctx, i), tsv);
        tsv += '\n';
    }
    return newBytes(env, tsv);
}

JNIEXPORT jstring JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeGetDetectedLanguage(JNIEnv *env, jclass, jlong handle) {
    auto *ctx = reinterpret_cast<whisper_context *>(static_cast<intptr_t>(handle));
    if (ctx == nullptr) {
        return env->NewStringUTF("");
    }
    return env->NewStringUTF(whisper_lang_str(whisper_full_lang_id(ctx)));
}

JNIEXPORT jint JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeGetTranscribeProgress(JNIEnv *, jclass, jlong handle) {
    const auto handleKey = static_cast<int64_t>(handle);
    std::lock_guard<std::mutex> lock(g_stateMutex);
    auto it = g_states.find(handleKey);
    return it == g_states.end() ? -1 : it->second->progress.load();
}

JNIEXPORT void JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeRequestCancelTranscribe(JNIEnv *, jclass, jlong handle) {
    const auto handleKey = static_cast<int64_t>(handle);
    std::lock_guard<std::mutex> lock(g_stateMutex);
    auto it = g_states.find(handleKey);
    if (it != g_states.end()) {
        it->second->cancelRequested.store(true);
    }
}

JNIEXPORT void JNICALL
Java_com_pocketcasts_whisper_WhisperNative_nativeReleaseModel(JNIEnv *, jclass, jlong handle) {
    removeTranscribeState(static_cast<int64_t>(handle));
    auto *ctx = reinterpret_cast<whisper_context *>(static_cast<intptr_t>(handle));
    if (ctx != nullptr) {
        whisper_free(ctx);
    }
}

} // extern "C"
