# Account Removal — Stage A Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the fork a working account-free, all-Plus, silent app: permanent signed-in-Plus state, no account/paywall UI, no sync, no ads, no account nudges — compiling and passing tests on all four variants.

**Architecture:** Flip the two real gating choke points (`UserManager.getSignInState()` and `Settings.cachedMembership`) to permanent Plus values, then delete the account feature modules and every UI/logic surface that referenced them, and stop all sync triggers. Dead plumbing (payment module, sync internals) stays for Stage B.

**Tech Stack:** Kotlin, Hilt, RxJava2 (legacy state) + Coroutines/Flow, Room, Compose + XML, Gradle multi-module.

**Spec:** `docs/superpowers/specs/2026-12-22-account-removal-design.md`

## Global Constraints

- Every task ends with the affected modules' unit tests green; the final task runs the full gate: `./gradlew spotlessCheck` and builds of `:app`, `:automotive`, `:wear`, `:tv` (debug variants).
- Kotlin warnings are errors; line length 120; run `./gradlew spotlessApply` before committing.
- No new UI is added in this stage (deletion only), except trivial settings removals.
- Do NOT delete `modules/services/payment`, sync class internals, or Room `sync_status` columns — Stage B/Beyond owns those.
- Do NOT touch the content API (podcast/episode/show-notes services), the self-update checker, or `RefreshPodcastsTask`'s podcast-refresh path.
- Commit messages: plain imperative, matching repo history (e.g. "delete account feature module").

## Review Focus

- **Fresh install, no account ever:** every Plus feature (folders, themes, shuffle, bookmarks, transcripts access) must be available with no login prompt anywhere. Pinned by Tasks 1–2 tests.
- **Existing install with an AccountManager account and stale prefs:** must never auto-sign-in, never wipe data (`signOutAndClearData` no-ops), and playlists must survive refreshes. Pinned by Tasks 2 and 6.
- **`DataSyncProcess` not-logged-in path deletes marked playlists** (`DataSyncProcess.kt:79-80`) on every podcast refresh once accounts are gone. Pinned by Task 6.
- **Account deep links and notification CTAs** (Upsell/CreateAccount/PromoCode deep links, PlusUpsell/UpgradeNow/Sync notifications) must not crash or show dead UI after module deletion. Pinned by Tasks 3 and 7.
- **wear/tv/automotive must boot straight to their main UI** with no authentication gate. Pinned by Task 3 and the final build gate.

---

### Task 1: Always-Plus membership setting

**Files:**
- Modify: `modules/services/preferences/src/main/java/au/com/shiftyjelly/pocketcasts/preferences/SettingsImpl.kt:1174-1194` (`membershipAdapter`, `cachedMembership`, `cachedSubscription`)
- Test: `modules/services/preferences/src/test/kotlin/au/com/shiftyjelly/pocketcasts/preferences/SettingsImplTest.kt`

**Interfaces:**
- Consumes: `Membership(subscription: Subscription?, createdAt: Instant?, features: List<MembershipFeature>)`, `Subscription.PlusPreview` (both in `modules/services/model/.../type/`), `UserSetting<Membership>` shape (`.value`, `.flow`, `set()`).
- Produces: `Settings.cachedMembership` and `Settings.cachedSubscription` keep their existing types and signatures — a constant setting whose `value`/`flow` always emit the always-Plus `Membership` and whose `set()`/`reset()` are no-ops. All ~20 downstream consumers (`settings.cachedSubscription.value != null`, `hasFeature(...)`) keep working unchanged.

- [ ] **Step 1: Write the failing tests** in `SettingsImplTest.kt` (follow the file's existing construction pattern for `SettingsImpl`):

```kotlin
@Test
fun `cachedMembership is always Plus with all features`() {
    val settings = createSettings() // existing helper in this test file
    val membership = settings.cachedMembership.value
    assertEquals(SubscriptionTier.Plus, membership.subscription?.tier)
    assertTrue(membership.hasFeature(MembershipFeature.NoBannerAds))
    assertTrue(membership.hasFeature(MembershipFeature.NoDiscoverAds))
}

@Test
fun `cachedMembership ignores writes`() {
    val settings = createSettings()
    settings.cachedMembership.set(Membership.Empty)
    assertEquals(SubscriptionTier.Plus, settings.cachedMembership.value.subscription?.tier)
    settings.cachedSubscription.set(null)
    assertEquals(SubscriptionTier.Plus, settings.cachedSubscription.value?.tier)
}
```

(Adjust `createSettings()` to the file's actual fixture; if `set()` on `cachedSubscription` is not part of the public interface, test the `cachedMembership` write path only.)

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :modules:services:preferences:testDebugUnitTest --tests "*SettingsImplTest*"`
Expected: FAIL — `cachedMembership` still defaults to `Membership.Empty`.

- [ ] **Step 3: Implement the constant setting**

In `SettingsImpl.kt`, replace the `cachedMembership` `UserSetting.PrefFromString` (and the now-unused `membershipAdapter`) with a private constant implementation of the same `UserSetting<Membership>` type: value/flow always emit
`Membership(subscription = Subscription.PlusPreview, createdAt = Instant.EPOCH, features = emptyList())`
and `set`/`reset` do nothing. Keep `cachedSubscription` as the existing `DelegatedReadSetting` over it. One-line comment: `// shortcut: constant Plus membership; server write paths are harmless no-ops now`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :modules:services:preferences:testDebugUnitTest --tests "*SettingsImplTest*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add modules/services/preferences
git commit -m "make cached membership permanently Plus"
```

---

### Task 2: Permanent signed-in-Plus UserManager

**Files:**
- Modify: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/user/UserManager.kt:67-234` (`UserManagerImpl`)
- Test: `modules/services/repositories/src/test/java/au/com/shiftyjelly/pocketcasts/repositories/user/UserManagerImplTest.kt`

**Interfaces:**
- Consumes: `SignInState.SignedIn(email: String, subscription: Subscription?)` (model module), `Subscription.PlusPreview`.
- Produces: `UserManager` interface unchanged. `getSignInState()` emits `SignInState.SignedIn(email = "", subscription = Subscription.PlusPreview)` and never schedules notifications or fetches subscriptions. `signOut(...)` and `signOutAndClearData(...)` return `null` and do nothing. `beginMonitoringAccountManager(...)` does nothing. `onServerSignOut` never emits.

- [ ] **Step 1: Write the failing tests** in `UserManagerImplTest.kt` (construct `UserManagerImpl` with mocks/fakes per the file's existing pattern):

```kotlin
@Test
fun `getSignInState always emits signed-in Plus`() {
    // assert: single emission, isSignedIn == true, isSignedInAsPlusOrPatron == true,
    // isSignedInAsFree == false, subscription?.tier == SubscriptionTier.Plus
}

@Test
fun `getSignInState has no side effects`() {
    // assert: notificationScheduler.setupTrendingAndRecommendationsNotifications() never called,
    // subscriptionManager.fetchFreshSubscriptionResult() never called
}

@Test
fun `sign out is a no-op`() {
    // assertNull(userManager.signOut(playbackManager, wasInitiatedByUser = true))
    // assertNull(userManager.signOutAndClearData(...))
    // verify no syncManager.signOut, no podcastManager.deleteAllPodcasts
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :modules:services:repositories:testDebugUnitTest --tests "*UserManagerImplTest*"`
Expected: FAIL against the current real implementation.

- [ ] **Step 3: Stub `UserManagerImpl`**

Replace the bodies of `getSignInState`, `signOut`, `signOutAndClearData`, `beginMonitoringAccountManager` per the Interfaces block; delete now-unused private members (`fetchSubscriptionForSignIn`, companion fetch constants, `_onServerSignOut` emissions). Drop constructor dependencies that become unused ONLY if they are not shared with other classes in the same file's DI graph — otherwise leave the injected params (Hilt handles them) to keep the diff surgical. Delete the `AccountManager` listener code.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :modules:services:repositories:testDebugUnitTest --tests "*UserManagerImplTest*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/user/UserManager.kt modules/services/repositories/src/test
git commit -m "pin sign-in state to permanent signed-in Plus"
```

---

### Task 3: Delete account UI, onboarding, upsells, and variant auth gates

The largest task. Everything that references `features/account`, `features/profile`, `features/referrals`, or the onboarding/upsell flow is removed here, so Task 4 can delete the modules. Work variant by variant, compiling as you go.

**Files (delete):**
- `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/onboarding/` (`OnboardingFlow.kt`, `OnboardingLauncher.kt`, `OnboardingUpgradeSource.kt`, and the rest of that package)
- `modules/services/utils/src/main/java/au/com/shiftyjelly/pocketcasts/utils/AccountEncouragement.kt` (+ its test)
- `modules/features/transcripts/src/main/kotlin/au/com/shiftyjelly/pocketcasts/transcripts/ui/TranscriptsPaywall.kt`
- `wear/src/main/kotlin/au/com/shiftyjelly/pocketcasts/wear/ui/authentication/` (all 13 files)
- `tv/src/main/kotlin/.../auth/` (`TvSignInViewModel`, `TvAuthenticatorService`, `TvSignOutManager`, and siblings)

(The profile module's `PocketCastsAuthenticatorService` and its manifest entries go away with the module in Task 4 — do not delete them here, or the profile module stops compiling.)

**Files (modify):**
- `app/src/main/java/au/com/shiftyjelly/pocketcasts/ui/MainActivity.kt` — remove: `OnboardingActivity`/`OnboardingActivityContract` imports + `onboardingLauncher` (360-388), initial-onboarding launch (472-480), account-encouragement block (488-491, 715-745), `launchIntent`/`openOnboardingFlow` overrides (748-752), `OnboardingFlow.LoggedOut` launches (1118, 1127, 1807), `UpsellDeepLink` handling (1842-1844), `SourceView.ENGAGE_SDK_SIGN_IN` branch (1908-1911), `AccountEncouragement` import (201). Keep OPML import/export and the rest of deep-link handling.
- `modules/services/deeplink/src/main/java/au/com/shiftyjelly/pocketcasts/deeplink/DeepLink.kt` + `DeepLinkFactory.kt` — remove `CreateAccountDeepLink`, `UpgradeAccountDeepLink`/`UpsellDeepLink`, `PromoCodeDeepLink` types and factory branches. Unknown links must fall through to existing "unhandled" behavior, not crash.
- `modules/features/settings/.../settings/SettingsFragmentPage.kt` — remove the Plus/upgrade row (line ~83) and the appearance plus badge (~212-216).
- `modules/features/settings/.../settings/AppearanceSettingsFragment.kt` — remove upgrade banner and locked-theme gating (~90, 122, 211-300); all themes become selectable.
- `modules/features/settings/.../settings/AdvancedSettingsPage.kt` + `AdvancedSettingsViewModel.kt` — remove the "Sync on Metered Networks" toggle.
- `modules/features/transcripts/.../TranscriptViewModel.kt` — remove `paywallOffer`, `isPaywallVisible`, `findPaywallOffer`, `SubscriptionPlans` usage (~79-81, 449-454, 496-518); `isPlusUser` stays (always true via Task 2). `TranscriptFragment.kt`/`TranscriptPage.kt` — remove paywall rendering.
- Upsell call sites — grep `OnboardingUpgradeSource` and `OnboardingLauncher.openOnboardingFlow` across all modules (known: `podcasts/.../PodcastAdapter.kt:856` BuyFolders icon, `podcasts/.../SuggestedFoldersViewModel.kt:115`, `settings/.../HeadphoneControlsSettingsFragment.kt:275`, `settings/.../WhatsNewFragment.kt:70`, player/banner/EOY viewmodels) and delete the upsell launch + locked-UI branches; the gated feature itself stays visible.
- `wear/.../MainActivity.kt:115-125` + `WearMainActivityViewModel.kt:85-91,191` — remove `RequirePlusScreen`/sign-in gating; boot to main UI.
- `tv/.../TvSettingsViewModel.kt:25`, `TvHomeViewModel` — remove `isLoggedIn` branches and auth navigation.
- `automotive/` — remove any `features.account`/`features.profile` imports (grep; build files handled in Task 4).
- `modules/features/endofyear/` and `modules/features/podcasts/` — remove their `features.account` imports/usages (grep each module for `pocketcasts.account`).
- `modules/features/player/` — remove chat entry points ONLY if they live behind paywall/sign-in checks here; the chat module itself is Stage B. (If chat entry is unconditional, leave it — Task 7/B handle the backend.)

**Interfaces:**
- Consumes: Task 2's permanent Plus state (no UI may branch on `isSignedOut` anymore).
- Produces: no module imports `au.com.shiftyjelly.pocketcasts.account`, `...pocketcasts.profile`, or `...pocketcasts.referrals` (verified by grep in Task 4).

- [ ] **Step 1:** Delete the listed files; remove the listed code from the listed files. Where a gated feature had a locked/upsell branch, delete the branch and keep the unlocked behavior.
- [ ] **Step 2:** Grep-verify no dangling references:

```bash
grep -rn "OnboardingUpgradeSource\|OnboardingLauncher\|OnboardingFlow\|AccountEncouragement\|TranscriptsPaywall\|RequirePlusScreen\|TvSignIn\|WatchSync" --include="*.kt" app automotive wear tv modules | grep -v "/build/"
grep -rn "import au.com.shiftyjelly.pocketcasts.\(account\|profile\|referrals\)" --include="*.kt" app automotive wear tv modules | grep -v "/build/"
```

Expected: only hits inside `modules/features/account|profile|referrals` themselves (deleted next task).
- [ ] **Step 3:** Compile the phone app: `./gradlew :app:compileDebugKotlin` — expected PASS. Then `:wear:compileDebugKotlin` and `:tv:compileDebugKotlin` (automotive compiled in Task 8 gate; compile it now too if fast).
- [ ] **Step 4:** Run affected module tests: `./gradlew :modules:features:transcripts:testDebugUnitTest :modules:features:settings:testDebugUnitTest :modules:services:deeplink:testDebugUnitTest` — fix or delete tests that covered removed UI (deleting a test for deleted behavior is correct).
- [ ] **Step 5:** `./gradlew spotlessApply` and commit:

```bash
git add -A
git commit -m "remove account, onboarding, upsell and paywall UI"
```

---

### Task 4: Delete account/profile/referrals/engage feature modules

**Files:**
- Delete: `modules/features/account/`, `modules/features/profile/`, `modules/features/referrals/`, `modules/features/engage/` (source trees; stale `build/` dirs handled in Task 8)
- Modify: `settings.gradle.kts` — remove the four `include` lines
- Modify: `app/build.gradle.kts:94,97,103,104`, `automotive/build.gradle.kts:82,87`, `wear/build.gradle.kts:130,133`, `modules/features/endofyear/build.gradle.kts:51`, `modules/features/podcasts/build.gradle.kts:76` — remove the `projects.modules.features.*` dependency lines
- Modify: `app/src/main/java/au/com/shiftyjelly/pocketcasts/PocketCastsApplication.kt:372` — remove `engageSdkBridge.registerIntegration()` and its field/import
- Modify: variant `AndroidManifest.xml` files — remove activities/services/receivers belonging to the deleted modules (grep manifests for `pocketcasts.account|profile|referrals|engage`)

**Interfaces:**
- Consumes: Task 3 left zero imports of these packages.
- Produces: the four modules no longer exist in the build.

- [ ] **Step 1:** Remove the manifest entries, Application registration line, gradle deps, and `settings.gradle.kts` includes; delete the four module directories.
- [ ] **Step 2:** `./gradlew :app:assembleDebug :wear:assembleDebug :tv:assembleDebug` — Expected: PASS. Fix stragglers (grep the build errors; they are all deletions of references Task 3 missed).
- [ ] **Step 3:** `./gradlew spotlessApply`, commit:

```bash
git add -A
git commit -m "delete account, profile, referrals and engage modules"
```

---

### Task 5: Stop all sync triggers

**Files:**
- Modify: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/refresh/RefreshPodcastsThread.kt:~254` — remove the `DataSyncProcess.sync()` call (podcast refresh itself stays). **Critical:** the not-logged-in path at `DataSyncProcess.kt:79-80` deletes marked playlists; removing the call is the fix, do not rely on early-exit.
- Modify: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/playback/PlaybackManager.kt` — remove `syncEpisodeProgress()` and the completion-sync call (`episodeSyncRxCompletable` / `syncManager.isLoggedIn()` gated block).
- Modify: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/playback/UpNextQueueImpl.kt:~483` — remove `UpNextSyncWorker` enqueue. Grep for other `UpNextSyncWorker`/`StarredSyncWorker` enqueue sites (wear/tv screens enqueue directly) and remove those too.
- Modify: scheduling sites for `SyncHistoryTask`, `SyncSettingsTask`, `EndOfYearSync` (grep `SyncHistoryTask\|SyncSettingsTask\|EndOfYearSync` outside their own files) — remove the schedules; keep `DataSyncProcess`/worker classes themselves (Stage B deletes them).
- Modify: `modules/services/repositories/.../podcast/UserEpisodeManager.kt:350,527` — disable `cloudAutoDownload`/`cloudAutoUpload` (the settings can stay in Stage A; the behavior must not run).

**Interfaces:**
- Consumes: nothing new.
- Produces: no code path invokes `DataSyncProcess`, `SyncHistoryTask`, `SyncSettingsTask`, `UpNextSyncWorker`, `StarredSyncWorker`, or cloud-file upload/download at runtime.

- [ ] **Step 1:** Write/extend a test asserting `DataSyncProcess` is not invoked from the refresh path: in the repositories module tests covering `RefreshPodcastsThread` (grep for an existing test file; if none exists, create `RefreshPodcastsThreadTest.kt` using the module's existing mock patterns) — verify `syncProcess.sync(...)` is never called during a refresh cycle.
- [ ] **Step 2:** Run it to verify it fails, then make the edits above.

Run: `./gradlew :modules:services:repositories:testDebugUnitTest --tests "*RefreshPodcastsThread*"`
Expected: FAIL before the edit, PASS after.

- [ ] **Step 3:** Grep-verify no runtime triggers remain:

```bash
grep -rn "DataSyncProcess\|UpNextSyncWorker\|StarredSyncWorker\|SyncHistoryTask\|SyncSettingsTask" --include="*.kt" app automotive wear tv modules | grep -v "/build/" | grep -v "src/test" | grep -v "repositories/sync/"
```

Expected: no hits outside the sync package itself and tests.
- [ ] **Step 4:** Run the repositories module tests: `./gradlew :modules:services:repositories:testDebugUnitTest` — fix breakages (delete tests for removed trigger behavior).
- [ ] **Step 5:** `./gradlew spotlessApply`, commit:

```bash
git add -A
git commit -m "stop all cloud sync triggers"
```

---

### Task 6: Remove Blaze ads and account/upgrade notifications

**Files:**
- Modify: `modules/features/shared/src/main/java/au/com/shiftyjelly/pocketcasts/shared/AppLifecycleObserver.kt:73-78` — remove `blazeAdsManager.updateAds()` from `onStart`.
- Delete: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/ads/BlazeAdsManagerImpl.kt` and the ads interface/DI binding (grep `BlazeAdsManager` for all references: settings toggles, feature modules showing banners); remove ad banner UI from settings/player where referenced. Keep `StaticServiceManager` itself (content API client).
- Modify: `modules/services/repositories/src/main/java/au/com/shiftyjelly/pocketcasts/repositories/notification/NotificationWorker.kt:70-84` — remove the `Sync`, `PlusUpsell`, `UpgradeNow`, and `Recommendations` notification types and their scheduling; KEEP daily-reminder and new-episode notification paths. Remove the corresponding entries from `NotificationType.kt` and `NotificationScheduler`/`NotificationSchedulerImpl` (grep for each removed type).
- Modify: `AppLifecycleObserver.setup()` (86-93 area) — remove re-engagement/trending-recommendations scheduling; keep feature-flag setup.
- Delete: `TrendingAndRecommendationsNotificationType` and its notification strings usage sites if now unreferenced (leave strings in localization module — translations are upstream-managed; only remove code references).
- Modify: `MainActivity.handleNewInstallOrUpgrade` — stop enabling offers/new-features notifications by default (keep what daily reminders need).

**Interfaces:**
- Consumes: Tasks 3-5 (no account UI left to nudge toward).
- Produces: no ads fetched, no account-related notifications scheduled.

- [ ] **Step 1:** Write/extend a `NotificationWorker` test (existing test file if present, else create) asserting that for a signed-in-Plus state with no account, none of `Sync`/`PlusUpsell`/`UpgradeNow`/`Recommendations` are scheduled while daily reminder still is.

Run: `./gradlew :modules:services:repositories:testDebugUnitTest --tests "*NotificationWorker*"`
Expected: FAIL before edits, PASS after.

- [ ] **Step 2:** Make the edits; run the notification tests and `:modules:features:shared:testDebugUnitTest`.
- [ ] **Step 3:** Grep-verify: `grep -rn "BlazeAdsManager\|PlusUpsell\|UpgradeNow\|TrendingAndRecommendations" --include="*.kt" app automotive wear tv modules | grep -v "/build/" | grep -v src/test` — Expected: no hits.
- [ ] **Step 4:** `./gradlew spotlessApply`, commit:

```bash
git add -A
git commit -m "remove Blaze ads and account nudges"
```

---

### Task 7: Cleanup and full verification gate

**Files:**
- Delete (untracked stale artifacts): `modules/services/analytics/build/`, `modules/services/analytics/testing/build/`, `modules/services/crashlogging/build/` — verify with `git status --porcelain` that they are untracked/ignored before deleting.
- Modify: `modules/services/preferences/src/main/java/au/com/shiftyjelly/pocketcasts/preferences/AccountConstants.kt:15` — remove `ANON_ID_KEY` and its use in `SettingsImpl.clearUserPreferences()` (grep first).
- Modify: `settings.gradle.kts:33` — remove the `includeGroup("com.automattic.tracks")` rule.

- [ ] **Step 1:** Delete stale build dirs and make the two cleanups above.
- [ ] **Step 2:** Full quality gate:

```bash
./gradlew spotlessCheck
./gradlew :app:testDebugUnitTest :modules:services:repositories:testDebugUnitTest :modules:services:preferences:testDebugUnitTest :modules:features:transcripts:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleDebugProd :automotive:assembleDebug :wear:assembleDebug :tv:assembleDebug
./gradlew aggregatedLintRelease
```

Expected: all PASS. Fix anything red (deletion stragglers).
- [ ] **Step 3:** Manual smoke (install `:app:assembleDebugProd` on a device/emulator): app opens with no account UI anywhere in settings/profile replacement, folders available, Plus themes selectable, no login prompts, no ads, no sync-nudge notifications. Note anything broken as a follow-up task rather than expanding this plan.
- [ ] **Step 4:** Commit:

```bash
git add -A
git commit -m "clean up account removal leftovers"
```

---

## Out of scope (deliberately)

- Deleting `modules/services/payment`, sync class internals, `SyncManager` guts, chat module → **Stage B plan**.
- Whisper transcripts → **Stage C plan**.
- `sync_status` Room columns → stay (no migration).
- Localization strings for removed UI → stay (translation-managed).