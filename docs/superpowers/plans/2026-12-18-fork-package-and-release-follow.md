# Fork package id and upstream release follow — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rename the phone app's application id to `com.otonm.pocketcasts` so the fork installs next to the original, and add a CI workflow that publishes a fork release automatically when upstream's latest release is a version the fork's code has reached.

**Architecture:** The application id is a single shared Gradle property; the google-services plugin couples it to per-variant json files, so the rename touches one property line plus three jsons (release dummy, two debug dummies) and the local secrets json. The release-follow automation is one new workflow that gates on "upstream latest tag == fork version.properties, tag not yet published" and dispatches the existing signed `release.yml`.

**Tech Stack:** Gradle (Kotlin DSL), google-services plugin, GitHub Actions, `gh` CLI.

**Spec:** `docs/superpowers/specs/2026-12-18-fork-package-and-release-follow-design.md`

## Global Constraints

- New application id: `com.otonm.pocketcasts`; debug variants keep the `.debug` suffix → `com.otonm.pocketcasts.debug`.
- Code namespace stays `au.com.shiftyjelly.pocketcasts` — no Kotlin/manifest source changes.
- Fork release tags are `v<versionName>`; upstream tags have no prefix; comparisons strip a leading `v`/`V`.
- All builds run through `./docker/android-build/verify-baseline.sh <tasks>` (host has no Java/Android SDK).
- Never chain `spotlessCheck` with compile tasks in one invocation.
- Phone only: automotive/wear/tv modules and their jsons are untouched.
- No new user-facing strings.

## Review Focus

- google-services plugin rejects the new package (json `package_name` ≠ variant application id) → debug builds fail at `processDebugGoogleServices`. Pinned by Task 1 Steps 5–6 (grep checks + plugin tasks + merged-manifest package assertion).
- Release/prototype builds can't find a client for `com.otonm.pocketcasts` (dummy or local secrets json left on the old package) → CI/local release builds fail. Pinned by Task 1 Steps 4–5 (secrets json updated + grep).
- Follow-workflow gate bug (prefix handling or comparison) publishes a version the built code doesn't claim → devices prompt for updates forever or hit versionCode rejections. Pinned by Task 3 Step 4 (E2E dispatch negative path: upstream 8.26.4 vs fork 8.27-rc-3 must skip with exit 0).
- `gh workflow run` via `GITHUB_TOKEN` fails to start `release.yml` (cascade assumption wrong) → automation silently does nothing. Cannot be E2E-tested until the first real gate pass (repo secrets not yet configured); deferred validation recorded in Task 3 Step 5.
- wear/auto/tv google-services jsons go stale under the shared property → a future full-repo build of those apps fails. No test — non-goal per spec; flagged here so it is a known, deliberate gap.

---

### Task 1: Rename application id and align google-services jsons

**Files:**
- Modify: `dependencies.gradle.kts:62`
- Modify: `.github/google-services-dummy.json:12`
- Replace: `app/src/debug/google-services.json`, `app/src/debugProd/google-services.json`
- Modify (local, outside git): `~/.a8c-secrets/pocket-casts-android@github.com@automattic/google-services.json`

**Interfaces:**
- Consumes: nothing.
- Produces: application id `com.otonm.pocketcasts` (debug `com.otonm.pocketcasts.debug`) used by Task 3's verification.

- [ ] **Step 1: Change the shared application id**

In `dependencies.gradle.kts`, line 62:

```kotlin
// old
set("applicationId", "au.com.shiftyjelly.pocketcasts")
// new
set("applicationId", "com.otonm.pocketcasts")
```

- [ ] **Step 2: Update the release dummy json**

In `.github/google-services-dummy.json` (single occurrence, line 12):

```json
"package_name": "com.otonm.pocketcasts"
```

- [ ] **Step 3: Replace the debug/debugProd jsons with inert dummies**

Run (after Step 2, so the copies carry the release package before the sed):

```bash
cp .github/google-services-dummy.json app/src/debug/google-services.json
cp .github/google-services-dummy.json app/src/debugProd/google-services.json
sed -i 's/"package_name": "com.otonm.pocketcasts"/"package_name": "com.otonm.pocketcasts.debug"/' \
  app/src/debug/google-services.json app/src/debugProd/google-services.json
```

- [ ] **Step 4: Update the local secrets json (outside git)**

The release/prototype path reads `~/.a8c-secrets/$(cat .a8c-secrets/repo-id)/google-services.json`; the repo-id is `pocket-casts-android@github.com@automattic`. Update its package name so local release builds and the off-machine backup stay consistent:

```bash
sed -i 's/"package_name": "au.com.shiftyjelly.pocketcasts"/"package_name": "com.otonm.pocketcasts"/' \
  ~/.a8c-secrets/pocket-casts-android@github.com@automattic/google-services.json
```

- [ ] **Step 5: Verify the values**

```bash
grep -n 'set("applicationId"' dependencies.gradle.kts
grep -c "au.com.shiftyjelly" .github/google-services-dummy.json app/src/debug/google-services.json app/src/debugProd/google-services.json ~/.a8c-secrets/pocket-casts-android@github.com@automattic/google-services.json
grep -h "package_name" app/src/debug/google-services.json app/src/debugProd/google-services.json
```

Expected: the first grep shows `com.otonm.pocketcasts`; the second shows `0` for every file; the third shows `com.otonm.pocketcasts.debug` twice.

- [ ] **Step 6: Verify the build accepts the new package**

```bash
./docker/android-build/verify-baseline.sh :app:processDebugGoogleServices :app:processDebugProdGoogleServices :app:processDebugMainManifest :app:compileDebugKotlin
```

Expected: `BUILD SUCCESSFUL` (the google-services plugin hard-fails on a package mismatch, so success proves json↔id alignment). Then assert the merged manifest:

```bash
grep -o 'package="[^"]*"' app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml | head -1
```

Expected: `package="com.otonm.pocketcasts.debug"`.

- [ ] **Step 7: Commit**

```bash
git add dependencies.gradle.kts .github/google-services-dummy.json app/src/debug/google-services.json app/src/debugProd/google-services.json
git commit -m "Fork: rename application id to com.otonm.pocketcasts"
```

(The secrets json is outside the repo — not committed.)

---

### Task 2: Follow-upstream release workflow

**Files:**
- Create: `.github/workflows/follow-upstream.yml`

**Interfaces:**
- Consumes: `version.properties` (`versionName=` line), upstream's `Automattic/pocket-casts-android` latest release via `gh api`, existing `.github/workflows/release.yml` (dispatch target; it publishes tag `v<versionName>` with `app-release.apk` + `.sha256`).
- Produces: nothing for later tasks.

- [ ] **Step 1: Write the workflow**

Create `.github/workflows/follow-upstream.yml` with exactly this content:

```yaml
name: Follow upstream releases

# Publishes a fork release when Automattic/pocket-casts-android's latest release
# version is one the fork's code has already reached (version.properties) and
# that version has not been published yet. The build and signing live in
# release.yml; this workflow only decides when to run it. See
# docs/superpowers/specs/2026-12-18-fork-package-and-release-follow-design.md.
#
# shortcut: a push and the hourly cron firing in the same minute can
# double-dispatch; the second release run fails harmlessly (tag exists).

on:
  push:
    branches: [main]
  schedule:
    - cron: "17 * * * *"
  workflow_dispatch:

permissions:
  contents: read
  actions: write

jobs:
  follow:
    runs-on: ubuntu-latest
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@v4

      - name: Dispatch release when upstream version matches
        env:
          GH_TOKEN: ${{ github.token }}
        run: |
          set -euo pipefail
          UPSTREAM="Automattic/pocket-casts-android"
          UP_TAG="$(gh api "repos/$UPSTREAM/releases/latest" --jq .tag_name 2>/dev/null || true)"
          if [ -z "$UP_TAG" ]; then
            echo "::notice::Could not fetch upstream latest release; skipping"
            exit 0
          fi
          UP_VERSION="${UP_TAG#v}"
          UP_VERSION="${UP_VERSION#V}"
          FORK_VERSION="$(sed -n 's/^versionName=//p' version.properties)"
          if [ "$UP_VERSION" != "$FORK_VERSION" ]; then
            echo "Upstream latest $UP_VERSION != fork $FORK_VERSION; nothing to publish"
            exit 0
          fi
          TAG="v$FORK_VERSION"
          if gh release view "$TAG" >/dev/null 2>&1; then
            echo "Release $TAG already exists; nothing to publish"
            exit 0
          fi
          echo "Upstream $UP_VERSION matches fork; dispatching release.yml"
          gh workflow run release.yml --ref main
```

Gate semantics pinned by the content above: prefix-stripped exact string comparison; every non-publish branch exits 0; an upstream fetch failure skips (notice, exit 0) instead of failing the run; dedupe via `gh release view "v$VERSION"`.

- [ ] **Step 2: Commit**

```bash
git add .github/workflows/follow-upstream.yml
git commit -m "CI: add upstream release follow workflow"
```

---

### Task 3: Full verification, push, E2E gate test

**Files:**
- None (verifies Tasks 1–2).

**Interfaces:**
- Consumes: Task 1's build state, Task 2's workflow file, `gh` CLI authenticated as `otonm` on this host.
- Produces: pushed branch (PR #9 updated), E2E evidence for the ledger/report.

- [ ] **Step 1: Spotless**

```bash
./docker/android-build/verify-baseline.sh spotlessCheck
```

Expected: `BUILD SUCCESSFUL`. (Separate invocation — never chain with compile tasks.)

- [ ] **Step 2: Lint**

```bash
./docker/android-build/verify-baseline.sh :app:lintRelease
```

Expected: `BUILD SUCCESSFUL`, 0 errors in `app/build/reports/lint-results-release.txt`.

- [ ] **Step 3: Push**

```bash
git push origin feature/self-update
```

Expected: PR #9 picks up the new commits.

- [ ] **Step 4: E2E negative-path gate test**

Dispatch the workflow on the feature branch (the gate must skip: upstream 8.26.4 ≠ fork 8.27-rc-3):

```bash
gh workflow run follow-upstream.yml --ref feature/self-update
gh run list --workflow follow-upstream.yml --limit 1
gh run view <run-id> --log
```

Expected: run conclusion `success`; log contains `Upstream latest 8.26.4 != fork 8.27-rc-3; nothing to publish`. This proves the YAML is valid and registered, the gate skips a mismatched version, and the run exits 0.

Fallback if GitHub refuses to dispatch a workflow that isn't on the default branch yet: extract the `run:` block verbatim into a temp script, execute it locally (gh is authenticated; the gate exits before any dispatch), and assert exit 0 with the same mismatch message. Record which path ran.

- [ ] **Step 5: Report**

Summarize for the user: what was verified, and the deferred validations — (a) the dispatch-to-`release.yml` mechanism and the full signed publish path only exercise on the first real gate pass, which requires the `SELFUPDATE_*` repo secrets to be configured; (b) wear/auto/tv jsons remain stale by design (phone-only scope).