package app.mapsvoice.patches.maps.byd

import app.mapsvoice.patches.COMPATIBILITY_MAPS_AUTOMOTIVE
import app.mapsvoice.patches.maps.callInstead
import app.mapsvoice.patches.maps.key
import app.mapsvoice.patches.maps.mapsMethodsWhere
import app.mapsvoice.patches.maps.methodRef
import app.mapsvoice.patches.maps.mutable
import app.mapsvoice.patches.settings.addToBydSettings
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import java.util.logging.Logger

// BYD navigation voice volume. Maps plays its voice and alert sounds with MediaPlayer. Before one can play, Maps has it get
// ready (prepare); BydNavigationVoice does that instead, and first tells the player to use the car's navigation volume
// when the head unit has one. Whatever Maps told the player before, the last word counts.

private const val VOICE = "Lapp/mapsvoice/extension/maps/byd/BydNavigationVoice;"
private const val PLAYER = "Landroid/media/MediaPlayer;"
private val inPlaceOf = listOf("prepare", "prepareAsync").associate { "$PLAYER->$it()V" to "$VOICE->$it($PLAYER)V" }

private val logger = Logger.getLogger("app.mapsvoice.patches.maps.byd.BydNavigationVoicePatch")

@Suppress("unused")
val bydNavigationVoicePatch = patch(
    name = "BYD navigation voice volume",
    description = "Directions get the BYD head unit's navigation volume, so " +
        "turning the music down no longer makes Maps quiet. Other head units keep Maps' own volume.",
) {
    compatibleWith(COMPATIBILITY_MAPS_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        addToBydSettings(VOICE)
        val players = mapsMethodsWhere { it.methodRef()?.key() in inPlaceOf }
        if (players.isEmpty()) throw PatchException("Maps' voice player not found")
        players.forEach { (owner, method) ->
            val changed = mutable(owner, method)
            method.implementation!!.instructions.forEachIndexed { at, call ->
                inPlaceOf[call.methodRef()?.key()]?.let { changed.replaceInstruction(at, callInstead(call, it)) }
            }
        }
        logger.info("BYD navigation voice volume: players get ready in ${players.joinToString { "${it.second}" }}")
    }
}
