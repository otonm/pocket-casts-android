# Update mechanism (fork releases + upstream notification) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Revive the fork's self-update stack (check GitHub Releases → download signed APK → system installer) and add an upstream-release notification, plus a tag-triggered release CI that publishes signed APKs.

**Architecture:** Cherry-pick the 15 feature commits of the deleted `feature/self-update` branch (in original order, skipping the release-CI commit `e650d6265c` whose `google-services-dummy.json` must not be resurrected) onto a branch off `main`, resolving the 7 overlap files by keeping the privacy removals and re-adding self-update wiring around them. Then add the only genuinely new code: an `UpstreamUpdateChecker` + notification method + launch hook, and write a fresh adapted `release.yml`.

**Tech Stack:** Kotlin, Hilt, Retrofit/Moshi/OkHttp, coroutines, Jetpack Compose (revived settings screen), GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-22-update-mechanism-design.md`

## Global Constraints

- ALL builds/gates via the Docker container, never on the host:
  `sudo -n docker exec -w /w pc-build ./gradlew <args> -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
- Never resurrect privacy artifacts: no analytics/crashlogging/Firebase/Sentry/ExPlat/google-services in any revived file, workflow, or comment. The residue sweep (Task 9) must stay at zero real hits.
- Strings: English only, in `modules/services/localization/src/main/res/values/strings.xml`.
- Kotlin style: 120-char lines, `spotlessCheck` must pass, TODO never FIXME.
- Never push to `upstream` (Automattic); only `origin`.
- applicationId stays `com.otonm.pocketcasts` (debug `.debug` suffix) — do not touch.
- Work on a branch off `main`: `feature/update-mechanism`.

## Review Focus

- App launch with no network / GitHub 404 / rate limit: both checks must never crash the app or the launch hook (they never throw; cancellations rethrown). Pinned by `UpstreamUpdateCheckerTest` error cases + existing `UpdateCheckerTest`.
- Upstream ships rc tags as GitHub *pre-releases* (`/releases/latest` hides them): the upstream check must use the pre-release-inclusive endpoint, else the fork (tracking `8.27-rc-3`) never sees `8.27-rc-4`. Pinned by the new endpoint test.
- Fork ahead of upstream (or upstream release unpublished): must NOT notify. Pinned by the "installed newer → null" test.
- Notification spam: an ignored update must not re-notify every launch (dedupe key per version). Notifier needs Android `Context` — not unit-testable; verified by code review in Task 9.
- Release CI must never publish a tag whose version doesn't match `version.properties` (guard step) and must not reference google-services anywhere (residue sweep covers `*.yml`).

---

### Task 1: Revive the selfupdate module

Cherry-pick the module commits. They only add `modules/services/selfupdate/` plus one line in `settings.gradle.kts`; the single conflict is resolved per the rule below.

**Files:**
- Create: `modules/services/selfupdate/**` (11 source files, 6 test files, drawable, build.gradle.kts — all from the cherry-picks)
- Modify: `settings.gradle.kts` (conflict expected)

**Interfaces:**
- Produces: `VersionComparator.isNewer(releaseVersion: String, installedVersion: String): Boolean`, `UpdateChecker(api, owner, repo, installedVersion).check(): UpdateState`, `GitHubReleasesApi.latestRelease(owner, repo): ReleaseResponse`, `UpdateState`/`UpdateInfo`, `ApkDownloader`, `ChecksumVerifier`, `ApkInstaller`, `SelfUpdateManager`, `SelfUpdatePreferences`, `UpdateCheckInterval`, `UpdateNotifier` (added in Task 3), Hilt bindings from `GitHubModule` (`GitHubReleasesApi`, `UpdateChecker` singleton, `@SelfUpdateOkHttp OkHttpClient`).

- [ ] **Step 1: Create the feature branch**

```bash
git checkout -b feature/update-mechanism main
```

- [ ] **Step 2: Cherry-pick the five module commits in order**

```bash
git cherry-pick aa4a7eb865 4a09b9f3b7 c4c8a1d6a9 fe6f674347 a68f7e3536
```

Expected conflict in `settings.gradle.kts` (the old commit adds `include(":modules:services:selfupdate")` next to the analytics/crashlogging includes that privacy removed).

**Conflict rule for `settings.gradle.kts`:** keep the fork's removals (no `analytics`, `analytics:testing`, `crashlogging` includes — they must NOT come back) and add `include(":modules:services:selfupdate")` in alphabetical position (after `repositories`, before `sharing`). Then `git add settings.gradle.kts && git cherry-pick --continue`. Any other conflict: keep both sides' intent (fork removals + self-update addition); nothing else in these five commits touches shared files.

- [ ] **Step 3: Run the module unit tests (Docker)**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :modules:services:selfupdate:testDebugUnitTest -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: BUILD SUCCESSFUL (all module unit tests: VersionComparator, UpdateChecker, ApkDownloader, ApkInstaller, ChecksumVerifier, UpdateCheckInterval).

- [ ] **Step 4: Commit state is already recorded by the cherry-picks** — no extra commit. Verify `git log --oneline -5` shows the five cherry-picked subjects.

---

### Task 2: App wiring

**Files:**
- Modify: `app/build.gradle.kts` (conflict), `app/src/main/AndroidManifest.xml` (conflict), `app/src/main/java/au/com/shiftyjelly/pocketcasts/PocketCastsApplication.kt` (conflict)

**Interfaces:**
- Consumes: everything Task 1 produces.
- Produces: `selfUpdateManager` injected in `PocketCastsApplication`; launch hook `applicationScope.launch { selfUpdateManager.checkIfStale() }`; `REQUEST_INSTALL_PACKAGES` permission; `:modules:services:selfupdate` app dependency.

- [ ] **Step 1: Cherry-pick the wiring commit**

```bash
git cherry-pick 4c07fb7839
```

Expected conflicts (all three files were also edited by the privacy branch).

**Conflict rules:**
- `app/build.gradle.kts`: keep the privacy removals (no google-services plugin/config lines) and add `implementation(projects.modules.services.selfupdate)` in alphabetical position (after `servers`, before `sharing`).
- `app/src/main/AndroidManifest.xml`: keep the privacy removals and add `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>` right after the `INTERNET` permission.
- `PocketCastsApplication.kt`: keep all privacy removals (no analytics/crash init). Add the `SelfUpdateManager` import, the `@Inject lateinit var selfUpdateManager: SelfUpdateManager` field, and the launch hook — place the hook where the old commit put it (just before the `runBlocking {` block in `onCreate`'s post-init sequence), with the comment `// Silent, throttled (once/day) check for a newer release on GitHub.`

- [ ] **Step 2: Compile check (Docker)**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :app:compileDebugKotlin -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: BUILD SUCCESSFUL (validates the aggregated Hilt graph).

---

### Task 3: About-page update row + update notification + lint fixes

**Files:**
- Modify: `modules/features/settings/build.gradle.kts` (conflict), `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/about/AboutFragment.kt` (conflict), `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/SettingsFragmentPage.kt` (conflict), `modules/services/localization/src/main/res/values/strings.xml`, `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/about/CheckForUpdates.kt` (new), `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpdateNotifier.kt` (new), `modules/services/selfupdate/src/main/res/drawable/ic_update_available.xml` (new)

**Interfaces:**
- Consumes: `SelfUpdateManager.check()`, `UpdateState.Available(update: UpdateInfo)`, `SelfUpdatePreferences.isNotifyEnabled()`.
- Produces: `UpdateNotifier.showUpdateAvailable(info: UpdateInfo)` (channel `"selfUpdate"`, dedupe key `notified_version`, tap = launch intent); About page "Check for updates" row + download/install dialogs.

- [ ] **Step 1: Cherry-pick the three commits in order**

```bash
git cherry-pick 2a4df929aa d9dc8a98ef a2e121cb96
```

**Conflict rules (same principle everywhere):** keep the privacy removals, re-add the self-update wiring around them.
- `modules/features/settings/build.gradle.kts`: add `implementation(projects.modules.services.selfupdate)` (alphabetical), keep analytics removals.
- `AboutFragment.kt` / `SettingsFragmentPage.kt`: keep whatever the privacy branch removed; re-add the "Check for updates" row and any route wiring the commits introduce.
- `strings.xml`: both commits add entries in the same region — keep all of them (`settings_about_check_for_updates`, `settings_about_checking_for_updates`, `settings_about_update_available`, `settings_about_update_available_message`, `settings_about_downloading`, `settings_about_up_to_date`, `settings_about_update_error`, `settings_about_download_failed`, `settings_about_install`, `update_notification_message`).
- `a2e121cb96` (lint fixes) should apply clean once the files above exist.

- [ ] **Step 2: Compile + tests + format (Docker)**

```bash
sudo -n docker exec -w /w pc-build ./gradlew :app:compileDebugKotlin :modules:services:selfupdate:testDebugUnitTest spotlessCheck -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
```

Expected: BUILD SUCCESSFUL.

---

### Task 4: Update settings screen (interval, notify toggle, manual check)

**Files:**
- Create/Modify: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/{UpdateSettingsFragment,UpdateSettingsPage,UpdateSettingsViewModel,CheckForUpdates}.kt`, `modules/features/settings/src/main/res/drawable/settings_update.xml`, `SettingsFragmentPage.kt`, `strings.xml`

**Interfaces:**
- Consumes: `SelfUpdatePreferences.getInterval()/setInterval()/isNotifyEnabled()/setNotifyEnabled()`, `UpdateCheckInterval`, `SelfUpdateManager.check()/download()/install()`.
- Produces: the Update settings screen (Compose) reachable from About; `UpdateSettingsViewModel.state: StateFlow<State>` with interval/notify controls.

- [ ] **Step 1: Cherry-pick the three commits in order**

```bash
git cherry-pick f82812a4bd 69f8a3ec0e a905a94fc0
```

Conflicts, if any, follow the same rule (keep privacy removals; these commits mostly add new files).

- [ ] **Step 2: Compile + tests (Docker)**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :app:compileDebugKotlin :modules:services:selfupdate:testDebugUnitTest -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: BUILD SUCCESSFUL.

---

### Task 5: The three post-review fixes

**Files:**
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/{VersionComparator,UpdateChecker}.kt`, their tests, `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/UpdateSettingsFragment.kt`, `strings.xml`

- [ ] **Step 1: Cherry-pick the fix commits in order**

```bash
git cherry-pick a3ef2d91aa 5a5032ef2e af1effb1a2
```

These patch files created in Tasks 1–4; they should apply clean. If `strings.xml` conflicts, keep both sides.

- [ ] **Step 2: Run module tests (Docker)**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :modules:services:selfupdate:testDebugUnitTest -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: BUILD SUCCESSFUL (now includes the rc-compare and cancellation tests).

---

### Task 6: Upstream-release checker + notification (new code)

The fork tracks upstream rc tags (`8.27-rc-3`), which upstream publishes as GitHub **pre-releases** — `/releases/latest` hides them, so the check uses the pre-release-inclusive endpoint. Comparison is "differs from the version the fork reached", guarded so a fork-ahead state never notifies (`VersionComparator`'s leading-integer rule treats `8.27-rc-3` and `8.27-rc-4` as equal, so plain `isNewer` would miss rc bumps).

**Files:**
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/github/GitHubReleasesApi.kt` (new endpoint)
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/github/GitHubModule.kt` (new provider)
- Modify: `modules/services/selfupdate/build.gradle.kts` (new BuildConfig fields)
- Create: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpstreamUpdateChecker.kt`
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpdateNotifier.kt` (new method)
- Modify: `app/src/main/java/au/com/shiftyjelly/pocketcasts/PocketCastsApplication.kt` (hook)
- Modify: `modules/services/localization/src/main/res/values/strings.xml` (two strings)
- Create: `modules/services/selfupdate/src/test/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpstreamUpdateCheckerTest.kt`

**Interfaces:**
- Consumes: `GitHubReleasesApi`, `VersionComparator.isNewer`, `UpdateNotifier`'s channel/dedupe/permission pattern, `SelfUpdatePreferences.isNotifyEnabled()`, `BuildConfig.VERSION_NAME` (selfupdate module).
- Produces: `UpstreamUpdateChecker(api, owner, repo, installedVersion).check(): String?` — the upstream tag (leading `v`/`V` stripped) when the fork should be notified, else `null`; `GitHubModule.upstreamUpdateChecker()` Hilt provider; `UpdateNotifier.showUpstreamUpdateAvailable(version: String)`.

- [ ] **Step 1: Write the failing test** `UpstreamUpdateCheckerTest.kt` (MockWebServer style, mirroring `UpdateCheckerTest`)

Test names and assertions (installed version `"8.27-rc-3"` unless stated):
- `differing prerelease tag is reported` — server returns `[{"tag_name":"8.27-rc-4","assets":[]}]` → `check()` returns `"8.27-rc-4"`.
- `same tag as installed returns null` — `[{"tag_name":"8.27-rc-3"}]` → `null`.
- `leading v is stripped` — `[{"tag_name":"v8.27-rc-4"}]` → `"8.27-rc-4"`.
- `fork ahead of upstream returns null` — `[{"tag_name":"8.27-rc-4"}]` with installed `"8.28-rc-1"` → `null` (installed is strictly newer per VersionComparator).
- `empty release list returns null` — `[]` → `null`.
- `404 returns null`, `malformed body returns null` (same pattern as UpdateCheckerTest).
- `cancellation propagates instead of becoming null` (same pattern as UpdateCheckerTest).
- `only the newest release is considered` — two entries, first `"8.27-rc-4"`, second `"8.26.4"` → `"8.27-rc-4"`.

- [ ] **Step 2: Run test to verify it fails**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :modules:services:selfupdate:testDebugUnitTest --tests "*UpstreamUpdateCheckerTest*" -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: COMPILATION failure — `UpstreamUpdateChecker` and the new endpoint do not exist.

- [ ] **Step 3: Add the endpoint + BuildConfig fields**

In `GitHubReleasesApi.kt`:

```kotlin
@GET("repos/{owner}/{repo}/releases?per_page=1")
suspend fun latestReleasesIncludingPrereleases(
    @Path("owner") owner: String,
    @Path("repo") repo: String,
): List<ReleaseResponse>
```

In `modules/services/selfupdate/build.gradle.kts` `defaultConfig`, next to the existing fields:

```kotlin
buildConfigField("String", "UPSTREAM_UPDATE_OWNER", "\"Automattic\"")
buildConfigField("String", "UPSTREAM_UPDATE_REPO", "\"pocket-casts-android\"")
```

- [ ] **Step 4: Implement `UpstreamUpdateChecker`**

```kotlin
class UpstreamUpdateChecker(
    private val api: GitHubReleasesApi,
    private val owner: String,
    private val repo: String,
    private val installedVersion: String,
) {

    /**
     * Returns the upstream release tag (leading v stripped) when it differs from
     * [installedVersion] and the fork is not ahead of it, else null. Never throws;
     * cancellation is rethrown.
     *
     * "Differs", not "newer": upstream ships rc tags as pre-releases
     * (8.27-rc-4), which VersionComparator's leading-integer rule treats as equal
     * to 8.27-rc-3, and the fork mirrors the upstream version it reached in
     * version.properties — so any difference means upstream has moved on.
     */
    suspend fun check(): String? {
        return try {
            val tagName = api.latestReleasesIncludingPrereleases(owner, repo).firstOrNull()?.tagName
                ?: return null
            val version = tagName.removePrefix("v").removePrefix("V")
            if (version == installedVersion || VersionComparator.isNewer(installedVersion, version)) {
                null
            } else {
                version
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            null
        }
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `sudo -n docker exec -w /w pc-build ./gradlew :modules:services:selfupdate:testDebugUnitTest --tests "*UpstreamUpdateCheckerTest*" -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: PASS (9 tests).

- [ ] **Step 6: Hilt provider in `GitHubModule.kt`**

```kotlin
@Provides
@Singleton
fun upstreamUpdateChecker(api: GitHubReleasesApi): UpstreamUpdateChecker = UpstreamUpdateChecker(
    api = api,
    owner = BuildConfig.UPSTREAM_UPDATE_OWNER,
    repo = BuildConfig.UPSTREAM_UPDATE_REPO,
    installedVersion = BuildConfig.VERSION_NAME,
)
```

- [ ] **Step 7: `UpdateNotifier.showUpstreamUpdateAvailable(version: String)`**

Mirror `showUpdateAvailable` exactly, with these differences:
- Dedupe key `KEY_NOTIFIED_UPSTREAM_VERSION = "notified_upstream_version"` (separate from `notified_version` so the two notifications don't stomp each other).
- `NOTIFICATION_ID = 87654322`; same `CHANNEL_ID` ("selfUpdate") and launch-intent PendingIntent pattern.
- Title `LR.string.settings_upstream_update_available`, text `context.getString(LR.string.update_upstream_notification_message, version)`.
- Same `preferences.isNotifyEnabled()` and `POST_NOTIFICATIONS` gates.

- [ ] **Step 8: Strings (English only, next to the existing update strings)**

```xml
<string name="settings_upstream_update_available">Upstream update available</string>
<string name="update_upstream_notification_message">Automattic released %1$s — sync the fork (docs/upstream-sync.md).</string>
```

- [ ] **Step 9: Launch hook in `PocketCastsApplication.kt`**

Add `@Inject lateinit var upstreamUpdateChecker: UpstreamUpdateChecker` next to the existing self-update injections, and extend the launch block from Task 2:

```kotlin
applicationScope.launch {
    val state = selfUpdateManager.checkIfStale()
    if (state is UpdateState.Available) {
        updateNotifier.showUpdateAvailable(state.update)
    }
    upstreamUpdateChecker.check()?.let { updateNotifier.showUpstreamUpdateAvailable(it) }
}
```

- [ ] **Step 10: Compile + module tests + spotless (Docker)**

```bash
sudo -n docker exec -w /w pc-build ./gradlew :app:compileDebugKotlin :modules:services:selfupdate:testDebugUnitTest spotlessCheck -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
```

Expected: BUILD SUCCESSFUL.

- [ ] **Step 11: Commit**

```bash
git add -A
git commit -m "feat(selfupdate): notify when upstream publishes a release the fork hasn't reached"
```

---

### Task 7: Release workflow (fresh, adapted)

Written fresh (not cherry-picked from `e650d6265c`) so the dropped `google-services-dummy.json` step and its comments never enter the tree — the residue sweep covers `*.yml`.

**Files:**
- Create: `.github/workflows/release.yml`

- [ ] **Step 1: Write `.github/workflows/release.yml`**

Base it on the version at `git show 4d6adb27b9:.github/workflows/release.yml`, with exactly these changes:
- Keep: `on: push tags "v*" + workflow_dispatch`; `permissions: contents: write`; `env: APK_PATH`; JDK 21 (temurin); `gradle/actions/setup-gradle@v4`; SDK install (`platforms;android-37.0`, `build-tools;37.0.0` — matches `compileSdkVersion 37`); the tag-matches-`version.properties` guard; the build step (`CI: "false"`, the `org.gradle.jvmargs` sed, `./gradlew :app:assembleRelease --no-daemon --no-configuration-cache -Pkotlin.compiler.execution.strategy=in-process --stacktrace`); the publish step (sha256 file + `gh release create` with the two event-name branches).
- In "Place build secrets": keep the keystore decode to `$HOME/.a8c-secrets/$(cat .a8c-secrets/repo-id)/upload.jks` + `secrets.properties` (the root build still signs release from there — `dependencies.gradle.kts` reads `a8cSecretsDir/upload.jks`), keep the `developer.properties` workaround. **Delete** the `cp .github/google-services-dummy.json ...` line and every comment mentioning google-services / `applyReleaseGoogleServicesJson` / the dummy json (rewrite the step comment to say only: signing material for the root build's release signing).
- Header comment: describe the fork release flow (tag `v<version.properties>` → CI publishes signed APK + `.sha256` → installed apps' self-update check finds it) and list the four `SELFUPDATE_*` secrets. No mention of upstream-follow or cron.

- [ ] **Step 2: Verify no forbidden references**

Run: `grep -niE "google-services|firebase|sentry|analytics" .github/workflows/release.yml`
Expected: no output.

- [ ] **Step 3: Commit**

```bash
git add .github/workflows/release.yml
git commit -m "ci: publish signed release APKs to GitHub Releases on tag push"
```

---

### Task 8: Runbook update

**Files:**
- Modify: `docs/upstream-sync.md`

- [ ] **Step 1: Add a "Publishing a fork release" section** (after the merge procedure)

Content: after merging upstream per this runbook and `version.properties` carries the new version → commit the version bump → `git tag vX.Y.Z` matching `version.properties` → push the tag → `release.yml` publishes the signed APK + `.sha256` as a GitHub Release → installed fork apps pick it up via their self-update check. Note: the app also notifies when Automattic publishes a release the fork hasn't reached (pre-release-inclusive check against `BuildConfig.VERSION_NAME`); syncing the fork updates `version.properties` to the reached tag, which silences it.

- [ ] **Step 2: Add one row to the standing-divergences table**

| Divergence | Where |
|---|---|
| fork-only self-update + upstream notification (module, settings screen, release CI) | `modules/services/selfupdate`, `modules/features/settings/.../update`, `.github/workflows/release.yml` — upstream has no equivalent; keep |

- [ ] **Step 3: Commit**

```bash
git add docs/upstream-sync.md
git commit -m "docs: fork release publishing flow + upstream notification in runbook"
```

---

### Task 9: Full gates, residue sweep, push

- [ ] **Step 1: Residue sweep (Docker not needed; host grep per `docs/upstream-sync.md` §3)**

```bash
grep -rn "EventHorizon\|eventHorizon\|AnalyticsTracker\|AnalyticsController\|EventSink\|TestEventSink\|Trackable\|crashlogging\|CrashLogging\|sentry\|SENTRY\|firebase\|Firebase\|google-services\|com\.automic\|au\.com\.shiftyjelly\.pocketcasts\.analytics" \
  --include="*.kt" --include="*.kts" --include="*.xml" --include="*.toml" --include="*.pro" --include="*.yml" . | grep -v /build/
grep -rniE "sentry|firebase|eventhorizon|crashlogging" \
  --include="*.kt" --include="*.kts" --include="*.xml" --include="*.toml" --include="*.pro" . | grep -v /build/
grep -n "analytics\|crashlogging" settings.gradle.kts
```

Expected: zero hits beyond the known-benign set (the two `firebase-encoders`/`datatransport` transitive notes apply to APK dex strings, not source; `isEntryHighlighted` contains "sEntry" for the case-insensitive grep). Any real hit → remove before proceeding.

- [ ] **Step 2: Full gates (Docker, one at a time)**

```bash
sudo -n docker exec -w /w pc-build ./gradlew spotlessCheck -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
sudo -n docker exec -w /w pc-build ./gradlew :app:testDebugUnitTest -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
sudo -n docker exec -w /w pc-build ./gradlew :app:assembleDebug -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
```

Expected: all BUILD SUCCESSFUL (unit tests: 0 failures). Before heavy gates, kill stray in-container JVMs: `sudo -n docker exec pc-build sh -c 'ps -eo pid,rss,comm | grep -i java'` (zombies with RSS 0 are harmless).

- [ ] **Step 3: Badging check**

Dump `app/build/outputs/apk/debug/app-debug.apk` badging (aapt/apkanalyzer inside the pc-build container, e.g. under `$ANDROID_HOME/build-tools/*/`) and confirm `package: name='com.otonm.pocketcasts.debug'`.

- [ ] **Step 4: Review pass**

Re-read the diff `git diff main...feature/update-mechanism --stat` and confirm: no `google-services-dummy.json`, no analytics/crash files, the only new non-cherry-picked code is Task 6's files + `release.yml` + docs. Verify `UpdateNotifier.showUpstreamUpdateAvailable` dedupes per version (review-only; not unit-testable without Context).

- [ ] **Step 5: Push and report**

```bash
git push -u origin feature/update-mechanism
```

Never push to `upstream`. Then ask the user whether to fast-forward `main` to the branch or open a PR.