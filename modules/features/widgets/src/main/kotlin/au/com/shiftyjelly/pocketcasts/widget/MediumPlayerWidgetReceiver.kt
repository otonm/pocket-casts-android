package au.com.shiftyjelly.pocketcasts.widget

import androidx.glance.appwidget.GlanceAppWidgetReceiver

internal class MediumPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MediumPlayerWidget()
}
