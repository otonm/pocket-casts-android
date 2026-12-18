# Update settings screen — design

Date: 2026-12-18 · Status: approved in conversation (OT) · Size: small

## Intent

Expose update controls in the main settings list so users can choose how often
the app silently checks GitHub Releases for updates, whether to be notified,
and trigger a manual check. The "Check for updates" row currently in About is
removed so there is one home for update stuff.

## Goals

- "Update" row with icon above **Advanced** in the main settings list.
- New screen with three rows:
  1. **Check for updates** — reuses the existing check/available/download/error
     dialog flow (`CheckForUpdatesButton`) unchanged.
  2. **Update interval** — shows current choice; tap opens a dialog:
     daily / weekly / monthly / never.
  3. **Notify about updates** — switch.
- Interval governs the silent launch check: daily = 24h, weekly = 7d,
  monthly = 30d, never = skip. Notify toggle gates the update notification.
- Defaults: daily + notify on — identical to current behavior.

## Non-goals

- No changes to download/verify/install flow, CI, or the About page beyond
  removing the row.
- No analytics, no server sync of preferences, no automotive/wear changes.

## Constraints

- Follow existing settings patterns: `SettingRow` / `SettingRowToggle.Switch`,
  `BaseFragment` + `@HiltViewModel` + Compose page (mirroring
  `AdvancedSettingsFragment`). Material3, 120-char lines, spotless clean.
- Strings go to `modules/services/localization` only.
- Icons: images module per AGENTS.md (existing update icon reused/moved there).

## Approaches

- **A (chosen): selfupdate-module SharedPreferences.** The module already owns
  `selfupdate` SharedPreferences (last-check timestamp, notified version). Two
  more keys fit naturally; no changes to the shared `Settings` interface, no
  new module dependency.
- B: shared `Settings` DataStore interface (house pattern for app settings).
  Rejected: touches a 100+-property shared interface and makes selfupdate
  depend on preferences for two purely local settings. Not worth it.

## Design

- `UpdateCheckInterval` enum in selfupdate module: `DAILY`, `WEEKLY`,
  `MONTHLY`, `NEVER` with `maxAgeMillis` mapping (never = no silent check).
  Stored as string name.
- `SelfUpdatePreferences` class (selfupdate module, `@Singleton`): get/set for
  interval + notify flag over the existing SharedPreferences.
- `SelfUpdateManager.checkIfStale()` reads the configured interval instead of
  the hardcoded 24h default; `NEVER` skips the check.
- `UpdateNotifier.showUpdateAvailable()` returns early when notify is off.
- Settings UI: `UpdateRow` in `SettingsFragmentPage` (above `AdvancedRow`),
  `UpdateSettingsFragment` + `UpdateSettingsPage` + `UpdateSettingsViewModel`
  in the settings module. Interval dialog lists the four options with the
  current one marked; selecting writes through immediately.
- About page: remove the `CheckForUpdatesButton` row; strings that become
  unused are removed, the rest move to the new screen (names reused where they
  still fit).

## Builder's calls

- Exact icon asset and whether to add a new vector vs reuse an existing one.
- Dialog component choice for the interval picker (reuse house dialog
  components if a suitable multi-option one exists, else `SimpleDialog`-style
  list consistent with `CheckForUpdates`).
- Small unit test for the interval → maxAge mapping; ViewModel stays thin
  (no test) like `AdvancedSettingsViewModel`.