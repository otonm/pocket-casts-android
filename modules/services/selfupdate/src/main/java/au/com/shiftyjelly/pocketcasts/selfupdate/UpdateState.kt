package au.com.shiftyjelly.pocketcasts.selfupdate

/** Result of a single update check. Never thrown; failures are [Error]. */
sealed interface UpdateState {

    data object UpToDate : UpdateState

    data class Available(val update: UpdateInfo) : UpdateState

    data class Error(val message: String) : UpdateState
}

/** A GitHub release newer than the installed version. */
data class UpdateInfo(
    val versionName: String,
    val tagName: String,
    val apkName: String,
    val apkDownloadUrl: String,
    /** Expected SHA-256 hex digest from the release asset's `digest`, when GitHub provides one. */
    val sha256: String?,
    /** URL of a sibling `.sha256` asset, used when [sha256] is absent. */
    val checksumUrl: String?,
)
