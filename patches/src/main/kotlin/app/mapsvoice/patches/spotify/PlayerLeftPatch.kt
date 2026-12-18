package app.mapsvoice.patches.spotify

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml

// Player on the left, ported from BYD Multi Patcher's left-hand (LHS) player position. On Spotify's large-screen
// layout (res/layout/large_main.xml) the player and its side panel are on the right. The FrameLayout
// display_cutout_placeholder_start (an empty placeholder) becomes the extension's PlayerLeftLayout, which mirrors the
// main layout once it is on screen (see PlayerLeftLayout).

private const val LAYOUT = "res/layout/large_main.xml"
private const val PLACEHOLDER = "@id/display_cutout_placeholder_start"
private const val PLAYER_LEFT = "app.mapsvoice.extension.spotify.layout.PlayerLeftLayout"

@Suppress("unused")
val playerLeftPatch = patch(
    name = "Player on the left",
    description = "Puts Spotify's player and its side panel on the left of the screen, for left-hand-drive cars " +
        "(the driver's side). From BYD Multi Patcher.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_PHONE)
    extendWith(EXTENSION)

    execute {
        resourceXml(LAYOUT).use { layout ->
            val placeholder = layout.elementByAttributeOrNull("android:id", PLACEHOLDER)
                ?: throw PatchException("Player on the left: $LAYOUT has no $PLACEHOLDER")
            if (placeholder.tag != "FrameLayout") {
                throw PatchException("Player on the left: $PLACEHOLDER is a ${placeholder.tag}, not a FrameLayout")
            }
            placeholder.tag = PLAYER_LEFT
        }
    }
}
