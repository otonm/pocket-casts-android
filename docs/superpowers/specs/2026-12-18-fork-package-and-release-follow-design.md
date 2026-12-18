# Fork package id and upstream release follow — design

Date: 2026-12-18 · Status: pending approval · Size: small

## Intent

Two changes that make the fork an installable, self-updating sibling of the
original Pocket Casts:

1. Rename the phone app's application id to `com.otonm.pocketcasts` so it can
   be installed next to `au.com.shiftyjelly.pocketcasts` (the Play Store app).
2. Add a CI workflow that follows upstream releases: when
   `Automattic/pocket-casts-android` publishes a release and the fork's code
   has reached that version, build and publish a matching signed fork release
   automatically.

## Goals

- Phone app installs next to the original (distinct application id).
- Debug builds keep working: `.debug` suffix → `com.otonm.pocketcasts.debug`.
- Release/prototype builds keep working with the inert dummy google-services
  json (package name updated).
- A scheduled workflow publishes a fork GitHub Release automatically when
  upstream's latest release tag equals the fork's `version.properties`
  versionName and the fork hasn't published that tag yet.
- All signing/build logic stays in the existing `release.yml` (single source
  of truth); the new workflow only decides *when* to run it.

## Non-goals

- No namespace or source changes: `au.com.shiftyjelly.pocketcasts` remains the
  code namespace (R classes, imports, manifest class names). Only the
  application id changes.
- No automotive/wear/tv changes (phone-only ruling). Their google-services
  jsons go stale under the shared property; regenerating them is future work
  if those apps are ever built.
- No launcher label change: both apps will display as "Pocket Casts".
- No following upstream prereleases (`releases/latest` excludes prereleases).
- No automatic version bumps or upstream merges by CI (that is Approach B,
  rejected below).
- No Firebase console work: the fork's Firebase stays inert (dummy jsons).

## Constraints

- The app's update loop compares the latest release tag against the version
  baked into the installed APK. Publishing a tag the built code doesn't claim
  (e.g. `v8.28.0` built from 8.27-era source) causes endless update prompts or
  installer versionCode rejections. The publisher must never fabricate a
  version.
- Upstream tags releases without a `v` prefix (`8.26.4`); the fork tags
  `v<versionName>` and the app strips `v`/`V` when comparing. Keep both
  formats; compare with the prefix stripped.
- The google-services plugin hard-fails a build when the json's
  `package_name` doesn't match the variant's application id.
- Workflows triggered by `GITHUB_TOKEN` don't cascade: the follow workflow
  cannot push a tag and rely on `release.yml` firing. It dispatches
  `release.yml` with `gh workflow run` instead (needs `actions: write`).
- The whole release machinery (release.yml, repo secrets, follow workflow)
  only becomes active after PR #9 merges and secrets are set. There is no
  installed base of fork releases yet, so the package change needs no
  migration.

## Approaches

- **A. Version-gated publish (chosen).** An hourly workflow compares upstream's
  latest release with the fork's `version.properties`; when they match and the
  tag isn't published yet, it dispatches the existing release workflow. The
  user controls when fork code chases upstream (manual merge); CI automates
  detect → dedupe → build → publish. It never publishes a version the code
  doesn't claim.
- **B. Auto-merge + publish (rejected).** The workflow merges upstream's
  release tag into fork main, then builds/publishes. Follows without a manual
  merge, but auto-pushes merge commits to main and fails on any conflict — the
  user still resolves manually, in a worse place.
- **C. Auto-bump version only (rejected).** Publishes versions the code doesn't
  back up — breaks the update loop (see Constraints).

## Decisions

- Approach A (user's choice).
- Debug/debugProd google-services jsons become inert dummies keyed to
  `com.otonm.pocketcasts.debug` — builder proposal, consistent with the
  inert-Firebase ruling for release builds; user did not object. If real
  Firebase is wanted in debug builds, the user creates their own project and
  replaces these jsons later.
- The fork keeps the `v` tag prefix; comparisons strip it.
- Changes ride the existing `feature/self-update` branch / PR #9: the follow
  workflow depends on that branch's `release.yml`, and the package rename is
  small.
- The follow workflow triggers on pushes to `main` (publish right after a
  version-bump merge lands), hourly cron, and `workflow_dispatch`. All three
  pass the same gate, so a push alone can never publish an unmatched version.

## What's left to the builder

- Json edits:
  - `.github/google-services-dummy.json`: `package_name` → `com.otonm.pocketcasts`
    (single occurrence).
  - `app/src/debug/google-services.json` and `app/src/debugProd/google-services.json`:
    replace with a copy of the release dummy carrying `package_name` =
    `com.otonm.pocketcasts.debug`. The release build already proves this dummy
    pattern passes the google-services plugin.
- `.github/workflows/follow-upstream.yml`:
  - Triggers: `push` on `main`, hourly `schedule` cron, `workflow_dispatch`.
  - `permissions: contents: read, actions: write`.
  - Steps: fetch upstream's latest tag with `gh api
    repos/Automattic/pocket-casts-android/releases/latest --jq .tag_name`
    (authenticated, avoids unauthenticated rate limits); strip an optional
    leading `v`/`V`; compare with `version.properties` versionName; dedupe
    with `gh release view "v$VERSION"`; then `gh workflow run release.yml
    --ref main`. Every non-publish branch exits 0 with a logged reason. A
    failed upstream fetch (404/5xx) skips the run, it does not fail it.
- Verification: `:app:compileDebugKotlin` (exercises the debug jsons through
  the plugin), `spotlessCheck`, `:app:lintRelease`. The release path can't be
  built locally without signing secrets — the dummy's package-name match is
  verified by inspection and CI's first run.