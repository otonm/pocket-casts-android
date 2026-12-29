package au.com.shiftyjelly.pocketcasts.profile.cloud

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import au.com.shiftyjelly.pocketcasts.profile.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import au.com.shiftyjelly.pocketcasts.ui.R as UR

/**
 * Inflates the restored layouts with the app theme so a missing resource, attribute or view
 * fails the build instead of at runtime.
 */
@RunWith(RobolectricTestRunner::class)
class CloudFilesLayoutInflationTest {
    @Test
    fun `fragment_cloud_files inflates with the app theme`() {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), UR.style.ThemeLight)

        val view = LayoutInflater.from(context).inflate(R.layout.fragment_cloud_files, null)

        org.junit.Assert.assertNotNull(view.findViewById(R.id.toolbar))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.multiSelectToolbar))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.recyclerView))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.emptyLayout))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.fab))
    }

    @Test
    fun `bottom_sheet_cloud_file inflates with the app theme`() {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), UR.style.ThemeLight)

        val view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_cloud_file, null)

        org.junit.Assert.assertNotNull(view.findViewById(R.id.lblTitle))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.btnPlay))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.layoutUpNext))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.layoutPlayed))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.layoutBookmark))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.layoutEdit))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.layoutDelete))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.errorLayout))
        org.junit.Assert.assertNotNull(view.findViewById(R.id.fileStatusIconsView))
    }
}
