# whisper module

Prebuilt whisper.cpp native library + JNI bindings, shipped the same way as
`modules/services/fingerprint` (no `externalNativeBuild`; binaries are compiled
out-of-tree and committed).

## Packaged binaries

- `src/main/jniLibs/arm64-v8a/libwhisper_jni.so`
- `src/main/jniLibs/x86_64/libwhisper_jni.so`

Only these two ABIs are packaged (Stage C design decision). The library loads
lazily (`WhisperNative.load()`), so devices on other ABIs fail cleanly when
transcription is attempted instead of at startup; the transcription worker
skips unsupported ABIs up front.

## Pinned versions

| Component | Version |
|---|---|
| whisper.cpp | v1.9.6 (tag, https://github.com/ggml-org/whisper.cpp) |
| Android NDK | 28.2.13676358 (r28c) |
| cmake / ninja | 3.22.1 (SDK package, bundled ninja) |
| ANDROID_PLATFORM | android-24 |

## Model

`ggml-base.bin` (multilingual), downloaded on demand by
`WhisperModelManager` (repositories module) from
`https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin`

- size: 147,951,465 bytes
- sha256: `60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe`

## Rebuilding

```bash
git clone --depth 1 --branch v1.9.6 https://github.com/ggml-org/whisper.cpp.git /tmp/whisper.cpp
./build-native.sh /opt/android-sdk/ndk/28.2.13676358 /tmp/whisper.cpp src/main/jniLibs
```

The build runs inside the `pc-build` container (SDK at `/opt/android-sdk`,
worktree mounted at `/stagea`). After a container build, `sudo chown -R` the
output on the host if it came back root-owned.