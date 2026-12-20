package au.com.shiftyjelly.pocketcasts.repositories.bookmark

import com.automattic.eventhorizon.BookmarkSourceType
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkSourceTest {

    @Test
    fun `headphone presses keep the headphones source, even in the car`() {
        val source = bookmarkSource(fromMediaAction = false, isAutomotive = false, isAndroidAutoConnected = true)

        assertEquals(BookmarkSourceType.Headphones, source)
    }

    @Test
    fun `media action in Android Auto`() {
        val source = bookmarkSource(fromMediaAction = true, isAutomotive = false, isAndroidAutoConnected = true)

        assertEquals(BookmarkSourceType.AndroidAuto, source)
    }

    @Test
    fun `media action in Automotive`() {
        val source = bookmarkSource(fromMediaAction = true, isAutomotive = true, isAndroidAutoConnected = false)

        assertEquals(BookmarkSourceType.Automotive, source)
    }

    @Test
    fun `media action from the phone notification`() {
        val source = bookmarkSource(fromMediaAction = true, isAutomotive = false, isAndroidAutoConnected = false)

        assertEquals(BookmarkSourceType.Unknown, source)
    }
}
