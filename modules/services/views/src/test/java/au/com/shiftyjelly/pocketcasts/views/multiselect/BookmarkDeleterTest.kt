package au.com.shiftyjelly.pocketcasts.views.multiselect

import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.models.entity.Bookmark
import au.com.shiftyjelly.pocketcasts.repositories.bookmark.BookmarkManager
import java.util.Date
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.verifyNoInteractions

class BookmarkDeleterTest {
    private val bookmarkManager = mock<BookmarkManager>()
    private val deleter = BookmarkDeleter(bookmarkManager, TestScope())

    @Test
    fun `deletes every bookmark`() = runTest {
        deleter.deleteConfirmed(listOf(bookmark("uuid-1")), SourceView.PLAYER)

        verifyBlocking(bookmarkManager) { deleteToSync("uuid-1") }
    }

    @Test
    fun `deletes every bookmark in a multi-bookmark list`() = runTest {
        deleter.deleteConfirmed(listOf(bookmark("uuid-1"), bookmark("uuid-2")), SourceView.PROFILE)

        verifyBlocking(bookmarkManager) { deleteToSync("uuid-1") }
        verifyBlocking(bookmarkManager) { deleteToSync("uuid-2") }
    }

    @Test
    fun `deletes nothing when the bookmark list is empty`() = runTest {
        deleter.deleteConfirmed(emptyList(), SourceView.PODCAST_SCREEN)

        verifyNoInteractions(bookmarkManager)
    }

    private fun bookmark(uuid: String) = Bookmark(
        uuid = uuid,
        podcastUuid = "podcast-uuid",
        episodeUuid = "episode-uuid",
        timeSecs = 10,
        title = "Bookmark",
        createdAt = Date(),
    )
}
