package au.com.shiftyjelly.pocketcasts

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.com.shiftyjelly.pocketcasts.component.LocalTvModalBackdrop
import au.com.shiftyjelly.pocketcasts.component.LocalTvToastHostState
import au.com.shiftyjelly.pocketcasts.component.TvModalBackdrop
import au.com.shiftyjelly.pocketcasts.component.TvModalBackdropState
import au.com.shiftyjelly.pocketcasts.component.TvToastHost
import au.com.shiftyjelly.pocketcasts.component.TvToastHostState
import au.com.shiftyjelly.pocketcasts.compose.KeepScreenOnEffect
import au.com.shiftyjelly.pocketcasts.home.TvScaffold
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.theme.TvTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@AndroidEntryPoint
class TvActivity : ComponentActivity() {

    @Inject
    lateinit var launchRequests: TvLaunchRequests

    @Inject
    lateinit var playbackManager: PlaybackManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleLaunchIntent(intent)
        }
        setContent {
            TvTheme {
                val isPlaybackActive by remember {
                    playbackManager.playbackStateFlow
                        .map { it.isPlaying }
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(initialValue = false)
                KeepScreenOnEffect(keepOn = isPlaybackActive)
                val toastHostState = remember { TvToastHostState() }
                val modalBackdropState = remember { TvModalBackdropState() }
                CompositionLocalProvider(
                    LocalTvToastHostState provides toastHostState,
                    LocalTvModalBackdrop provides modalBackdropState,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TvModalBackdrop(
                            state = modalBackdropState,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            TvScaffold()
                        }
                        TvToastHost(
                            state = toastHostState,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 44.dp, end = 42.dp),
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val isMediaCardLaunch = intent != null &&
            intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            !intent.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        if (isMediaCardLaunch) {
            launchRequests.requestOpenNowPlaying()
        }
    }
}
