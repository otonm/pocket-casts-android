package au.com.shiftyjelly.pocketcasts.repositories.user

import android.content.Context
import au.com.shiftyjelly.pocketcasts.coroutines.di.ApplicationScope
import au.com.shiftyjelly.pocketcasts.models.db.dao.PlaylistDao
import au.com.shiftyjelly.pocketcasts.models.type.SignInState
import au.com.shiftyjelly.pocketcasts.models.type.Subscription
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.chat.ChatManager
import au.com.shiftyjelly.pocketcasts.repositories.endofyear.EndOfYearSync
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationScheduler
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.UpNextQueue
import au.com.shiftyjelly.pocketcasts.repositories.playlist.DefaultPlaylistsInitializer
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.FolderManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.searchhistory.SearchHistoryManager
import au.com.shiftyjelly.pocketcasts.repositories.subscription.SubscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.sync.SyncManager
import au.com.shiftyjelly.pocketcasts.repositories.whatsnew.WhatsNewManager
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import io.reactivex.Flowable
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

interface UserManager {
    fun beginMonitoringAccountManager(playbackManager: PlaybackManager)
    fun getSignInState(): Flowable<SignInState>

    /** Emits when the user is signed out by the server rather than by their own action. */
    val onServerSignOut: SharedFlow<Unit>

    /** Returns the job for the async credential sign out, or null when the sign out is skipped. */
    fun signOut(playbackManager: PlaybackManager, wasInitiatedByUser: Boolean): Job?

    /** Returns the [signOut] job; the data is already cleared when this call returns. */
    fun signOutAndClearData(playbackManager: PlaybackManager, upNextQueue: UpNextQueue, folderManager: FolderManager, searchHistoryManager: SearchHistoryManager, episodeManager: EpisodeManager, wasInitiatedByUser: Boolean): Job?
}

class UserManagerImpl @Inject constructor(
    @ApplicationContext val application: Context,
    val settings: Settings,
    val syncManager: SyncManager,
    val subscriptionManager: SubscriptionManager,
    val podcastManager: PodcastManager,
    val userEpisodeManager: UserEpisodeManager,
    private val playlistDao: PlaylistDao,
    private val playlistsInitializer: DefaultPlaylistsInitializer,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val endOfYearSync: EndOfYearSync,
    private val notificationScheduler: NotificationScheduler,
    private val whatsNewManager: Lazy<WhatsNewManager>,
    private val chatManager: Lazy<ChatManager>,
) : UserManager {

    override val onServerSignOut: SharedFlow<Unit> = MutableSharedFlow()

    override fun beginMonitoringAccountManager(playbackManager: PlaybackManager) {
        // Intentionally a no-op: this build has no accounts to monitor for external sign-outs.
    }

    override fun getSignInState(): Flowable<SignInState> = Flowable.just(
        SignInState.SignedIn(email = "", subscription = Subscription.PlusPreview),
    )

    override fun signOut(playbackManager: PlaybackManager, wasInitiatedByUser: Boolean): Job? = null

    override fun signOutAndClearData(
        playbackManager: PlaybackManager,
        upNextQueue: UpNextQueue,
        folderManager: FolderManager,
        searchHistoryManager: SearchHistoryManager,
        episodeManager: EpisodeManager,
        wasInitiatedByUser: Boolean,
    ): Job? = null
}
