package au.com.shiftyjelly.pocketcasts.servers.sync

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.models.to.StatsBundle
import au.com.shiftyjelly.pocketcasts.preferences.AccessToken
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearSyncRequest
import au.com.shiftyjelly.pocketcasts.utils.extensions.parseIsoDate
import com.pocketcasts.service.api.Playback2026Archetype
import com.pocketcasts.service.api.PodcastRatingAddRequest
import com.pocketcasts.service.api.PodcastRatingResponse
import com.pocketcasts.service.api.PodcastRatingShowRequest
import com.pocketcasts.service.api.PodcastRatingsResponse
import com.pocketcasts.service.api.ReferralCodeResponse
import com.pocketcasts.service.api.ReferralRedemptionRequest
import com.pocketcasts.service.api.ReferralRedemptionResponse
import com.pocketcasts.service.api.ReferralValidationResponse
import com.pocketcasts.service.api.UuidsRequest
import com.pocketcasts.service.api.WinbackResponse
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.HttpException
import retrofit2.Response

/**
 * The only class outside of the server module that should use this class is the
 * repository module's SyncManager class. Consider using that instead of this class.
 */
@Singleton
open class SyncServiceManager @Inject constructor(
    private val service: SyncService,
    val settings: Settings,
) {

    companion object {
        // The playback path is still built for compatibility, but no longer carries credentials:
        // the account surface is gone, so no token is ever issued.
        internal const val USER_FILE_PLAYBACK_PATH = "/files/url/token/"
    }

    suspend fun getPodcastEpisodes(podcastUuid: String, token: AccessToken): PodcastEpisodesResponse {
        val request = PodcastEpisodesRequest(podcastUuid)
        return service.getPodcastEpisodes(addBearer(token), request)
    }

    suspend fun getWhatsNewReadMessageIds(messageIds: Collection<String>, token: AccessToken): Set<String> {
        return service.getWhatsNewReadState(addBearer(token), uuidsRequest(messageIds)).uuidsList.toSet()
    }

    suspend fun markWhatsNewAsRead(messageIds: Collection<String>, token: AccessToken) {
        service.markWhatsNewAsRead(addBearer(token), uuidsRequest(messageIds)).throwUnlessSuccessful()
    }

    suspend fun markWhatsNewAsUnread(messageIds: Collection<String>, token: AccessToken) {
        service.markWhatsNewAsUnread(addBearer(token), uuidsRequest(messageIds)).throwUnlessSuccessful()
    }

    suspend fun getPlayback2026Archetype(token: AccessToken): Playback2026Archetype {
        return service.getPlayback2026Archetype(addBearer(token)).archetype
    }

    private fun uuidsRequest(messageIds: Collection<String>) = UuidsRequest.newBuilder().addAllUuids(messageIds).build()

    private fun Response<*>.throwUnlessSuccessful() {
        if (!isSuccessful) throw HttpException(this)
    }

    /**
     * Retrieve listening history for a year.
     * @param year The year to get the user's listening history from.
     * @param count When true only returns a count instead of the full list of episodes.
     */
    suspend fun historyYear(year: Int, count: Boolean, token: AccessToken): HistoryYearResponse {
        val request = HistoryYearSyncRequest(count = count, year = year)
        return service.historyYear(addBearer(token), request)
    }

    suspend fun subscriptionStatus(token: AccessToken): SubscriptionStatusResponse = service.subscriptionStatus(addBearer(token))

    suspend fun subscriptionPurchase(
        request: SubscriptionPurchaseRequest,
        token: AccessToken,
    ): SubscriptionStatusResponse = service.subscriptionPurchase(addBearer(token), request)

    suspend fun getFiles(token: AccessToken): Response<FilesResponse> = service.getFiles(addBearer(token))

    suspend fun postFiles(files: List<FilePost>, token: AccessToken): Response<Void> {
        val body = FilePostBody(files)
        return service.postFiles(addBearer(token), body)
    }

    suspend fun getFileUploadUrl(file: FileUploadData, token: AccessToken): String = service.getFileUploadUrl(addBearer(token), file).url

    suspend fun getFileUploadStatus(episodeUuid: String, token: AccessToken): Boolean = service.getFileUploadStatus(addBearer(token), episodeUuid).success

    suspend fun getFileImageUploadUrl(imageData: FileImageUploadData, token: AccessToken): String = service.getFileImageUploadUrl(addBearer(token), imageData).url

    suspend fun uploadToServer(episode: UserEpisode, url: String, onProgress: (Float) -> Unit) {
        val path = episode.downloadedFilePath ?: throw IllegalStateException("File is not downloaded")
        val file = File(path)
        val requestBody = ProgressRequestBody.create((episode.fileType ?: "audio/mp3").toMediaType(), file, onProgress)
        service.uploadFile(url, requestBody)
    }

    suspend fun uploadImageToServer(imageFile: File, url: String) {
        val requestBody = imageFile.asRequestBody("image/png".toMediaType())
        service.uploadFile(url, requestBody)
    }

    suspend fun deleteImageFromServer(episode: UserEpisode, token: AccessToken): Response<Void> = service.deleteImageFile(addBearer(token), episode.uuid)

    suspend fun deleteFromServer(episode: UserEpisode, token: AccessToken): Response<Void> = service.deleteFile(addBearer(token), episode.uuid)

    fun getPlaybackUrl(episode: UserEpisode): String = "${Settings.SERVER_API_URL}$USER_FILE_PLAYBACK_PATH${episode.uuid}"

    suspend fun getSignedPlaybackUrl(episode: UserEpisode, token: AccessToken): String = service.getFilePlaybackUrl(addBearer(token), episode.uuid).url

    suspend fun getUserEpisode(uuid: String, token: AccessToken): Response<ServerFile> = service.getFile(addBearer(token), uuid)

    suspend fun loadStats(token: AccessToken): StatsBundle {
        val response = service.loadStats(addBearer(token), StatsSummaryRequest(deviceId = settings.getUniqueDeviceId()))
        // Convert the strings to a map of longs
        val values = response.filter { (it.value as? String)?.toLongOrNull() != null }.mapValues { (it.value as? String)?.toLong() ?: 0 }
        val startedAt = (response[StatsBundle.SERVER_KEY_STARTED_AT] as? String)?.parseIsoDate()
        return StatsBundle(values, startedAt)
    }

    suspend fun getFileUsage(token: AccessToken): FileAccount = service.getFilesUsage(addBearer(token))

    suspend fun addPodcastRating(podcastUuid: String, rate: Int, token: AccessToken): PodcastRatingResponse {
        val request = PodcastRatingAddRequest.newBuilder()
            .setPodcastUuid(podcastUuid)
            .setPodcastRating(rate)
            .build()
        return service.addPodcastRating(addBearer(token), request)
    }

    suspend fun getPodcastRating(podcastUuid: String, token: AccessToken): PodcastRatingResponse {
        val request = PodcastRatingShowRequest.newBuilder()
            .setPodcastUuid(podcastUuid)
            .build()
        return service.getPodcastRating(addBearer(token), request)
    }

    suspend fun getPodcastRatings(token: AccessToken): PodcastRatingsResponse? {
        return service.getPodcastRatings(addBearer(token)).body()
    }

    // Referral
    suspend fun getReferralCode(token: AccessToken): Response<ReferralCodeResponse> {
        return service.getReferralCode(addBearer(token))
    }

    suspend fun getWinbackOffer(token: AccessToken): Response<WinbackResponse> {
        return service.getWinbackOffer(addBearer(token))
    }

    suspend fun validateReferralCode(token: AccessToken, code: String): Response<ReferralValidationResponse> {
        return service.validateReferralCode(addBearer(token), code)
    }

    suspend fun redeemReferralCode(token: AccessToken, code: String): Response<ReferralRedemptionResponse> {
        val request = ReferralRedemptionRequest.newBuilder()
            .setCode(code)
            .build()
        return service.redeemReferralCode(addBearer(token), request)
    }

    private fun addBearer(token: AccessToken): String {
        return "Bearer ${token.value}"
    }
}
