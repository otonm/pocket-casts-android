# Fork Mainline Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `main` the fork's mainline (privacy-removal fork + app-id rename, no self-update stack), push it to origin, and remove the temporary worktree.

**Architecture:** Cherry-pick the 3 rename commits from `feature/self-update` onto `privacy-fork/no-tracking` (dropping the now-moot google-services edits), add the upstream-sync runbook + design/plan docs, verify with a debug build + spotless in Docker, fast-forward `main`, push, then delete the worktree and the merged branch.

**Tech Stack:** git (cherry-pick, branch, worktree), Gradle via the `pc-build` Docker container, Android SDK build-tools (aapt).

**Spec:** `docs/superpowers/specs/2026-12-22-fork-mainline-and-upstream-sync-design.md`

## Global Constraints

- ALL gradle runs via `sudo -n docker exec pc-build ./gradlew <args> -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1` (repo mounts at /w, workdir /w). NEVER on the host. NEVER raise container caps. Kill stray in-container JVMs before heavy gates.
- Work only in `/home/oton/projects/pocketcasts-privacy`; never touch the main checkout's uncommitted state.
- google-services mechanism stays deleted (privacy ruling): any conflict re-introducing `google-services.json` files or the google-services plugin is resolved by deletion.
- `feature/self-update` branch is not modified or deleted.
- Commit messages: imperative, one line, repo style.

## Review Focus

- The renamed application id must actually reach the built APK (`com.otonm.pocketcasts.debug` for debug) — pinned by Task 3's badging check.
- Cherry-picks must not resurrect any deleted Firebase/analytics file — pinned by Task 1's grep check.
- `main` must fast-forward (no divergence from origin/main) — pinned by Task 4's fetch + merge-base check before push.
- The worktree deletion must not lose the SDD audit trail — pinned by Task 4's archive step.

---

### Task 1: Cherry-pick the app-id rename onto the privacy branch

**Files:**
- Cherry-pick: `b7202857c6`, `b2b18d9fc2`, `139130347f` (from `feature/self-update`)
- Modify: `dependencies.gradle.kts` (applicationId), `app/src/{debug,debugProd}/res/xml/shortcuts.xml`, `modules/services/ui/src/main/res/xml/shortcuts.xml`, `AccountConstants.kt`
- Delete (conflict resolution): `.github/google-services-dummy.json`, `app/src/debug/google-services.json`, `app/src/debugProd/google-services.json` (modify/delete conflicts — files already deleted on privacy)

- [ ] **Step 1: Verify starting state**

Run: `git log --oneline -1` (expect `03fd70ce12`), `git status --short` (expect empty except untracked docs/superpowers spec+plan)
Expected: HEAD = 03fd70ce12, no staged/modified files.

- [ ] **Step 2: Cherry-pick b7202857c6 (application id rename)**

Run: `git cherry-pick b7202857c6`
Expected: conflict on the 3 google-services files (modify/delete). Resolve: `git rm .github/google-services-dummy.json app/src/debug/google-services.json app/src/debugProd/google-services.json`, then `git cherry-pick --continue`. The `dependencies.gradle.kts` applicationId hunk auto-merges (different region from privacy's sentry-DSN removal). If conflicts appear elsewhere, STOP and report.

- [ ] **Step 3: Cherry-pick b2b18d9fc2 (debug shortcuts) and 139130347f (release shortcuts + AccountConstants)**

Run: `git cherry-pick b2b18d9fc2 139130347f`
Expected: clean (disjoint from privacy changes).

- [ ] **Step 4: Verify no Firebase/analytics resurrection**

Run: `git diff 03fd70ce12..HEAD --name-only | grep -iE "google-services|analytics|sentry|firebase|eventhorizon" || echo CLEAN`
Expected: `CLEAN` (only dependencies.gradle.kts, shortcuts.xml ×3, AccountConstants.kt changed).
Also: `grep -n 'set("applicationId"' dependencies.gradle.kts` → `com.otonm.pocketcasts`.

### Task 2: Runbook + docs commit

**Files:**
- Create: `docs/upstream-sync.md`
- Commit: this plan + the design spec + the runbook

- [ ] **Step 1: Write `docs/upstream-sync.md`**

Content per the spec's "The runbook" section: merge procedure, conflict-resolution rules (deleted stays deleted; port functional changes; strip new tracking), residue sweep grep pattern set, gate list, standing divergences registry.

- [ ] **Step 2: Commit docs**

```bash
git add docs/upstream-sync.md docs/superpowers/specs/2026-12-22-fork-mainline-and-upstream-sync-design.md docs/superpowers/plans/2026-12-22-fork-mainline.md
git commit -m "docs: upstream-sync runbook and fork-mainline design/plan"
```

### Task 3: Verification (Docker)

- [ ] **Step 1: Build debug APK**

Run (background, log to `.superpowers/sdd/2026-12-20-analytics-crash-removal/fork-gate-debug.log`):
`sudo -n docker exec pc-build ./gradlew :app:assembleDebug -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 2: Confirm application id in the APK**

Run: `aapt dump badging app/build/outputs/apk/debug/app-debug.apk | grep package` (host aapt from SDK build-tools if available, else `unzip -p <apk> AndroidManifest.xml | strings | grep -c otonm`)
Expected: package name `com.otonm.pocketcasts.debug`.

- [ ] **Step 3: spotlessCheck**

Run (background, log to `fork-gate-spotless.log`): `sudo -n docker exec pc-build ./gradlew spotlessCheck ...`
Expected: BUILD SUCCESSFUL (AccountConstants.kt came from a passing branch, but verify).

### Task 4: Move main, push, clean up

- [ ] **Step 1: Archive the SDD audit trail** (it lives gitignored inside the worktree)

Run: `tar czf /home/oton/projects/pocketcasts-privacy-audit-2026-12-22.tar.gz -C /home/oton/projects/pocketcasts-privacy .superpowers`
Expected: archive exists, non-trivial size.

- [ ] **Step 2: Fast-forward main**

Run: `git fetch origin && git merge-base --is-ancestor origin/main privacy-fork/no-tracking && git branch -f main privacy-fork/no-tracking`
Expected: ancestor check passes (fast-forward, no divergence); `git log --oneline -1 main` = the new HEAD.

- [ ] **Step 3: Push**

Run: `git push origin main`
Expected: fast-forward push of origin/main succeeds.

- [ ] **Step 4: Remove worktree + merged branch**

Run (from the MAIN checkout): `git worktree remove /home/oton/projects/pocketcasts-privacy && git worktree prune && git branch -d privacy-fork/no-tracking`
Expected: worktree gone; branch deleted with `-d` (safe: fully merged into main). The archive from Step 1 preserves the audit trail.