# Account-free Pocket Casts fork — design

> **For agentic workers:** this spec is implemented by three sequential plans
> (one per stage), each producing working, shippable software:
> - Stage A: `docs/superpowers/plans/2026-12-22-account-removal-stage-a.md`
> - Stage B: dead-plumbing deletion (plan written after Stage A ships)
> - Stage C: on-device Whisper transcripts (plan written after Stage B ships)

**Goal:** turn this standalone fork into an account-free, sync-free,
telemetry-free podcast app with all Plus features enabled locally, plus
on-device Whisper transcripts replacing the server-generated ones.

## Intent and why

This repo is a fully separate fork of Pocket Casts Android; upstream
mergeability is irrelevant. The owner wants no user accounts, no login, no
cloud sync, and no tracking, with every Plus feature available locally.
Telemetry (Tracks/Firebase analytics, Sentry crash reporting) was already
removed on 2026-12-20/21 (see
`docs/superpowers/plans/2026-12-20-analytics-crash-removal.md`).

## Goals

- No account UI, no login/sign-up, no paywalls or upsells anywhere.
- No cloud sync of any kind (playback state, history, Up Next, stars,
  settings, cloud files, subscriptions).
- All Plus features enabled for everyone, locally: folders, Plus themes and
  app icons, no ads, Up Next shuffle, smart bookmarks (local parts), etc.
- On-device Whisper transcripts (Stage C) replacing server-generated ones,
  with tap-to-seek and follow-along highlighting preserved.
- Every stage compiles and passes tests/lint on all four variants
  (`app`, `automotive`, `wear`, `tv`).

## Non-goals

- The Pocket Casts **content API stays**: show/episode metadata, show notes,
  publisher transcripts, episode downloads. The app is not offline-only.
- The **self-update checker stays** (phones the fork's release server and
  GitHub; owner decision).
- No effort to keep parity with upstream.

## Constraints

- Room `sync_status` columns stay untouched — no DB migration; we only stop
  writing them.
- `SubscriptionTier`/`SubscriptionPlatform` live in `modules/services/payment`
  but are imported by `model`, `utils`, and `preferences`; they must be moved
  before `payment` is deleted (Stage B).
- `FeatureFlag` tier logic has zero production callers — do not spend effort
  on it.
- Warnings are errors; `spotlessCheck`, lint, and unit tests must pass
  (AGENTS.md).
- Existing installs may carry an Android AccountManager account and stale
  prefs from the official app. Nothing may auto-sign-in or wipe data because
  of it.

## Decisions (owner-approved)

- **Approach:** hybrid staged removal (A: choke points + UI + sync stop;
  B: dead plumbing deletion; C: transcripts).
- **Transcripts:** on-device Whisper (whisper.cpp, prebuilt `.so` in
  `jniLibs` matching the fingerprint-module precedent; ABIs arm64-v8a +
  x86_64). Model downloaded on demand from Hugging Face (MIT-licensed ggml
  models).
- **Transcript UX:** tap-to-seek and follow-along highlighting keep working,
  rewired from the fingerprint map to Whisper's native timestamps.
- **Watch/TV/automotive:** degrade gracefully — compile and run, sign-in
  gating stripped, local-only libraries, no phone mirroring. The automotive
  app is a standalone Android Automotive OS app and is unaffected as a
  concept; Android Auto on the phone works via MediaSession and is untouched.
- **Notifications:** remove account/upgrade nudges (Sync nudge, PlusUpsell,
  UpgradeNow, engagement, recommendations, account-encouragement modal);
  keep playback-related ones (daily reminder, new-episode).
- **Episode chat** (`modules/features/chat`, `ChatManagerImpl`): deleted —
  server-backed AI, dead without tokens, phones home.
- **Transcript persistence (Stage C):** local VTT/JSON files + synthetic-URL
  `episode_transcript` rows + a local read path in `TranscriptManagerImpl`.
  No Room migration.

## How it gets built

### Stage A — working account-free, all-Plus, silent app

1. **Choke points.** `UserManagerImpl.getSignInState()` always emits a
   signed-in-Plus value with no side effects (the real impl schedules
   notifications and fetches subscriptions; the stub must not).
   `Settings.cachedMembership` becomes a constant always-Plus membership
   that ignores writes — this makes every server write path
   (`SubscriptionManagerImpl`, `ServerPurchaseApprover`,
   `VersionMigrationsWorker`) harmless without hunting them down.
2. **UI deletion:** `features/account`, `features/profile`,
   `features/referrals`, `features/engage` (+ `EngageSdkBridge` registration
   in `PocketCastsApplication`), Plus/upgrade settings row, all paywall/upsell
   entry points, `TranscriptsPaywall`, wear `RequirePlusScreen` + login
   screens, TV auth/gating. Rework `features/settings/.../onboarding` and
   `MainActivity` (onboarding launcher, AccountEncouragement, LoggedOut/Upsell
   routes, account deep links). OPML import/export stays (lives in settings).
3. **Sync stop:** all `DataSyncProcess` calls and every sync worker trigger.
   Known hazard: `DataSyncProcess.sync()` deletes marked playlists when not
   logged in (`DataSyncProcess.kt:79-80`) — the call must go, not be relied
   on to no-op. Local podcast refresh via the content API continues. Remove
   the metered-network sync setting.
4. **Ads:** remove Blaze ads.
5. **Notifications:** per the decision above.
6. Delete stale `build/` dirs of removed modules; clean `AccountConstants`
   and `settings.gradle.kts` Tracks leftovers.

### Stage B — delete dead plumbing

- Delete `modules/services/payment` (Play Billing) after moving
  `SubscriptionTier`/`SubscriptionPlatform`; delete `PlayInAppMessages`,
  `SwitchablePaymentDataSource`, chat module + DAO + entry points.
- Gut `SyncManager`/`SyncService` account+data-sync surface; delete
  `SyncAccountManagerImpl`, `PocketCastsAccountAuthenticator`,
  `TokenErrorNotification`, auth endpoints, `DataSyncProcess` + per-entity
  sync classes, sync workers.
- Large test cleanup (~100 files touch `SyncManager`/`UserManager`/
  `PaymentClient`).

### Stage C — on-device Whisper transcripts

- whisper.cpp prebuilt `.so` + JNI bindings; on-demand model download from
  Hugging Face.
- Background worker: downloaded episode → 16 kHz mono PCM → whisper.cpp →
  timestamped segments → local VTT/JSON + synthetic-URL row + local read path
  in `TranscriptManagerImpl`.
- Transcript UI keeps tap-to-seek/highlighting on native timestamps; remove
  the server-generated-transcript/generated-chapter fingerprint machinery
  (`FingerprintReferenceRetriever`, `GeneratedChaptersAvailability`,
  generated-chapter alignment).

## Left to the builder

- Exact deletion order to keep the build green task-by-task.
- Stage C trigger UX (on-demand button vs. auto for downloads) and settings
  placement.
- Stage B `UserManager` stub-vs-delete decision.