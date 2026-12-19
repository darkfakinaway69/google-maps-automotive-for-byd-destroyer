package app.mapsvoice.patches.maps.byd

import app.mapsvoice.patches.COMPATIBILITY_MAPS_AUTOMOTIVE
import app.mapsvoice.patches.maps.mapsMethodsWhere
import app.mapsvoice.patches.maps.mutable
import app.mapsvoice.patches.maps.stringRef
import app.mapsvoice.patches.settings.addToBydSettings
import app.mapsvoice.patches.maps.fieldRef
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import java.util.logging.Logger

// Battery on arrival for a plug-in hybrid (owner, 2026-12-19). Maps shows every battery-on-arrival percentage (guidance
// card, stops, search and place rows) through one value: BatteryOnArrivalInfo, made by one constructor taking the icon
// and the percentage text first. At the end of that constructor its text passes through HybridBattery.arrivalText,
// which keeps Maps' figure but never lets it go below the level a DM-i keeps in hybrid mode. Found by its toString ("BatteryOnArrivalInfo(icon=");
// the same value fangkampanat's Battery icon patch changes (github.com/fangkampanat/google-maps-automotive-patches,
// GPL-3.0), so both can be in one Maps. Its icon passes through HybridBattery.arrivalIcon: Off removes it only when that
// Battery icon patch is in this Maps, which makes Maps safe without an icon (its hashCode); this patch leaves that code
// alone, and hooks the constructor's end, not its start (where that patch checks Maps' code), so the two don't clash. Anything not found fails the patch.

private const val HYBRID_BATTERY = "Lapp/mapsvoice/extension/maps/byd/HybridBattery;"
private const val INFO_TITLE = "BatteryOnArrivalInfo(icon="
private const val CHAR_SEQUENCE = "Ljava/lang/CharSequence;"
private const val OBJECT = "Ljava/lang/Object;"
private const val PERCENT_TEXT = ", percentText="

private val logger = Logger.getLogger("app.mapsvoice.patches.maps.byd.HybridBatteryPatch")

@Suppress("unused")
val hybridBatteryPatch = patch(
    name = "BYD hybrid battery on arrival",
    description = "For plug-in hybrids (DM-i): Maps' battery on arrival, made for electric cars, no longer counts down " +
        "below the level the car keeps in hybrid mode (and never below 0%). On or off, and that level, in BYD " +
        "Settings → Battery (Off, EV or Hybrid). Needs Maps to show the battery on arrival, and BYD Destroyer Services for the car's battery.",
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
        val iconType = parameters[0]
        // The two fields, as toString reads them after its labels.
        val toString = classDef.methods.singleOrNull { it.name == "toString" && it.parameterTypes.isEmpty() }
            ?.implementation?.instructions?.toList() ?: throw PatchException("$type has no toString")
        fun fieldAfter(label: String): FieldReference {
            val at = toString.indexOfFirst { it.stringRef()?.startsWith(label) == true }
            if (at < 0) throw PatchException("$type's toString lacks '$label'")
            return toString.drop(at + 1).firstOrNull { it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.definingClass == type }
                ?.fieldRef() ?: throw PatchException("$type's toString reads no field after '$label'")
        }
        val icon = fieldAfter(INFO_TITLE)
        val text = fieldAfter(PERCENT_TEXT)
        if (text.type != CHAR_SEQUENCE || icon.type != iconType) {
            throw PatchException("$type: the icon $icon and text $text don't match the constructor ($parameters)")
        }
        // At the end of the constructor, after Maps (and any other patch, at its start) stored both: the text and the
        // icon pass through HybridBattery and are stored again. p1 and p2 are free by then.
        // iget/iput reach registers up to v15 only: p2 must be one of them.
        val parameterRegisters = parameters.sumOf { if (it == "J" || it == "D") 2 else 1 } + 1
        val p2 = method.implementation!!.registerCount - parameterRegisters + 2
        if (p2 > 15) throw PatchException("$type's constructor: its text arrives in v$p2, out of reach")
        val ctor = mutable(classDef, method)
        val returns = ctor.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
            .map { it.index }
        if (returns.isEmpty()) throw PatchException("$type's constructor has no return")
        for (at in returns.reversed()) {
            ctor.addInstructionsAtControlFlowLabel(
                at,
                """
                    iget-object p1, p0, $icon
                    iget-object p2, p0, $text
                    invoke-static/range { p1 .. p2 }, $HYBRID_BATTERY->arrivalText($OBJECT$CHAR_SEQUENCE)$CHAR_SEQUENCE
                    move-result-object p2
                    iput-object p2, p0, $text
                    invoke-static/range { p1 .. p2 }, $HYBRID_BATTERY->arrivalIcon($OBJECT$CHAR_SEQUENCE)$OBJECT
                    move-result-object p1
                    check-cast p1, $iconType
                    iput-object p1, p0, $icon
                """,
            )
        }
        logger.info("BYD hybrid battery on arrival: $type's constructor")
    }
}

