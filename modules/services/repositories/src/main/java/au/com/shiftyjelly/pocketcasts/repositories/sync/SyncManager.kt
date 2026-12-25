package au.com.shiftyjelly.pocketcasts.repositories.sync

import android.accounts.Account
import au.com.shiftyjelly.pocketcasts.models.entity.Bookmark
import au.com.shiftyjelly.pocketcasts.models.entity.PlaylistEntity
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.models.to.StatsBundle
import au.com.shiftyjelly.pocketcasts.preferences.AccessToken
import au.com.shiftyjelly.pocketcasts.preferences.RefreshToken
import au.com.shiftyjelly.pocketcasts.servers.sync.EpisodeSyncRequest
import au.com.shiftyjelly.pocketcasts.servers.sync.FileAccount
import au.com.shiftyjelly.pocketcasts.servers.sync.FilePost
import au.com.shiftyjelly.pocketcasts.servers.sync.FilesResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.LoginIdentity
import au.com.shiftyjelly.pocketcasts.servers.sync.PodcastEpisodesResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.PromoCodeResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.ServerFile
import au.com.shiftyjelly.pocketcasts.servers.sync.SubscriptionPurchaseRequest
import au.com.shiftyjelly.pocketcasts.servers.sync.SubscriptionStatusResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.UserChangeResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.login.DeviceAuthorizeResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.login.ExchangeSonosResponse
import com.jakewharton.rxrelay2.BehaviorRelay
import com.pocketcasts.service.api.Playback2026Archetype
import com.pocketcasts.service.api.PodcastRatingResponse
import com.pocketcasts.service.api.PodcastRatingsResponse
import com.pocketcasts.service.api.ReferralCodeResponse
import com.pocketcasts.service.api.ReferralRedemptionResponse
import com.pocketcasts.service.api.ReferralValidationResponse
import com.pocketcasts.service.api.WebFeedCreateResponse
import com.pocketcasts.service.api.WinbackResponse
import io.reactivex.Completable
import io.reactivex.Single
import java.io.File
import kotlinx.coroutines.flow.Flow
import retrofit2.Response

interface SyncManager {

    // Account
    val isLoggedInObservable: BehaviorRelay<Boolean>
    fun isGoogleLogin(): Boolean
    fun isLoggedIn(): Boolean
    fun getLoginIdentity(): LoginIdentity?
    fun getEmail(): String?
    fun emailFlow(): Flow<String?>
    suspend fun signOut(action: suspend () -> Unit = {})

    suspend fun deviceAuthorize(): DeviceAuthorizeResponse

    suspend fun deviceApprove(userCode: String, approve: Boolean)

    suspend fun forgotPassword(email: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    suspend fun getAccessToken(account: Account): AccessToken
    fun getRefreshToken(): RefreshToken?
    suspend fun emailChange(newEmail: String, password: String): UserChangeResponse
    suspend fun deleteAccount(): UserChangeResponse
    suspend fun updatePassword(newPassword: String, oldPassword: String)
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
    fun redeemPromoCodeRxSingle(code: String): Single<PromoCodeResponse>
    fun validatePromoCodeRxSingle(code: String): Single<PromoCodeResponse>

    // Sync
    suspend fun getPodcastEpisodes(podcastUuid: String): PodcastEpisodesResponse
    suspend fun createWebFeedPodcast(url: String): WebFeedCreateResponse

    fun episodeSyncRxCompletable(request: EpisodeSyncRequest): Completable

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
    suspend fun exchangeSonos(): ExchangeSonosResponse
    suspend fun getFilters(): List<PlaylistEntity>
    suspend fun loadStats(): StatsBundle
    suspend fun getBookmarks(): List<Bookmark>
    suspend fun sendAnonymousFeedback(subject: String, inbox: String, message: String): Response<Void>
    suspend fun sendFeedback(subject: String, inbox: String, message: String): Response<Void>

    // Referral
    suspend fun getReferralCode(): Response<ReferralCodeResponse>
    suspend fun getWinbackOffer(): Response<WinbackResponse>
    suspend fun validateReferralCode(code: String): Response<ReferralValidationResponse>
    suspend fun redeemReferralCode(code: String): Response<ReferralRedemptionResponse>
}
