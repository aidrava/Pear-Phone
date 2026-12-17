package foundation.e.blisslauncher.features.widgets

import android.content.ComponentName

object DefaultWidgets {
    val ecloudWidget =
        ComponentName("foundation.e.drive", "foundation.e.drive.widgets.EDriveWidget")
    val privacyWidget =
        ComponentName("foundation.e.advancedprivacy", "foundation.e.advancedprivacy.Widget")
    /** From the Pear Weather app; the launcher's own weather is no longer offered. */
    val weatherWidget = ComponentName("xyz.pearos.apps", "xyz.pearos.apps.WeatherWidget")

    val widgets = setOf(ecloudWidget, privacyWidget)
}
