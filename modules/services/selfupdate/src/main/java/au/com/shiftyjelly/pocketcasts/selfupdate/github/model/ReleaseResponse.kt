package au.com.shiftyjelly.pocketcasts.selfupdate.github.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ReleaseResponse(
    @Json(name = "tag_name")
    val tagName: String? = null,
    val assets: List<AssetResponse> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AssetResponse(
    val name: String? = null,
    @Json(name = "browser_download_url")
    val browserDownloadUrl: String? = null,
    val digest: String? = null,
)
