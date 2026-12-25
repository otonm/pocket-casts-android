package au.com.shiftyjelly.pocketcasts.preferences

// Kept because the sync API surface still passes an access token around (see SyncManager.getCacheTokenOrLogin).
// The app has no account, so no token is ever actually issued.
data class AccessToken(val value: String)
