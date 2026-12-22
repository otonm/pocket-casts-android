package au.com.shiftyjelly.pocketcasts.selfupdate

import au.com.shiftyjelly.pocketcasts.selfupdate.github.GitHubReleasesApi
import kotlinx.coroutines.CancellationException

/**
 * Returns the upstream release tag (leading v stripped) when it differs from
 * [installedVersion] and the fork is not ahead of it, else null. Never throws;
 * cancellation is rethrown.
 *
 * "Differs", not "newer": upstream ships rc tags as pre-releases
 * (8.27-rc-4), and the fork mirrors the upstream version it reached in
 * version.properties — so any difference means upstream has moved on. The
 * isNewer guard only suppresses the notification when the fork is strictly
 * ahead (e.g. after upstream retracts a release the fork already reached).
 */
class UpstreamUpdateChecker(
    private val api: GitHubReleasesApi,
    private val owner: String,
    private val repo: String,
    private val installedVersion: String,
) {

    suspend fun check(): String? {
        return try {
            val tagName = api.latestReleasesIncludingPrereleases(owner, repo).firstOrNull()?.tagName
                ?: return null
            val version = tagName.removePrefix("v").removePrefix("V")
            if (version == installedVersion || VersionComparator.isNewer(installedVersion, version)) {
                null
            } else {
                version
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            null
        }
    }
}
