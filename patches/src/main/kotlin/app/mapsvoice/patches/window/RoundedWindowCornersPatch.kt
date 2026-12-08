package app.mapsvoice.patches.window

import app.mapsvoice.patches.COMPATIBILITY_MAPS_AUTOMOTIVE
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml

// "Rounded window corners": when a launcher (such as Drive) places the app inside one of its screens as a floating
// window, Android 10 draws that window square. An app can round its own window, so this patch adds a small starter
// (RoundedWindow, a content provider Android creates when the app starts) that watches the app's screens: while one is
// a floating window, its window is cut to rounded corners and made see-through outside them. Full screen, nothing
// changes. The launcher can send the corner size (extra ph.drive.launcher.extra.CORNER_RADIUS, dp); default 28 dp.
//
// Drive finds the patch by this provider's class name in the app's manifest, and then stops drawing its own corner
// pieces over the window.

@Suppress("unused")
val roundedWindowCornersPatch = patch(
    name = "Rounded window corners",
    description = "When a launcher such as Drive shows Maps inside one of its screens (a floating window), the " +
        "window gets rounded corners like the launcher's screens. Full screen, nothing changes.",
) {
    compatibleWith(COMPATIBILITY_MAPS_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        resourceXml("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.root.attribute("package") ?: "app"
            manifest.elements("application").first().appendChild("provider") {
                setAttribute("android:name", "app.mapsvoice.extension.RoundedWindow")
                setAttribute("android:authorities", "$packageName.mapsvoice.roundedwindow")
                setAttribute("android:exported", "false")
            }
        }
    }
}
