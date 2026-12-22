# Upstream sync runbook — integrating Automattic updates into this fork

This fork diverges from `Automattic/pocket-casts-android` by design: all user
tracking/analytics and crash reporting are removed, and the phone app's
application id is renamed. Upstream updates are integrated **manually**.
Never push fork commits upstream; never let a merge re-introduce removed code.

Remotes: `origin` = this fork (github.com/otonm/pocket-casts-android),
`upstream` = Automattic/pocket-casts-android.

## Procedure

### 1. Merge upstream into the fork

```bash
git checkout main
git fetch upstream
git merge upstream/main
```

Expect conflicts wherever upstream touched code the fork removed or renamed.
Do not resolve by taking either side blindly — apply the rules below.

### 2. Conflict-resolution rules

- **Files the fork deleted stay deleted.** The fork deleted: the `analytics`
  and `analytics-testing` modules, the `crashlogging` module, ExPlat
  experiment infrastructure, the privacy settings screen, the google-services
  plugin + all `google-services.json` files, `.github/google-services-dummy.json`,
  Firebase/Sentry CI tooling, and the analytics settings/sync keys. If upstream
  modified a file the fork deleted, ask: is the upstream change
  (a) tracking/crash-related → keep it deleted; (b) functional for a kept
  feature → port the functional part into the surviving file manually.
- **Files both sides edited:** keep the fork's removals and the application-id
  rename; port upstream's functional changes around them.
- **New tracking code added upstream** (new `AnalyticsTracker`/Tracks/
  EventHorizon/Firebase/Sentry/ExPlat call sites, new experiment flags):
  remove it as part of the merge commit, exactly as the original removal did —
  delete the call site and its now-dead plumbing, no stubs, no no-op shims.
- **Account type / application id:** upstream commits may touch
  `ACCOUNT_TYPE` in `AccountConstants.kt` or `targetPackage` in shortcut XMLs.
  Keep the fork's `com.otonm.pocketcasts` values (see standing divergences).

### 3. Residue sweep (must be re-run after EVERY merge)

The plan-exact sweep — expected result: ZERO hits:

```bash
grep -rn "EventHorizon\|eventHorizon\|AnalyticsTracker\|AnalyticsController\|EventSink\|TestEventSink\|Trackable\|crashlogging\|CrashLogging\|sentry\|SENTRY\|firebase\|Firebase\|google-services\|com\.automic\|au\.com\.shiftyjelly\.pocketcasts\.analytics" \
  --include="*.kt" --include="*.kts" --include="*.xml" --include="*.toml" --include="*.pro" --include="*.yml" . | grep -v /build/
```

Case-insensitive supplement (adjudicate every hit — known false positives
exist, e.g. `isEntryHighlighted` contains "sEntry"):

```bash
grep -rniE "sentry|firebase|eventhorizon|crashlogging" \
  --include="*.kt" --include="*.kts" --include="*.xml" --include="*.toml" --include="*.pro" . | grep -v /build/
```

Also check `settings.gradle.kts` for re-added analytics/crashlogging includes:
`grep -n "analytics\|crashlogging" settings.gradle.kts` → must be zero.

Every real hit is residue from the merge: remove it (and its dead plumbing)
before committing. Known benign hits: `com.google.firebase.encoders` +
`com.google.android.datatransport` classes are transitives of the retained
`play-services-cast-framework` (Chromecast) — leave them; they appear in the
shipped APK but no tracking code calls them.

### 4. Gates (all via the Docker build container, never on the host)

```bash
sudo -n docker exec pc-build ./gradlew spotlessCheck -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" --max-workers=1
sudo -n docker exec pc-build ./gradlew aggregatedLintRelease ...
sudo -n docker exec pc-build ./gradlew buildHealth ...
sudo -n docker exec pc-build ./gradlew :app:testDebugUnitTest ...        # all modules
sudo -n docker exec pc-build ./gradlew :app:assembleDebug ...
sudo -n docker exec pc-build ./gradlew :app:assemblePrototype ...
```

Then the APK smoke check on the built prototype APK:

```bash
unzip -o app/build/outputs/apk/prototype/app-prototype.apk -d /tmp/apk-check
strings /tmp/apk-check/classes*.dex | grep -iE "tracks|sentry|firebase|eventhorizon"
```

Adjudicate every hit (media3 track-selection names and "sEntry"-style
substrings are false positives; see §3 for the benign firebase transitives).
Zero real residue = merge is clean.

### 5. Commit

Commit the merge with a message that says what upstream range was merged and
what was re-adapted (e.g. "merge upstream 8.29.0; re-strip new analytics call
sites in X, Y"). Push to `origin` only — never to `upstream`.

## Publishing a fork release

After merging upstream per this runbook and `version.properties` carries the
new version:

1. Commit the version bump.
2. `git tag vX.Y.Z` — the tag must match `version.properties`; the release
   workflow verifies this on tag pushes.
3. Push the tag to `origin`. `.github/workflows/release.yml` builds the signed
   release APK and publishes it to GitHub Releases with a `.sha256` file beside
   it; installed fork apps pick it up via their self-update check.

Note: the app also notifies when Automattic publishes a release the fork hasn't
reached (the check includes pre-release rc tags, comparing against
`BuildConfig.VERSION_NAME`). Syncing the fork updates `version.properties` to
the reached tag, which silences the notification.

## Standing divergences to preserve

| Divergence | Where |
|---|---|
| application id `com.otonm.pocketcasts` (debug: `.debug` suffix) | `dependencies.gradle.kts` |
| `ACCOUNT_TYPE` uses the renamed package | `modules/services/preferences/.../AccountConstants.kt` |
| Shortcut `targetPackage` renamed | `app/src/{debug,debugProd}/res/xml/shortcuts.xml`, `modules/services/ui/src/main/res/xml/shortcuts.xml` |
| No analytics/Tracks/EventHorizon/ExPlat | whole repo (sweep §3) |
| No crashlogging/Sentry | whole repo (sweep §3) |
| No Firebase plugin/remote config; dummy jsons deleted | build files, `.github/`, `app/src/*/` |
| No privacy settings screen | `modules/features/settings/` |
| JNA `-dontwarn java.awt.*` consumer rule (was shipped by the removed encryptedlogging AAR) | `modules/services/fingerprint/proguard-rules.pro` |
| Room schema: fork is at migration 141 (dropped `playback_stats_events`, `bump_stats`) | `modules/services/model/` |
| fork-only self-update + upstream notification (module, settings screen, release CI) | `modules/services/selfupdate`, `modules/features/settings/.../update`, `.github/workflows/release.yml` — upstream has no equivalent; keep |

If an upstream release note or migration mentions any of the above, the fork
does not follow it — the code for it no longer exists here.