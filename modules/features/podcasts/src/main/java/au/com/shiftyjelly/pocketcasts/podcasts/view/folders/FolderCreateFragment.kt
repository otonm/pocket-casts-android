package au.com.shiftyjelly.pocketcasts.podcasts.view.folders

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import au.com.shiftyjelly.pocketcasts.compose.AppThemeWithBackground
import au.com.shiftyjelly.pocketcasts.compose.extensions.contentWithoutConsumedInsets
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class FolderCreateFragment : BaseDialogFragment() {

    @Inject lateinit var settings: Settings
    private val viewModel: FolderEditViewModel by viewModels()
    private val sharedViewModel: FolderCreateSharedViewModel by activityViewModels()
    private var navHostController: NavHostController? = null

    companion object {
        fun newInstance(): FolderCreateFragment {
            return FolderCreateFragment()
        }
    }

    private object NavRoutes {
        const val PODCASTS = "folder_podcasts"
        const val NAME = "folder_name"
        const val COLOR = "folder_color"
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = contentWithoutConsumedInsets {
        AppThemeWithBackground(theme.activeTheme) {
            navHostController = rememberNavController()
            val navController = navHostController ?: return@AppThemeWithBackground
            NavHost(
                navController = navController,
                startDestination = NavRoutes.PODCASTS,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            ) {
                composable(NavRoutes.PODCASTS) {
                    FolderEditPodcastsPage(
                        onCloseClick = { dismiss() },
                        onNextClick = {
                            navController.navigate(NavRoutes.NAME)
                        },
                        viewModel = viewModel,
                        settings = settings,
                        fragmentManager = parentFragmentManager,
                    )
                }
                composable(NavRoutes.NAME) {
                    FolderEditNamePage(
                        onBackPress = { navController.popBackStack() },
                        onNextClick = {
                            navController.navigate(NavRoutes.COLOR)
                        },
                        viewModel = viewModel,
                    )
                }
                composable(NavRoutes.COLOR) {
                    FolderEditColorPage(
                        onBackPress = { navController.popBackStack() },
                        onSaveClick = {
                            viewModel.saveFolder(resources = resources) { folder ->
                                sharedViewModel.folderUuid = folder.uuid
                                viewModel.onFolderCreated()
                                dismiss()
                            }
                        },
                        viewModel = viewModel,
                    )
                }
            }
        }
    }
}
