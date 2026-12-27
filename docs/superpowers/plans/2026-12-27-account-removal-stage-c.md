# Account Removal — Stage C: on-device Whisper transcripts

Date: 2026-12-27
Branch: `feature/account-removal-stage-c` (off `main` @ `e22fe1ded0`, which contains Stages A + B)
Spec: `docs/superpowers/specs/2026-12-22-account-removal-design.md` (§ Stage C)
Stage A: `docs/superpowers/plans/2026-12-22-account-removal-stage-a.md` (shipped)
Stage B: `docs/superpowers/plans/2026-12-24-account-removal-stage-b.md` (shipped)

Stage C replaces the server-generated transcripts with on-device Whisper
transcripts. The fingerprint machinery that mapped playback time to server
reference time is deleted; Whisper's native timestamps drive tap-to-seek and
follow-along highlighting directly.

## Owner-approved decisions (2026-12-27)

- **Trigger UX:** both — an on-demand "Generate transcript" button AND
  automatic transcription when an episode download completes (Wi-Fi only).
- **Model:** `ggml-base.bin` (multilingual, ~148 MB), downloaded on demand
  from `https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin`
  (sha256 `60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe`,
  147,951,465 bytes). MIT-licensed code and weights.
- **Language:** multilingual model; language auto-detection per episode
  (pass no language to whisper.cpp).

## Global constraints

- Every task must leave the repo compiling on all five modules (`app`,
  `automotive`, `wear`, `tv` + library modules) with Kotlin warnings-as-errors,
  and the unit tests of every module it touches must pass. Commit only after
  its gate is green.
- Line length 120. `TODO` not `FIXME`. `./gradlew spotlessApply` before each
  commit if reformatted; final gate runs `spotlessCheck`.
- **No Room migration.** The `episode_transcript` table (PK `episode_uuid, url`,
  columns `type`, `is_generated`, `language`) is reused as-is: local Whisper
  transcripts are rows with a synthetic `local://` URL and `is_generated = true`.
  Do not touch `PodcastEpisode.hasGeneratedTranscript`'s column (keep the column,
  stop using it — dropping it would need a migration).
- New strings go to `modules/services/localization` (English only).
- No analytics (removed in the analytics-crash-removal plan).
- ABIs: `arm64-v8a` + `x86_64` only (spec). The app packages no ABI filters, so
  32-bit devices will lack the `.so`; the native library must load lazily and
  the worker must skip transcription on unsupported ABIs instead of crashing.

## Build infrastructure

Builds run in docker container `pc-build-main` (image `pc-android-build:37.1`),
which mounts this worktree at `/stagea` and the gradle home at `/gradle-home`.
Template (run detached, then poll the log — builds take 10–40 min on this host):

```bash
sudo docker exec -d pc-build-main sh -c 'cd /stagea && \
  GRADLE_USER_HOME=/gradle-home ./gradlew <TASKS> --console=plain --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" \
  -Dkotlin.daemon.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=512m" \
  -Dorg.gradle.parallel=false > /tmp/<name>.log 2>&1; echo "EXIT:$?" >> /tmp/<name>.log'
```

Poll: `sudo docker exec pc-build-main sh -c 'tail -3 /tmp/<name>.log; grep "EXIT:" /tmp/<name>.log || echo RUNNING'`

- NEVER run two gradle builds concurrently against `/stagea` (cache corruption).
- Root-owned build dirs (from container runs) need `sudo rm -rf` on the host.
- KSP2 incremental snapshots corrupt on this host whenever sources are edited
  between builds ("Number of loaded files in snapshots differs"), even after a
  transforms wipe. Iterative gates use `-Pksp.incremental=false` plus deleting the
  touched modules' `build/` dirs; the final Task 8 gate uses the same flag.
- The container has the Android SDK at `/opt/android-sdk` (build-tools 36/37,
  platform 37.1) and network access, but **no NDK, cmake, or ninja yet** —
  Task 1 provisions them via sdkmanager.

## Task 1 — whisper module: prebuilt native library + JNI bindings

Create `modules/services/whisper` following the `modules/services/fingerprint`
precedent (prebuilt `.so` in `jniLibs`, no `externalNativeBuild` in the Gradle
module; native code compiled out-of-tree).

Steps:
1. Provision the toolchain in the container (one-time; container filesystem
   persists): `sdkmanager "ndk;<28.x>" "cmake;3.22.1"` with
   `ANDROID_HOME=/opt/android-sdk`. Record exact versions in the module README.
2. Pin whisper.cpp to a tagged release (clone out-of-tree, e.g.
   `/tmp/whisper.cpp`; record tag + commit in the module README). Write a small
   JNI wrapper `whisper_jni.cpp` (~150 lines) exposing:
   - `WhisperNative.loadModel(modelPath): Long` (context handle)
   - `WhisperNative.transcribe(handle, wavPath, language /* nullable */): String`
     — runs `whisper_full` with `n_threads = availableProcessors / 2`,
     returns segments as newline-delimited TSV `startMs\tendMs\ttext`
     (text whitespace-compacted in C so TSV stays parseable), `-1` rows on
     error.
   - `WhisperNative.releaseModel(handle)`
   Plus a `CMakeLists.txt` building `libwhisper_jni.so` (statically linking
   libwhisper) and a committed `build-native.sh` documenting the exact NDK
   invocation, including `-Wl,-z,max-page-size=16384` (16 KB page alignment,
   per fingerprint commit `890eb45ad6`).
3. Build for `arm64-v8a` and `x86_64`; commit the two `.so` files under
   `modules/services/whisper/src/main/jniLibs/<abi>/`, the JNI source,
   `build-native.sh`, and a short `README.md` (upstream tag/commit, model
   sha256, rebuild instructions).
4. Module wiring:
   - `modules/services/whisper/build.gradle.kts`: plain `android.library`,
     namespace `com.pocketcasts.whisper`, `consumerProguardFiles` with a
     `-keep class com.pocketcasts.whisper.WhisperNative { *; }` rule
     (fingerprint's `proguard-rules.pro` precedent). No dependencies.
   - Kotlin API `com.pocketcasts.whisper.WhisperNative`: object with lazy
     `System.loadLibrary("whisper_jni")` on first use, `external fun`
     declarations, and a `load()` that fails with a clear
     `UnsatisfiedLinkError`-wrapping exception on unsupported ABIs.
   - `settings.gradle.kts`: `include(":modules:services:whisper")`.
   - `modules/services/repositories/build.gradle.kts`:
     `api(projects.modules.services.whisper)`.
5. Gate: four-variant compile + `:app:assembleDebug` (verify both `.so` land in
   the APK and note the APK size delta, expect ~2×2–4 MB).
6. Commit: `add whisper native module`

Risks: NDK download inside the container (network verified working); whisper.cpp
API drift — pin the tag and compile against it, do not track master.

## Task 2 — model download manager + settings toggle

1. `repositories/transcription/WhisperModelManager.kt` (`@Singleton`):
   - `suspend fun ensureModel(): Result<File>` — if
     `filesDir/whisper-models/ggml-base.bin` exists with the recorded sha256,
     return it; otherwise stream-download from the Hugging Face URL via OkHttp
     (the app's public client, no auth interceptors) to a `.tmp` file with
     progress, verify sha256, atomically rename. On any failure delete the tmp.
   - Progress exposed via a callback or `Flow<Int>` for the worker notification.
   - `suspend fun isModelAvailable(): Boolean` for cheap UI gating.
2. Settings: `autoTranscribeDownloads` (`UserSetting<Boolean>`, default
   **true**) in `Settings.kt` + `SettingsImpl.kt` (DataStore pattern, same as
   neighbouring booleans). No UI toggle in this stage beyond the settings row
   (Task 6 places it; if placement is awkward, the row may live on the existing
   download/playback settings section — decide during implementation, keep it
   one row).
3. Tests: `WhisperModelManagerTest` with MockWebServer (servers-module pattern):
   happy path, checksum mismatch, resume/skip-when-present.
   `SettingsImplTest` case for the new setting default.
4. Gate: four-variant compile +
   `:modules:services:repositories:testDebugUnitTest :modules:services:preferences:testDebugUnitTest`.
5. Commit: `add whisper model download manager`

## Task 3 — audio decoding + transcribe facade

1. `repositories/transcription/AudioPcmExtractor.kt`: MediaExtractor +
   MediaCodec decode loop → 16 kHz mono PCM s16le → WAV temp file
   (`fileStorage` temp dir). Resample by simple decimation/interpolation is NOT
   acceptable — decode at native rate then resample with linear interpolation
   to 16 kHz in Kotlin, or configure MediaCodec output and resample; keep it
   ~200 lines, well-commented. (Media3 has no PCM sink; this is the standard
   loop.)
2. `repositories/transcription/WhisperTranscriber.kt`: loads the model once per
   process (guarded, released on idle timeout or never — keep simple: load once,
   hold), `suspend fun transcribe(wav: File): List<TranscriptSegment>` parsing
   the TSV into `data class TranscriptSegment(startMs: Long, endMs: Long, text: String)`
   (new small model type in `models/to` or repositories — repositories is fine).
   Runs the blocking JNI call on `Dispatchers.IO`.
3. Tests: TSV parsing (malformed rows, empty), WAV header writer. The
   MediaCodec loop and JNI call are device-only — covered by the Task 8 manual
   smoke; the repo has no androidTest pattern for media pipelines — skip.
4. Gate: four-variant compile + `:modules:services:repositories:testDebugUnitTest`.
5. Commit: `add whisper transcription pipeline`

## Task 4 — TranscribeEpisodeWorker + triggers

1. `repositories/transcription/TranscribeEpisodeWorker.kt` — `@HiltWorker`
   `CoroutineWorker` modelled on `FixDownloadsWorker` (foreground DATA_SYNC
   progress notification) with `DownloadEpisodeWorker`'s doc-comment discipline:
   - Args: `episodeUuid`, `force: Boolean` (button vs auto).
   - Steps: resolve ABI support (skip cleanly on 32-bit) → resolve local audio
     via `fileStorage.getOrCreatePodcastEpisodeFile(episode)` (fail permanently
     with a clear reason if not downloaded) → `ensureModel()` (progress %) →
     `AudioPcmExtractor` → `WhisperTranscriber` → hand segments to Task 5's
     writer/row upsert (interface-first: define
     `TranscriptStore.saveTranscript(episode, segments)` now, implement in
     Task 5) → delete temp WAV.
   - Unique work per episode (`ExistingWorkPolicy.KEEP`), hierarchical tags
     (`TranscribeEpisodeTask`, `Episode:<uuid>`), retry max 2 for transient
     errors, no retry for "not downloaded"/"unsupported ABI" (Result.failure
     mapping like `DownloadEpisodeWorker`).
   - Cancellation: check `coroutineContext.isActive` between stages; whisper
     JNI call is atomic per episode (note: mid-episode abort only if the pinned
     whisper.cpp version's progress callback supports it — verify at
     implementation; otherwise cancellation lands between episodes).
2. `TranscriptionManager` interface + impl (repositories, bound in
   `RepositoryModule`): `fun enqueueTranscription(episodeUuid: String, force: Boolean)`,
   `fun observeStatus(episodeUuid: String): Flow<TranscriptionStatus>`
   (`Idle | ModelDownloading | Transcribing(progress) | Done | Failed(reason)` —
   backed by WorkManager `WorkInfo` state mapping like
   `DownloadEpisodeWorker.mapToDownloadWorkInfo` + model-download progress).
3. Auto trigger: in `DownloadManager.enqueueShowNotesUpdate`
   (`DownloadManager.kt:~382`), alongside `UpdateShowNotesTask.enqueue`, enqueue
   `TranscribeEpisodeTask` when `settings.autoTranscribeDownloads` is true, with
   a Wi-Fi constraint (match the surrounding constraint style).
4. Tests: worker arg/tag mapping, status mapping, DownloadManager enqueue test
   update (`DownloadManagerTest` if it asserts the task list).
5. Gate: four-variant compile +
   `:modules:services:repositories:testDebugUnitTest`.
6. Commit: `add transcription worker and triggers`

## Task 5 — persistence: local VTT + synthetic-URL row + local read path

1. `repositories/transcription/WhisperVttWriter.kt`: segments → standard
   WebVTT (`WEBVTT` header, `HH:MM:SS.mmm --> HH:MM:SS.mmm` cues, text
   whitespace-compacted). Write to `filesDir/transcripts/{episodeUuid}.vtt`
   (atomic tmp+rename). Unit-test the formatting.
2. Row upsert: `TranscriptDao` gains `upsert(transcript: DbTranscript)`
   (`@Insert(REPLACE)` single row — no schema change). Row:
   `episode_uuid`, `url = "local://whisper/{episodeUuid}.vtt"` (synthetic URL —
   the constant lives next to the writer), `type = "text/vtt"`,
   `is_generated = true`, `language = null`.
   `TranscriptStore.saveTranscript` (Task 4's interface) = write VTT + upsert row.
   Episode deletion already calls `deleteForEpisodes` for rows; add local VTT
   file deletion wherever episode files/rows are deleted (find the deletion
   site in `EpisodeManager`/download cleanup — keep it to the one obvious hook).
3. Local read path in `TranscriptManagerImpl.readTranscript`: if
   `transcript.url` starts with `local://`, read the file (inject a tiny
   `TranscriptFileStore` or `Context`) instead of `transcriptService`; parse
   with the same `WebVttParser` + `sanitize()`; keep blacklist/comparator/
   LruCache behaviour untouched. The 1-minute show-notes wait in
   `loadLocalTranscripts` stays (harmless: local rows appear immediately).
4. Tests: `WhisperVttWriterTest`; `TranscriptManagerTest` cases for the local
   read path (file present, file missing → blacklisted, parser failure).
5. Gate: four-variant compile + `:modules:services:repositories:testDebugUnitTest`.
6. Commit: `persist whisper transcripts locally`

## Task 6 — transcript UI: generate button, status, native-timestamp highlighting

1. `TranscriptViewModel`:
   - Remove `FingerprintTimingManager` usage, `syncedState`, and the
     `userManager.getSignInState()` Plus gate (always-Plus stub; bookmarks
     gating rewires in Task 7).
   - Add `transcriptionManager.observeStatus(uuid)` → `UiState.Transcribing`
     /`Failure(reason)` states; the NoContent state grows a **"Generate
     transcript"** button (enabled only when the episode audio is downloaded —
     `episodeManager` download status; otherwise the button is hidden and a
     hint says download first). Deliberate limit: no transcription of
     non-downloaded episodes (whisper needs local audio; auto-trigger covers
     downloads).
   - Tap-to-seek: `playbackManager.seekToTimeMs(entry.startTimeMs)` directly —
     delete `resolveAndSeekToEntry`/`densePlaybackTime` paths.
2. `ui/TranscriptPage.kt` `HighlightEffect`: for entries with `startTimeMs`
   (all Whisper cues have them), highlight by direct comparison against
   `playbackManager.getCurrentTimeMs()`; delete the
   `fingerprintTimingManager.matchedReferenceTime` path and `SyncDebugTimeline`
   (+ its file + flag). Keep `AutoScrollEffect`, user-scroll suppression,
   `KeepScreenOnEffect`, and the pending-tap-seek hold logic.
   `TranscriptCueHelper` stays (it already resolves cue/word from entry
   timings; `sanitize()` synthesises word timings from cues).
3. Entry points:
   - Episode details: the transcript row must open `TranscriptFragment` even
     when no transcript exists yet (verify `EpisodeFragment.kt:~588` gating;
     relax it to "always show the row" so the button is reachable).
   - Player shelf: unchanged — `observeIsTranscriptAvailable` flips true when
     the row lands.
4. Settings row: `autoTranscribeDownloads` toggle in the settings UI
   (playback/download section — pick the nearest existing section during
   implementation), with a one-line description.
5. Strings (English only, `modules/services/localization`): generate
   transcript, transcribing…, transcription failed (<reason>), model
   downloading, auto-transcribe downloads + description, download-first hint.
6. Tests: update `TranscriptViewModelTest` (drop fingerprint mocks — the
   `TestTranscriptManager` stub at `:666` is the seam), `TranscriptCueHelperTest`
   unchanged, settings-row test if the section has one.
7. Gate: four-variant compile +
   `:modules:features:transcripts:testDebugUnitTest :modules:features:settings:testDebugUnitTest`
   (or whichever feature module hosts the row) + `:modules:features:podcasts:testDebugUnitTest`.
8. Commit: `wire whisper transcripts into the UI`

## Task 7 — delete the fingerprint + server-generated machinery

The largest deletion task. Everything below exists solely to map playback to
server reference time or to fetch server-generated transcripts/chapters.

1. Delete `repositories/fingerprint/` entirely (11 files:
   `FingerprintTimingManager`, `FingerprintReferenceRetriever`,
   `FingerprintPcmTap`, `FingerprintTapAudioProcessor`, `StreamingMediaDataSource`,
   `ReferenceFingerprint`, `MappingAccumulator`, `FingerprintMappingCache`,
   `FingerprintConstants`, `ChapterSeekResult`, `GeneratedChapterSeeker`) and
   `utils/fingerprint/` (`FingerprintDecodePolicy`, `FingerprintPolicy`).
   Unhook `ShiftyRenderersFactory.buildAudioSink`'s tap registration.
2. Delete the `modules/services/fingerprint` module (UniFFI bindings + four
   `.so` files), its `settings.gradle.kts` include, the `repositories`
   `api(projects.modules.services.fingerprint)` dependency, and the JNA catalog
   entry if nothing else uses it (verify).
3. `TranscriptManager`: delete `loadGeneratedChapters` + impl
   (`EpisodeMetaResponse`, `generatedChaptersLoads`, `saveAiChapters`,
   `GeneratedChaptersResult`), `observeIsGeneratedTranscriptAvailable` only if
   it has no remaining callers (Whisper rows are `is_generated = true` —
   bookmark gating in step 5 may keep using it; decide by callers).
4. Delete `repositories/podcast/GeneratedChaptersAvailability.kt` and its
   callers' gating (`TranscriptManagerImpl`, `ChapterManagerImpl`, player
   `ChaptersViewModel`, settings `PlaybackSettingsFragment`); remove the
   `showGeneratedChapters` setting (+ `Settings.kt`/`SettingsImpl.kt`
   declarations; prefs-only, no migration).
5. Smart bookmarks rewire: `BookmarkPlaybackTimeResolver` and
   `TranscriptWindowExtractor` currently go through
   `FingerprintTimingManager.resolvePlaybackTime`/`prepareForCurrentEpisode(BOOKMARK)`.
   Rewire both to local transcript timestamps directly (identity mapping:
   reference time == playback time for Whisper transcripts); bookmark-from-
   selection in `TranscriptViewModel` gates on `Feature.SMART_BOOKMARKS` +
   transcript availability only. Keep the bookmark features themselves
   (spec: smart bookmarks' local parts stay).
6. Show notes: `ShowNotesProcessor` stops appending the generated-transcript
   row (`generatedTranscriptUrl()` + `hasGeneratedTranscript` branch); delete
   `generatedTranscriptUrl`. Keep the `has_generated_transcript` DB column and
   server field (no migration; the field becomes unread).
7. Chapters: delete `ChapterOrigin.Generated`, `Chapter.referenceStartTime`,
   `ChapterDao` generated-origin merge rules + `countGeneratedForEpisode`,
   `ChapterManagerImpl` alignment logic, `ChaptersViewModel` generated-chapter
   loading + `resolvingChapterIndex`. (`ChapterOrigin` enum value removal is
   code-only; the DB stores it as a string/int converter — verify no stored
   rows can break decoding; if `ChapterOriginTypeConverter` would throw on a
   stored `Generated`, keep the enum value as deprecated-unreadable instead.)
8. Feature flags: delete `SYNCED_TRANSCRIPTS`, `SYNCED_TRANSCRIPT_DEBUG`,
   `GENERATED_CHAPTERS` from `Feature.kt` + all references.
9. Tests: delete `FingerprintTimingManagerPlaybackTest`,
   `GeneratedChapterSeekerTest`, `GeneratedChaptersAvailabilityTest`,
   `GeneratedChaptersFixture`, bookmark-timing tests that mock the fingerprint
   manager (rewire what stays); update every file that mocked
   `FingerprintTimingManager`.
10. Gate: four-variant compile + full unit tests of every touched module
    (repositories, model, features: transcripts, player, podcasts, settings,
    bookmarks wherever they live) + grep sweep: `Fingerprint`,
    `GeneratedChapter`, `SYNCED_TRANSCRIPT`, `GENERATED_CHAPTERS`,
    `generatedTranscriptUrl` — zero hits outside `*/build/*` and docs.
11. Commit: `remove fingerprint and server-generated transcript machinery`

## Task 8 — cleanup and full verification gate

1. `./gradlew spotlessCheck` (fix-forward with `spotlessApply`).
2. Full unit tests: `:app:testDebugUnitTest :automotive:testDebugUnitTest
   :wear:testDebugUnitTest :tv:testDebugUnitTest` +
   `:modules:services:repositories:testDebugUnitTest :modules:services:model:testDebugUnitTest
   :modules:services:servers:testDebugUnitTest :modules:services:utils:testDebugUnitTest
   :modules:services:preferences:testDebugUnitTest` + feature-module tests for
   everything touched.
3. `:app:assembleDebug :app:assembleDebugProd :automotive:assembleDebug
   :wear:assembleDebug :tv:assembleDebug aggregatedLintRelease` (no exclusions).
4. Grep sweep for dangling references: `fingerprint`, `GeneratedChapter`,
   `SYNCED_TRANSCRIPT`, `TranscriptService` generated paths, `JNA` — expect
   zero outside `*/build/*` and docs.
5. Commit any fix-forward: `stage C cleanup` (only if there are changes).

## Manual smoke (human, after Task 8)

On an arm64 device/emulator:
1. Fresh install → download an episode → model downloads (~148 MB, Wi-Fi) →
   transcription runs → transcript row appears → episode-details transcript
   opens with text, follow-along highlighting tracks playback, tap-to-seek
   works.
2. Episode without transcript + downloaded → "Generate transcript" button →
   same result.
3. Publisher-transcript episode: publisher transcript still loads and
   tap-seeks; no fingerprint network calls (no `shownotes.pocketcasts.com/
   generated_transcripts` traffic).
4. 32-bit device/emulator (x86): app installs, downloads work, transcription
   silently skipped, no crash.
5. Settings: auto-transcribe toggle off → downloads no longer transcribe.

## Key decisions

- **Synthetic URL scheme `local://whisper/{uuid}.vtt`.** Non-HTTP, cannot
  collide with publisher URLs, sorts through the existing comparator
  (`is_generated = true` puts publisher transcripts first; Whisper is the
  fallback), and the local read path keys off the scheme.
- **`is_generated = true` on Whisper rows** reuses the existing "AI-generated"
  semantics (comparator order, bookmark gating) without schema changes.
- **Button requires a downloaded episode.** Whisper needs local audio;
  auto-trigger covers downloads. Non-downloaded on-demand transcription is out
  of scope (would mean downloading the audio first anyway).
- **Auto-transcribe defaults ON, Wi-Fi-constrained.** Owner chose auto-for-
  downloads; the setting gives an off switch. Base model on phone CPUs is
  roughly real-time-ish per episode — accepted cost.
- **TSV over JSON for the JNI boundary.** No JSON dependency in the whisper
  module, trivially unit-testable, text whitespace-compacted in C.
- **Lazy `System.loadLibrary` + ABI check in the worker.** Two-ABI packaging
  must never crash 32-bit devices or the wear/tv/automotive apps (which have
  no transcript UI and never trigger transcription).
- **No settings UI for model size/language** (owner picked base multilingual);
  constants in code.

## Out of scope (deliberately)

- Word-level (karaoke) highlighting from Whisper token timings — cue-level
  follow-along ships first; `TranscriptCueHelper` already synthesises word
  timings from cues.
- Transcription of non-downloaded (streaming) episodes.
- Model-size chooser / language picker settings.
- Transcribing existing downloads on first launch (backfill) — only new
  downloads and explicit button presses. (If the owner wants backfill, it is a
  small addition: enqueue for all downloaded episodes once.)
- `has_generated_transcript` server field/column removal (needs migration).
- Tier-1 feature managers + UI cleanup (later stage, per Stage B).

## Verification

Per-task gates above; final gate = Task 8 + manual smoke checklist.