package app.mapsvoice.patches.maps.byd

import app.mapsvoice.patches.COMPATIBILITY_MAPS_AUTOMOTIVE
import app.mapsvoice.patches.maps.mapsMethodsWhere
import app.mapsvoice.patches.maps.methodRef
import app.mapsvoice.patches.maps.stringRef
import app.mapsvoice.patches.settings.addToBydSettings
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import java.util.logging.Logger

// Your vehicle instead of the arrow while navigating (owner, 2026-12-20), as phone Maps offers it. The car version of
// Maps (26.11) has it all inside: Google's 3D models and their download (ssl.gstatic.com/maps/chevrons/), the choice kept
// in its settings (custom_chevron_model_name, custom_chevron_opt_in) and the drawing. What's missing is a screen to
// choose, and Google's server switch for it is off there. The part that shows the vehicle as navigation starts (Maps
// calls it the "Navatar") asks that switch first:
//
//     if (switch.isEnabled() && surfaceSupported()) { read the choice, load the model, show it }
//
// Its answer, in that class only, passes through VehicleIcon.enabled, which writes the choice from BYD Settings where
// Maps reads it and says yes when a model is chosen. Found by the class's own debug text "NavatarDisplayer:" (its dump
// prints isEnabled: switch.isEnabled() first): the first boolean question asked after that text is the switch. Not
// found, or not asked anywhere else in that class, the patch fails.

private const val VEHICLE_ICON = "Lapp/mapsvoice/extension/maps/byd/VehicleIcon;"
private const val NAVATAR_DUMP = "NavatarDisplayer:"
private val logger = Logger.getLogger("app.mapsvoice.patches.maps.byd.VehicleIconPatch")

@Suppress("unused")
val vehicleIconPatch = patch(
    name = "BYD vehicle icon",
    description = "Your vehicle instead of the arrow while navigating, as phone Maps offers it: Google's 3D car, truck " +
        "or SUV, chosen in BYD Settings → Vehicle icon (the arrow until chosen). Maps downloads the model from Google once.",
) {
    compatibleWith(COMPATIBILITY_MAPS_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        addToBydSettings(VEHICLE_ICON)

        // 1. The Navatar's dump, and the switch it prints first.
        val dumps = mapsMethodsWhere { it.stringRef()?.contains(NAVATAR_DUMP) == true }
        val (navatar, dump) = dumps.singleOrNull()
            ?: throw PatchException("Expected one method with '$NAVATAR_DUMP', found ${dumps.map { "${it.first.type}->${it.second.name}" }}")
        val code = dump.implementation!!.instructions.toList()
        val text = code.indexOfFirst { it.stringRef()?.contains(NAVATAR_DUMP) == true }
        val switch = code.drop(text + 1).firstNotNullOfOrNull { i ->
            i.methodRef()?.takeIf {
                (i.opcode == Opcode.INVOKE_INTERFACE || i.opcode == Opcode.INVOKE_VIRTUAL) &&
                    it.parameterTypes.isEmpty() && it.returnType == "Z"
            }
        } ?: throw PatchException("The Navatar's dump in ${navatar.type} asks no yes/no question after its text")

        // 2. Every place in that class asking it, but the dump: the answer passes through VehicleIcon.enabled.
        val classDef = mutableClassDefBy(navatar.type)
        var hooked = 0
        val dumpParams = dump.parameterTypes.map(CharSequence::toString)
        classDef.methods.filter { it.name != dump.name || it.parameterTypes.map(CharSequence::toString) != dumpParams }.forEach { method ->
            val instructions = method.implementation?.instructions?.toList() ?: return@forEach
            val at = instructions.indices.filter { i ->
                val ref = instructions[i].methodRef()
                ref != null && ref.definingClass == switch.definingClass && ref.name == switch.name &&
                    ref.parameterTypes.isEmpty() && ref.returnType == "Z" &&
                    instructions.getOrNull(i + 1)?.opcode == Opcode.MOVE_RESULT
            }
            if (at.isEmpty()) return@forEach
            at.reversed().forEach { i ->
                val register = (instructions[i + 1] as OneRegisterInstruction).registerA
                method.addInstructions(
                    i + 2,
                    """
                        invoke-static/range { v$register .. v$register }, $VEHICLE_ICON->enabled(Z)Z
                        move-result v$register
                    """.trimIndent(),
                )
                hooked++
            }
        }
        if (hooked == 0) throw PatchException("${navatar.type} asks ${switch.definingClass}->${switch.name} only in its dump")
        logger.info("Vehicle icon: ${navatar.type}, switch ${switch.definingClass}->${switch.name}, $hooked place(s)")
    }
}
