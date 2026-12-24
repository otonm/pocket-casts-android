# Account Removal — Stage B: delete dead plumbing

Date: 2026-12-24
Branch: `feature/account-removal-stage-b` (off `main` @ `38b26abc60`, which contains all of Stage A)
Spec: `docs/superpowers/specs/2026-12-22-account-removal-design.md` (§ Stage B)
Stage A: `docs/superpowers/plans/2026-12-22-account-removal-stage-a.md` (shipped)

Stage B deletes the billing, chat, and account-sync plumbing that Stage A orphaned.
The app is account-free and permanently signed-in-Plus; nothing in this stage may
change behaviour for a signed-out user (there is no longer a signed-in user).

## Global constraints

- Every task must leave the repo compiling on all five modules (`app`, `automotive`,
  `wear`, `tv` + library modules) with Kotlin warnings-as-errors, and the unit tests
  of every module it touches must pass. Commit only after its gate is green.
- Line length 120. `TODO` not `FIXME`. Run `./gradlew spotlessApply` before each
  commit if you reformatted; final gate runs `spotlessCheck`.
- Room: the ONLY schema change allowed in Stage B is dropping the two chat tables
  (migration 141 → 142). Do not touch `sync_status` columns or any other entity.
- Localization strings stay (upstream-managed via GlotPress); remove code
  references only.
- Do NOT touch: content API services (`PodcastCacheService` except its chat
  endpoints), self-update checker, `RefreshPodcastsThread` podcast-refresh path,
  `NotificationBroadcastReceiver`, `PodcastRefresher`/`PodcastRefresherImpl`,
  `CuratedPodcastsSyncWorker`, `HttpExceptionMessage.kt`, `LoginIdentity.kt`,
  `servers/sync/bookmark/` models.
- `UserManager` STAYS as a stub (spec decision: stub, not delete — ~15 production
  callers consume `getSignInState()`). Only its dead injections get removed.
- `SyncManager` Tier-1 feature surface STAYS (see Key decisions). Gut only the
  account + data-sync surface, per the spec wording.

## Build infrastructure

Builds run in docker container `pc-build-stagea` (image `pc-android-build:latest`),
which mounts this worktree at `/stagea` and the gradle home at `/gradle-home`.

Template (run detached, then poll the log — builds take 10–40 min on this host):

```bash
sudo docker exec -d pc-build-stagea sh -c 'cd /stagea && \
  GRADLE_USER_HOME=/gradle-home ./gradlew <TASKS> --console=plain --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" \
  -Dkotlin.daemon.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=512m" \
  -Dorg.gradle.parallel=false > /tmp/<name>.log 2>&1; echo "EXIT:$?" >> /tmp/<name>.log'
```

Then poll: `sudo docker exec pc-build-stagea sh -c 'tail -3 /tmp/<name>.log; grep "EXIT:" /tmp/<name>.log || echo RUNNING'`

- No `-x check*AarMetadata` exclusions are needed anymore (compileSdk 37.1 landed
  in Stage A, commit `f581a02a79`).
- NEVER run two gradle builds concurrently against `/stagea` (cache corruption).
- Root-owned build dirs (from container runs) need `sudo rm -rf` on the host.
- If KSP fails with "Number of loaded files in snapshots differs": stop the daemon
  (`./gradlew --stop`), `rm -rf /gradle-home/caches/9.9.4/transforms /stagea/.gradle`,
  re-run.

## Task 1 — move `SubscriptionTier` and `BillingCycle` into the model module

The payment module owns `SubscriptionTier` and `BillingCycle`
(`modules/services/payment/src/main/kotlin/au/com/shiftyjelly/pocketcasts/payment/Data.kt:400,406`),
but `modules/services/model`'s `Subscription.kt` imports both, and ~20 files across
8 modules import them. `SubscriptionPlatform` is already in `models.type` — the spec's
"move SubscriptionPlatform" is already done.

Steps:
1. Move both enums into `modules/services/model/src/main/java/au/com/shiftyjelly/pocketcasts/models/type/`
   (new `SubscriptionTier.kt` file is fine; keep them in package `au.com.shiftyjelly.pocketcasts.models.type`).
   Delete them from `Data.kt`. Keep `SubscriptionPlans`/`SubscriptionPlan` etc. in payment for now.
2. Update imports everywhere. Known importers (verify with grep for
   `payment.SubscriptionTier|payment.BillingCycle`):
   - model: `to/Story.kt`, `type/MembershipFeature.kt`, `type/SignInState.kt`, `type/Subscription.kt`
   - servers: `sync/SubscriptionModel.kt`
   - utils: `extensions/PaymentExtensions.kt`, `featureflag/FeatureFlag.kt`
   - repositories: `jobs/VersionMigrationsWorker.kt`
   - endofyear: `ui/CompletionRateStory.kt`, `ui/components/HeaderText.kt`, `ui/PlusInterstitialStory.kt`, `ui/YearVsYearStory.kt`
   - player: `view/chapters/ChaptersHeader.kt`
   - settings: `whatsnew/WhatsNewViewModel.kt`
   - compose: `components/UserAvatar.kt`, `images/SubscriptionBadge.kt`, `rearrange/MenuActionRearrange.kt`
   - ui: `helper/AppIcon.kt`
   - tv: `settings/TvSettingsModal.kt`
   - tests: `app/.../SignInStateTest.kt`, `endofyear/EndOfYearViewModelTest.kt`,
     `player/ShelfSharedViewModelTest.kt`, `podcasts/SuggestedFoldersPopupPolicyTest.kt`,
     `podcasts/PodcastsViewModelTest.kt`, `search/SearchHistoryViewModelTest.kt`,
     `model/MembershipTest.kt`, `model/SubscriptionTest.kt`, `preferences/SettingsImplTest.kt`,
     `repositories/fingerprint/FingerprintTimingManagerPlaybackTest.kt`,
     `repositories/fingerprint/GeneratedChapterSeekerTest.kt`, `repositories/podcast/ChapterManagerImplTest.kt`,
     `repositories/podcast/GeneratedChaptersAvailabilityTest.kt`, `repositories/podcast/GeneratedChaptersFixture.kt`,
     `repositories/transcript/TranscriptManagerTest.kt`, `repositories/whatsnew/WhatsNewMessageFilterTest.kt`,
     `servers/sync/SubscriptionModelTest.kt`, `utils/PaymentExtensionsTest.kt`, `utils/FeatureFlagTest.kt`,
     `tv/TvSettingsViewModelTest.kt`, `chat/ChatViewModelTest.kt` (chat dies in Task 3 — just fix the import)
3. Gate: `:app:compileDebugKotlin :automotive:compileDebugKotlin :wear:compileDebugKotlin :tv:compileDebugKotlin`
   + `:modules:services:model:testDebugUnitTest :modules:services:utils:testDebugUnitTest :modules:services:servers:testDebugUnitTest`.
4. Commit: `move subscription tier and billing cycle into model`

## Task 2 — delete the payment module and billing plumbing

Steps:
1. Delete `modules/services/payment` entirely (15 main + 11 test files).
2. Gradle cleanup:
   - `modules/services/repositories/build.gradle.kts:42` `api(projects.modules.services.payment)` — remove
   - `modules/services/utils/build.gradle.kts:29` — remove
   - `modules/features/transcripts/build.gradle.kts:25` — remove (no source imports; verify)
   - `settings.gradle.kts:83` `include(":modules:services:payment")` — remove
   - root `build.gradle.kts:82` Hilt `onUnusedDependencies` exclude entry — remove
   - leftover `api(libs.billing.ktx)` in `repositories/build.gradle.kts:25` and `model/build.gradle.kts:24`
     — neither module imports `com.android.billingclient` (verify with grep); remove both,
     and remove the catalog entries at `gradle/libs.versions.toml:22,74` if now unused.
3. Delete production billing classes in repositories:
   - `payment/PlayInAppMessages.kt`, `payment/LoggingPaymentListener.kt` (whole `repositories/payment/` pkg)
   - `subscription/MockAwarePurchaseApprover.kt`, `subscription/ServerPurchaseApprover.kt`
     (check what else is in `repositories/subscription/`; keep `SubscriptionManager`/`Impl` — Tier 1)
   - DI: `RepositoryProviderModule.kt` `provideLoggingListener` (:45), `providePaymentDataSource` (:51-57),
     any `MockBillingSettings` provider; `RepositoryModule.kt` `providePurchaseApprover` (:214)
4. `app/.../MainActivity.kt`: remove `PaymentClient` injection (:263) + `acknowledgePendingPurchases()` (:630),
   `PlayInAppMessages` injection (:266) + `show(...)` (:633), and their imports (:117, :142, :263, :266).
5. Settings developer page: remove `MockBillingSection.kt` and the `MockBillingConfig`/`MockBillingSettings`/
   `MockPurchaseOutcome`/`SubscriptionOffer` usage in `DeveloperPage.kt`, `DeveloperViewModel.kt`, `DeveloperFragment.kt`.
6. utils: delete `extensions/PaymentExtensions.kt` + its test (verify no remaining users of its helpers).
7. Delete the empty `modules/features/account/` directory (contains only a stale `build/` dir, not in settings.gradle).
8. Tests: delete `repositories/payment/PlayInAppMessagesTest.kt`, `repositories/subscription/MockAwarePurchaseApproverTest.kt`.
   All other test files only needed the Task-1 import fixes.
9. Gate: four-variant compile + `:modules:services:repositories:testDebugUnitTest
   :modules:services:utils:testDebugUnitTest :modules:services:model:testDebugUnitTest
   :modules:features:settings:testDebugUnitTest :modules:features:player:testDebugUnitTest`.
10. Commit: `remove the payment module and billing plumbing`

## Task 3 — delete episode chat (module, repository, server, Room, shelf entry points)

Steps:
1. Delete `modules/features/chat` (30 main + 8 test files + build.gradle.kts);
   `settings.gradle.kts:59` include; `modules/features/player/build.gradle.kts:84` dependency.
2. Delete `repositories/chat/` (13 files) + its 4 tests; `RepositoryModule.kt` `providesChatManager` (:139) + imports (:12-13).
3. servers: delete `podcast/EpisodeChatModels.kt`; remove chat endpoints from `PodcastCacheService.kt:129-139`;
   remove `episodeChat`/`episodeChatStarterQuestions` from `PodcastCacheServiceManager.kt:23-24` + Impl :86-97.
4. Room (the one allowed schema change):
   - Delete `EpisodeChatDao.kt`, entities `EpisodeChat.kt`/`EpisodeChatMessage.kt`, `to/EpisodeChatHistoryItem.kt`
   - `ModelModule.kt:86` provider; `AppDatabase.kt` entities (:114-115) + `episodeChatDao()` (:172)
   - Bump version 141 → 142; add `MIGRATION_141_142` dropping `episode_chats` and `episode_chat_messages`;
     register it in the migration list. Keep `MIGRATION_139_140` (historical).
   - androidTest: delete `EpisodeChatDaoTest.kt`; in `AppDatabaseTest.kt` remove the chat migration test
     (:285-304) — optionally add a 141→142 drop test following repo convention.
5. Shelf entry points:
   - `preferences/model/ShelfRowItem.kt`: remove `ShelfItem.EpisodeChat` (:43-46) and `ShelfRowItem.EpisodeChat`.
     Safe for persisted prefs: `SettingsImpl.kt:128` decodes via `mapNotNull(ShelfItem::fromId)` — unknown ids filter out.
   - `SettingsImpl.kt`: `newShelfItemPositions` EpisodeChat entry (:94), default shelf ordering (:1554-1566 area),
     the three UserSettings (`episodeChatTooltipDismissed`, `episodeChatBetaSheetSeen`, `episodeChatSurveySeen`)
     + their `Settings.kt` interface declarations.
   - player UI: `ShelfSharedViewModel.kt` (`EpisodeChatAccess` import :5 + logic :133-134, 173, 425-444, 477-480, 527-530),
     `ShelfViewModel.kt` (:54, 66, 146-148), `view/shelf/MenuShelfItems.kt` (:67, 101, 120), `PlayerShelf.kt:93`,
     `ShelfBottomSheet.kt:81`, `ShelfBottomSheetPage.kt`, `ShelfItemRow.kt`,
     `PlayerHeaderFragment.kt` `showEpisodeChat()` (:467-486) + imports (:80-81).
   - developer: `DeveloperFragment.kt:57`, `DeveloperPage.kt` (:58, 142, 409-415, 499), `DeveloperViewModel.kt` `resetEpisodeChatSurvey` (:230-231).
   - androidTest `AdvancedSettingsTest.kt`: remove `ShelfItem.EpisodeChat` references (:104-146).
6. `UserManagerImpl`: remove the unused `Lazy<ChatManager>` injection (`UserManager.kt:9,57`).
7. Tests: delete chat tests (module's 8 + repositories' 4); update `ShelfSharedViewModelTest.kt`, `ShelfViewModelTest.kt`.
8. Gate: four-variant compile + `:modules:services:model:testDebugUnitTest :modules:services:repositories:testDebugUnitTest
   :modules:features:player:testDebugUnitTest :modules:features:settings:testDebugUnitTest`.
9. Commit: `remove episode chat`

## Task 4 — delete the dead sync orchestrator, workers, and authenticator

All of this is already dead in production (Stage A removed the last trigger):
`DataSyncProcess` has zero production instantiations (`RefreshPodcastsThreadTest` asserts it).

Steps:
1. Delete `repositories/sync/data/`: `DataSyncProcess.kt` + `PodcastSync.kt`, `FoldersSync.kt`, `EpisodeSync.kt`,
   `PlaylistSync.kt`, `BookmarkSync.kt`, `DeviceSync.kt`, `MissingEpisodesSync.kt`.
2. Delete workers: `SyncHistoryTask.kt`, `StarredSyncWorker.kt` + `StarredSync.kt`, `UpNextSyncWorker.kt` + `UpNextSync.kt`,
   `servers/sync/SyncSettingsTask.kt`. (No manifest entries; no WorkerFactory remains.)
3. Delete: `PocketCastsAccountAuthenticator.kt`, `TokenErrorNotification.kt`, `PocketCastsSyncException.kt`,
   `DeviceAuthState.kt`, `LoginResult.kt`.
4. Tests to delete: `SyncHistoryTaskTest`, `UpNextSyncTest`, `StarredSyncTest`, `data/BookmarkSyncTest`,
   `DeviceAuthStateTest`, `PocketCastsAccountAuthenticatorTest`, `servers/sync/SyncSettingsTaskTest`.
   `RefreshPodcastsThreadTest`: remove the `DataSyncProcess` `mockConstruction` references (:8, 64, 75) —
   keep the rest of the test.
5. Remove the `SyncManager`/`SyncManagerImpl` methods that ONLY the deleted code called
   (interface + impl + `SyncServiceManager`/`SyncService` counterparts where they become orphaned):
   `historySync`, `getBookmarksOrThrow`, `getStarredEpisodesOrThrow`, `upNextSync`, `upNextSyncProtobuf`,
   `getLastSyncAtOrThrow`, `getHomeFolderOrThrow`, `getPlaylistsOrThrow`, `getEpisodesOrThrow`,
   `syncUpdateOrThrow`, `namedSettings` (+ drop `NamedSettingsCaller` from `SyncManager`),
   `SyncSettingsTask`-related service methods.
   KEEP `NotificationBroadcastReceiver`, `PodcastRefresher`/`Impl` (live, unrelated to accounts).
6. Gate: four-variant compile + `:modules:services:repositories:testDebugUnitTest :modules:services:servers:testDebugUnitTest`.
7. Commit: `remove the dead sync orchestrator and workers`

## Task 5 — remove the account auth surface and gut SyncManager

Steps:
1. Delete `SyncAccountManager.kt` + `SyncAccountManagerImpl.kt`, `servers/sync/TokenHandler.kt`,
   `TokenErrorNotification` (if not already gone in Task 4), auth endpoint models:
   `servers/sync/login/`, `servers/sync/register/`, `servers/sync/forgotpassword/`,
   `servers/sync/exception/RefreshTokenExpiredException.kt`, `TokenErrorResponse.kt`, `NamedSettings.kt`.
   KEEP `HttpExceptionMessage.kt` (used by `UploadEpisodeTask`) and `LoginIdentity.kt` (NetworkModule Moshi).
2. Interceptors: delete `UserFileAuthInterceptor.kt` + tests (`UserFileAuthInterceptorTest`, `TokenInterceptorTest`);
   remove `InterceptorModule.provideTokenInterceptor` (:106) and `provideUserFileAuthInterceptor` (:144)
   and strip both interceptors from the Retrofit builders. Verify no content-API client is affected.
3. DI: `RepositoryProviderModule` `provideTokenHandler` (:32) + `provideAccountManager` (:76);
   `UserManagerImpl`: remove the unused `syncManager` injection.
4. `SyncManagerImpl.isLoggedIn()` (:125) currently delegates to `syncAccountManager.isLoggedIn()`.
   Replace with a documented constant: `override fun isLoggedIn(): Boolean = false` — the app has no account;
   every Tier-1 caller gates on this and becomes a runtime no-op (intended).
5. Delete Tier-2/Tier-3 `SyncManager` methods (~46 zero-caller methods: all login/token/device/sonos/email/
   password/promo/feedback/web-feed methods, `getFilters`, `getBookmarks`, the `UserEpisodeManager` cloud-file
   surface `getFiles`/`uploadFileToServer`/`postFiles`/`getUserEpisode`/`getFileUsage`/`deleteImageFromServer`/
   `deleteFromServer`/`getFileUploadStatus` — verify `UserEpisodeManager`'s own dead entry points go too,
   keeping `getPlaybackUrl`/`getSignedPlaybackUrl` which have live indirect callers) from the interface, impl,
   `SyncService`, and `SyncServiceManager`.
6. Delete `preferences/AccountConstants.kt` (only the sync package + deleted androidTest referenced it).
   Check `NetworkModule` for Moshi registrations of `AccessToken.Adapter`/`RefreshToken.Adapter`/`SignInType`
   and remove them with it; if `SignInState` (model) still needs a type, keep what it needs and note it.
7. Delete the unreachable Wear login screen: `wear/.../LoggingInScreen*.kt` + `LoggingInScreenViewModelTest`
   (not referenced by Wear `MainActivity` navigation — verify before deleting).
8. Tests: delete `SyncAccountManagerImplTest`, androidTest `servers/account/SyncAccountTest`;
   update the 14 files that mock `SyncManager` (drop removed-method stubs/verifies):
   `UserManagerImplTest` (overlap file — also loses the syncManager mock), `EndOfYearSyncImplTest`,
   `UpNextQueueImplInsertAtTest`, `UpNextQueueImplPlayNowTest`, `UserEpisodeManagerImplTest`,
   `ReferralManagerImplTest`, `WhatsNewManagerImplTest`, `RefreshPodcastsThreadTest` (if touched),
   `ChatViewModelTest`/`ShelfSharedViewModelTest` (gone with chat), `StatsViewModelTest`,
   `Playback2026ViewModelTest`. `SyncServiceManagerScopeTest`/`SyncServiceManagerWhatsNewTest`: keep the parts
   testing kept methods, delete the rest.
9. Gate: four-variant compile + `:modules:services:repositories:testDebugUnitTest :modules:services:servers:testDebugUnitTest
   :modules:services:preferences:testDebugUnitTest :modules:features:podcasts:testDebugUnitTest
   :modules:features:search:testDebugUnitTest :modules:features:transcripts:testDebugUnitTest` + wear tests.
10. Commit: `remove account auth and sync plumbing`

## Task 6 — cleanup and full verification gate

1. `./gradlew spotlessCheck` (fix-forward with `spotlessApply` if needed).
2. Full unit tests: `:app:testDebugUnitTest :automotive:testDebugUnitTest :wear:testDebugUnitTest :tv:testDebugUnitTest`
   + `:modules:services:repositories:testDebugUnitTest :modules:services:model:testDebugUnitTest
   :modules:services:servers:testDebugUnitTest :modules:services:utils:testDebugUnitTest
   :modules:services:preferences:testDebugUnitTest` + feature-module tests for everything touched.
3. `:app:assembleDebug :app:assembleDebugProd :automotive:assembleDebug :wear:assembleDebug :tv:assembleDebug
   aggregatedLintRelease` (no exclusions).
4. Grep sweep for dangling references: `payment\.`, `PaymentClient`, `PlayInAppMessages`, `EpisodeChat`,
   `ChatManager`, `SyncAccountManager`, `TokenHandler`, `DataSyncProcess`, `SyncHistoryTask`,
   `UpNextSyncWorker`, `StarredSyncWorker`, `PocketCastsAccountAuthenticator`, `AccountConstants`,
   `billingclient` — expect zero hits outside `*/build/*`.
5. Commit any fix-forward: `stage B cleanup` (only if there are changes).

## Key decisions

- **`UserManager` stays as a stub.** ~15 production files call `getSignInState()`; deleting it is a
  feature-surface change, not dead-plumbing deletion. Only dead injections (`Lazy<ChatManager>`, `syncManager`) go.
- **`SyncManager` Tier-1 feature surface stays** (ratings, stats, referrals, What's-New, EOY, playback-2026,
  subscription status/purchase, cache tokens, cloud playback URLs). The spec scopes Stage B to the
  "account+data-sync surface". Those callers mostly gate on `isLoggedIn()`; with the stub returning `false`
  they are runtime no-ops. Removing the feature managers/UI themselves is a later stage.
- **`isLoggedIn()` becomes `false`.** It delegated to `SyncAccountManagerImpl`, which is deleted.
- **Room migration 141 → 142** drops the two chat tables. This is the only schema change in Stage B.
- **Shelf persistence is safe**: stored shelf ids decode via `mapNotNull(ShelfItem::fromId)`, so a stale
  `EpisodeChat` id in prefs is filtered out.
- **Interceptors go, not stubbed**: with no account there is no token to attach; the sync feature retrofit
  loses its auth headers, but those calls are unreachable behind `isLoggedIn() == false`.

## Out of scope (deliberately)

- Tier-1 feature managers + their UI (ratings/stats/referrals/EOY/What's-New/subscription) → later stage.
- `UserManager` deletion → later stage, after its callers are re-homed.
- `sync_status` Room columns → stay (no migration).
- Localization strings for removed UI → stay (translation-managed).
- Whisper transcripts → Stage C.

## Verification

Per-task gates above; final gate = Task 6. Manual smoke (human): fresh install → podcasts tab,
no login/chat/rating prompts fire, playback + downloads work, notification settings intact.