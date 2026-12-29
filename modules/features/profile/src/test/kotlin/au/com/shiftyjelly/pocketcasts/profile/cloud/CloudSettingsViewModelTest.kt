package au.com.shiftyjelly.pocketcasts.profile.cloud

import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

class CloudSettingsViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val cloudAddToUpNextFlow = MutableStateFlow(false)
    private val deleteLocalFileAfterPlayingFlow = MutableStateFlow(false)

    private val cloudAddToUpNextSetting = mock<UserSetting<Boolean>> {
        on { flow } doReturn cloudAddToUpNextFlow
        on { value } doAnswer { cloudAddToUpNextFlow.value }
    }
    private val deleteLocalFileAfterPlayingSetting = mock<UserSetting<Boolean>> {
        on { flow } doReturn deleteLocalFileAfterPlayingFlow
        on { value } doAnswer { deleteLocalFileAfterPlayingFlow.value }
    }

    private val settings = mock<Settings> {
        on { cloudAddToUpNext } doReturn cloudAddToUpNextSetting
        on { deleteLocalFileAfterPlaying } doReturn deleteLocalFileAfterPlayingSetting
    }

    private fun createViewModel() = CloudSettingsViewModel(
        settings = settings,
    )

    @Before
    fun setUp() {
        cloudAddToUpNextFlow.value = false
        deleteLocalFileAfterPlayingFlow.value = false
    }

    @Test
    fun `uiState reflects the initial preference values from settings`() = runTest {
        cloudAddToUpNextFlow.value = true
        deleteLocalFileAfterPlayingFlow.value = true

        createViewModel().uiState.test {
            val state = awaitItem()
            assertTrue(state.cloudAddToUpNext)
            assertTrue(state.deleteLocalFileAfterPlaying)
        }
    }

    @Test
    fun `uiState emits updated preference values as settings flows change`() = runTest {
        createViewModel().uiState.test {
            assertFalse(awaitItem().cloudAddToUpNext)

            cloudAddToUpNextFlow.value = true
            assertTrue(awaitItem().cloudAddToUpNext)

            deleteLocalFileAfterPlayingFlow.value = true
            assertTrue(awaitItem().deleteLocalFileAfterPlaying)
        }
    }

    @Test
    fun `setAddToUpNext persists the preference with updateModifiedAt`() {
        createViewModel().setAddToUpNext(true)

        verify(cloudAddToUpNextSetting).set(true, updateModifiedAt = true)
    }

    @Test
    fun `setDeleteLocalFileAfterPlaying persists the preference with updateModifiedAt`() {
        createViewModel().setDeleteLocalFileAfterPlaying(true)

        verify(deleteLocalFileAfterPlayingSetting).set(true, updateModifiedAt = true)
    }

    @Test
    fun `setters persist the disabled state when a preference is turned off`() {
        createViewModel().setAddToUpNext(false)
        createViewModel().setDeleteLocalFileAfterPlaying(false)

        verify(cloudAddToUpNextSetting).set(false, updateModifiedAt = true)
        verify(deleteLocalFileAfterPlayingSetting).set(false, updateModifiedAt = true)
    }
}
