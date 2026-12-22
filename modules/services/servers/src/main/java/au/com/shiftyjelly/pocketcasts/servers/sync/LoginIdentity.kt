package au.com.shiftyjelly.pocketcasts.servers.sync

import com.squareup.moshi.FromJson
import com.squareup.moshi.ToJson

sealed class LoginIdentity(
    val key: String,
) {
    object PocketCasts : LoginIdentity(
        key = "PocketCasts",
    )

    object Google : LoginIdentity(
        key = "Google",
    )

    object QrCode : LoginIdentity(
        key = "QrCode",
    )

    companion object {
        fun valueOf(value: String?): LoginIdentity? {
            return when (value) {
                PocketCasts.key -> PocketCasts
                Google.key -> Google
                QrCode.key -> QrCode
                else -> null
            }
        }
    }

    object Adapter {
        @ToJson
        fun toJson(loginIdentity: LoginIdentity): String = loginIdentity.key

        @FromJson
        fun fromJson(value: String): LoginIdentity? = valueOf(value)
    }
}
