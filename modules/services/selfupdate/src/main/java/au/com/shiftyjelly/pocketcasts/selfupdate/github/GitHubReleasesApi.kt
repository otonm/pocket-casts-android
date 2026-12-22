package au.com.shiftyjelly.pocketcasts.selfupdate.github

import au.com.shiftyjelly.pocketcasts.selfupdate.github.model.ReleaseResponse
import retrofit2.http.GET
import retrofit2.http.Path

interface GitHubReleasesApi {

    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun latestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): ReleaseResponse

    @GET("repos/{owner}/{repo}/releases?per_page=1")
    suspend fun latestReleasesIncludingPrereleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): List<ReleaseResponse>
}
