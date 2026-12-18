package au.com.shiftyjelly.pocketcasts.selfupdate.github

import au.com.shiftyjelly.pocketcasts.selfupdate.BuildConfig
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateChecker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object GitHubModule {

    @Provides
    @Singleton
    fun gitHubReleasesApi(): GitHubReleasesApi = Retrofit.Builder()
        .baseUrl("https://api.github.com/")
        .addConverterFactory(MoshiConverterFactory.create())
        .build()
        .create(GitHubReleasesApi::class.java)

    @Provides
    @Singleton
    fun updateChecker(api: GitHubReleasesApi): UpdateChecker = UpdateChecker(
        api = api,
        owner = BuildConfig.GITHUB_UPDATE_OWNER,
        repo = BuildConfig.GITHUB_UPDATE_REPO,
        installedVersion = BuildConfig.VERSION_NAME,
    )
}
