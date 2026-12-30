# whisper module

Prebuilt whisper.cpp native library + JNI bindings, shipped the same way as
`modules/services/fingerprint` (no `externalNativeBuild`; binaries are compiled
out-of-tree and committed).

## Packaged binaries

- `src/main/jniLibs/arm64-v8a/libwhisper_jni.so` — baseline, plain ARMv8.0-A
- `src/main/jniLibs/arm64-v8a/libwhisper_jni_v8_2.so` — faster variant built with
  `-DGGML_CPU_ARM_ARCH=armv8.2-a+fp16+dotprod`, which lets ggml use the half
  precision (f16) model weights and dot-product instructions instead of falling
  back to slow paths
- `src/main/jniLibs/x86_64/libwhisper_jni.so`

`WhisperNative.load()` reads `/proc/cpuinfo` and picks the ARMv8.2 variant only
when every core reports the `fphp`, `asimdhp` and `asimddp` features; if that
library fails to load it falls back to the baseline, and if the baseline fails
the error surfaces as `UnsupportedOperationException`. The baseline stays
packaged because older ARMv8.0 phones lack those instructions: loading the
fast library there would crash with an unknown instruction, while the baseline
keeps them working (just slower). x86_64 has no ARM features to check and
always loads the baseline.

All three libraries are built with `GGML_LLAMAFILE=ON` (ggml's optimised matrix
multiplication kernels, which it leaves off when built as part of another
project), which measurements showed matter more than the CPU flags alone.

Only these ABIs are packaged (Stage C design decision). The library loads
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