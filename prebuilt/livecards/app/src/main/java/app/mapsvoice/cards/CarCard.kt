package app.mapsvoice.cards

import android.os.Bundle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

// "Car info": battery, fuel, fuel use, distance, doors, windows and tyres, read only.
// [values] comes from the extension's CarInfoCard: "status" (loading, ok, missing, old, off, not_allowed, unavailable,
// error), "dark", "compact" (the small card), with ok "car": the reply of BYD Destroyer Services' get_car_info as it is
// (its keys are in that app's CarApi; what the car doesn't report is left out), and only on a BYD Destroyer 05
// "destroyer05", its settings: "order" (of the parts) and "hidden" (the parts turned off, see PARTS), "litres" (the fuel), and "colour" and
// "sunroof" (of its drawing, see Destroyer05). Another car shows every part, without them. "can_split": the music card can
// show too, above or below this one (its button "split"; owner, 2026-12-20: two cards at a time).

/** What can be turned off. The ids are the extension's (Destroyer05.PARTS). */
private val PARTS = listOf("levels", "range", "tyres", "fuel_use", "distance", "openings")
private const val ALL_OFF = "Everything is turned off in BYD Settings, Live cards, Car info"

@Composable
internal fun CarCard(values: Bundle, fonts: Fonts, action: (String) -> Unit) {
    val status = values.getString("status") ?: "loading"
    val car = values.getBundle("car") ?: Bundle.EMPTY
    val own = values.getBundle("destroyer05")
    val hidden = own?.getStringArray("hidden").orEmpty().toSet()
    CardTheme(values.getBoolean("dark", true), fonts) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
            // Its size (owner, 2026-12-21): a third, two thirds or the full height, as every card has.
            val size = values.getString("size") ?: if (values.getBoolean("compact")) "third" else "full"
            AnimatedContent(
                targetState = size to status,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "card",
            ) { (shownSize, shown) ->
                when {
                    shown != "ok" -> Message(shown, shownSize == "third", action)
                    shownSize == "third" -> Small(car, hidden, values.appIcon(), values.getBoolean("can_split"), action)
                    else -> Large(car, own, values.getBoolean("dark", true), hidden, values.getBoolean("can_split"),
                        values.appIcon(), shownSize == "two_thirds", action)
                }
            }
        }
    }
}

// The card at a third (owner, 2026-12-21: no empty room, the tiles of the larger sizes): its top row as at every size,
// then battery, fuel and the gear (with the combined range) side by side, filling the rest of the card.

@Composable
private fun Small(car: Bundle, hidden: Set<String>, icon: ImageBitmap?, split: Boolean, action: (String) -> Unit) =
    Column(Modifier.fillMaxSize()) {
        Header(split, icon, action)
        val levels = "levels" !in hidden
        val range = if ("range" in hidden) null else car.combinedRange()
        val gear = car.getString("gear")
        Row(Modifier.weight(1f).padding(start = 14.dp, end = 14.dp, top = TILES_TOP, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tile = Modifier.fillMaxHeight()
            if (levels) {
                LevelTile(Icons.Bolt, "Battery", car.int("battery"), car.int("range_electric"), tile.weight(1f))
                LevelTile(Icons.Fuel, "Fuel", car.int("fuel"), car.int("range_fuel"), tile.weight(1f))
            }
            // The gear and the combined range: two small tiles, one above the other (owner, 2026-12-21).
            if (gear != null || range != null) Column(tile.weight(if (levels) 0.8f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val half = Modifier.fillMaxWidth().weight(1f)
                if (gear != null) SmallTile("Gear", half) {
                    Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Text(gear, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1)
                    }
                }
                if (range != null) SmallTile("Range", half) {
                    Row {
                        Text("$range", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        Text(" km", Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (!levels && gear == null && range == null) Note("Battery, fuel and range are turned off in the settings")
        }
    }

/** Battery or fuel on a third: the percent, its bar and its range, in the middle of the tile. */
@Composable
private fun LevelTile(icon: ImageVector, name: String, percent: Int?, range: Int?, modifier: Modifier) = Tile(modifier) {
    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = levelColor(percent))
            Spacer(Modifier.width(6.dp))
            Title(name)
        }
        Text(percent(percent), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        Bar(percent, 8.dp, Modifier.padding(vertical = 2.dp))
        Text(range?.let { "$it km" } ?: "–", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A half-height tile: its title above, its value under it. */
@Composable
private fun SmallTile(title: String, modifier: Modifier, value: @Composable () -> Unit) =
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Title(title)
            value()
        }
    }

/** Between the top row and the tiles, at every size. */
private val TILES_TOP = 12.dp

// The large card.

/**
 * Below this height the card is its 2/3 size (owner, 2026-12-21: two cards at a time, Car info taking two thirds): the
 * tyres then show on a small card with the car across it, so that they fit under battery, fuel, gear and range.
 */
private val FULL_HEIGHT = 600.dp

@Composable
private fun Large(car: Bundle, own: Bundle?, dark: Boolean, hidden: Set<String>, split: Boolean, icon: ImageBitmap?,
    twoThirds: Boolean, action: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val small = twoThirds || maxHeight < FULL_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(Modifier.fillMaxSize()) {
        Header(split, icon, action)
        val parts = (own?.getStringArray("order")?.toList() ?: PARTS).filter { it !in hidden }
        if (parts.isEmpty()) Note(ALL_OFF)
        // The car's drawing gives way, so that the other parts fit (on the small tyre card it has a fixed size). At two
        // thirds what doesn't fit isn't there (owner's photo, 2026-12-21: the next part peeked in at the bottom).
        else Sections(parts, "tyres".takeIf { own != null && !small },
            Modifier.weight(1f).padding(start = 14.dp, end = 14.dp, top = TILES_TOP, bottom = 14.dp), scrolls = !twoThirds) { part ->
            when (part) {
                "levels" -> Levels(car, own)
                "range" -> GearAndRange(car.getString("gear"), car.combinedRange())
                "tyres" -> if (small && own != null) TyresSmall(car, own, dark) else Tyres(car, own, dark)
                "fuel_use" -> FuelUse(car)
                "distance" -> Distance(car)
                "openings" -> Openings(car)
            }
        }
    }
}

/** BYD Destroyer Services' icon (the extension's "app_icon"), null without it. */
@Suppress("DEPRECATION")
private fun Bundle.appIcon(): ImageBitmap? = (get("app_icon") as? Bitmap)?.asImageBitmap()

/** Like the music card's top row (owner, 2026-12-21): the app's icon, no title; then the split button and X. */
// In the music card's places: its 32 dp icon 24 dp from the left and the top, its 48 dp buttons 7 dp from the top
// with 4 dp between them, the X 7 dp from the right.
@Composable
private fun Header(split: Boolean, icon: ImageBitmap?, action: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 7.dp, end = 7.dp), verticalAlignment = Alignment.Top) {
        val at = Modifier.padding(top = 17.dp).size(32.dp)
        // BYD Destroyer Services' icon; without it (not installed, or in the preview pictures) one in its shape.
        if (icon != null) Image(icon, "Car info", at.clip(RoundedCornerShape(8.dp)))
        else Box(at.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Car, "Car info", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.weight(1f))
        // No shortcut to BYD Destroyer Services here (owner, 2026-12-20); the music card above or below this one instead.
        if (split) {
            IconButton({ action("split") }) { Icon(Icons.Split, "Show the music card too") }
            Spacer(Modifier.width(4.dp))
        }
        IconButton({ action("close") }) { Icon(Icons.Close, "Close the card") }
    }
}

// No data: why, and what to do.

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Message(status: String, compact: Boolean, action: (String) -> Unit) {
    val (text, button, act) = when (status) {
        "loading" -> Triple("Reading the car", null, "")
        "missing" -> Triple("Install BYD Destroyer Services to see your car's information", null, "")
        "old" -> Triple("Update BYD Destroyer Services to see your car's information", "Open", "open")
        "off" -> Triple("App access is switched off in BYD Destroyer Services", "Open", "open")
        "not_allowed" -> Triple("Allow Maps in BYD Destroyer Services once", "Allow", "allow")
        "unavailable" -> Triple("The car doesn't report its information right now", null, "")
        else -> Triple("Could not read the car's information", "Open", "open")
    }
    Column(Modifier.fillMaxSize().padding(bottom = 10.dp)) {
        if (!compact) Header(false, null, action)
        Row(Modifier.weight(1f).padding(start = 24.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (status == "loading") {
                LoadingIndicator()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text, style = if (compact) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium)
                if (button != null && !compact) Button({ action(act) }) { Text(button) }
            }
            if (compact) {
                if (button != null) Button({ action(act) }) { Text(button) }
                IconButton({ action("close") }) { Icon(Icons.Close, "Close the card") }
            }
        }
    }
}
