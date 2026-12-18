package app.mapsvoice.patches.spotify

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml

// Player location, ported from BYD Multi Patcher's left-hand (LHS) player position. On Spotify's large-screen layout
// (res/layout/large_main.xml) the player and its side panel are on the right. The FrameLayout
// display_cutout_placeholder_start (an empty placeholder) becomes the extension's PlayerLocation, which mirrors the
// main layout when the player is set to the left in Spotify BYD Settings (the default; see PlayerLocation).

private const val LAYOUT = "res/layout/large_main.xml"
private const val PLACEHOLDER = "@id/display_cutout_placeholder_start"
private const val PLAYER_LOCATION = "app.mapsvoice.extension.spotify.layout.PlayerLocation"
private const val PLAYER_LOCATION_CLASS = "Lapp/mapsvoice/extension/spotify/layout/PlayerLocation;"

@Suppress("unused")
val playerLocationPatch = patch(
    name = "Player location",
    description = "Puts Spotify's player and its side panel on the left of the screen (for left-hand-drive cars) or " +
        "the right, chosen in Spotify BYD Settings; left by default. From BYD Multi Patcher.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_PHONE)
    extendWith(EXTENSION)

    execute {
        resourceXml(LAYOUT).use { layout ->
            val placeholder = layout.elementByAttributeOrNull("android:id", PLACEHOLDER)
                ?: throw PatchException("Player location: $LAYOUT has no $PLACEHOLDER")
            if (placeholder.tag != "FrameLayout") {
                throw PatchException("Player location: $PLACEHOLDER is a ${placeholder.tag}, not a FrameLayout")
            }
            placeholder.tag = PLAYER_LOCATION
        }
        addToSpotifyBydSettings(PLAYER_LOCATION_CLASS)
    }
}
