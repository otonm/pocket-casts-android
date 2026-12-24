package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import junit.framework.TestCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(MockitoJUnitRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class AdvancedSettingsViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    @Mock
    private lateinit var settings: Settings

    private lateinit var viewModel: AdvancedSettingsViewModel

    @Before
    fun setUp() {
        whenever(settings.prioritizeSeekAccuracy).thenReturn(UserSetting.Mock(false, mock()))
        whenever(settings.cacheEntirePlayingEpisode).thenReturn(UserSetting.Mock(false, mock()))
        viewModel = AdvancedSettingsViewModel(
            settings = settings,
        )
    }

    @Test
    fun `verify settings methods initialize the viewModel state correctly`() {
        TestCase.assertEquals(viewModel.state.value.prioritizeSeekAccuracyState.isChecked, false)
        TestCase.assertEquals(viewModel.state.value.cacheEntirePlayingEpisodeState.isChecked, false)
    }
}
