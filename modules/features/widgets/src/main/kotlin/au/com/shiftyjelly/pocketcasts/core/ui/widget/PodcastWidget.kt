package au.com.shiftyjelly.pocketcasts.core.ui.widget

import androidx.glance.appwidget.GlanceAppWidgetReceiver
import au.com.shiftyjelly.pocketcasts.widget.ClassicPlayerWidget

// This receiver needs to be defined in this package due to legacy reasons.
internal class PodcastWidget : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = ClassicPlayerWidget()
}
