package au.com.shiftyjelly.pocketcasts.repositories.sync

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.models.to.StatsBundle
import au.com.shiftyjelly.pocketcasts.preferences.AccessToken
import au.com.shiftyjelly.pocketcasts.servers.sync.FileAccount
import au.com.shiftyjelly.pocketcasts.servers.sync.FilePost
import au.com.shiftyjelly.pocketcasts.servers.sync.FilesResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.PodcastEpisodesResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.ServerFile
import au.com.shiftyjelly.pocketcasts.servers.sync.SubscriptionPurchaseRequest
import au.com.shiftyjelly.pocketcasts.servers.sync.SubscriptionStatusResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearResponse
import com.jakewharton.rxrelay2.BehaviorRelay
import com.pocketcasts.service.api.Playback2026Archetype
import com.pocketcasts.service.api.PodcastRatingResponse
import com.pocketcasts.service.api.PodcastRatingsResponse
import com.pocketcasts.service.api.ReferralCodeResponse
import com.pocketcasts.service.api.ReferralRedemptionResponse
import com.pocketcasts.service.api.ReferralValidationResponse
import com.pocketcasts.service.api.WinbackResponse
import java.io.File
import retrofit2.Response

interface SyncManager {

    // Account (stubbed: this build has no account, so everything here reports signed-out)
    val isLoggedInObservable: BehaviorRelay<Boolean>
    fun isLoggedIn(): Boolean
    fun getEmail(): String?
    suspend fun <T> getCacheTokenOrLogin(serverCall: suspend (token: AccessToken) -> T): T

    // User Episodes / Files
    suspend fun getFiles(): Response<FilesResponse>
    suspend fun getFileUploadStatus(episodeUuid: String): Boolean
    suspend fun uploadFileToServer(episode: UserEpisode)
    suspend fun uploadImageToServer(episode: UserEpisode, imageFile: File)
    suspend fun postFiles(files: List<FilePost>): Response<Void>
    suspend fun getUserEpisode(uuid: String): ServerFile?
    suspend fun getFileUsage(): FileAccount
    suspend fun deleteImageFromServer(episode: UserEpisode): Response<Void>
    suspend fun deleteFromServer(episode: UserEpisode): Response<Void>
    fun getPlaybackUrl(episode: UserEpisode): String
    suspend fun getSignedPlaybackUrl(episode: UserEpisode): String

    // History
    suspend fun historyYear(year: Int, count: Boolean): HistoryYearResponse

    // Subscription
    suspend fun subscriptionStatus(): SubscriptionStatusResponse
    suspend fun subscriptionPurchase(request: SubscriptionPurchaseRequest): SubscriptionStatusResponse

    // Sync
    suspend fun getPodcastEpisodes(podcastUuid: String): PodcastEpisodesResponse

    // What's New
    suspend fun getWhatsNewReadMessageIds(messageIds: Collection<String>): Set<String>
    suspend fun markWhatsNewAsRead(messageIds: Collection<String>)
    suspend fun markWhatsNewAsUnread(messageIds: Collection<String>)

    // Playback
    suspend fun getPlayback2026Archetype(): Playback2026Archetype

    // Rating
    suspend fun addPodcastRating(podcastUuid: String, rate: Int): PodcastRatingResponse
    suspend fun getPodcastRating(podcastUuid: String): PodcastRatingResponse
    suspend fun getPodcastRatings(): PodcastRatingsResponse?

    // Other
    suspend fun loadStats(): StatsBundle

    // Referral
    suspend fun getReferralCode(): Response<ReferralCodeResponse>
    suspend fun getWinbackOffer(): Response<WinbackResponse>
    suspend fun validateReferralCode(code: String): Response<ReferralValidationResponse>
    suspend fun redeemReferralCode(code: String): Response<ReferralRedemptionResponse>
}
