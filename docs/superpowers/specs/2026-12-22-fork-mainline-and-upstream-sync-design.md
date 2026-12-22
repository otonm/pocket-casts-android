# Design: fork mainline + manual upstream sync — 2026-12-22

Status: pending approval · Size: small

## Intent

Make `main` the fork's mainline: the tracking/crash-removal fork **plus** the
application-id rename, without the automatic-update stack. Automatic updates
are abandoned by decision — the fork's code will be updated **manually** by
merging upstream, so a documented procedure for doing that (while re-applying
the fork's adaptations) is part of the deliverable.

## Goals

- `main` = `9df5415827` (current main) + the 33 privacy-removal commits +
  the app-id rename to `com.otonm.pocketcasts`.
- The fork's phone app installs **next to** the Play Store app (distinct
  application id; code namespace `au.com.shiftyjelly.pocketcasts` unchanged).
- A committed runbook `docs/upstream-sync.md`: the manual procedure for
  integrating upstream updates while re-adapting them (removing tracking,
  keeping the rename), with the verification gates and residue sweep.
- Verified: the debug APK's actual application id is `com.otonm.pocketcasts.debug`.

## Non-goals

- **No self-update mechanism, no release CI, no follow-upstream automation**
  (in-app updater, `release.yml`, `follow-upstream.yml`, signing plumbing) —
  removed by decision; updates are manual.
- `feature/self-update` branch (local + origin) is left untouched; deleting it
  is separate optional cleanup, not part of this change.
- No namespace/source changes; no automotive/wear/tv application-id changes
  (same phone-only ruling as the original rename design).
- No push to `origin` — `main` moves locally only unless explicitly asked.

## Constraints

- All builds run in the `pc-build` Docker container (5g/2cpu caps), never on
  the host (no host JDK; user forbade installs).
- The privacy branch **deleted** the google-services mechanism (plugin,
  `.github/google-services-dummy.json`, `app/src/{debug,debugProd}/google-services.json`).
  The rename commit's edits to those files are therefore moot → dropped.
- The main checkout `/home/oton/projects/pocketcasts` sits on
  `feature/self-update` with uncommitted user changes — it must not be
  checked out or touched. `main` is not checked out anywhere, so it moves via
  `git branch -f` from the privacy worktree.

## Approaches considered

1. **Cherry-pick the 3 rename commits onto the privacy branch, verify, then
   fast-forward `main` to the result.** ← chosen. Clean history, tiny diff,
   conflicts limited to the moot google-services edits.
2. Merge `feature/self-update` into privacy and revert the self-update
   commits — rejected: drags ~30 unwanted commits plus revert noise into the
   fork's history.
3. Re-apply the rename by hand as fresh commits — rejected: loses the original
   commit messages/authorship for no gain; the diff is small.

## Cherry-pick adaptations (expected conflicts)

- `b7202857c6` "Fork: rename application id": keep the `applicationId`
  change in `dependencies.gradle.kts` (different hunk from privacy's edits →
  auto-merges); **drop** the edits to `.github/google-services-dummy.json` and
  the two `google-services.json` files (deleted on privacy).
- `b2b18d9fc2` "debug static shortcuts": disjoint from privacy → clean.
- `139130347f` "release shortcuts + AccountConstants": disjoint → clean.

## Verification (Docker, proportional to a config-level change)

- `:app:assembleDebug` + confirm the APK's application id via
  `aapt dump badging` → `com.otonm.pocketcasts.debug`.
- `spotlessCheck` (Kotlin files touched: AccountConstants.kt).
- Full lint/buildHealth/test suite is NOT re-run: the rename is 4 config lines
  + XML shortcuts, previously verified on its own branch; the privacy branch
  passed full gates at `3818f7c3bd`, and `03fd70ce12` re-passed the prototype
  build. If assembleDebug or spotless fails, escalate to the full gate set.

## The runbook (`docs/upstream-sync.md`) — manual upstream integration

1. `git fetch upstream && git merge upstream/main` on `main`.
2. Conflict-resolution rules:
   - Files the fork **deleted** (analytics, crashlogging, ExPlat, privacy
     screen, google-services, CI tooling): stay deleted. If upstream changed a
     deleted file, ask whether the change is tracking-only (stay deleted) or
     functional for a kept feature (port the functional part manually).
   - Files both sides edited: keep the fork's removals + the application-id
     rename; port upstream's functional changes around them.
   - **New** tracking code added upstream (new `AnalyticsTracker`/Tracks/
     Firebase/Sentry/ExPlat call sites): remove it as part of the merge.
3. Residue sweep after the merge: the D1 grep pattern set over
   `*.kt/*.kts/*.xml/*.toml/*.pro/*.yml` (excluding `/build/`) must return
   zero; case-insensitive supplement adjudicated for false positives.
4. Gates: `spotlessCheck`, `aggregatedLintRelease`, `buildHealth`,
   `testDebugUnitTest` (all modules), `:app:assembleDebug`,
   `:app:assemblePrototype`, and the APK dex strings smoke check
   (`tracks|sentry|firebase|eventhorizon`, adjudicated).
5. Commit the merge with a clear message describing what was re-adapted.
   Never push fork commits upstream.
6. The runbook also lists the fork's standing divergences to preserve:
   application-id rename, AccountConstants value, absence of
   analytics/crash/Firebase/ExPlat, removed privacy screen, removed CI
   tooling, the JNA `-dontwarn java.awt.*` consumer rule.

## What's left to the builder

Execute the cherry-picks with the adaptations above, run the verification,
write `docs/upstream-sync.md`, commit (runbook + cherry-picks), then move
`main` with `git branch -f main privacy-fork/no-tracking` and confirm the
fast-forward.