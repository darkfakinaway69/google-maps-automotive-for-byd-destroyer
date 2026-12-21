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
                    shownSize == "third" -> Small(car, hidden, values.appIcon(), action)
                    else -> Large(car, own, values.getBoolean("dark", true), hidden, values.getBoolean("can_split"),
                        values.appIcon(), shownSize == "two_thirds", action)
                }
            }
        }
    }
}

// The card at a third (owner, 2026-12-21: built like the music card's): its top row the music card's top row, here the
// combined range with BYD Destroyer Services' icon where the song's cover is, and X; under it, battery and fuel where
// the music card has its controls. The same sizes and places as the music card's, its rows in the middle of the card.

@Composable
private fun Small(car: Bundle, hidden: Set<String>, icon: ImageBitmap?, action: (String) -> Unit) {
    val range = if ("range" in hidden) null else car.combinedRange()
    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 20.dp, end = 7.dp, bottom = 14.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                if (range != null) Row {
                    Text(range.toString(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                        fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(" km", Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                } else Text("Car info", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold, maxLines = 1)
                Text(if (range != null) "Combined range" else "BYD Destroyer Services", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (icon != null) Image(icon, null, Modifier.align(Alignment.CenterVertically).padding(start = 8.dp, end = 10.dp).size(52.dp)
                .clip(RoundedCornerShape(10.dp)))
            CloseUp(action)
        }
        // Where the music card has its controls (64 dp, 6 dp under the top row).
        Row(Modifier.padding(top = 6.dp, end = 17.dp).height(64.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if ("levels" in hidden) Note("Battery and fuel are turned off in the settings")
            else {
                SmallLevel(Icons.Bolt, "Battery", car.int("battery"), null, car.int("range_electric"), Modifier.weight(1f))
                SmallLevel(Icons.Fuel, "Fuel", car.int("fuel"), null, car.int("range_fuel"), Modifier.weight(1f))
            }
        }
    }
}

/** The X as the music card has it: a 48 dp button reaching 17 dp up and right past its row. */
@Composable
private fun CloseUp(action: (String) -> Unit) =
    Box(Modifier.layout { m, c ->
        val p = m.measure(c)
        val up = 17.dp.roundToPx()
        layout(p.width, p.height - up) { p.place(0, -up) }
    }) { IconButton({ action("close") }) { Icon(Icons.Close, "Close the card") } }

@Composable
private fun SmallLevel(icon: ImageVector, name: String, percent: Int?, litres: Pair<String, String>?, range: Int?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, name, Modifier.size(20.dp), tint = levelColor(percent))
            Spacer(Modifier.width(6.dp))
            Text(litres?.run { "$first $second" } ?: percent(percent), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (range != null) Note("$range km")
        }
        Bar(percent, 8.dp)
    }
}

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
            Modifier.weight(1f).padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp), scrolls = !twoThirds) { part ->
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
        if (icon != null) Image(icon, "Car info", at.clip(RoundedCornerShape(8.dp)))
        else Icon(Icons.Car, "Car info", at, tint = MaterialTheme.colorScheme.primary)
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
