package au.com.shiftyjelly.pocketcasts.repositories.user

import au.com.shiftyjelly.pocketcasts.models.type.SignInState
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionTier
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.chat.ChatManager
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationScheduler
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.subscription.SubscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.sync.SyncManager
import au.com.shiftyjelly.pocketcasts.repositories.whatsnew.WhatsNewManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
class UserManagerImplTest {

    private val settings = mock<Settings>()
    private val syncManager = mock<SyncManager>()
    private val playbackManager = mock<PlaybackManager>()
    private val podcastManager = mock<PodcastManager>()
    private val subscriptionManager = mock<SubscriptionManager>()
    private val notificationScheduler = mock<NotificationScheduler>()
    private val whatsNewManager = mock<WhatsNewManager>()
    private val chatManager = mock<ChatManager>()
    private val userEpisodeManager = mock<UserEpisodeManager>()

    @Test
    fun `getSignInState always emits signed-in Plus`() = runTest {
        val userManager = createUserManager()

        val state = userManager.getSignInState().blockingSingle() as SignInState.SignedIn

        assertEquals("", state.email)
        assertTrue(state.isSignedIn)
        assertTrue(state.isSignedInAsPlusOrPatron)
        assertFalse(state.isSignedInAsFree)
        assertEquals(SubscriptionTier.Plus, state.subscription?.tier)
    }

    @Test
    fun `getSignInState has no side effects`() = runTest {
        val userManager = createUserManager()

        userManager.getSignInState().blockingSingle()

        verify(notificationScheduler, never()).setupTrendingAndRecommendationsNotifications(anyOrNull())
        verify(subscriptionManager, never()).fetchFreshSubscriptionResult()
    }

    @Test
    fun `sign out is a no-op`() = runTest {
        val userManager = createUserManager()

        assertNull(userManager.signOut(playbackManager, wasInitiatedByUser = true))
        assertNull(
            userManager.signOutAndClearData(
                playbackManager = playbackManager,
                upNextQueue = mock(),
                folderManager = mock(),
                searchHistoryManager = mock(),
                episodeManager = mock(),
                wasInitiatedByUser = true,
            ),
        )

        verify(syncManager, never()).signOut(any())
        verify(podcastManager, never()).deleteAllPodcasts()
    }

    private fun TestScope.createUserManager() = UserManagerImpl(
        application = mock(),
        settings = settings,
        syncManager = syncManager,
        subscriptionManager = subscriptionManager,
        podcastManager = podcastManager,
        userEpisodeManager = userEpisodeManager,
        playlistDao = mock(),
        playlistsInitializer = mock(),
        applicationScope = CoroutineScope(StandardTestDispatcher(testScheduler)),
        endOfYearSync = mock(),
        notificationScheduler = notificationScheduler,
        whatsNewManager = { whatsNewManager },
        chatManager = { chatManager },
    )
}
