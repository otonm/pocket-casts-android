package au.com.shiftyjelly.pocketcasts.chat

import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import au.com.shiftyjelly.pocketcasts.chat.ui.ChatSurvey
import au.com.shiftyjelly.pocketcasts.chat.ui.rememberChatTheme
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.compose.LocalPodcastColors
import au.com.shiftyjelly.pocketcasts.compose.PodcastColors
import au.com.shiftyjelly.pocketcasts.compose.extensions.contentWithoutConsumedInsets
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.ui.helper.StatusBarIconColor
import au.com.shiftyjelly.pocketcasts.utils.extensions.requireParcelable
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.parcelize.Parcelize

@AndroidEntryPoint
class ChatSurveyFragment : BaseDialogFragment() {
    override val statusBarIconColor = StatusBarIconColor.Light

    companion object {
        private const val ARGS_KEY = "chat_survey_args"
        private const val TAG = "episode_chat_survey"

        fun show(
            fragmentManager: FragmentManager,
            podcastColors: PodcastColors,
        ) {
            if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(TAG) != null) return
            ChatSurveyFragment().apply {
                arguments = Bundle().apply {
                    putParcelable(ARGS_KEY, Args(podcastColors))
                }
            }.show(fragmentManager, TAG)
        }
    }

    private val args get() = requireArguments().requireParcelable<Args>(ARGS_KEY)

    private val viewModel by viewModels<ChatSurveyViewModel>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = contentWithoutConsumedInsets {
        AppTheme(theme.activeTheme) {
            CompositionLocalProvider(LocalPodcastColors provides args.podcastColors) {
                val backgroundColor = MaterialTheme.theme.rememberPlayerColorsOrDefault().background01
                LaunchedEffect(backgroundColor) {
                    setDialogTint(backgroundColor.toArgb())
                }

                ChatSurvey(
                    theme = rememberChatTheme(),
                    onClickNotReally = { answer(isPositive = false) },
                    onClickYes = { answer(isPositive = true) },
                )
            }
        }
    }

    private fun answer(isPositive: Boolean) {
        if (!viewModel.onAnswer(isPositive)) return
        if (isPositive) {
            showChatFeedbackThanks()
        } else {
            ChatFeedbackFragment.show(
                fragmentManager = parentFragmentManager,
                podcastColors = args.podcastColors,
                trigger = ChatFeedbackFragment.Trigger.SessionSurvey,
            )
        }
        dismiss()
    }

    @Parcelize
    private class Args(
        val podcastColors: PodcastColors,
    ) : Parcelable
}
