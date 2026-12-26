package app.mapsvoice.extension.maps.byd

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

class FakeServices : ContentProvider() {
    companion object { var old = false; var save = false }
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
        if (old || method != "get_arrivals") { putBoolean("ok", false); putString("error", "unknown_method"); putString("message", "Unknown"); return@apply }
        val kept = if (save) 47 else 20
        putBoolean("ok", true); putInt("battery", 60); putDouble("battery_energy", 4.98); putDouble("battery_capacity", 8.3); putDouble("road_constant_n", 230.0); putDouble("road_quadratic_n", 0.47); putDouble("aux_base_w", 310.0); putDouble("aux_ac_w_per_c", 95.0)
        putBoolean("ac_on", true); putInt("temp_outside", 33); putInt("temp_set", 24); putInt("mass_kg", 1575); putInt("motor_w", 132000); putInt("charging_w", 3300); putDouble("loss_braking", .3)
        putIntArray("arrive_battery", IntArray(400) { maxOf(kept, 60 - it) }); putIntArray("arrive_fuel", IntArray(400) { 50 - maxOf(0, it - (60 - kept)) / 17 })
        putString("message", if (save) "Save at 50% (counting on about 47%). Learned from 412 km of your driving." else "Auto, keeps 20%. Learned from 412 km of your driving.")
    }
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
class ArrivalWholeCardShotsTest {
    private lateinit var a: ComponentActivity
    private fun wait(ms: Int) { var t = 0; while (t < ms) { a.window.decorView.viewTreeObserver.dispatchOnPreDraw(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); t += 16 } }
    private fun icon() = ImageView(a).apply { setImageBitmap(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }) }

    @Test fun works() {
        val app = RuntimeEnvironment.getApplication()
        val info = ProviderInfo().apply { authority = "com.gil.byd.destroyer.services.car"; name = FakeServices::class.java.name; packageName = "x"; exported = true }
        shadowOf(app.packageManager).addOrUpdateProvider(info); Robolectric.buildContentProvider(FakeServices::class.java).create(info)
        app.getSharedPreferences("byd_hybrid_battery", Context.MODE_PRIVATE).edit().putInt("mode", 2).commit()
        EnergyFeed.attach(app); ArrivalRows.start(app)
        assertTrue("on", EnergyFeed.isOn())
        a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        repeat(40) { Thread.sleep(20); shadowOf(EnergyFeedLooper()).idleFor(Duration.ofMillis(100)); wait(32) }
        assertEquals("Auto, keeps 20%. Learned from 412 km of your driving.", EnergyFeed.source())
        val model = EnergyFeed.openEnergyModel(Uri.parse("content://x"))!!.readBytes(); assertTrue(model.size > 500)

        // The trip card's figure: Maps says 9% (as an electric car), and far below nothing on a long trip.
        assertEquals("20% · 50%", plain(HybridBattery.arrivalText(null, "20%")))
        assertEquals("20% · 49%", plain(HybridBattery.arrivalText(null, "3%")))
        assertEquals("20% · ≤43%", plain(HybridBattery.arrivalText(null, "-99%")))
        // The place card.
        fun row(text: String?): Pair<View, TextView> { val t = TextView(a).apply { this.text = text; textSize = 18f; setTextColor(Color.BLACK) }; val l = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(20, 12, 20, 12); addView(icon(), LinearLayout.LayoutParams(40, 40)); addView(t, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 16 }) }; return l to t }
        val card = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE); addView(TextView(a).apply { text = "SM Mall of Asia"; textSize = 24f; setPadding(20, 20, 20, 8) }) }
        val (arrive, arriveText) = row(HybridBattery.arrivalSentence("Arrive with 20%")); val (back, backText) = row(HybridBattery.arrivalSentence("Return with 9%"))
        card.addView(arrive); card.addView(back); a.setContentView(FrameLayout(a).apply { setBackgroundColor(0xFFDCE7E0.toInt()); addView(card, FrameLayout.LayoutParams(700, -2)) })
        wait(800); shot("arrive-return")
        assertEquals("Arrive with", arriveText.text.toString().substringBefore(BatteryGlyph.FALLBACK).trim())
        assertEquals("Maps' own icon before the words is gone", View.GONE, (arrive as LinearLayout).getChildAt(0).visibility)
        assertEquals(1, (arriveText.text as android.text.Spanned).getSpans(0, 99, BatteryGlyph::class.java).size); assertEquals(View.VISIBLE, back.visibility)
        // "Return with" hidden: its row goes, "Arrive with" stays.
        app.getSharedPreferences("byd_hybrid_battery", Context.MODE_PRIVATE).edit().putBoolean("return_with", false).commit()
        arriveText.text = HybridBattery.arrivalSentence("Arrive with 14%"); backText.text = HybridBattery.arrivalSentence("Return with -30%")
        wait(800); shot("arrive-only")
        assertEquals(View.GONE, back.visibility); assertEquals(View.VISIBLE, arrive.visibility); assertTrue(card.height < 260)
        // The setting back on: the next place shows it again.
        app.getSharedPreferences("byd_hybrid_battery", Context.MODE_PRIVATE).edit().putBoolean("return_with", true).commit()
        backText.text = HybridBattery.arrivalSentence("Return with -30%"); wait(400); assertEquals(View.VISIBLE, back.visibility)
        // Save in the car: the next reading changes the figures.
        FakeServices.save = true; repeat(30) { Thread.sleep(10); shadowOf(EnergyFeedLooper()).idleFor(Duration.ofMillis(500)); wait(32) }
        assertEquals("47% · 50%", plain(HybridBattery.arrivalText(null, "45%"))); assertTrue(EnergyFeed.source().startsWith("Save at 50%"))
        // The settings page opens in each mode.
        for (m in 0..2) { app.getSharedPreferences("byd_hybrid_battery", Context.MODE_PRIVATE).edit().putInt("mode", m).commit(); HybridBattery.openPage(a); wait(300) }
        // An old Services: no battery in Maps, and the reason.
        FakeServices.old = true; repeat(90) { Thread.sleep(5); shadowOf(EnergyFeedLooper()).idleFor(Duration.ofMillis(500)); org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(100)) }
        assertNull(EnergyFeed.openEnergyModel(Uri.parse("content://x"))); assertTrue(EnergyFeed.source(), EnergyFeed.source().startsWith("Update BYD"))
    }

    private fun EnergyFeedLooper(): Looper = (EnergyFeed::class.java.getDeclaredField("reader").apply { isAccessible = true }.get(null) as android.os.Handler).looper
    private fun plain(t: CharSequence?) = t.toString().replace(BatteryGlyph.FALLBACK, "").replace(FuelIcon.FALLBACK, "").replace(Regex(" +"), " ").trim()
    private fun shot(name: String) { val dir = System.getenv("SHOTS") ?: return; val v = a.findViewById<View>(android.R.id.content); val b = Bitmap.createBitmap(760, 320, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(dir, "whole-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
}
