package app.mapsvoice.patches.maps.byd

import app.mapsvoice.patches.COMPATIBILITY_MAPS_AUTOMOTIVE
import app.mapsvoice.patches.maps.mapsMethodsWhere
import app.mapsvoice.patches.maps.mutable
import app.mapsvoice.patches.maps.stringRef
import app.mapsvoice.patches.settings.addToBydSettings
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import java.util.logging.Logger

// Battery on arrival for a plug-in hybrid (owner, 2026-12-19). Maps shows every battery-on-arrival percentage (guidance
// card, stops, search and place rows) through one value: BatteryOnArrivalInfo, made by one constructor taking the icon
// and the percentage text first. Its text first passes through HybridBattery.arrivalText, which keeps Maps' figure but
// never lets it go below the level a DM-i keeps in hybrid mode. Found by its toString ("BatteryOnArrivalInfo(icon=");
// the same value fangkampanat's Battery icon patch changes (github.com/fangkampanat/google-maps-automotive-patches,
// GPL-3.0), so both can be in one Maps. Anything not found fails the patch.

private const val HYBRID_BATTERY = "Lapp/mapsvoice/extension/maps/byd/HybridBattery;"
private const val INFO_TITLE = "BatteryOnArrivalInfo(icon="
private const val CHAR_SEQUENCE = "Ljava/lang/CharSequence;"

private val logger = Logger.getLogger("app.mapsvoice.patches.maps.byd.HybridBatteryPatch")

@Suppress("unused")
val hybridBatteryPatch = patch(
    name = "BYD hybrid battery on arrival",
    description = "For plug-in hybrids (DM-i): Maps' battery on arrival, made for electric cars, no longer counts down " +
        "below the level the car keeps in hybrid mode (and never below 0%). On or off, and that level, in BYD " +
        "Settings → Battery. Needs Maps to show the battery on arrival, and BYD Destroyer Services for the car's battery.",
) {
    compatibleWith(COMPATIBILITY_MAPS_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        addToBydSettings(HYBRID_BATTERY)
        val classes = mutableSetOf<String>()
        mapsMethodsWhere { it.stringRef()?.startsWith(INFO_TITLE) == true }.forEach { classes += it.first.type }
        val type = classes.singleOrNull()
            ?: throw PatchException("Expected one class with '$INFO_TITLE', found $classes")
        val found = mutableListOf<Pair<ClassDef, Method>>()
        classDefForEach { classDef ->
            if (classDef.type != type) return@classDefForEach
            classDef.methods.filter { it.name == "<init>" }.forEach { found += classDef to it }
        }
        val (classDef, method) = found.singleOrNull()
            ?: throw PatchException("Expected one $type constructor, found ${found.size}")
        val parameters = method.parameterTypes.map(CharSequence::toString)
        // The icon (an object) first, the text second: p0 this, p1 icon, p2 text.
        if (parameters.size < 2 || parameters[0].length < 2 || !parameters[0].startsWith("L") || parameters[1] != CHAR_SEQUENCE) {
            throw PatchException("$type constructor ($parameters) does not take the icon and the text first")
        }
        mutable(classDef, method).addInstructions(
            0,
            """
                invoke-static/range { p2 .. p2 }, $HYBRID_BATTERY->arrivalText($CHAR_SEQUENCE)$CHAR_SEQUENCE
                move-result-object p2
            """,
        )
        logger.info("BYD hybrid battery on arrival: $type's constructor")
    }
}
