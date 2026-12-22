package au.com.shiftyjelly.pocketcasts.views.fragments

object BaseFragmentToolbar {
    sealed class ChromeCastButton {
        object Shown : ChromeCastButton()
        object None : ChromeCastButton()
    }
}
