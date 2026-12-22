package au.com.shiftyjelly.pocketcasts.repositories.playback

import android.content.Context
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.fingerprint.FingerprintPcmTap
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.user.StatsManager
import au.com.shiftyjelly.pocketcasts.utils.fingerprint.FingerprintDecodePolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class PlayerFactoryImpl @Inject constructor(
    private val settings: Settings,
    private val statsManager: StatsManager,
    private val dataSourceFactory: ExoPlayerDataSourceFactory,
    private val fingerprintPcmTap: FingerprintPcmTap,
    private val userEpisodeManager: UserEpisodeManager,
    private val fingerprintDecodePolicy: FingerprintDecodePolicy,
    @ApplicationContext private val context: Context,
) : PlayerFactory {

    override fun createCastPlayer(onPlayerEvent: (Player, PlayerEvent) -> Unit): Player {
        return CastPlayer(
            userEpisodeManager = userEpisodeManager,
            onPlayerEvent = onPlayerEvent,
        )
    }

    override fun createSimplePlayer(onPlayerEvent: (Player, PlayerEvent) -> Unit): Player {
        return SimplePlayer(
            settings = settings,
            statsManager = statsManager,
            context = context,
            dataSourceFactory = dataSourceFactory,
            fingerprintPcmTap = fingerprintPcmTap,
            fingerprintDecodePolicy = fingerprintDecodePolicy,
            onPlayerEvent = onPlayerEvent,
        )
    }
}
