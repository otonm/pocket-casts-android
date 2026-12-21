package au.com.shiftyjelly.pocketcasts.discover.view

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.remember
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.compose.extensions.contentWithoutConsumedInsets
import au.com.shiftyjelly.pocketcasts.localization.helper.tryToLocalise
import au.com.shiftyjelly.pocketcasts.repositories.categories.CategoriesManager
import au.com.shiftyjelly.pocketcasts.servers.model.DiscoverCategory
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseDialogFragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class CategoriesBottomSheet : BaseDialogFragment() {
    @Inject lateinit var categoriesManager: CategoriesManager

    override val includeNavigationBarPadding = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = contentWithoutConsumedInsets {
        AppTheme(theme.activeTheme) {
            CategoriesBottomSheetPage(
                categories = remember {
                    categoriesManager.state.value
                        .allCategories
                        .sortedBy { it.name.tryToLocalise(resources) }
                },
                contentPadding = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom).asPaddingValues(),
                onCategoryClick = ::onCategoryClick,
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val behavior = BottomSheetBehavior.from(view.parent as View)
        val windowHeight = resources.displayMetrics.heightPixels
        val halfHeight = windowHeight / 2
        behavior.peekHeight = halfHeight
        behavior.state = BottomSheetBehavior.STATE_COLLAPSED

        categoriesManager.setAllCategoriesShown(true)
    }

    private fun onCategoryClick(category: DiscoverCategory) {
        categoriesManager.selectCategory(category.id)
        dismiss()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        categoriesManager.setAllCategoriesShown(false)
    }

    companion object {
        fun newInstance() = CategoriesBottomSheet()
    }
}
