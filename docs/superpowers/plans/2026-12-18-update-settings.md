# Update Settings Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an "Update" settings entry (icon, above Advanced) with a check-interval picker (daily/weekly/monthly/never), a notify toggle, and the existing manual check flow; remove the About-page check row.

**Architecture:** Interval + notify flag live in the selfupdate module's existing `selfupdate` SharedPreferences behind a small `SelfUpdatePreferences` class. `SelfUpdateManager.checkIfStale()` reads the interval (NEVER skips); `UpdateNotifier` gates on the flag. The settings screen follows the `AdvancedSettingsFragment` pattern (BaseFragment + HiltViewModel + Compose page) and reuses `CheckForUpdatesButton` (moved, not rewritten).

**Tech Stack:** Kotlin, Jetpack Compose (Material2 in this module), Hilt, SharedPreferences, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-18-update-settings-design.md`

## Global Constraints

- Builds run in Docker via `./docker/android-build/verify-baseline.sh <gradle tasks>` (host has no Java).
- Never chain `spotlessApply`/`spotlessCheck` with compile tasks in one invocation (KSP cache corruption trap). If `kspDebugKotlin` fails with "Number of loaded files in snapshots differs": `find . -path "*/build/kspCaches" -type d -exec rm -rf {} +`.
- Strings: English only, in `modules/services/localization/src/main/res/values/strings.xml`.
- 120-char lines; `spotlessCheck` must pass; new Compose files need the `@Composable` import; Material2 components in the settings module (not yet migrated to Material3).
- Branch: `feature/self-update` (already pushed; PR #9 open).

## Review Focus

- Stored interval string is corrupt/unknown (e.g. after a downgrade) → must fall back to DAILY, never crash or silently disable checks. Pinned by `UpdateCheckIntervalTest.fromName` (Task 1).
- Interval NEVER → the silent launch check must make no network call and post no notification. Pinned by `UpdateCheckInterval.NEVER.maxAgeMillis == null` (Task 1) + the early return in `checkIfStale` (Task 1, reviewed).
- Notify OFF → no notification even when an update is found. One-line gate at the top of `UpdateNotifier.showUpdateAvailable` (Task 1); no JVM test without Robolectric — verify on device during smoke test.
- Interval changed → the row's secondary text and the dialog's selected radio must reflect the new value immediately (StateFlow-backed, Task 2).
- About page after row removal → renders and previews without the `selfUpdateManager` parameter (Task 2, compile + existing `@Preview`).

---

### Task 1: selfupdate module — interval enum, preferences, wiring

**Files:**
- Create: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpdateCheckInterval.kt`
- Create: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/SelfUpdatePreferences.kt`
- Create: `modules/services/selfupdate/src/test/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpdateCheckIntervalTest.kt`
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/SelfUpdateManager.kt` (constructor + `checkIfStale` + companion)
- Modify: `modules/services/selfupdate/src/main/java/au/com/shiftyjelly/pocketcasts/selfupdate/UpdateNotifier.kt` (constructor + early return)

**Interfaces:**
- Consumes: existing `UpdateState`, SharedPreferences file `"selfupdate"` (keys `last_successful_check`, `notified_version` already exist).
- Produces (Task 2 relies on these exact names):
  - `enum class UpdateCheckInterval(val maxAgeMillis: Long?)` with entries `DAILY`, `WEEKLY`, `MONTHLY`, `NEVER`; companion `fun fromName(name: String?): UpdateCheckInterval` (null/unknown → `DAILY`).
  - `@Singleton class SelfUpdatePreferences @Inject constructor(@ApplicationContext context: Context)` with `fun getInterval(): UpdateCheckInterval`, `fun setInterval(interval: UpdateCheckInterval)`, `fun isNotifyEnabled(): Boolean` (default `true`), `fun setNotifyEnabled(enabled: Boolean)`.
  - `SelfUpdateManager.checkIfStale(): UpdateState?` — no parameters anymore (the `maxAgeMillis` parameter and `DEFAULT_CHECK_MAX_AGE_MILLIS` constant are removed; `PocketCastsApplication` calls it with no args, so the call site is unchanged).

- [x] **Step 1: Write the failing test**

Create `UpdateCheckIntervalTest.kt`:

```kotlin
class UpdateCheckIntervalTest {

    @Test
    fun `max age maps to the configured interval`() {
        assertEquals(24 * 60 * 60 * 1000L, UpdateCheckInterval.DAILY.maxAgeMillis)
        assertEquals(7 * 24 * 60 * 60 * 1000L, UpdateCheckInterval.WEEKLY.maxAgeMillis)
        assertEquals(30 * 24 * 60 * 60 * 1000L, UpdateCheckInterval.MONTHLY.maxAgeMillis)
        assertNull(UpdateCheckInterval.NEVER.maxAgeMillis)
    }

    @Test
    fun `fromName round-trips every entry`() {
        UpdateCheckInterval.entries.forEach {
            assertEquals(it, UpdateCheckInterval.fromName(it.name))
        }
    }

    @Test
    fun `fromName falls back to daily for null or unknown values`() {
        assertEquals(UpdateCheckInterval.DAILY, UpdateCheckInterval.fromName(null))
        assertEquals(UpdateCheckInterval.DAILY, UpdateCheckInterval.fromName("hourly"))
    }
}
```

- [x] **Step 2: Run test to verify it fails**

Run: `./docker/android-build/verify-baseline.sh :modules:services:selfupdate:testDebugUnitTest`
Expected: FAIL — unresolved `UpdateCheckInterval`.

- [x] **Step 3: Implement `UpdateCheckInterval`**

```kotlin
package au.com.shiftyjelly.pocketcasts.selfupdate

/** How often the silent launch check may hit GitHub. NEVER disables it. */
enum class UpdateCheckInterval(val maxAgeMillis: Long?) {
    DAILY(24 * 60 * 60 * 1000L),
    WEEKLY(7 * 24 * 60 * 60 * 1000L),
    MONTHLY(30 * 24 * 60 * 60 * 1000L),
    NEVER(null),
    ;

    companion object {
        fun fromName(name: String?): UpdateCheckInterval = entries.firstOrNull { it.name == name } ?: DAILY
    }
}
```

- [x] **Step 4: Implement `SelfUpdatePreferences`**

`@Singleton`, injects `@ApplicationContext context: Context`, uses `context.getSharedPreferences("selfupdate", Context.MODE_PRIVATE)` (same file the manager and notifier already use). Keys: `"update_interval"` (string, via `UpdateCheckInterval.fromName`), `"notify_enabled"` (boolean, default `true`). Methods per the Interfaces block. No Flow — plain get/set; the ViewModel owns reactive state.

- [x] **Step 5: Run test to verify it passes**

Run: `./docker/android-build/verify-baseline.sh :modules:services:selfupdate:testDebugUnitTest`
Expected: PASS (3 new tests + existing 26).

- [x] **Step 6: Wire `SelfUpdateManager.checkIfStale`**

Inject `SelfUpdatePreferences` (constructor). Replace the signature and body opening:

```kotlin
suspend fun checkIfStale(): UpdateState? {
    val maxAge = preferences.getInterval().maxAgeMillis ?: return null
    val timestampPreferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (now - timestampPreferences.getLong(KEY_LAST_SUCCESSFUL_CHECK, 0) < maxAge) {
        return _lastCheck.value
    }
    ...
```

(Keep the rest of the existing body — including `timestampPreferences.edit().putLong(...)` on success. Delete `DEFAULT_CHECK_MAX_AGE_MILLIS` from the companion. First `grep -rn "checkIfStale" --include=*.kt` to confirm the only caller is `PocketCastsApplication`.)

- [x] **Step 7: Gate `UpdateNotifier`**

Inject `SelfUpdatePreferences`; first line of `showUpdateAvailable`:

```kotlin
if (!preferences.isNotifyEnabled()) {
    return
}
```

- [x] **Step 8: Verify + commit**

Run: `./docker/android-build/verify-baseline.sh :modules:services:selfupdate:testDebugUnitTest` then, as its own invocation, `./docker/android-build/verify-baseline.sh spotlessCheck`. Both BUILD SUCCESSFUL.

```bash
git add modules/services/selfupdate
git commit -m "Self-update: configurable check interval and notify preference"
```

---

### Task 2: settings screen — Update row, fragment, page, viewmodel, About cleanup

**Files:**
- Create: `modules/features/settings/src/main/res/drawable/settings_update.xml`
- Create: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/UpdateSettingsFragment.kt`
- Create: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/UpdateSettingsPage.kt`
- Create: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/UpdateSettingsViewModel.kt`
- Move: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/about/CheckForUpdates.kt` → `.../settings/update/CheckForUpdates.kt` (package line only: `au.com.shiftyjelly.pocketcasts.settings.update`; no other content change)
- Modify: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/SettingsFragmentPage.kt` (new `UpdateRow` item above the `AdvancedRow` item at ~line 128 + private composable near `AdvancedRow` at ~line 303)
- Modify: `modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/about/AboutFragment.kt` (remove the check row)
- Modify: `modules/services/localization/src/main/res/values/strings.xml` (add strings after the existing `settings_about_*` update block, ~line 2023)

**Interfaces:**
- Consumes (Task 1): `UpdateCheckInterval` (entries + `maxAgeMillis`), `SelfUpdatePreferences` (`getInterval`/`setInterval`/`isNotifyEnabled`/`setNotifyEnabled`), `SelfUpdateManager` (unchanged public API).
- Produces: `UpdateSettingsFragment()` (no-arg, `@AndroidEntryPoint`, openable via `(activity as? FragmentHostListener)?.addFragment(...)`); strings `settings_title_update`, `settings_update_interval`, `settings_update_interval_daily`, `settings_update_interval_weekly`, `settings_update_interval_monthly`, `settings_update_interval_never`, `settings_update_notify`.

- [x] **Step 1: Add strings**

Append to `strings.xml` (after `update_notification_message`):

```xml
<string name="settings_title_update">Update</string>
<string name="settings_update_interval">Update interval</string>
<string name="settings_update_interval_daily">Daily</string>
<string name="settings_update_interval_weekly">Weekly</string>
<string name="settings_update_interval_monthly">Monthly</string>
<string name="settings_update_interval_never">Never</string>
<string name="settings_update_notify">Notify about updates</string>
```

Keep all existing `settings_about_check_for_updates` / `..._checking_for_updates` / `..._update_available*` / `..._downloading` / `..._up_to_date` / `..._update_error` / `..._download_failed` / `..._install` strings — `CheckForUpdatesButton` still uses them.

- [x] **Step 2: Add the row icon**

Create `settings_update.xml` in the settings module drawable dir, same wrapper pattern as `settings_advanced.xml` (`android:tint="#000000"`, 24dp, white path), reusing the download-arrow path from the selfupdate notification icon:

```xml
<vector android:height="24dp" android:tint="#000000"
    android:viewportHeight="24" android:viewportWidth="24"
    android:width="24dp" xmlns:android="http://schemas.android.com/apk/res/android">
    <path android:fillColor="@android:color/white" android:pathData="M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z"/>
</vector>
```

- [x] **Step 3: Move `CheckForUpdates.kt`**

`git mv modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/about/CheckForUpdates.kt modules/features/settings/src/main/java/au/com/shiftyjelly/pocketcasts/settings/update/CheckForUpdates.kt` and change only the package declaration to `au.com.shiftyjelly.pocketcasts.settings.update`. The composable stays `CheckForUpdatesButton(selfUpdateManager: SelfUpdateManager)` with identical behavior.

- [x] **Step 4: Create `UpdateSettingsViewModel`**

Mirror `AdvancedSettingsViewModel` (`@HiltViewModel`, `MutableStateFlow(initState())`, re-read after each write):

```kotlin
@HiltViewModel
class UpdateSettingsViewModel @Inject constructor(
    private val preferences: SelfUpdatePreferences,
) : ViewModel() {

    private val mutableState = MutableStateFlow(initState())
    val state: StateFlow<State> = mutableState

    private fun initState() = State(
        interval = preferences.getInterval(),
        notifyEnabled = preferences.isNotifyEnabled(),
        onIntervalChange = {
            preferences.setInterval(it)
            updateIntervalState()
        },
        onNotifyChange = {
            preferences.setNotifyEnabled(it)
            updateNotifyState()
        },
    )

    private fun updateIntervalState() { mutableState.value = mutableState.value.copy(interval = preferences.getInterval()) }
    private fun updateNotifyState() { mutableState.value = mutableState.value.copy(notifyEnabled = preferences.isNotifyEnabled()) }

    data class State(
        val interval: UpdateCheckInterval,
        val notifyEnabled: Boolean,
        val onIntervalChange: (UpdateCheckInterval) -> Unit,
        val onNotifyChange: (Boolean) -> Unit,
    )
}
```

- [x] **Step 5: Create `UpdateSettingsPage`**

Structure mirrors `AdvancedSettingsPage`: `ThemedTopAppBar(title = stringResource(LR.string.settings_title_update), onNavigationClick = onBackPress)` + `LazyColumn(contentPadding = PaddingValues(bottom = bottomInset))` with:

1. `item { CheckForUpdatesButton(selfUpdateManager = selfUpdateManager) }` — the moved composable, unchanged.
2. `item { SettingSection(indent = false) { IntervalRow(...); NotifyRow(...) } }`:
   - `IntervalRow`: `SettingRow(primaryText = stringResource(LR.string.settings_update_interval), secondaryText = <current interval label>, modifier = Modifier.clickable { showIntervalDialog = true })`. Label resolution: a private `@Composable fun UpdateCheckInterval.label(): String` with a `when` over the four entries mapping to `LR.string.settings_update_interval_daily/weekly/monthly/never`.
   - Dialog: `if (showIntervalDialog) RadioDialog(title = stringResource(LR.string.settings_update_interval), options = UpdateCheckInterval.entries.map { it to it.label() }, savedOption = state.interval, onSave = state.onIntervalChange, onDismissRequest = { showIntervalDialog = false })` (`RadioDialog` is in `au.com.shiftyjelly.pocketcasts.compose.components.Dialog`).
   - `NotifyRow`: exact pattern of `SyncOnMeteredRow` in `AdvancedSettingsPage.kt:110-126` — `SettingRow(primaryText = stringResource(LR.string.settings_update_notify), toggle = SettingRowToggle.Switch(state.notifyEnabled), indent = false, modifier = modifier.toggleable(value = state.notifyEnabled, role = Role.Switch, onValueChange = state.onNotifyChange))`.
- Signature: `fun UpdateSettingsPage(viewModel: UpdateSettingsViewModel, selfUpdateManager: SelfUpdateManager, onBackPress: () -> Unit, bottomInset: Dp)`. Include a `@Preview` like `AdvancedSettingsPreview` (construct the ViewModel is not possible — instead preview `UpdateSettingsPage` with a fake: simplest is to make the preview call the private row composables, or skip preview if constructing state is awkward; builder's call, keep it compiling).

- [x] **Step 6: Create `UpdateSettingsFragment`**

Clone `AdvancedSettingsFragment` (read it first): `@AndroidEntryPoint`, `@Inject lateinit var settings: Settings` (for `bottomInset`), `@Inject lateinit var selfUpdateManager: SelfUpdateManager`, `private val viewModel: UpdateSettingsViewModel by viewModels()`, `onCreateView` = `contentWithoutConsumedInsets { ... AppThemeWithBackground(theme.activeTheme) { UpdateSettingsPage(viewModel, selfUpdateManager, onBackPress = { activity?.onBackPressedDispatcher?.onBackPressed() }, bottomInset = bottomInset.value.pxToDp(LocalContext.current).dp) } }`.

- [x] **Step 7: Add the main-list row**

In `SettingsFragmentPage.kt`: insert an `item { UpdateRow(onClick = { openFragment(UpdateSettingsFragment()) }) }` directly **before** the existing `AdvancedRow` item (~line 128), and add the private composable next to `AdvancedRow`:

```kotlin
@Composable
private fun UpdateRow(onClick: () -> Unit) {
    SettingRow(
        primaryText = stringResource(LR.string.settings_title_update),
        icon = painterResource(SR.drawable.settings_update),
        modifier = Modifier.rowModifier(onClick),
    )
}
```

- [x] **Step 8: Remove the About row**

In `AboutFragment.kt`: delete the `@Inject lateinit var selfUpdateManager: SelfUpdateManager` field, the `selfUpdateManager = selfUpdateManager` argument, the `AboutPage` parameter `selfUpdateManager: SelfUpdateManager? = null`, the `item { if (selfUpdateManager != null) { CheckForUpdatesButton(...) } }` block (~lines 273-277), and the now-unused `SelfUpdateManager` import. `AboutPagePreview` needs no change (parameter had a default).

- [x] **Step 9: Verify + commit**

Run: `./docker/android-build/verify-baseline.sh :modules:features:settings:compileDebugKotlin` → BUILD SUCCESSFUL. Then own invocation: `./docker/android-build/verify-baseline.sh spotlessCheck` → BUILD SUCCESSFUL. (If KSP snapshot error appears, clear `kspCaches` per Global Constraints and retry.)

```bash
git add modules/features/settings modules/services/localization
git commit -m "Settings: Update screen with check interval, notify toggle, manual check"
```

---

### Task 3: full verification

**Files:**
- Modify: `docs/superpowers/plans/2026-12-18-self-update.md` (note the follow-up), plan checkboxes for this plan.

**Interfaces:**
- Consumes: everything from Tasks 1-2.

- [x] **Step 1: App + module checks**

Run: `./docker/android-build/verify-baseline.sh :app:compileDebugKotlin :modules:services:selfupdate:testDebugUnitTest` → BUILD SUCCESSFUL (confirms the unchanged `checkIfStale()` call site in `PocketCastsApplication` and all module tests).

- [x] **Step 2: Lint**

Run: `./docker/android-build/verify-baseline.sh :app:lintRelease` → BUILD SUCCESSFUL, 0 errors in `app/build/reports/lint-results-release.txt` (`grep -c "Error:"` → 0). New UI code is the likely lint target (NewApi, LocalContextGetResourceValueCall patterns from the previous round); fix any findings the same way.

- [x] **Step 3: Commit + push**

```bash
git add docs/superpowers/plans
git commit -m "Plan: update settings screen tasks complete"
git push
```

PR #9 picks up the new commits automatically.