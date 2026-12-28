# Transcription controls — observability, stop, model management

Date: 2026-12-27
Branch: `feature/transcription-controls` (off `main` @ `3383ac7814`, which contains Stage C)
Stage C: `docs/superpowers/plans/2026-12-27-account-removal-stage-c.md` (shipped)

Follow-up to the Stage C owner review after first manual use. Transcription
runs invisibly: the only global signal is a silent (IMPORTANCE_LOW)
notification, the transcription phase reports no progress, there is no way to
stop a job, and the model is a black box (no state, validity, or deletion).
The generate button exists but was not discoverable.

This plan adds: real progress + ETA during transcription, cooperative cancel,
a Transcription settings screen (model management + job list with stop), a
direct "Transcribe" trigger from the episode menu, in-context status on the
episode page, and visible/completion notifications.

## Owner-approved decisions (2026-12-27)

- **Controls home:** a dedicated Transcription settings screen — model state
  (downloaded / valid / missing + size) with download & delete buttons, plus a
  list of active/queued/failed jobs with progress and stop. Trigger/stop/status
  also stay in the transcript dialog.
- **Progress:** real 0–100% + ETA during transcription via whisper.cpp's
  `progress_callback` (JNI addition + `.so` rebuild). Model download keeps its
  existing percentage.
- **Trigger gap:** the existing generate button was not discoverable — make the
  flow more discoverable AND add a "Transcribe" action to the episode menu.
  (Not selected: triggering non-downloaded episodes.)

## Global constraints

- Every task must leave the repo compiling on all five modules (`app`,
  `automotive`, `wear`, `tv` + library modules) with Kotlin warnings-as-errors,
  and the unit tests of every module it touches must pass. Commit only after
  its gate is green.
- Line length 120. `TODO` not `FIXME`. `./gradlew spotlessApply` before each
  commit if reformatted; final gate runs `spotlessCheck`.
- New strings go to `modules/services/localization` (English only).
- No analytics (removed in the analytics-crash-removal plan).
- Native changes require rebuilding both ABIs (`arm64-v8a`, `x86_64`) via
  `build-native.sh` and committing the new `.so` files; JNI symbol count must
  be verified after the rebuild.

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

- NEVER run two gradle builds concurrently against `/stagea` (cache corruption).
- KSP2 incremental snapshots corrupt on this host whenever sources are edited
  between builds; iterative gates use `-Pksp.incremental=false` plus deleting
  the touched modules' `build/` dirs; the final gate uses the same flag.
- Native rebuild toolchain (provisioned, pinned in `build-native.sh`): NDK
  `28.2.13676358`, cmake `3.22.1` (bundled ninja), whisper.cpp **v1.9.6**
  source at `/tmp/whisper.cpp` in the container (re-clone the `v1.9.6` tag if
  missing). Command:
  `./build-native.sh /opt/android-sdk/ndk/28.2.13676358 /tmp/whisper.cpp /stagea/modules/services/whisper/src/main/jniLibs`

## whisper.cpp facts verified against the pinned v1.9.6 source

- `whisper_full_params.progress_callback`:
  `void (*)(struct whisper_context*, struct whisper_state*, int progress, void* user_data)`
  — `progress` is an **int** (percentage). Fields
  `progress_callback` / `progress_callback_user_data` exist (whisper.h ~566).
- `whisper_full_params.encoder_begin_callback`:
  `bool (*)(struct whisper_context*, struct whisper_state*, void* user_data)`
  — "If it returns false, the computation is aborted" (whisper.h ~471). Fields
  `encoder_begin_callback` / `encoder_begin_callback_user_data` exist (~570).
  This is the cooperative-cancel hook: returning false aborts `whisper_full`
  promptly, so stop is real, not discard-after-completion.

## Task 1 — JNI: progress callback + cooperative cancel + native rebuild

`modules/services/whisper/src/main/jni/whisper_jni.cpp`:

1. Add a per-handle registry (handles are context pointers; multiple episodes
   can transcribe concurrently, so progress/cancel must be per-handle):
   `struct TranscribeState { std::atomic<int> progress{-1}; std::atomic<bool> cancelRequested{false}; };`
   guarded by `static std::mutex` + `std::unordered_map<int64_t, std::shared_ptr<TranscribeState>>`.
   `progress == -1` means "started, no callback yet" (indeterminate).
2. In `nativeTranscribe`: create/reset the state for the handle; set
   `params.progress_callback` (store `progress` into the state, looked up via
   `progress_callback_user_data = (void*)(intptr_t)handle`) and
   `params.encoder_begin_callback` (return `!cancelRequested` → aborts
   `whisper_full` when cancel is requested).
3. New JNI methods: `nativeGetTranscribeProgress(handle): Int` (registry read,
   `-1` when absent) and `nativeRequestCancelTranscribe(handle)` (set flag).
   Remove the registry entry at the end of `nativeTranscribe` and in
   `nativeReleaseModel` (defensive).
4. `WhisperNative.kt`: add the two `external fun`s; update the thread-safety
   doc — progress/cancel are thread-safe (mutex + atomics); all other calls
   remain single-threaded.

Rebuild both ABIs with `build-native.sh`; verify the JNI symbol count grew by
two (`nm -D` on each `.so` for `Java_com_pocketcasts_whisper_WhisperNative_*`)
and sanity-check sizes.

Gate: `:modules:services:whisper:compileDebugKotlin` + whisper unit tests +
symbol check; commit the rebuilt `.so` files.
Commit: `add whisper progress and cancel JNI`

## Task 2 — Transcriber + worker: real % + ETA + cancellation

`WhisperTranscriber.transcribe(episodeAudio, language, onProgress: (Int) -> Unit = {})`:

- Run `nativeTranscribe` on a daemon thread (raw `thread {}` completing a
  `CompletableFuture`); poll `nativeGetTranscribeProgress(handle)` every ~500 ms
  from the coroutine, invoking `onProgress(pct)`, until the future completes.
- On `CancellationException` (worker cancelled): call
  `nativeRequestCancelTranscribe(handle)` so `encoder_begin_callback` aborts
  `whisper_full` promptly, then rethrow. The daemon thread finishes in the
  background and its result is discarded — no join required.

`TranscribeEpisodeWorker`:

- Transcription phase reports real percent (replaces `progressPercent = -1`):
  pass `onProgress = { pct -> updateProgress(PHASE_TRANSCRIBING, pct) }`.
- ETA: record the transcription start time; on each update compute
  `remainingMs = elapsedMs * (100 - pct) / pct` (guard `pct <= 0`) and store it
  via `setProgress` (`KEY_REMAINING_MS`). Extract the computation as an internal
  pure function for unit testing.
- Cancellation must not retry: when the job is cancelled, the OkHttp download
  and the native call abort; ensure the worker's catch path rethrows
  `CancellationException` instead of `Result.retry()` (an IOException caused by
  `call.cancel()` must not be treated as transient).
- `WhisperModelManager.downloadModel`: make the download cancellable —
  `okHttpClient.newCall(request)` + `coroutineContext[Job]?.invokeOnCancellation { call.cancel() }`
  before `execute()`.

`TranscriptionStatus.InProgress` gains `remainingMs: Long? = null`;
`mapToStatus` reads `KEY_REMAINING_MS`.

Gate: `:modules:services:repositories:testDebugUnitTest` (new ETA-function
test; existing transcription tests still pass) + compile.
Commit: `report transcription progress and ETA, support cancellation`

## Task 3 — Manager: cancel + job observation

`TranscriptionManager` gains:

- `fun cancelTranscription(episodeUuid: String)` →
  `WorkManager.cancelUniqueWork(episodeTag(episodeUuid))`.
- `fun observeJobs(): Flow<List<TranscriptionJob>>` →
  `getWorkInfosByTagFlow(WORKER_TAG)` mapped to a public
  `TranscriptionJob(episodeUuid, state, progressPercent, remainingMs, errorMessage)`
  where `state` is `QUEUED / WAITING_FOR_CONSTRAINTS / DOWNLOADING_MODEL /
  TRANSCRIBING / FAILED / SUCCEEDED / CANCELLED` (derived from `WorkInfo.state`
  + the progress phase keys). The settings screen filters to
  QUEUED/WAITING/RUNNING/FAILED (SUCCEEDED/CANCELLED are hidden — WorkInfo
  persists and would clutter the list).

Gate: `:modules:services:repositories:compileDebugKotlin` + unit tests where
feasible.
Commit: `add transcription cancel and job observation`

## Task 4 — Model state + delete

`WhisperModelManager` gains:

- `suspend fun modelState(): ModelModelState` (IO) — fast check:
  `NOT_DOWNLOADED` (no file) / `INVALID` (size mismatch) / `READY` (size ok).
- `suspend fun verifyModel(): Boolean` — deep sha256 check (~1–2 s for the
  148 MB model; run in background from the settings screen, which shows a
  "Checking…" state and upgrades READY → INVALID on mismatch).
- `suspend fun deleteModel()` — delete the model file + any `.tmp`.
- Expose `modelSizeBytes` for display.

Gate: extend `WhisperModelManagerTest` (state transitions, delete) + module
tests pass.
Commit: `add whisper model state and delete`

## Task 5 — Transcription settings screen

New `TranscriptionSettingsFragment` + `TranscriptionSettingsPage` (Compose) +
`TranscriptionSettingsViewModel` in `modules/features/settings`:

- **Model section:** state row (Not downloaded / Ready · 147.9 MB / Invalid —
  re-download required / Checking…), **Download** button when missing/invalid
  (runs `ensureModel` in the VM scope, showing percent; the download mutex
  serialises with worker downloads), **Delete** button when present. Delete is
  disabled while any transcription job is QUEUED/WAITING/RUNNING (the worker
  would immediately re-download).
- **Transcriptions section:** job list from `observeJobs()` — episode title
  (resolved via `EpisodeManager`), state chip (Queued / Waiting for Wi-Fi /
  Downloading model x% / Transcribing x% · ~y min left / Failed + message),
  **Stop** button for QUEUED/WAITING/RUNNING (`cancelTranscription`), Dismiss
  for FAILED. Empty state: "No transcriptions queued or running."
- Entry: new row in `SettingsFragmentPage` after `AutoDownloadRow`
  (`TranscriptionRow` → `openFragment(TranscriptionSettingsFragment())`), using
  an existing vector icon from the images module.
- The auto-transcribe toggle stays where the owner found it
  (auto-download settings); this screen complements it.
- All new strings in `modules/services/localization`.

Gate: `:modules:features:settings:testDebugUnitTest` (VM tests with fake
managers: job filtering, delete guard, model actions) + compile.
Commit: `add transcription settings screen`

## Task 6 — Transcript dialog: stop + % + ETA

`TranscriptPage` (NoContent state) while `TranscriptionStatus.InProgress`:

- Description: "Transcribing… 45% · ~8 min left" (or "Downloading model… x%"
  for the MODEL_DOWNLOAD phase).
- **Stop** button (calls `TranscriptViewModel.cancelTranscription()` →
  `TranscriptionManager.cancelTranscription`); status flow returns to Idle.
- The generate button stays hidden while generating (existing behaviour).

Gate: `TranscriptViewModelTest` (cancel delegates to the manager) +
`:modules:features:transcripts` compile + tests.
Commit: `add stop and progress to the transcript generation UI`

## Task 7 — Episode menu trigger + in-context status

- Episode row menu (`PodcastAdapter` episode-row overflow — locate the exact
  action-list mechanism during implementation): add **Transcribe** /
  *Generate transcript*. On tap: if the episode is downloaded →
  `transcriptionManager.enqueueTranscription(uuid)` + snackbar "Transcription
  queued"; if not downloaded → snackbar "Download the episode first" (no
  auto-download — owner did not select it).
- `EpisodeFragment` transcript row (no-transcript branch): when the episode is
  downloaded, label it *Generate transcript* (clearer CTA than plain
  "Transcript"); when transcription is QUEUED/RUNNING for this episode, show
  "Transcribing…"/"Queued" status (observe `TranscriptionManager.observeStatus`
  in the episode VM — small addition). This gives in-context "is it running"
  feedback without opening settings.

Gate: `:modules:features:podcasts` compile + tests for any VM change.
Commit: `add transcribe action to the episode menu and transcript row status`

## Task 8 — Notification visibility + completion/failure

- Channel importance `IMPORTANCE_LOW` → `DEFAULT` in `NotificationHelperImpl`
  (running transcription becomes a visible heads-up). Note: Android ignores
  importance changes on existing channels, so this affects fresh installs —
  acceptable for the fork; document in the channel description.
- Worker success path: post a "Transcription complete" notification (reuse the
  transcription channel, auto-cancel; tap-to-open-episode only if an existing
  `NotificationHelper` pattern makes it trivial — otherwise skip).
- Worker permanent-failure path: post a "Transcription failed" notification
  with the error message (auto-cancel). Retries stay silent.

Gate: `:modules:services:repositories` compile + tests.
Commit: `surface transcription via notifications`

## Task 9 — Cleanup and full verification gate

1. `./gradlew spotlessCheck` (fix-forward with `spotlessApply`).
2. Full unit tests: `:app:testDebugUnitTest :automotive:testDebugUnitTest
   :wear:testDebugUnitTest :tv:testDebugUnitTest` + repositories, model,
   settings, transcripts, podcasts, player + every touched module.
3. `:app:assembleDebug :app:assembleDebugProd :automotive:assembleDebug
   :wear:assembleDebug :tv:assembleDebug aggregatedLintRelease`.
4. Verify the rebuilt `.so` files are packaged in the debug APK
   (`unzip -l | grep libwhisper_jni`).
5. Commit any fix-forward: `transcription controls cleanup` (only if changed).

## Manual smoke (human, after Task 9)

1. Download an episode → visible notification appears; model download shows %;
   transcription shows real % + ETA in the notification, the settings screen,
   and the transcript dialog.
2. Stop mid-transcription → notification disappears, job cancels promptly
   (verify abort latency — `encoder_begin_callback` should fire within a
   second), no transcript is saved, CPU frees up.
3. Settings → Transcription: model shows "Ready · 147.9 MB"; Delete →
   "Not downloaded"; Download from settings → % → Ready.
4. Episode menu → Transcribe (downloaded) → "Transcription queued" snackbar →
   job appears in settings + notification. Episode menu → Transcribe
   (not downloaded) → "Download the episode first".
5. Failed transcription (e.g. cancel during model download) → failed job in
   settings with message + Dismiss; failure notification posted.
6. Transcript dialog: Generate → % + ETA + Stop; on completion the transcript
   loads and tap-to-seek still works (Stage C regression).
7. 32-bit x86 device/emulator: no crash, transcription silently skipped
   (Stage C regression).

## Key decisions

- **Real cancellation via `encoder_begin_callback`** (whisper.cpp aborts the
  computation when it returns false) — stop is prompt, not
  discard-after-completion.
- **Per-handle registry** (mutex + map of atomics) so concurrent transcriptions
  don't mix progress/cancel state; the two new JNI methods are thread-safe,
  the rest of `WhisperNative` stays single-threaded.
- **ETA computed worker-side** (`elapsed × (100−pct)/pct`), reported through
  WorkInfo progress data → `TranscriptionStatus.remainingMs`.
- **Job list hides SUCCEEDED/CANCELLED** (WorkInfo persists until pruned);
  FAILED stays visible with a Dismiss action.
- **Model state is two-tier:** fast size check for an instant state, background
  sha256 verify that upgrades READY → INVALID.
- **Delete disabled while jobs are active** (the worker would re-download).
- **Menu action on non-downloaded episodes shows a message** rather than
  auto-downloading (owner did not select download-then-transcribe).

## Out of scope (deliberately)

- Triggering transcription for non-downloaded episodes / download-then-
  transcribe pipeline (owner did not select).
- Pause/resume (stop only).
- Word-level highlighting, backfill, model-size/language choosers (Stage C).
- Changing notification channel importance for existing installs (Android
  ignores it; fresh installs get DEFAULT).