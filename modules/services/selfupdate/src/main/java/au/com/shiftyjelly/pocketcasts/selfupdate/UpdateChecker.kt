package au.com.shiftyjelly.pocketcasts.selfupdate

import au.com.shiftyjelly.pocketcasts.selfupdate.github.GitHubReleasesApi
import au.com.shiftyjelly.pocketcasts.selfupdate.github.model.AssetResponse
import kotlinx.coroutines.CancellationException

/**
 * Maps the latest GitHub release to an [UpdateState] by comparing its tag against
 * [installedVersion]. Never throws: any failure (network, HTTP status, malformed
 * payload, missing APK asset) becomes [UpdateState.Error]. Coroutine cancellation
 * is rethrown, not converted to an Error.
 */
class UpdateChecker(
    private val api: GitHubReleasesApi,
    private val owner: String,
    private val repo: String,
    private val installedVersion: String,
) {

    suspend fun check(): UpdateState {
        return try {
            val release = api.latestRelease(owner, repo)
            val apk = release.assets.firstOrNull { it.isApk }
            val tagName = release.tagName
            when {
                tagName == null || apk == null -> UpdateState.Error("Latest release has no APK asset")

                !VersionComparator.isNewer(tagName, installedVersion) -> UpdateState.UpToDate

                else -> UpdateState.Available(
                    UpdateInfo(
                        versionName = tagName.removePrefix("v").removePrefix("V"),
                        tagName = tagName,
                        apkName = apk.name.orEmpty(),
                        apkDownloadUrl = apk.browserDownloadUrl.orEmpty(),
                        sha256 = apk.digest?.removePrefix("sha256:"),
                        checksumUrl = release.assets
                            .firstOrNull { it.name == "${apk.name}.sha256" }
                            ?.browserDownloadUrl,
                    ),
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            UpdateState.Error(exception.message ?: exception::class.java.simpleName)
        }
    }
}

private val AssetResponse.isApk: Boolean
    get() = browserDownloadUrl != null && name?.endsWith(".apk", ignoreCase = true) == true
