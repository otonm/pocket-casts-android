package au.com.shiftyjelly.pocketcasts.profile.cloud

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import au.com.shiftyjelly.pocketcasts.repositories.file.CloudFilesManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import java.util.Date
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class CloudFilesViewModelTest {
    @get:Rule
    val instantExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val sortOrderFlow = MutableStateFlow(Settings.CloudSortOrder.NEWEST_OLDEST)

    private val cloudSortOrderSetting = mock<UserSetting<Settings.CloudSortOrder>> {
        on { flow } doReturn sortOrderFlow
        on { value } doAnswer { sortOrderFlow.value }
    }

    private val settings = mock<Settings> {
        on { cloudSortOrder } doReturn cloudSortOrderSetting
    }

    private val userEpisodeManager = mock<UserEpisodeManager>()

    private val episodeA = UserEpisode(uuid = "a", publishedDate = Date(), title = "A")
    private val episodeB = UserEpisode(uuid = "b", publishedDate = Date(), title = "B")

    private lateinit var viewModel: CloudFilesViewModel

    @Before
    fun setUp() {
        whenever(userEpisodeManager.userEpisodesSortedFlow(Settings.CloudSortOrder.NEWEST_OLDEST)).thenReturn(flowOf(listOf(episodeA)))
        whenever(userEpisodeManager.userEpisodesSortedFlow(Settings.CloudSortOrder.A_TO_Z)).thenReturn(flowOf(listOf(episodeB)))

        viewModel = CloudFilesViewModel(
            settings = settings,
            cloudFilesManager = CloudFilesManager(settings = settings, userEpisodeManager = userEpisodeManager),
        )
    }

    @Test
    fun `getSortOrder reads the stored sort order`() {
        assertEquals(Settings.CloudSortOrder.NEWEST_OLDEST, viewModel.getSortOrder())

        sortOrderFlow.value = Settings.CloudSortOrder.A_TO_Z
        assertEquals(Settings.CloudSortOrder.A_TO_Z, viewModel.getSortOrder())
    }

    @Test
    fun `changeSort persists the sort order with updateModifiedAt`() {
        viewModel.changeSort(Settings.CloudSortOrder.A_TO_Z)

        verify(cloudSortOrderSetting).set(Settings.CloudSortOrder.A_TO_Z, updateModifiedAt = true)
    }

    @Test
    fun `the list follows the stored sort order`() = runTest {
        val seen = mutableListOf<List<UserEpisode>>()
        viewModel.uiState.observeForever { seen += it.userEpisodes }

        assertEquals(listOf(episodeA), seen.last())

        sortOrderFlow.value = Settings.CloudSortOrder.A_TO_Z

        assertEquals(listOf(episodeB), seen.last())
    }
}
