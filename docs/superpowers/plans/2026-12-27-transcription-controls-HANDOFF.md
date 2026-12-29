# Transcription Controls — Handoff / Progress Snapshot

> **Resume here** to continue `feature/transcription-controls`.
> Full task list: `docs/superpowers/plans/2026-12-27-transcription-controls.md` (9 tasks).
> This doc captures exact state + all hard-won build/test knowledge so work can continue cold.

## Where things stand

- **Branch:** `feature/transcription-controls` (off `main` @ `3383ac7814`, the Stage C merge).
- **Nothing pushed.** `origin/main` is behind (missing the Stage C merge + this branch).
- **Committed:**
  - `8047a3ed2c` plan doc
  - `d8796cbea2` **Task 1** — JNI progress + cancel (`whisper_jni.cpp`, `WhisperNative.kt`; `.so` rebuilt + stripped for arm64-v8a + x86_64, 6 JNI symbols each)
  - `db2e11d419` **Task 2** — real % + ETA (`WhisperTranscriber.runNativeTranscribe` polls `nativeGetTranscribeProgress`; `TranscribeEpisodeWorker` ETA + `KEY_REMAINING_MS`; `TranscriptionStatus.InProgress.remainingMs`)
  - `649f2e918a` **Task 3** — cancel + job observation (`TranscriptionManager.cancelTranscription/observeJobs`, `TranscriptionJob`, `TranscriptionJobState`)
  - `8faf8bccfb` **Task 4** — model state/delete (`WhisperModelManager.modelState/verifyModel/deleteModel/modelSizeBytes`, top-level `enum ModelModelState`)
- **In progress — NOT committed, NOT gated: Task 5 (Transcription settings screen).** Working-tree files:
  - NEW `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/viewmodel/TranscriptionSettingsViewModel.kt`
  - NEW `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/TranscriptionSettingsPage.kt`
  - NEW `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/TranscriptionSettingsFragment.kt`
  - MOD `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/SettingsFragmentPage.kt` (added `TranscriptionRow` + its `item`, after `AutoDownloadRow`)
  - MOD `modules/services/localization/src/main/res/values/strings.xml` (16 new `transcription_*` / `settings_title_transcription` strings)
  - **NOT yet written:** `TranscriptionSettingsViewModelTest.kt`.
  - **NOT yet run:** build gate / `spotlessApply`.

## Next steps

1. **Write `TranscriptionSettingsViewModelTest.kt`** — recipe below.
2. **Run the compile/test gate** for the settings module (+ fix any compile/format errors). On resume, also confirm Tasks 1–4 still build together (they were committed before `--no-build-cache` became mandatory).
3. `./gradlew spotlessApply`, then commit Task 5.
4. **Tasks 6–9** (plan doc): transcript dialog %/ETA/Stop + hide generate button when running; episode overflow-menu "Transcribe" action + `EpisodeFragment` transcript-row status; notification channel `IMPORTANCE_LOW`→`DEFAULT` + completion/failure notifications; final full verification gate (all 4 apps + touched modules + `aggregatedLintRelease` + verify `.so` packaged) then `--no-ff` merge to `main`.

## Test recipe — TranscriptionSettingsViewModelTest

File: `modules/features/settings/src/test/java/au/com/shiftyjelly/pocketcasts/settings/viewmodel/TranscriptionSettingsViewModelTest.kt`

Model on `StorageSettingsViewModelTest` (same package):
- `@RunWith(MockitoJUnitRunner::class)` + `@OptIn(ExperimentalCoroutinesApi::class)`.
- `@get:Rule val coroutineRule = MainCoroutineRule()` (from `au.com.shiftyjelly.pocketcasts.sharedtest`; sets `Dispatchers.Main` to `UnconfinedTestDispatcher` so `viewModelScope` runs eagerly).
- `@Mock` **all three** deps: `TranscriptionManager`, `EpisodeManager`, `WhisperModelManager`.
  - **Mockito 5.25.0 inline mock-maker is ACTIVE** (proven: `StorageSettingsViewModelTest` stubs the *final* method `FileStorage.getOrCreateBaseStorageDir()` and passes). So the **final** `WhisperModelManager` mocks directly — **no real IO, fully deterministic**. Do **not** use the real manager in this test: its `modelState/verifyModel/deleteModel` use `withContext(Dispatchers.IO)` → flaky under a test dispatcher.
- Construct the VM **inside each test's `runTest { }`** (required to stub suspend funs).
- **All `TranscriptionManager` methods are non-suspend** (`enqueueTranscription`, `observeStatus`, `cancelTranscription`, `observeJobs`) → `whenever(...).thenReturn(...)`.
- **Suspend funs to stub** (inside `runTest`): `WhisperModelManager.modelState()` / `verifyModel()`, `EpisodeManager.findEpisodeByUuid(uuid)`. Pattern: `whenever(mock.suspendFun()).thenReturn(x)` (repo also uses `doReturn` infix / `doSuspendableAnswer`).
- `observeJobs(): Flow<List<TranscriptionJob>>` → stub `flowOf(listOf(job1, job2))` (one emission = one list).
- Episode fixture: `PodcastEpisode(uuid = "ep-1", publishedDate = Date(), title = "Episode One")` (data class; `title` is a ctor param defaulting to `""`; `publishedDate` is required).
- VM logic to cover:
  - Filters jobs to `VISIBLE_STATES = {QUEUED, WAITING_FOR_CONSTRAINTS, DOWNLOADING_MODEL, TRANSCRIBING, FAILED}` (drops SUCCEEDED/CANCELLED).
  - `computeDeleteEnabled` = model present (`READY` or `INVALID`) **and** no job in `ACTIVE_STATES = {QUEUED, WAITING_FOR_CONSTRAINTS, DOWNLOADING_MODEL, TRANSCRIBING}`.
  - `titleFor` resolves via `episodeManager.findEpisodeByUuid(uuid)?.title ?: uuid` (cached).
- Suggested tests:
  1. `modelState` NOT_DOWNLOADED → `isDeleteEnabled == false`, `jobs` empty.
  2. jobs filtered to visible states + titles resolved.
  3. `cancelJob(uuid)` → `verify(transcriptionManager).cancelTranscription(uuid)`.
  4. model INVALID + no active jobs → `isDeleteEnabled == true`.
  5. model INVALID + an active job → `isDeleteEnabled == false`.
  6. (optional) `modelState` READY + `verifyModel()` false → state becomes INVALID.

## Build gate (mandatory before each commit)

- Docker `pc-build-main` (image `pc-android-build:37.1`), worktree at `/stagea`, gradle home `/gradle-home`, SDK `/opt/android-sdk`. Launch detached, poll log for `EXIT:`:
  ```
  sudo docker exec -d pc-build-main sh -c 'cd /stagea && GRADLE_USER_HOME=/gradle-home ./gradlew <TASKS> --continue --no-build-cache -Pksp.incremental=false --console=plain --max-workers=2 -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" -Dkotlin.daemon.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=512m" -Dorg.gradle.parallel=false > /tmp/<name>.log 2>&1; echo "EXIT:$?" >> /tmp/<name>.log'
  ```
- **`--no-build-cache` is MANDATORY** — the 11 GB build cache produced false-positive greens earlier (a Task-2 gate and "gate3" passed while code didn't compile).
- **NEVER run two gradle builds concurrently** against `/stagea` (host ~7 GB RAM → daemon OOM). Heavy modules one at a time.
- KSP/transforms corruption ("Number of loaded files in snapshots differs") → kill daemons (`pkill -f "[g]radle-daemon"`), wipe `/gradle-home/caches/9.9.4/transforms` + project `.gradle`/`.kotlin`, rebuild.
- Task 5 gate minimum: `:modules:features:settings:testDebugUnitTest` + `:modules:features:settings:compileDebugKotlin`. Full 4-app assemble + `aggregatedLintRelease` is the Task 9 gate.

## Native rebuild (only if JNI is revisited — Task 1 is done)

- `./build-native.sh /opt/android-sdk/ndk/28.2.13676358 /tmp/whisper.cpp /stagea/modules/services/whisper/src/main/jniLibs` (cmake `$SDK/cmake/3.22.1/bin/cmake`; whisper.cpp **v1.9.6** at `/tmp/whisper.cpp` in the container).
- Rebuild yields ~24 MB unstripped binaries → **strip** with `llvm-strip` (arm64 ≈ 2.96 MB, x86_64 ≈ 3.16 MB).
- Verify: `llvm-nm -D <so> | grep -c Java_com_pocketcasts_whisper_WhisperNative_` → expect **6**.

## Key API facts / corrections (don't reintroduce)

- `kotlinx.coroutines.invokeOnCancellation` resolved to an **internal** `CancellableContinuation` overload — model-download cancellation relies on `coroutineContext.ensureActive()` in the read loop.
- `WorkInfo` (WorkManager 2.12.0) has **no `inputData`**; `mapToJob` parses the uuid from `info.tags` via `internal const val EPISODE_TAG_PREFIX = "$WORKER_TAG:Episode:"`.
- whisper.cpp v1.9.6: `whisper_full_params.progress_callback` = `void(*)(ctx,state,int progress,void* user_data)`, progress is int **0–100** (`src/whisper.cpp:7211`) → linear ETA valid. `encoder_begin_callback` = `bool(*)(ctx,state,user_data)`, checked in the decode loop → real cancellation.
- `WhisperModelManager`: `modelFile = File(context.filesDir, "whisper-models/" + MODEL_FILE_NAME)`; `MODEL_FILE_NAME`/`MODEL_SIZE_BYTES` are companion constants; `modelState()` = NOT_DOWNLOADED (missing) / READY (exists && length==MODEL_SIZE_BYTES) / INVALID (wrong size). To build a real instance in a test: `WhisperModelManager(OkHttpClient(), mockContext)` with `whenever(context.filesDir).thenReturn(tempFolder.root)`; sparse READY file via `RandomAccessFile(modelFile,"rw").use { it.setLength(MODEL_SIZE_BYTES) }`.
- `EpisodeManager.findEpisodeByUuid(uuid): BaseEpisode?` is **suspend**. `BaseEpisode.title`/`uuid` are `var`.
- Settings module is **Material2** (`androidx.compose.material.MaterialTheme`), not M3. `SettingRow` (compose `components/Settings.kt`) has **no `onClick`** — wrap with `Modifier.rowModifier(onClick)` (defined in `SettingsFragmentPage.kt`); `additionalContent` renders under the text block.
- Row icon: `IR.drawable.ic_transcript_24` (images module; `IR` alias already imported in `SettingsFragmentPage.kt`).

## Constraints

- Line length 120; `TODO` not `FIXME`; Kotlin warnings-as-errors.
- `./gradlew spotlessApply` before commit; `spotlessCheck` at the final gate.
- No analytics. Don't touch content API services / self-update checker / podcast-refresh path. Localization: English only in `modules/services/localization` (GlotPress-managed) — Stage C + this work add strings there anyway (owner-approved).
- Every task: all five modules compile (`app`, `automotive`, `wear`, `tv` + libs) + touched modules' unit tests pass; commit only after a green gate; final `--no-ff` merge to `main`.

## Manual smoke (unrun — needs a real arm64 device)

download → model fetch → transcribe → tap-seek/highlighting; generate button; publisher transcripts; 32-bit x86 fallback; auto-transcribe toggle; **new for this branch**: settings screen (model download/delete, job list, stop), episode-menu Transcribe, %/ETA in the transcript dialog, transcription notifications.