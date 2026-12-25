package au.com.shiftyjelly.pocketcasts.servers.sync

import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.history.HistoryYearSyncRequest
import com.pocketcasts.service.api.Playback2026ArchetypeResponse
import com.pocketcasts.service.api.PodcastRatingAddRequest
import com.pocketcasts.service.api.PodcastRatingResponse
import com.pocketcasts.service.api.PodcastRatingShowRequest
import com.pocketcasts.service.api.PodcastRatingsResponse
import com.pocketcasts.service.api.ReferralCodeResponse
import com.pocketcasts.service.api.ReferralRedemptionRequest
import com.pocketcasts.service.api.ReferralRedemptionResponse
import com.pocketcasts.service.api.ReferralValidationResponse
import com.pocketcasts.service.api.UuidListResponse
import com.pocketcasts.service.api.UuidsRequest
import com.pocketcasts.service.api.WinbackResponse
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface SyncService {
    @POST("/user/podcast/episodes")
    suspend fun getPodcastEpisodes(@Header("Authorization") authorization: String, @Body request: PodcastEpisodesRequest): PodcastEpisodesResponse

    @POST("/history/year")
    suspend fun historyYear(@Header("Authorization") authorization: String, @Body request: HistoryYearSyncRequest): HistoryYearResponse

    @GET("/subscription/status")
    suspend fun subscriptionStatus(@Header("Authorization") authorization: String): SubscriptionStatusResponse

    @POST("/subscription/purchase/android")
    suspend fun subscriptionPurchase(@Header("Authorization") authorization: String, @Body request: SubscriptionPurchaseRequest): SubscriptionStatusResponse

    @GET("/files")
    suspend fun getFiles(@Header("Authorization") authorization: String): Response<FilesResponse>

    @POST("/files")
    suspend fun postFiles(@Header("Authorization") authorization: String, @Body body: FilePostBody): Response<Void>

    @POST("/files/upload/request")
    suspend fun getFileUploadUrl(@Header("Authorization") authorization: String, @Body body: FileUploadData): FileUploadResponse

    @POST("/files/upload/image")
    suspend fun getFileImageUploadUrl(@Header("Authorization") authorization: String, @Body body: FileImageUploadData): FileUrlResponse

    @PUT
    suspend fun uploadFile(@Url url: String, @Body requestBody: RequestBody): Response<Void>

    @GET("/files/upload/status/{uuid}")
    suspend fun getFileUploadStatus(@Header("Authorization") authorization: String, @Path("uuid") uuid: String): FileUploadStatusResponse

    @DELETE("/files/{uuid}")
    suspend fun deleteFile(@Header("Authorization") authorization: String, @Path("uuid") uuid: String): Response<Void>

    @DELETE("/files/image/{uuid}")
    suspend fun deleteImageFile(@Header("Authorization") authorization: String, @Path("uuid") uuid: String): Response<Void>

    @GET("/files/{uuid}")
    suspend fun getFile(@Header("Authorization") authorization: String, @Path("uuid") uuid: String): Response<ServerFile>

    @Headers("Cache-Control: no-store")
    @GET("/files/play/{uuid}")
    suspend fun getFilePlaybackUrl(@Header("Authorization") authorization: String, @Path("uuid") uuid: String): FileUrlResponse

    @POST("/user/stats/summary")
    suspend fun loadStats(@Header("Authorization") authorization: String, @Body request: StatsSummaryRequest): Map<String, Any>

    @GET("/files/usage")
    suspend fun getFilesUsage(@Header("Authorization") authorization: String): FileAccount

    @Headers("Content-Type: application/octet-stream")
    @POST("/user/whats_new/read_state/list")
    suspend fun getWhatsNewReadState(@Header("Authorization") authorization: String, @Body request: UuidsRequest): UuidListResponse

    @Headers("Content-Type: application/octet-stream")
    @PUT("/user/whats_new/read")
    suspend fun markWhatsNewAsRead(@Header("Authorization") authorization: String, @Body request: UuidsRequest): Response<Void>

    @Headers("Content-Type: application/octet-stream")
    @PUT("/user/whats_new/unread")
    suspend fun markWhatsNewAsUnread(@Header("Authorization") authorization: String, @Body request: UuidsRequest): Response<Void>

    @Headers("Content-Type: application/octet-stream")
    @GET("/user/playback-2026/archetype")
    suspend fun getPlayback2026Archetype(@Header("Authorization") authorization: String): Playback2026ArchetypeResponse

    @Headers("Content-Type: application/octet-stream")
    @POST("/user/podcast_rating/add")
    suspend fun addPodcastRating(@Header("Authorization") authorization: String, @Body request: PodcastRatingAddRequest): PodcastRatingResponse

    @Headers("Content-Type: application/octet-stream")
    @POST("/user/podcast_rating/show")
    suspend fun getPodcastRating(@Header("Authorization") authorization: String, @Body request: PodcastRatingShowRequest): PodcastRatingResponse

    @Headers("Content-Type: application/octet-stream")
    @GET("/user/podcast_rating/list")
    suspend fun getPodcastRatings(@Header("Authorization") authorization: String): Response<PodcastRatingsResponse>

    // Referral
    @Headers("Content-Type: application/octet-stream")
    @GET("/referrals/code")
    suspend fun getReferralCode(@Header("Authorization") authorization: String): Response<ReferralCodeResponse>

    @Headers("Content-Type: application/octet-stream")
    @GET("/referrals/winback_offers?platform=android")
    suspend fun getWinbackOffer(@Header("Authorization") authorization: String): Response<WinbackResponse>

    @Headers("Content-Type: application/octet-stream")
    @GET("/referrals/validate")
    suspend fun validateReferralCode(@Header("Authorization") authorization: String, @Query("code") code: String): Response<ReferralValidationResponse>

    @Headers("Content-Type: application/octet-stream")
    @POST("/referrals/redeem")
    suspend fun redeemReferralCode(@Header("Authorization") authorization: String, @Body request: ReferralRedemptionRequest): Response<ReferralRedemptionResponse>
}
