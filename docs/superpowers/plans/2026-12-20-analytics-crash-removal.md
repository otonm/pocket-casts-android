# Plan: Remove all tracking/analytics and crash reporting (privacy fork)

**Date:** 2026-12-20
**Repo:** /home/oton/projects/pocketcasts (Pocket Casts Android, multi-module Gradle)

## Goal

Delete all user tracking/analytics (Automattic Tracks, EventHorizon, ExPlat experiments,
Firebase Analytics/Remote Config) and all crash/bug reporting (Sentry-based crashlogging)
from every app variant (app, automotive, wear, tv). Keep accounts, sync, subscriptions,
Plus, local logging (LogBuffer), and local support-log export completely untouched.
Delete obsolete code and tests — do not neutralize or stub anything.

## Out of scope (do NOT touch)

- Account login/sync/subscription/Plus logic and UI (141 files reference it).
- `LogBuffer`, uncaught-exception handler chain, local support-log export.
- Blaze ads feature/UI (only its impression tracking dies with analytics).
- Translations in `modules/services/localization` (GlotPress-managed; unused strings are
  left in place — they do not break builds. If `aggregatedLintRelease` errors on unused
  resources, handle it in Task D1).

## Global constraints (bind every task)

1. Delete code; never leave no-op trackers, empty interfaces, or dead wiring behind.
2. After each task the repo must compile (`compileDebugKotlin` at minimum for touched
   modules) unless Task 0 ruled the toolchain unavailable (then: grep-based verification,
   noted in the report).
3. Kotlin style: 120-char lines, run `./gradlew spotlessApply` before committing touched
   modules; `spotlessCheck` must pass. Use TODO not FIXME.
4. Implementers never dispatch subagents.
5. One commit per task, message given in the task.
6. If a task's edits conflict with a later task's files, the later task owns them — do not
   "helpfully" pre-clean things a later task removes (each task lists what it owns).

## Verification strategy

Task 0 sets up a Docker-based toolchain (prebuilt `pc-android-build:latest` image with
JDK 21 + Android SDK 37; no host JDK install — user constraint). All Gradle commands run
via `sudo -n docker exec pc-build ./gradlew ...` with a memory-capped jvmargs override.
If Task 0 fails, all verification downgrades to grep + structural review and every task
report must say so.

## Task 0 — toolchain: Docker-only (no system JDK — user constraint)

This machine has NO JDK/Android SDK, and the user forbade installing them on the host.
All compilation happens in Docker via the prebuilt image `pc-android-build:latest`
(JDK 21.0.12; Android SDK at `/opt/android-sdk` with platform `android-37.0` +
build-tools `37.0.0` — matches the project's compileSdk 37). Docker requires
passwordless sudo: every docker command is prefixed `sudo -n`.

**Setup (controller, once, before dispatching tasks):**
1. Worktree `../pocketcasts-privacy`, branch `privacy-fork/no-tracking` off `main`.
2. Write `local.properties` in the worktree: `sdk.dir=/opt/android-sdk` (container-side
   path; gitignored, never committed).
3. Start one persistent build container so the Gradle daemon stays warm across tasks:
   ```
   sudo -n docker run -d --name pc-build --user 1000:1000 \
     -v /home/oton/projects/pocketcasts-privacy:/w \
     -v /home/oton/.cache/pc-android-gradle:/gradle-home \
     -w /w -e GRADLE_USER_HOME=/gradle-home \
     pc-android-build:latest sleep infinity
   ```
   (If the shared Gradle cache contains root-owned files that uid 1000 cannot write,
   drop `--user` and note that build outputs will be root-owned.)
4. Verify:
   ```
   sudo -n docker exec pc-build ./gradlew help \
     -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=2
   ```
   Host has only 7 GB RAM — NEVER use the repo default `-Xmx8g`; always pass the
   jvmargs override above.
5. Record the working invocation in the ledger. Every Gradle command in every task is:
   `sudo -n docker exec pc-build ./gradlew <args> -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=2`

**If verification fails:** record it; all later verification downgrades to grep +
structural review only (reports must state this). Do not block the plan.

**Commit:** none (`local.properties` is gitignored).

## Phase A — strip analytics call sites (mechanical)

Shared rules for every Phase A task (repeat verbatim in each brief):

- Remove every `eventHorizon.track(...)` / `analyticsTracker.*` / `analyticsController.*`
  call, plus constructor params, `@Inject` fields, Hilt bindings, and imports that become
  unused. Remove now-dead private functions; if a function is public API used elsewhere,
  leave a shell and report it.
- Tests: a test file that exists only to assert analytics events → delete the file. A test
  that mixes analytics assertions with real behavior → delete the analytics assertions and
  the `EventHorizon`/`TestEventSink` fake wiring, keep the behavioral tests.
- Do NOT touch: `experimentProvider`/`VariationsRepository` (Task B1),
  `downloadStatisticsReporter.setup()` (Task C1), `PlaybackStatsSyncWorker` scheduling
  (Task C1), `BumpStatsTask` (Task C2), the settings `privacy/` directory (Task B5),
  accounts/sync code, `FirebaseRemoteFeatureProvider` (Task B4).
- Verify: `./gradlew :<module>:compileDebugKotlin` for each touched module, then
  `./gradlew :<module>:testDebugUnitTest` where tests were touched, then
  `./gradlew :<module>:spotlessApply`.
- Grep for leftovers before committing:
  `grep -rn "eventHorizon\|EventHorizon\|AnalyticsTracker\|analyticsController\|TestEventSink" <module src dirs> --include="*.kt" | grep -v /build/`

### Task A1 — repositories module (≈135 refs)

**Delete:**
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/analytics/AnalyticsLiveDebugListener.kt`

**Edit:**
- All `eventHorizon`/`AnalyticsTracker`/`analyticsController` call sites in
  `modules/services/repositories/src/main/` (grep first for the full list).
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/di/RepositoryModule.kt`:
  remove the `AnalyticsLiveDebugListener` binding (~line 273) and the `AccountStatusInfo`
  binding (~line 150) with its provider/factory if one exists only for it.
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/user/UserManager.kt`:
  sign-out telemetry block (~lines 196–206): remove `UserSignedOutEvent` track, flush,
  `clearAllData`, `refreshMetadata`, `recreateAnonId`, `refreshExperiments` calls. Keep the
  rest of sign-out (token clearing, state reset, sync sign-out).
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/sync/SyncManagerImpl.kt`:
  `AnalyticsTracker.INVALID_OR_NULL_VALUE` at ~lines 623 and 667 — remove the
  `errorCodeValue` val if unused after event removal; drop the import.
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/download/DownloadManager.kt`:
  `EpisodeDownloadError` construction in `synthesizeFailure()` (~lines 544–565). First
  grep consumers of `DownloadWorkInfo.Failure`: if the only consumers build analytics
  events, make the `Cancelled` branch a no-op and delete `synthesizeFailure()`; if Failure
  feeds real behavior, keep Failure but remove only the `EpisodeDownloadError` field usage
  and report what you found.
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/bookmark/BookmarkGenerationAnalytics.kt`:
  analytics-only helper (imports eventhorizon events + `SourceViewType`); delete it and its
  injections. The `SourceViewType` usages in `BookmarkManager`/`BookmarkManagerImpl` exist
  only to build those events — remove them with the events (grep `SourceViewType` in the
  bookmark package to confirm nothing else consumes it).
- Tests in `modules/services/repositories/src/test/` and `src/androidTest/` that use
  `EventHorizon`/`TestEventSink`/`AnalyticsTracker` (see the 125-file list from recon;
  repositories has a large share).

**Verify:** `./gradlew :modules:services:repositories:compileDebugKotlin :modules:services:repositories:testDebugUnitTest`
**Commit:** `repositories: remove analytics call sites, live-debug listener, dead bindings`

### Task A2 — features/podcasts (≈188 refs)

Strip all analytics call sites + unused injections/imports under
`modules/features/podcasts/src/` (main + test). Largest module; work module-by-module
via grep. Tests per shared rules.
**Verify:** `./gradlew :modules:features:podcasts:compileDebugKotlin :modules:features:podcasts:testDebugUnitTest`
**Commit:** `podcasts: remove analytics call sites`

### Task A3 — features/settings excluding privacy/ (≈177 refs)

Strip analytics call sites under `modules/features/settings/src/` EXCEPT the
`settings/privacy/` directory (Task B5 owns it — do not edit or delete files there).
**Verify:** `./gradlew :modules:features:settings:compileDebugKotlin :modules:features:settings:testDebugUnitTest`
**Commit:** `settings: remove analytics call sites (privacy screen handled separately)`

### Task A4 — features/profile (≈117 refs)

Strip analytics call sites under `modules/features/profile/src/` (main + test).
**Verify:** `./gradlew :modules:features:profile:compileDebugKotlin :modules:features:profile:testDebugUnitTest`
**Commit:** `profile: remove analytics call sites`

### Task A5 — features/account (≈117 refs)

Strip analytics call sites under `modules/features/account/src/` (main + test).
Note: `OnboardingUpgradeFeaturesViewModel` has an ExPlat call (~line 74) — leave the
`experimentProvider` usage alone (Task B1); remove only analytics calls.
**Verify:** `./gradlew :modules:features:account:compileDebugKotlin :modules:features:account:testDebugUnitTest`
**Commit:** `account: remove analytics call sites`

### Task A6 — features/player (≈117 refs)

Strip analytics call sites under `modules/features/player/src/` (main + test).
**Verify:** `./gradlew :modules:features:player:compileDebugKotlin :modules:features:player:testDebugUnitTest`
**Commit:** `player: remove analytics call sites`

### Task A7 — features/filters (≈84 refs)

Strip analytics call sites under `modules/features/filters/src/` (main + test).
**Verify:** `./gradlew :modules:features:filters:compileDebugKotlin :modules:features:filters:testDebugUnitTest`
**Commit:** `filters: remove analytics call sites`

### Task A8 — features/discover + features/search (≈111 refs)

Strip analytics call sites under `modules/features/discover/src/` and
`modules/features/search/src/` (main + test). `SearchFragment` nav args use `SourceView`
— do not move it (Task 1 does that); just remove analytics usage.
**Verify:** `./gradlew :modules:features:discover:compileDebugKotlin :modules:features:search:compileDebugKotlin`
plus `testDebugUnitTest` for both.
**Commit:** `discover+search: remove analytics call sites`

### Task A9 — features/chat + wear + automotive (≈59 refs)

- `modules/features/chat/src/`: strip analytics call sites (main + test).
- `wear/src/`: strip analytics call sites; in `PocketCastsWearApplication` remove the
  analytics calls inside `setupAnalytics()` (keep `experimentProvider.initialize()` and
  `downloadStatisticsReporter` lines if present — B1/C1 own them; if the function becomes
  empty, delete it and report).
- `automotive/src/`: strip analytics call sites; in `AutomotiveApplication.kt` remove the
  `analyticsController.clearAllData()` line (~line 177) from `setupAnalytics()`; leave
  `experimentProvider.initialize()` (~line 178) for B1, and keep
  `PlaybackStatsSyncWorker` scheduling for C1. If removing analytics lines empties the
  function, delete it and report.
**Verify:** `./gradlew :modules:features:chat:compileDebugKotlin :wear:compileDebugKotlin :automotive:compileDebugKotlin`
(chat tests too).
**Commit:** `chat+wear+automotive: remove analytics call sites`

### Task A10 — tv (≈129 refs)

Strip analytics call sites under `tv/src/` (main + test), including `TvAppLifecycleObserver`
(remove analytics calls only — keep install/upgrade settings defaults, feature-flag setup,
network watcher, notifications) and `TvApplication` (`setupAnalytics()` analytics lines;
`FeatureFlag.initialize` at ~line 118 stays — B4 owns its provider list).
**Verify:** `./gradlew :tv:compileDebugKotlin` + tv unit tests if present.
**Commit:** `tv: remove analytics call sites`

### Task A11 — app module (≈21 refs)

- `app/src/main/java/au/com/shiftyjelly/pocketcasts/PocketCastsApplication.kt`: in
  `setupAnalytics()` remove `analyticsController.clearAllData()`, `refreshMetadata()`, and
  any `eventHorizon` lines. KEEP `downloadStatisticsReporter.setup()` (C1) and
  `experimentProvider.initialize()` (B1). If the function becomes empty, delete it and its
  call site, reporting which lines you kept vs removed.
- Other analytics call sites in `app/src/` (main + test + androidTest).
- `app/src/main/java/au/com/shiftyjelly/pocketcasts/ui/MainActivity.kt`: leave the
  `BumpStatsTask` call alone (C2 owns it).
- `app/src/androidTest/` files using analytics (e.g. `AutoArchiveTest`,
  `BookmarkManagerTest`, `SyncAccountTest`, `SharingClientTest`, `MainActivityViewModelTest`,
  `FolderEditViewModelTest`) — apply shared test rules.
**Verify:** `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
**Commit:** `app: remove analytics call sites`

### Task A12 — small features: reimagine, referrals, endofyear, appreview, widgets, transcripts, shared, ads (≈67 refs)

Strip analytics call sites under each of `modules/features/{reimagine,referrals,endofyear,appreview,widgets,transcripts,shared,ads}/src/`.
- `features/shared`: `AppLifecycleObserver.kt` — remove `appLifecycleAnalytics` param and
  calls; KEEP `setupFeatureFlags()` incl. `FeatureFlag.initialize` (B4 owns the provider
  list) and all non-analytics behavior. `DownloadStatisticsReporter.kt` stays (C1 deletes).
- `referrals`: `ReferralsClaimGuestPassViewModel` ExPlat call (~line 70) — leave for B1.
- `transcripts`: `TranscriptViewModel` ExPlat call (~line 103) — leave for B1.
**Verify:** `compileDebugKotlin` + `testDebugUnitTest` for each touched module.
**Commit:** `small features: remove analytics call sites`
### Task A13 — move SourceView to utils (key-only)

`SourceView` (analytics module) is used by ~232 files for real behavior (e.g.
`ChatFragment` force-dark check, nav args, `DownloadManager`), not just analytics. It must
survive the analytics module deletion.

**Create:**
- `modules/services/utils/src/main/java/au/com/shiftyjelly/pocketcasts/utils/SourceView.kt`:
  copy of the analytics `SourceView` enum with package `au.com.shiftyjelly.pocketcasts.utils`,
  keeping ALL entries, the `key` property, and `fromString()` — DROP the `analyticsValue`
  property and the `com.automattic.eventhorizon.SourceViewType` import (the `analyticsValue`
  of each entry is only read by analytics code — grep to confirm).

**Edit:**
- Switch the import in all consumer files from
  `au.com.shiftyjelly.pocketcasts.analytics.SourceView` to
  `au.com.shiftyjelly.pocketcasts.utils.SourceView` (grep repo-wide; ~232 files across
  features, repositories, ui, app, automotive, wear, tv — includes
  `modules/services/ui/.../helper/FragmentHostListener.kt`).
- LEAVE `modules/services/analytics/.../SourceView.kt` in place — B2 deletes the module.

**Verify:** `./gradlew :modules:services:utils:compileDebugKotlin :modules:services:ui:compileDebugKotlin :modules:services:repositories:compileDebugKotlin :app:compileDebugKotlin :automotive:compileDebugKotlin :wear:compileDebugKotlin :tv:compileDebugKotlin`
plus `grep -rn "analytics.SourceView" --include="*.kt" modules app automotive wear tv | grep -v /build/ | grep -v services/analytics` returns nothing.
**Commit:** `move SourceView to utils (key-only) and update all consumers`
## Phase B — remove modules and infrastructure

### Task B1 — ExPlat experiments removal

**Delete:**
- `modules/services/analytics/src/main/java/au/com/shiftyjelly/pocketcasts/analytics/experiments/` (whole package: `ExperimentProvider.kt`, `VariationsRepository` and friends — grep the package dir).
- `modules/services/analytics/src/test/kotlin/au/com/shiftyjelly/pocketcasts/analytics/experiments/ExperimentProviderTest.kt` and any sibling experiment tests.

**Edit (resolve to Control behavior — keep the else/Control branch, delete the experiment branch):**
- `modules/features/account/.../onboarding/.../OnboardingUpgradeFeaturesViewModel.kt` (~line 74)
- `modules/features/referrals/.../ReferralsClaimGuestPassViewModel.kt` (~line 70)
- `modules/features/transcripts/.../TranscriptViewModel.kt` (~line 103)
- `modules/services/utils/src/main/java/au/com/shiftyjelly/pocketcasts/utils/featureflag/Feature.kt`: delete enum entries `EXPLAT_EXPERIMENT` (~line 101) and `LIVE_ANALYTICS` (~line 228); grep consumers of both (recon found only ExperimentProvider + AnalyticsLiveDebugListener [gone in A1] + Feature.kt — re-verify).
- Remove ALL remaining `experimentProvider` / `VariationsRepository` references repo-wide (grep), including `initialize()` calls left in Application classes by Phase A.
- `modules/services/analytics/src/main/java/au/com/shiftyjelly/pocketcasts/analytics/di/AnalyticsModule.kt`: remove the `ExperimentProvider`/`VariationsRepository` Hilt wiring so the analytics module still compiles (B2 deletes the module later; it must not break before then).
- `PocketCastsApplication.setupAnalytics()`: if `experimentProvider.initialize()` was the last line and the function is now empty, delete the function + call site.

**Verify:** `./gradlew :modules:features:account:compileDebugKotlin :modules:features:referrals:compileDebugKotlin :modules:features:transcripts:compileDebugKotlin :modules:services:utils:compileDebugKotlin :modules:services:analytics:compileDebugKotlin :app:compileDebugKotlin`
**Commit:** `remove ExPlat experiments; resolve experiment call sites to Control`

### Task B2 — delete analytics modules

**Prerequisites:** A13 done (SourceView moved out) and B5 done (privacy screen deleted —
`PrivacyViewModel` still imports analytics and would break this module's compile).

**Delete:**
- `modules/services/analytics/` (entire module, all variant source sets: main/debug/prototype/release)
- `modules/services/analytics/testing/` (contains `TestEventSink.kt`)

**Edit:**
- `settings.gradle.kts`: remove lines 81–82 (`include(":modules:services:analytics")`, `include(":modules:services:analytics:testing")`).
- Every `build.gradle.kts` referencing the modules: `grep -rn "services.analytics\|services/analytics" --include="build.gradle.kts" .` → remove those dependency lines (app, automotive, wear, tv, features, services).
- `gradle/libs.versions.toml`: remove `eventhorizon` (~line 317), `tracks` (~line 59), and the corresponding library/plugin entries + any `com.automic*`/`io.sentry`-adjacent unused entries.
- ProGuard/keep rules: `grep -rn "pocketcasts.analytics\|automattic\|eventhorizon" --include="*.pro" --include="*.txt" app automotive wear tv modules` → remove matching keep rules.
- `docs/module-diagram.png`/`docs/coding-style.md` mentions of analytics: update only if trivially editable text; otherwise leave.

**Verify:** `./gradlew :app:compileDebugKotlin :app:compileReleaseKotlin :automotive:compileDebugKotlin :wear:compileDebugKotlin :tv:compileDebugKotlin` (variant source sets matter) + `./gradlew spotlessCheck`.
**Commit:** `delete analytics and analytics-testing modules`

### Task B3 — crash logging removal (Sentry)

**Delete:**
- `modules/services/crashlogging/` (entire module: CrashLoggingModule, InitializeRemoteLogging, FilteringCrashLogging, ObserveTrackableUser, UserSettingsCrashReportPermission, PocketCastsCrashLoggingDataProvider — the sole SENTRY_DSN consumer).

**Edit:**
- All 18 `crashLogging.sendReport(...)` call sites (grep `sendReport\|CrashLogging` repo-wide) — remove the calls and the injected `CrashLogging` params/fields/imports in the ~10 classes: PlaybackManager, ExoPlayerDataSourceFactory, UserManager, PodcastRefresherImpl, BlazeAdsManagerImpl, DiscoverViewModel, DeveloperViewModel, AccountDetailsViewModel (+ any grep finds).
- `app/src/main/java/au/com/shiftyjelly/pocketcasts/PocketCastsApplication.kt`: delete `setupCrashLogging()` (InitializeRemoteLogging + `FirebaseApp.initializeApp()`) and its call site. KEEP the `LogBufferUncaughtExceptionHandler` chain — verify where it is installed; if it lives inside `setupCrashLogging`, relocate it to the appropriate setup function instead of deleting.
- Root `build.gradle.kts`: sentry plugin config (~lines 234–240, 537–556) and `SENTRY_DSN` buildConfigField (~line 296).
- `app/build.gradle.kts`, `automotive/build.gradle.kts`, `wear/build.gradle.kts`, `tv/build.gradle.kts`: sentry plugin application lines.
- `gradle/libs.versions.toml`: `sentry-plugin` (~line 54) + sentry library entries.
- Tests: crashlogging module tests (gone with module), `PocketCastsApplicationTest` and any test referencing `CrashLogging` (grep).
- `modules/services/preferences/`: `sendCrashReports`/`linkCrashReportsToUser` settings STAY for now (Task C4 removes them once nothing reads them).

**Verify:** `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :modules:services:repositories:compileDebugKotlin` + grep `CrashLogging\|crashlogging\|SENTRY\|sentry` clean in src (except C4-owned settings keys).
**Commit:** `delete crashlogging module, Sentry plugin, and all sendReport call sites`

### Task B4 — Firebase removal

**Delete:**
- `modules/services/utils/src/main/java/au/com/shiftyjelly/pocketcasts/utils/featureflag/providers/FirebaseRemoteFeatureProvider.kt` + its test `.../providers/FirebaseRemoteFeatureProviderTest.kt`.
- All 8 `google-services.json` files: `app/src/{debug,debugProd}/`, `wear/src/{debug,debugProd}/`, `automotive/src/{debug,debugProd}/`, `tv/src/{debug,debugProd}/`.

**Edit:**
- `google-services` plugin: remove from `app/`, `automotive/`, `wear/`, `tv/` `build.gradle.kts` (+ root if applied there).
- `modules/features/shared/src/main/java/au/com/shiftyjelly/pocketcasts/shared/AppLifecycleObserver.kt`: `setupFeatureFlags()` release branch → `listOf(defaultReleaseFeatureProvider)` only (drop `firebaseRemoteFeatureProvider` + import + injected param). Fix `AppLifecycleObserverTest.kt` accordingly.
- `automotive/src/main/java/au/com/shiftyjelly/pocketcasts/AutomotiveApplication.kt` (~lines 164–174) and `tv/src/main/java/au/com/shiftyjelly/pocketcasts/TvApplication.kt` (~line 118): same release-branch change.
- `FingerprintDecodePolicy` (grep for the file in `modules/services/repositories/`): replace its FirebaseRemoteConfig read with a static default (read the code first; keep behavior identical to the Firebase-default path).
- Verify `FirebaseApp.initializeApp` is gone (B3 removed it with setupCrashLogging — grep to confirm).
- `gradle/libs.versions.toml`: firebase BOM/analytics/config entries + any `com.google.firebase` dependency lines in module build files.
- ProGuard: firebase/sentry keep rules.
- `.github/workflows/release.yml`: remove the `google-services-dummy.json` copy step (~line 76) and related comments (~line 57); keep signing-material steps that are still needed.

**Verify:** `./gradlew :app:compileDebugKotlin :automotive:compileDebugKotlin :tv:compileDebugKotlin :wear:compileDebugKotlin :modules:services:utils:compileDebugKotlin` + `grep -rin "firebase" --include="*.kt" --include="*.kts" --include="*.toml" --include="*.yml" . | grep -v /build/` returns nothing (or only unrelated matches — report each).
**Commit:** `remove Firebase: google-services plugin, remote config provider, fingerprint policy default`

### Task B5 — privacy settings screen removal

**Delete:**
- `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/privacy/` (whole dir: `PrivacyFragment.kt`, `PrivacyViewModel.kt`, `UserAnalyticsSettings.kt` + any tests).

**Edit:**
- `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/SettingsFragmentPage.kt`: remove the privacy entry point.
- Settings navigation graph: `grep -rn "privacy\|PrivacyFragment" modules/features/settings/src/main/res/` → remove the nav destination/argument references.
- Layout/menu XML referencing the privacy screen: remove.
- Localization strings: LEAVE (GlotPress-managed; D1 handles lint if it errors).

**Verify:** `./gradlew :modules:features:settings:compileDebugKotlin :modules:features:settings:testDebugUnitTest`
**Commit:** `delete privacy settings screen and entry point`

## Phase C — telemetry stacks, settings, database

### Task C1 — listening-stats + download-stats stack

**Delete:**
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/stats/` (`PlaybackStatsCollector`, `PlaybackStatsSyncWorker` — grep the dir for the full list).
- `modules/services/model/src/main/java/au/com/shiftyjelly/pocketcasts/models/entity/PlaybackStatsEvent.kt` + its DAO (grep `PlaybackStatsEvent` for DAO/Room references).
- `modules/features/shared/src/main/java/au/com/shiftyjelly/pocketcasts/shared/DownloadStatisticsReporter.kt` + `modules/features/shared/src/test/java/au/com/shiftyjelly/pocketcasts/shared/DownloadStatisticsReporterTest.kt`.

**Edit:**
- Remove `PlaybackStatsCollector` injections from `SimplePlayer`, `CastPlayer`, `PlayerFactoryImpl` (grep `PlaybackStatsCollector` repo-wide).
- Remove `PlaybackStatsSyncWorker` scheduling (`scheduleOneTimeWork`/`schedulePeriodicWork`) from `PocketCastsApplication`, `AutomotiveApplication`, `PocketCastsWearApplication` (grep `PlaybackStatsSyncWorker` repo-wide).
- `modules/services/preferences/src/main/java/au/com/shiftyjelly/pocketcasts/preferences/SettingsImpl.kt`: remove `collectListeningStats` (~line 208) + its `Settings` interface declaration + any tests.
- `modules/services/servers/src/main/java/au/com/shiftyjelly/pocketcasts/servers/sync/SyncSettingsTask.kt`: remove `listeningTimeStats` handling (~lines 36, 63) and the corresponding sync-settings model field (grep `listeningTimeStats` repo-wide).
- `PocketCastsApplication`: remove `downloadStatisticsReporter.setup()` + the injected field (last consumer gone).
- Tests referencing any of the above (grep).

**Verify:** `./gradlew :modules:services:repositories:compileDebugKotlin :modules:services:model:compileDebugKotlin :modules:services:preferences:compileDebugKotlin :modules:services:servers:compileDebugKotlin :modules:features:shared:compileDebugKotlin :app:compileDebugKotlin :automotive:compileDebugKotlin :wear:compileDebugKotlin` + unit tests for touched modules.
**Commit:** `remove listening-stats and download-stats telemetry stack`

### Task C2 — bump stats

**Delete:**
- `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/bumpstats/` (incl. `BumpStatsTask.kt`) + `modules/services/repositories/src/test/java/au/com/shiftyjelly/pocketcasts/repositories/bumpstats/BumpStatsTaskTest.kt`.
- `modules/services/servers/src/main/java/au/com/shiftyjelly/pocketcasts/servers/bumpstats/` (grep for exact path).
- `modules/services/servers/src/main/java/au/com/shiftyjelly/pocketcasts/servers/analytics/` (grep — recon flagged `servers/analytics/` as bump-stats-adjacent; verify contents are bump-stats only before deleting; if it holds shared sync code, report instead).
- `modules/services/model/src/main/java/au/com/shiftyjelly/pocketcasts/models/entity/AnonymousBumpStat.kt` + its DAO (grep `AnonymousBumpStat`).

**Edit:**
- `app/src/main/java/au/com/shiftyjelly/pocketcasts/ui/MainActivity.kt`: remove the `BumpStatsTask` call + injection.
- Any remaining `AnonymousBumpStatsTracker` references (class itself was in the analytics module, deleted in B2 — grep to confirm nothing references it).

**Verify:** `./gradlew :modules:services:repositories:compileDebugKotlin :modules:services:servers:compileDebugKotlin :modules:services:model:compileDebugKotlin :app:compileDebugKotlin` + unit tests for touched modules.
**Commit:** `remove bump stats task, servers, and entity`

### Task C3 — database migration: drop telemetry tables

**Edit:**
- `modules/services/model/src/main/java/au/com/shiftyjelly/pocketcasts/models/db/AppDatabase.kt`:
  - `version = 140` → `version = 141` (~line 124).
  - Add `val MIGRATION_140_141 = addMigration(140, 141) { database -> ... }` following the exact style of `MIGRATION_139_140` (~line 1541): drop tables `playback_stats` and `anonymous_bump_stats` (confirm real table names from the 140.json schema at `modules/services/model/schemas/au.com.shiftyjelly.pocketcasts.models.db.AppDatabase/140.json`).
  - Register it in the migrations array (~after line 1973).
- Schema export: compiling the model module with `exportSchema = true` must regenerate `141.json` — verify it appears and matches the post-migration schema.
- Migration test: follow the existing migration-test convention (grep for tests of `MIGRATION_139_140` or `MigrationTest` in `modules/services/model/src/test/` or `app/src/androidTest/`); if a convention exists, add a 140→141 test; if none exists, add a minimal Room migration test asserting both tables are gone and the DB opens at version 141.

**Verify:** `./gradlew :modules:services:model:compileDebugKotlin :modules:services:model:testDebugUnitTest` + confirm `141.json` exists in the schemas dir.
**Commit:** `database: migrate 140->141, drop playback_stats and anonymous_bump_stats`

### Task C4 — dead analytics/crash settings

**Edit:**
- `modules/services/preferences/src/main/java/au/com/shiftyjelly/pocketcasts/preferences/SettingsImpl.kt`: remove `collectAnalytics` (~line 1436), `sendCrashReports` (~line 1442), `linkCrashReportsToUser` (~line 1448), and their entries in `preservedKeys` (~line 598); remove the matching `Settings` interface declarations.
- `modules/services/servers/src/main/java/au/com/shiftyjelly/pocketcasts/servers/sync/SyncSettingsTask.kt`: remove any sync handling for the removed keys (grep `collectAnalytics\|sendCrashReports\|linkCrashReportsToUser` repo-wide).
- Tests referencing these settings (grep).
- Depends on B3 (crash settings readers gone), B5 (PrivacyViewModel gone), C1 (collectListeningStats gone).

**Verify:** `./gradlew :modules:services:preferences:compileDebugKotlin :modules:services:preferences:testDebugUnitTest :modules:services:servers:compileDebugKotlin :app:compileDebugKotlin`
**Commit:** `remove dead analytics/crash-report settings and sync keys`

## Phase D — verification

### Task D1 — leftover sweep + quality gates

**Sweep (fix every hit, or report why it must stay):**
```
grep -rn "EventHorizon\|eventHorizon\|AnalyticsTracker\|AnalyticsController\|EventSink\|TestEventSink\|Trackable\|crashlogging\|CrashLogging\|sentry\|SENTRY\|firebase\|Firebase\|google-services\|com\.automic\|au\.com\.shiftyjelly\.pocketcasts\.analytics" \
  --include="*.kt" --include="*.kts" --include="*.xml" --include="*.toml" --include="*.pro" --include="*.yml" . | grep -v /build/
```
Also: `grep -rn "analytics\|crashlogging" settings.gradle.kts` empty; no `include` of deleted modules.

**Gates:**
- `./gradlew spotlessCheck`
- `./gradlew aggregatedLintRelease` — fix new errors. If `UnusedResources` errors on privacy/settings strings left in localization, delete those specific strings (report the list).
- `./gradlew buildHealth` — the dependency graph changed (modules deleted); update the approved-dependencies file exactly as the plugin instructs, re-run until clean.

**Commit:** `sweep leftovers; pass spotless, lint, buildHealth`

### Task D2 — full build + test + APK smoke check

- `./gradlew testDebugUnitTest` (all modules; if a pre-existing unrelated failure appears, verify it fails on the base commit too, then report — do not fix unrelated tests).
- `./gradlew :app:assemblePrototype` (minified pre-release; exercises ProGuard rules) — or `assembleRelease` if prototype needs secrets unavailable here (report which).
- APK symbol smoke check (best effort, needs build-tools): `unzip -o <apk> -d /tmp/apk-check && strings /tmp/apk-check/classes*.dex | grep -i "tracks\|sentry\|firebase\|eventhorizon"` → expect no meaningful hits (report what you find).
- Final report to the user: tasks completed, commits, verification evidence, anything parked.

**Commit:** none expected (verification only) — unless D1/D2 fixes were needed, then commit those.

## Execution notes (controller)

- Work in an isolated worktree (`using-git-worktrees` skill) branched off `main`; never on main.
- Track progress in the SDD ledger (`subagent-driven-development` skill): one line per task
  with base..head commits.
- Dispatch implementer subagents SEQUENTIALLY (no parallel implementers — tasks touch
  overlapping files). A2–A12 are the same shape; the controller may batch them per the
  skill's batching reference, but never batch tasks with different file ownership.
- Per task: task-brief file → implementer → review package → task reviewer → fix loop if
  needed → ledger line.
- Order is load-bearing: A1…A12 → A13 → B1 → B5 → B2 → B3 → B4 → C1 → C2 → C3 → C4 → D1 → D2.
  (B5 before B2: PrivacyViewModel imports analytics. A13 before B2: SourceView must be moved
  out before the module is deleted.)
- Task 0 result (the working `sudo -n docker exec pc-build ./gradlew ...` invocation, or
  "toolchain unavailable") goes in the ledger and every dispatch prompt.
- Never run `./gradlew` on the host — no host JDK exists and the user forbade installing
  one. Compilation is Docker-only (`pc-build` container, `--user 1000:1000`).
