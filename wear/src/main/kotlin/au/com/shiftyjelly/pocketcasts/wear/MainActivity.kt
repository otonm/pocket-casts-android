package au.com.shiftyjelly.pocketcasts.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.navigation.rememberSwipeDismissableNavHostState
import androidx.wear.tooling.preview.devices.WearDevices
import au.com.shiftyjelly.pocketcasts.wear.theme.WearAppTheme
import au.com.shiftyjelly.pocketcasts.wear.ui.FilesScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.WatchListScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.component.NowPlayingPager
import au.com.shiftyjelly.pocketcasts.wear.ui.component.TimeTextWithConnectivity
import au.com.shiftyjelly.pocketcasts.wear.ui.downloads.DownloadsScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.episode.EpisodeScreenFlow
import au.com.shiftyjelly.pocketcasts.wear.ui.episode.EpisodeScreenFlow.episodeGraph
import au.com.shiftyjelly.pocketcasts.wear.ui.player.EffectsScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.player.NowPlayingScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.player.PCVolumeScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.player.StreamingConfirmationScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.playlist.PlaylistScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.playlists.PlaylistsScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.podcast.PodcastScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.podcasts.PodcastsScreen
import au.com.shiftyjelly.pocketcasts.wear.ui.settings.settingsRoutes
import au.com.shiftyjelly.pocketcasts.wear.ui.starred.StarredScreen
import com.google.android.horologist.compose.layout.AppScaffold
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: WearMainActivityViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTheme(android.R.style.Theme_DeviceDefault)
        setContent {
            WearAppTheme {
                val state by viewModel.state.collectAsState()

                WearApp(
                    isConnected = state.isConnected,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPodcasts()
    }
}

@Composable
private fun WearApp(
    isConnected: Boolean,
) {
    val navController = rememberSwipeDismissableNavController()
    val swipeToDismissState = rememberSwipeToDismissBoxState()
    val navState = rememberSwipeDismissableNavHostState(swipeToDismissState)

    AppScaffold(
        timeText = {
            TimeTextWithConnectivity(isConnected = isConnected)
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SwipeDismissableNavHost(
                startDestination = WatchListScreen.ROUTE,
                navController = navController,
                state = navState,
            ) {
                composable(
                    route = WatchListScreen.ROUTE,
                ) {
                    NowPlayingPager(
                        allowSwipeToDismiss = false,
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        val scope = rememberCoroutineScope()
                        WatchListScreen(
                            columnState = columnState,
                            navigateToRoute = navController::navigate,
                            toNowPlaying = {
                                scope.launch {
                                    pagerState.animateScrollToPage(NowPlayingScreen.PAGER_INDEX)
                                }
                            },
                        )
                    }
                }

                composable(
                    route = PCVolumeScreen.ROUTE,
                ) {
                    PCVolumeScreen()
                }

                composable(
                    route = StreamingConfirmationScreen.ROUTE,
                ) {
                    StreamingConfirmationScreen(
                        onFinish = { result ->
                            navController.previousBackStackEntry?.savedStateHandle?.set(
                                StreamingConfirmationScreen.RESULT_KEY,
                                result,
                            )
                            navController.popBackStack()
                        },
                    )
                }

                composable(
                    route = PodcastsScreen.ROUTE_HOME_FOLDER,
                ) {
                    PodcastsScreenContent(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    )
                }

                composable(
                    route = PodcastsScreen.ROUTE_FOLDER,
                    arguments = listOf(
                        navArgument(PodcastsScreen.ARGUMENT_FOLDER_UUID) {
                            type = NavType.StringType
                        },
                    ),
                ) {
                    PodcastsScreenContent(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    )
                }

                composable(
                    route = PodcastScreen.ROUTE,
                    arguments = listOf(
                        navArgument(PodcastScreen.ARGUMENT) {
                            type = NavType.StringType
                        },
                    ),
                ) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        PodcastScreen(
                            columnState = columnState,
                            onEpisodeTap = { episode ->
                                navController.navigate(EpisodeScreenFlow.navigateRoute(episodeUuid = episode.uuid))
                            },
                        )
                    }
                }

                episodeGraph(
                    navigateToPodcast = { podcastUuid ->
                        navController.navigate(PodcastScreen.navigateRoute(podcastUuid))
                    },
                    navController = navController,
                    swipeToDismissState = swipeToDismissState,
                )

                composable(PlaylistsScreen.ROUTE) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        PlaylistsScreen(
                            onClickPlaylist = { playlist ->
                                navController.navigate(PlaylistScreen.navigateRoute(playlist.uuid, playlist.type))
                            },
                            columnState = columnState,
                        )
                    }
                }

                composable(
                    route = PlaylistScreen.ROUTE,
                    arguments = listOf(
                        navArgument(PlaylistScreen.ARGUMENT_PLAYLIST_UUID) {
                            type = NavType.StringType
                        },
                        navArgument(PlaylistScreen.ARGUMENT_PLAYLIST_TYPE) {
                            type = NavType.StringType
                        },
                    ),
                ) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        PlaylistScreen(
                            onEpisodeTap = { episode ->
                                navController.navigate(EpisodeScreenFlow.navigateRoute(episodeUuid = episode.uuid))
                            },
                            columnState = columnState,
                        )
                    }
                }

                composable(DownloadsScreen.ROUTE) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        DownloadsScreen(
                            columnState = columnState,
                            onItemClick = { episode ->
                                val route = EpisodeScreenFlow.navigateRoute(episodeUuid = episode.uuid)
                                navController.navigate(route)
                            },
                        )
                    }
                }

                composable(FilesScreen.ROUTE) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        FilesScreen(
                            columnState = columnState,
                            navigateToEpisode = { episodeUuid ->
                                navController.navigate(EpisodeScreenFlow.navigateRoute(episodeUuid))
                            },
                        )
                    }
                }

                composable(StarredScreen.ROUTE) {
                    NowPlayingPager(
                        navController = navController,
                        swipeToDismissState = swipeToDismissState,
                    ) {
                        StarredScreen(
                            columnState = columnState,
                            onItemClick = { episode ->
                                val route = EpisodeScreenFlow.navigateRoute(episodeUuid = episode.uuid)
                                navController.navigate(route)
                            },
                        )
                    }
                }

                settingsRoutes(navController)

                composable(
                    route = EffectsScreen.ROUTE,
                ) {
                    EffectsScreen()
                }
            }
        }
    }
}

@Composable
fun PodcastsScreenContent(
    navController: NavHostController,
    swipeToDismissState: SwipeToDismissBoxState,
) {
    NowPlayingPager(
        navController = navController,
        swipeToDismissState = swipeToDismissState,
    ) {
        PodcastsScreen(
            columnState = columnState,
            navigateToPodcast = { podcastUuid ->
                navController.navigate(PodcastScreen.navigateRoute(podcastUuid))
            },
            navigateToFolder = { folderUuid ->
                navController.navigate(PodcastsScreen.navigateRoute(folderUuid))
            },
        )
    }
}

@Preview(device = WearDevices.SMALL_ROUND, showSystemUi = true)
@Composable
private fun DefaultPreview() {
    WearApp(isConnected = true)
}
