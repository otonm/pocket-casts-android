package au.com.shiftyjelly.pocketcasts.selfupdate.github

import au.com.shiftyjelly.pocketcasts.selfupdate.BuildConfig
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateChecker
import au.com.shiftyjelly.pocketcasts.selfupdate.UpstreamUpdateChecker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * Marks the bare OkHttpClient used only for GitHub traffic. Deliberately separate
 * from the app's clients, which carry Pocket Casts auth/cache interceptors that
 * must never be sent to github.com.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SelfUpdateOkHttp

@Module
@InstallIn(SingletonComponent::class)
object GitHubModule {

    @Provides
    @Singleton
    @SelfUpdateOkHttp
    fun selfUpdateOkHttpClient(): OkHttpClient = OkHttpClient()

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

    @Provides
    @Singleton
    fun upstreamUpdateChecker(api: GitHubReleasesApi): UpstreamUpdateChecker = UpstreamUpdateChecker(
        api = api,
        owner = BuildConfig.UPSTREAM_UPDATE_OWNER,
        repo = BuildConfig.UPSTREAM_UPDATE_REPO,
        installedVersion = BuildConfig.VERSION_NAME,
    )
}
