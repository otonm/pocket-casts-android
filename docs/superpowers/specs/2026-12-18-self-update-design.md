# Self-Update Mechanism (GitHub Releases) — Design

Date: 2026-12-18
Repo: `otonm/pocket-casts-android` (public fork of `Automattic/pocket-casts-android` @ 8.26.4)
Status: **DRAFT — awaiting approval**

## Intent & why

This is a personal fork distributed outside Google Play. We want the app to check
**our** GitHub repo for a newer release, notify the user, and let them install the
new APK directly — so updates no longer depend on the Play Store's update channel.

## Goals

- Check GitHub Releases (`/releases/latest`) for a version newer than the installed one.
- Notify the user (system notification) and surface it in-app.
- Download the new APK and hand it to the **Android system installer**.
- A "Check for updates" entry point in **Settings → About**.
- A CI pipeline that builds a **signed** release APK and publishes it as a GitHub Release.

## Non-goals

- **Silent / zero-tap install.** Impossible on a non-rooted phone (see Constraints).
- **Removing Google Play Billing / Play Services.** Plus subscriptions still use them.
  Only the *update channel* moves off Play. Stripping billing would break purchases.
- Updating the `automotive` / `wear` / `tv` variants. **Phone `:app` only** for now.
- Any licensing / IAP changes.

## Constraints (the hard realities)

1. **Android will not silently install an APK.** A normal app can only *trigger* the
   system installer; the user must tap **Install**, and grant "Install unknown apps"
   (`REQUEST_INSTALL_PACKAGES`) once. This is an OS security boundary, not a code limit.
   So "update directly" = download + open installer + one user tap. (Silent install
   would require root, a preinstalled system app, or MDM/device-owner — none apply here.)
2. **Signature mismatch.** The fork is signed with *our* key. A device that has the
   Play Store version cannot update over it (Android blocks it); the user must uninstall
   the Play version first. Fresh installs of the fork are unaffected.
3. **Public repo → no token.** The app queries the GitHub API unauthenticated
   (60 req/hr per IP). Fine for a per-launch check. We do **not** embed a token.
4. **Toolchain:** JDK 21, AGP 9.5.3, Gradle 9.9.4, compileSdk 37, minSdk 24, Kotlin 2.5.
5. **License:** MPL 2.0. Modified files stay MPL; source is available via this repo.

## Approaches considered

- **A. GitHub Releases "latest" + tag version-compare — CHOSEN.** Zero extra infra;
  uses the release we already publish. App compares the release version to
  `BuildConfig.VERSION_NAME`. Checksum published alongside the APK for integrity.
- **B. Custom `update.json` manifest (branch/CDN).** More control (versionCode, staged
  rollouts, forced-update flags) but a second source of truth to maintain. Heavier.
  Rejected for v1; easy to add later if we need staged rollouts.
- **C. Generic "Obtainium-style" multi-source updater.** Overkill for one repo. Rejected.

## Design (Approach A)

### Module layout (respects AGENTS.md "features → services, never feature → feature")

- **New service module `modules/services/selfupdate`** (no UI, or minimal compose):
  - `GitHubReleasesApi` — Retrofit/OkHttp + Moshi client for
    `https://api.github.com/repos/{owner}/{repo}/releases/latest`.
  - `UpdateChecker` — parses the release tag → version, compares to installed version.
  - `ApkDownloader` — streams the chosen `.apk` asset to cache, with progress (Flow).
  - `ApkInstaller` — permission check, FileProvider URI, `ACTION_VIEW` install intent.
  - `UpdateNotifier` — posts the "update available" notification (reuses notification infra).
  - `SelfUpdateManager` — Hilt-exposed facade orchestrating the above.
- **`modules/features/settings`** (About page): adds a "Check for updates" `RowTextButton`
  + an update dialog (available / up-to-date / downloading / error). Calls `SelfUpdateManager`.
- **`app`**: manifest permission + FileProvider path + Hilt wiring + BuildConfig repo fields.

### Version comparison

- Release `tag_name` (e.g. `v8.26.5`) → strip `v` → segment-wise numeric compare
  (major.minor.patch…) against `BuildConfig.VERSION_NAME`. Not a string compare
  (`8.26.10` > `8.26.5`). Newer → update available.
- The **system installer** independently enforces `versionCode` at install time, so a
  bad app-side compare can't downgrade a device.

### Update flow

1. **Trigger:** silent check on app launch (throttled, e.g. once/day) + manual button on About.
2. **New version found:** post system notification ("Pocket Casts 8.26.5 available") and
   mark state so About shows an "Update available" badge.
3. **User taps Update:**
   a. Check `canRequestPackageInstalls()`. If not granted → open
      `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` (package URI), ask user to allow, retry.
   b. Download APK to cache with progress (notification progress or in-dialog %).
   c. Verify SHA-256 against the published checksum (integrity; GitHub asset `digest`
      when available, else a sibling `.sha256` asset).
   d. Build `content://` URI via the existing FileProvider (`${applicationId}.fileprovider`).
   e. Fire `ACTION_VIEW` + MIME `application/vnd.android.package-archive` +
      `FLAG_GRANT_READ_URI_PERMISSION`. System installer opens; user taps Install.

### Manifest / resource changes

- `app/src/main/AndroidManifest.xml`: add `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>`.
- `modules/services/localization/.../xml/file_paths.xml`: add a `<cache-path>` entry for the
  APK download directory (a `cache-path path="."` already exists; add a dedicated subdir entry).
- New strings in `modules/services/localization` (English only): "Check for updates",
  "Update available", "Downloading…", "Update", "Up to date", "Update failed", etc.

### Configuration

- BuildConfig fields in the **selfupdate module's** `build.gradle.kts` (not `app`): `GITHUB_UPDATE_OWNER` / `GITHUB_UPDATE_REPO` (default `otonm` / `pocket-casts-android`). The root build already injects `VERSION_NAME` into every module, so the module is fully self-contained — no app-side DI wiring. Keeps the repo swappable per build.

### CI release pipeline — `.github/workflows/release.yml`

- **Trigger:** push of tag `v*` (and manual `workflow_dispatch`).
- **Steps:** setup JDK 21 + Android SDK (compileSdk 37) → decode keystore from secret
  (base64) → `./gradlew :app:assembleRelease` (signing from env/gradle properties) →
  compute `sha256` → `gh release create` with the `.apk` + `.sha256` as assets.
- **Signing config:** add a `signingConfigs` block to `app/build.gradle.kts` reading from
  gradle properties / env (`SELFUPDATE_STORE_FILE`, passwords, alias) — **no secrets in repo**.
- Version source: `version.properties` (`versionName`/`versionCode`); tag must be `v<versionName>`.

### Signing keystore — BLOCKING DEPENDENCY

CI cannot produce a signed release APK without a keystore. Two options:
- **(a)** I generate one with `keytool`; you keep it safe and add it + passwords as GitHub
  Secrets (`SELFUPDATE_KEYSTORE_BASE64`, `SELFUPDATE_STORE_PASSWORD`, `SELFUPDATE_KEY_ALIAS`,
  `SELFUPDATE_KEY_PASSWORD`).
- **(b)** You provide an existing keystore + credentials.

Debug builds use the auto debug keystore (fine for local testing). Only *release/sideload*
needs the real keystore.

## Decisions made (correct me if wrong)

- Phone `:app` only; automotive/wear/tv untouched.
- Auto-check on launch (throttled) + manual About button; a settings toggle to disable auto-check.
- Tag-based versionName compare (Approach A); checksum verification of the downloaded APK.
- New `modules/services/selfupdate` service module; UI lives in the existing `settings` About page.
- Repo configured via BuildConfig, defaulting to `otonm/pocket-casts-android`.

## Left to the builder

- Exact Hilt module wiring, notification channel setup, and download-progress UX.
- Docker build environment (Android SDK + JDK 21) to compile and verify — per your instruction,
  builds happen in a container.
- Tests: version-compare unit tests; download/install are integration-level (manual/device).

## Open questions for you

1. **Keystore:** generate one for you to safeguard (option a), or do you have one (option b)?
2. Confirm scope: phone app only, auto-check on launch is OK?