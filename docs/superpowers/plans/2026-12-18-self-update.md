# Self-Update Mechanism (GitHub Releases) — Implementation Plan

**Goal:** Check the fork's GitHub repo for a newer release, notify, and install the new APK via the Android system installer — removing the Play Store dependency for updates.

**Spec:** `docs/superpowers/specs/2026-12-18-self-update-design.md`

**Tech:** Kotlin 2.5, Hilt, Coroutines/Flow, Retrofit + OkHttp + Moshi, Compose (Material3), WorkManager. JDK 21 (build toolchain; project targets Java 17 bytecode but some deps ship Java 21 classes), AGP 9.5.3, Gradle 9.9.4, compileSdk 37, minSdk 24.

## Global Constraints

- Repo `otonm/pocket-casts-android` (public). Owner/repo via BuildConfig, defaults to these.
- Current version `versionName=8.26.4`, `versionCode=9477` (`version.properties`).
- Phone `:app` only. Never touch `automotive` / `wear` / `tv`.
- No silent install → always hand off to system installer (`ACTION_VIEW` + `application/vnd.android.package-archive`).
- Public repo → GitHub API unauthenticated. Never embed a token. Never commit keystore/secrets (repo is PUBLIC).
- New UI = Material3. New code = Kotlin, Coroutines over RxJava, 120-col, must pass `spotlessCheck`.
- English strings only in `modules/services/localization`. Images in `modules/services/images`.
- All builds/verification in Docker (host has no Android SDK/JDK).

## Review Focus (each pinned by a test)

1. Version compare: `8.26.10` > `8.26.5` (numeric, not string); malformed tag → no crash, no false "update".
2. GitHub API failure (403 rate-limit, 404, network) → `UpdateState.Error`, never crash or false update.
3. APK integrity: corrupted/checksum-mismatch download must NOT be offered for install.
4. Install permission denied (`canRequestPackageInstalls()` false) → route to unknown-apps settings, not silent fail.
5. No downgrade: never install older than installed; rely on system installer's versionCode/signature gate.

---

### Task 0: Build environment + baseline (PREREQUISITE)

Biggest risk: 40+ module Gradle project must compile in Docker on 8 GB / 2-core before any feature code is trustworthy.

**Files:** Create `docker/android-build/Dockerfile`, `docker/android-build/verify-baseline.sh`.

- [x] Dockerfile on `eclipse-temurin:21-jdk` (build JDK must be 21 — deps like crashlogging 6.0.9 ship Java 21 classes) + Android SDK (`platform-tools`, `build-tools;37.0.0`, `platforms;android-37.0` — API 37 is published only as minor platforms), accept licenses, set `ANDROID_HOME`/`ANDROID_SDK_ROOT`. Also create gitignored `developer.properties` (`use_remote_build_cache_locally=false`) or settings.gradle.kts NPEs at configuration time.
- [x] `docker build -t pc-android-build docker/android-build` (via `sudo docker`).
- [x] Mount repo, run `./gradlew :app:compileDebugKotlin --no-daemon` in container (background; first run downloads Gradle + deps, 20–60 min).
- [x] If SDK versions unavailable, read exact from `dependencies.gradle.kts` / `gradle/libs.versions.toml` and adjust. Record working image tag.
- [x] Commit Dockerfile + script.

**Verify:** `:app:compileDebugKotlin` succeeds on unmodified code. If not, STOP and reassess before feature code.

---

### Task 1: `selfupdate` module scaffold + VersionComparator (TDD)

**Files:** Create `modules/services/selfupdate/build.gradle.kts` (model on a small existing service module), modify `settings.gradle.kts` (include module), create `VersionComparator.kt` + test.

- [x] Failing tests: `8.26.10` vs `8.26.5`→true; reverse→false; `8.27.0` vs `8.26.99`→true; `v8.26.5` strips v→true; equal→false; `""`→false; `"abc"`→false (no crash).
- [x] Run test task (Docker). Expect FAIL (class missing).
- [x] Implement `object VersionComparator { fun isNewer(releaseVersion, installedVersion): Boolean }` — strip leading `v`, dot-split, numeric element-wise, missing segment = 0, `toIntOrNull` guard, false if invalid or release ≤ installed.
- [x] Re-run. Expect PASS. `spotlessApply` then commit.

---

### Task 2: GitHubReleasesApi + UpdateChecker (TDD, MockWebServer)

**Files:** Create `github/GitHubReleasesApi.kt` (Retrofit), `github/model/{ReleaseResponse,AssetResponse}.kt` (Moshi), `github/GitHubModule.kt` (Hilt, base url `https://api.github.com/`), `UpdateChecker.kt`, `UpdateState.kt`.

- [x] Failing tests (MockWebServer): 200 with tag `v9.0.0` → newer available; 200 tag == installed → up to date; 404/403/500 → `Error`; malformed body → `Error`.
- [x] Run. Expect FAIL.
- [x] Implement Retrofit interface `@GET("repos/{owner}/{repo}/releases/latest")`, Moshi models (`tag_name`, `assets[]`, `assets[].name/digest`), `UpdateChecker` maps response → `UpdateState` (sealed: `UpToDate`, `Available(info)`, `Error`). Wire `UpdateState` to own version-compare via Task 1.
- [x] Re-run. Expect PASS. `spotlessApply` then commit.

---

### Task 3: ApkDownloader + checksum verify (TDD)

**Files:** Create `ApkDownloader.kt`, `ChecksumVerifier.kt`.

- [x] Failing tests: download streams to cache; checksum mismatch → throws/no install; matching → success. (MockWebServer for asset + `.sha256`.)
- [x] Implement: stream chosen `.apk` asset to cache dir (Flow<Progress>); verify SHA-256 vs asset `digest` (sha256:) or sibling `.sha256`; reject on mismatch.
- [x] Re-run. Expect PASS. `spotlessApply` then commit.

---

### Task 4: ApkInstaller + permission flow

**Files:** Create `ApkInstaller.kt`.

- [x] Implement: check `canRequestPackageInstalls()`; if false → `ACTION_MANAGE_UNKNOWN_APP_SOURCES` with package URI, return "needs permission" state. If true → FileProvider `content://` URI for cached APK → `ACTION_VIEW` + MIME `application/vnd.android.package-archive` + `FLAG_GRANT_READ_URI_PERMISSION`.
- [x] Guard: never launch if downloaded version < installed (downgrade guard).
- [x] Unit-test the pure decision logic (permission granted/denied branch, downgrade branch) with a thin Android seam; device-level install is manual.
- [x] `spotlessApply` then commit.

---

### Task 5: SelfUpdateManager facade + Hilt wiring

**Files:** Create `SelfUpdateManager.kt` (facade), Hilt module if needed.

- [x] Orchestrate: `check()` → UpdateChecker; `download()` → ApkDownloader + ChecksumVerifier; `install()` → ApkInstaller. Expose `StateFlow<UpdateState>` + download progress.
- [x] Compile check (Docker). Commit.

---

### Task 6: app integration — manifest, FileProvider, BuildConfig, launch check

**Files:** Modify `app/src/main/AndroidManifest.xml` (+ `REQUEST_INSTALL_PACKAGES`), `app/src/main/java/.../PocketCastsApplication.kt` (launch hook), `app/build.gradle.kts` (+ selfupdate dependency).

- [x] Add `REQUEST_INSTALL_PACKAGES` permission. (No `file_paths.xml` change needed: the existing `<cache-path path="."/>` already covers the APK download dir.)
- [x] Add `modules/services/selfupdate` dependency to `app`.
- [x] Signing: **no gradle change needed** — the root build already signs `release` when `~/.a8c-secrets/<repo-id>/upload.jks` + `secrets.properties` (`signingKeyStorePassword`/`signingKeyAlias`/`signingKeyPassword`) exist. CI (Task 9) decodes the keystore secret into that layout.
- [x] Wire throttled launch check: `SelfUpdateManager.checkIfStale()` (SharedPreferences, 24h) launched from `PocketCastsApplication` via `applicationScope` — no WorkManager needed for a launch-time check. Manual trigger entry point comes with the About page (Task 7).
- [x] Compile check (Docker): `:app:compileDebugKotlin` BUILD SUCCESSFUL (validates the aggregated Hilt graph).

---

### Task 7: About-page UI (settings feature) + strings

**Files:** New `modules/features/settings/.../about/CheckForUpdates.kt` (row + dialogs), `AboutFragment.kt` (inject manager, row under version), `modules/services/localization` (+ English strings), `settings` build.gradle.kts (+ selfupdate dependency), `SelfUpdateManager` (+ `openInstallPermissionSettings()` delegate).

- [x] Add "Check for updates" row under the version text; dialog states: checking / available (Install button) / downloading (progress %) / up-to-date / error (check + download failures).
- [x] House `SimpleDialog`/`ProgressDialog` (Material2 — the settings module has not migrated to M3) calling `SelfUpdateManager`; `NeedsPermission` result opens the install-permission settings screen.
- [x] Add strings: check_for_updates, checking_for_updates, update_available (+message), downloading, up_to_date, update_error, download_failed, install (reusing ok/cancel/update).
- [x] Compile check (Docker): `:modules:features:settings:compileDebugKotlin` BUILD SUCCESSFUL. Commit.

---

### Task 8: Notification

**Files:** New `modules/services/selfupdate/.../UpdateNotifier.kt` (+ module-local notification icon), `PocketCastsApplication.kt` (notify on launch-check result), localization (+1 string).

- [x] `UpdateNotifier` posts "update available" once per version (SharedPreferences dedupe, so an ignored update doesn't nag daily); creates its own channel (house channels hardcode English names too); tap opens the app (no About deeplink — kept simple); respects POST_NOTIFICATIONS.
- [x] Launch hook in `PocketCastsApplication` notifies when the throttled check returns `Available`.
- [x] Module-local vector icon instead of the `images` module dependency (images drags in Compose via an unapplied BOM; a service module shouldn't depend on Compose UI).
- [x] Compile check (`:modules:services:selfupdate` + `:app:compileDebugKotlin`). Commit.

---

### Task 9: CI release pipeline

**Files:** Create `.github/workflows/release.yml` + `.github/google-services-dummy.json`.

- [x] Trigger on tag `v*` (+ `workflow_dispatch`). setup JDK 21 + Android SDK (compileSdk 37). Decode keystore from `SELFUPDATE_KEYSTORE_BASE64` secret. `./gradlew :app:assembleRelease` (signing from env). Compute `sha256`. `gh release create` with `.apk` + `.sha256`. Tag must equal `v<versionName>` (verified on push).
- [x] google-services for release: the fork has no Automattic Firebase project and their release file is encrypted for their key. Decision (user): commit an inert dummy (`.github/google-services-dummy.json`, fabricated project/API key for the release package) and have CI place it at `~/.a8c-secrets/<repo-id>/google-services.json`, where `applyReleaseGoogleServicesJson` reads it. Firebase SDK initialises but analytics/Remote Config traffic goes nowhere; flags use code defaults. No build-file changes needed. (A true "remove the plugin" was rejected: Firebase Analytics + Remote Config are injected non-null app-wide and would crash at startup.)
- [x] Workflow mirrors `verify-baseline.sh`: `CI=false` (scoped to the gradle step so setup-gradle still sees CI), `developer.properties` created, heap capped at 4g, `--no-daemon --no-configuration-cache`, Kotlin in-process.
- [x] Commit.

---

### Task 10: Keystore + secrets

- [x] Generated keystore with `keytool` (in container): RSA 2048 / SHA256withRSA, alias `upload`, validity 10000 days, PKCS12. Placed at `~/.a8c-secrets/<repo-id>/upload.jks` (outside the repo; where gradle expects it, so local release builds sign too) with `secrets.properties` alongside (chmod 600). Verified it loads.
- [x] Added GitHub Secrets via `gh` (authenticated as otonm): `SELFUPDATE_KEYSTORE_BASE64`, `SELFUPDATE_STORE_PASSWORD`, `SELFUPDATE_KEY_ALIAS`, `SELFUPDATE_KEY_PASSWORD`.
- [x] Confirmed no secret committed to repo (working tree clean; repo `.a8c-secrets/` holds only upstream `.age` files + `repo-id`; tracked `upload.jks.age` is encrypted for Automattic's key, `debug.keystore` is the standard public debug key).
- [ ] User safeguards the keystore + passwords (copy `~/.a8c-secrets/<repo-id>/` off-machine; losing it means losing the ability to publish updates under the same signature).

---

### Task 11: Final verification

- [x] `./gradlew :app:assembleRelease` (signed) + `:app:assembleDebug` succeed in Docker. Release signed with fork key, cert verified via apksigner; debug APK at `app/build/outputs/apk/debug/app-debug.apk`.
- [x] `./gradlew spotlessCheck` + `:app:lintRelease` pass (fixed 5 NewApi/LocalContextGetResourceValueCall errors in self-update code, `a2e121cb96`).
- [x] Unit tests pass (`:modules:services:selfupdate:testDebugUnitTest`).
- [ ] Sideload debug APK on device; manual smoke of check/download/install (user).
- [x] Push branch; open PR to `main`.
---

### Follow-up: Update settings screen (done)

Shipped in `docs/superpowers/plans/2026-12-18-update-settings.md`: Update entry in the
main settings list (above Advanced) with check interval (daily/weekly/monthly/never),
notify toggle, and the manual "Check for updates" row moved out of About. The silent
launch check now honors the configured interval; "never" disables it. Defaults stay
daily + notify-on, matching the behavior this plan shipped.
