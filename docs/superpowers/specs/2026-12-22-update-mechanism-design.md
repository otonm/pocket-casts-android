# Update mechanism (fork releases + upstream notification) — design

Date: 2026-12-22 · Status: pending approval · Size: small-to-medium

## Intent

Replace the removed self-update stack with a two-part mechanism that fits the
fork's new reality (manual upstream sync per `docs/upstream-sync.md`):

1. **Upstream awareness** — the app checks whether Automattic published a
   release newer than the version the fork has reached, and **notifies the
   user** to sync the fork manually. It never merges anything itself.
2. **Fork auto-update** — the app checks **this repo's** GitHub Releases for a
   version newer than the installed one, downloads the signed APK, verifies
   its checksum, and opens the Android system installer.

## Goals

- Revive the tested `modules/services/selfupdate` stack (module + unit tests,
  app wiring, Settings → About "Check for updates" + Update settings screen,
  update-available notification) from the deleted `feature/self-update` work
  (commits still in the object store; bundle backup at
  `/home/oton/projects/feature-self-update-4d6adb27.bundle`).
- Add the new upstream-release check + notification (the only genuinely new
  code).
- Revive `release.yml` CI so the fork publishes signed GitHub Releases again —
  triggered by **tag push or manual dispatch**, with **no** upstream-follow
  cron (code sync is manual by decision).
- Use the four `SELFUPDATE_*` signing secrets already configured on GitHub.

## Non-goals

- Silent/zero-tap install — impossible on a non-rooted phone (OS boundary);
  "automatic" = download + verify + installer opened + one user tap.
- Automotive/wear/tv updates — phone `:app` only (same ruling as the old design).
- Removing Google Play Billing/Services — Plus subscriptions still use them.
- Reviving the follow-upstream automation, the Docker toolchain commit, or the
  old design docs — parked; recoverable from the bundle.
- Any automatic merging of upstream code.

## Constraints

- Cherry-picks must **never resurrect removed privacy artifacts**: no
  google-services plugin/json (the old release.yml's dummy-json step is
  dropped), no analytics/crashlogging/Firebase/Sentry/ExPlat.
- Unauthenticated GitHub API (60 req/hr per IP): two calls per launch
  (fork + upstream) is within budget; no token embedded.
- Fork version truth: `version.properties` / `BuildConfig.VERSION_NAME`;
  release tags `v<version>`; VersionComparator's rc-suffix handling and the
  UpdateChecker cancellation fix come along with the revival.
- All builds/gates via the `pc-build` Docker container; repo rules per
  AGENTS.md (spotless, no FIXME, Compose/Material3 for new UI).

## Approaches considered

1. **Cherry-pick-revive the 16 feature commits onto `main`, then add the
   upstream-notification delta.** ← chosen. The stack was implemented,
   tested, and gate-verified on its own branch; reviving preserves the fixes
   (rc-version compare, coroutine cancellation, install-permission retry).
   Conflict surface is 7 files, all resolvable by keeping the privacy removals
   and re-adding self-update wiring around them.
2. Rewrite from the old design docs — rejected: discards tested code and its
   fixes for no gain.
3. Build a new module from scratch — rejected: duplicates working
   infrastructure (API client, downloader, checksum, installer, notifier).

## New code: upstream notification

- `UpstreamUpdateChecker` in the `selfupdate` module: reuses the existing
  `GitHubReleasesApi` (parameterized owner/repo) and `VersionComparator`;
  compares Automattic's latest release tag against the fork's
  `BuildConfig.VERSION_NAME`.
- Runs on the same silent launch hook as the existing fork-update check; when
  upstream is newer, raises a system notification ("Upstream <version>
  available — sync the fork, see docs/upstream-sync.md"), gated by the
  existing notify preference; tap opens the app's Update screen.
- Informational only: no auto-merge, no download of upstream code.

## Release CI (revived, re-triggered)

- `release.yml` restored with triggers: push of tag `v*` + `workflow_dispatch`.
- Kept: the tag-matches-`version.properties` guard (never publish a version
  the code doesn't claim), signing via `SELFUPDATE_*` secrets, publication of
  APK + checksum file in the format `ChecksumVerifier` expects.
- Dropped: the dummy `google-services.json` placement step (plugin removed),
  and any dependency on `follow-upstream.yml`.
- Release flow (documented in the runbook): merge upstream per
  `docs/upstream-sync.md` → `version.properties` carries the new version →
  tag `vX.Y.Z` → push tag → CI publishes → installed apps notify/update.

## Verification

- Revived `selfupdate` + `settings` module unit tests pass (they were green
  pre-removal; the module is dependency-light).
- `:app:assembleDebug` + badging (`com.otonm.pocketcasts.debug`),
  `spotlessCheck`, and the residue sweep re-run (proves no tracking revival).
- `release.yml`: syntax + secret-reference review; a controlled test release
  (throwaway tag) only if the user wants end-to-end proof.

## What's left to the builder

Cherry-pick the 16 commits in order (aa4a7eb865 → af1effb1a2, excluding docs/
plan/docker/rename/follow-upstream commits), resolve the 7 overlaps, implement
`UpstreamUpdateChecker` + hook + notification, restore/adapt `release.yml`,
extend `docs/upstream-sync.md` with the release flow, run the gates, commit,
push `main`.