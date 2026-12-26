package app.mapsvoice.extension.livecard.nowplaying

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import app.mapsvoice.cards.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

class FakeCar : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
        putBoolean("ok", true); putInt("api", 16); putString("car_model", "BYD Destroyer 05"); putString("car_trim", "Dynamic"); putBoolean("has_sunroof", false); putString("theme", "nebula")
        putString("pressure_unit", "psi"); putInt("battery", 78); putInt("range_electric", 42); putInt("fuel", 56); putInt("range_fuel", 640)
        putIntArray("tyres", intArrayOf(240, 238, 241, 237)); putIntArray("tyre_temps", intArrayOf(34, 34, 31, 31)); putIntArray("lights", intArrayOf(1, 1, 0, 0, 0)); putIntArray("doors", intArrayOf(0, 0, 0, 0, 0, 0)); putIntArray("windows", intArrayOf(0, -1, -1, -1))
        putString("gear", "D"); putDouble("fuel_use_car", 3.6); putDouble("fuel_use_car_50", 4.5); putInt("distance", 12345); putInt("distance_electric", 8000); putInt("distance_hybrid", 4345)
    }
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

private var started = 0
/** The whole Live card with a stand-in for Maps' screen around it: does it run, does it cover anything, does it stay still. */
internal abstract class WholeCard {
    protected lateinit var a: ComponentActivity
    protected lateinit var stage: FrameLayout
    protected lateinit var maps: FrameLayout
    internal lateinit var card: NowPlayingCard
    protected val important = LinkedHashMap<String, View>()
    protected var crash: Throwable? = null
    protected var tapped = 0
    protected val d get() = a.resources.displayMetrics.density
    protected fun dp(v: Number) = Math.round(v.toFloat() * d)

    protected fun box(name: String, id: Int, colour: Int, w: Int, h: Int, gravity: Int, l: Int = 16, t: Int = 16, r: Int = 16, b: Int = 16, tap: Boolean = false, into: FrameLayout = maps): FrameLayout {
        val v = FrameLayout(a); if (id != 0) v.id = id
        v.background = GradientDrawable().apply { setColor(colour); cornerRadius = dp(20).toFloat() }
        v.elevation = dp(4).toFloat(); if (tap) { v.isClickable = true; v.setOnClickListener { tapped++ } }
        v.addView(TextView(a).apply { text = name; setTextColor(if (Color.luminance(colour) > .5f) Color.BLACK else Color.WHITE); textSize = 14f; setPadding(dp(8), dp(8), 0, 0) })
        into.addView(v, FrameLayout.LayoutParams(if (w < 0) -1 else dp(w), dp(h), gravity).apply { leftMargin = dp(l); topMargin = dp(t); rightMargin = dp(r); bottomMargin = dp(b) })
        important[name] = v
        return v
    }

    protected fun navigate(on: Boolean) {
        maps.removeAllViews(); important.clear()
        // The map, and as in many apps a see-through shade over all of it with things in it: neither is a page.
        val holder0 = FrameLayout(a).apply { setBackgroundColor(0xFFDCE7E0.toInt()) }; maps.addView(holder0, FrameLayout.LayoutParams(-1, -1)); holder0.addView(SurfaceView(a), FrameLayout.LayoutParams(-1, -1))
        val shade = FrameLayout(a).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x22000000, 0)); addView(TextView(a).apply { text = "Map data" }) }; maps.addView(shade, FrameLayout.LayoutParams(-1, -1))
        val right = Gravity.TOP or Gravity.RIGHT
        box("Settings", R.id.map_buttons_view_settings_button, Color.WHITE, 56, 56, right, tap = true)
        box("Mute", R.id.map_buttons_view_mute_container, Color.WHITE, 56, 56, right, t = 88, tap = true)
        box("Zoom", R.id.map_buttons_view_zoom_in, Color.WHITE, 56, 112, Gravity.RIGHT or Gravity.CENTER_VERTICAL, tap = true)
        if (!on) { box("Search here", R.id.main_suggested_destinations_search_box, Color.WHITE, 420, 72, Gravity.TOP or Gravity.LEFT, tap = true); return }
        box("300 m  Turn right", R.id.nav_card_view, 0xFF0B6B4F.toInt(), 420, 140, Gravity.TOP or Gravity.LEFT)
        val holder = FrameLayout(a)
        maps.addView(holder, FrameLayout.LayoutParams(-1, dp(220), Gravity.BOTTOM))
        val trip = box("32 min · 18 km · 10:45", R.id.trip_card, Color.WHITE, -1, 104, Gravity.BOTTOM, into = holder)
        val exit = FrameLayout(a).apply { id = R.id.trip_exit; background = GradientDrawable().apply { setColor(Color.RED); cornerRadius = dp(28).toFloat() }; isClickable = true; setOnClickListener { tapped++ } }
        trip.addView(exit, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(16) })
        box("Re-center", R.id.recenter_button_container, Color.WHITE, 140, 56, Gravity.BOTTOM or Gravity.LEFT, b = 136, tap = true, into = holder)
        box("60", R.id.speed_limit_view, Color.WHITE, 56, 64, Gravity.BOTTOM or Gravity.RIGHT, b = 136, into = holder)
    }

    protected fun run(ms: Int) { var t = 0; while (t < ms) { stage.rootView.viewTreeObserver.dispatchOnPreDraw(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); t += 16; if (t % 320 == 0) Thread.sleep(4) }; crash?.let { throw AssertionError("crashed", it) } }

    protected fun start(nav: Boolean, music: Boolean, car: Boolean, prefs: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crash = e }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(20L * ++started)); org.robolectric.shadows.ShadowLog.clear()
        val ctx = RuntimeEnvironment.getApplication()
        val info = ProviderInfo().apply { authority = "com.gil.byd.destroyer.services.car"; name = FakeCar::class.java.name; packageName = "com.gil.byd.destroyer.services"; exported = true; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.gil.byd.destroyer.services" } }
        shadowOf(ctx.packageManager).addOrUpdateProvider(info)
        Robolectric.buildContentProvider(FakeCar::class.java).create(info)
        ctx.getSharedPreferences(NowPlayingCard.PREFERENCES, Context.MODE_PRIVATE).edit().clear().putBoolean(app.mapsvoice.extension.livecard.carinfo.CarInfo.KEY, car).putBoolean("card_shown_youtube_music", true).apply(prefs).commit()
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val module = Class.forName("app.mapsvoice.extension.livecard.carinfo.CardModule")
        val made = module.getDeclaredConstructor(ClassLoader::class.java, android.content.res.Resources::class.java, String::class.java).apply { isAccessible = true }.newInstance(javaClass.classLoader, a.resources, a.packageName)
        module.getDeclaredField("loaded").apply { isAccessible = true }.set(null, made)
        stage = a.findViewById(android.R.id.content)
        maps = FrameLayout(a)
        stage.addView(maps, FrameLayout.LayoutParams(-1, -1)); stage.setBackgroundColor(0xFFDCE7E0.toInt())
        navigate(nav)
        card = NowPlayingCard(a, Player(a))
        stage.addView(card, NowPlayingCard.layoutParams(card))
        run(500)
        if (music) song()
        repeat(20) { Thread.sleep(20); run(160) }
        still()
    }

    protected fun song() {
        val art = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, 0xFF7B3FE4.toInt(), 0xFFE4683F.toInt(), Shader.TileMode.CLAMP) }) }
        card.onPlayerChanged(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "A rather long song title that has to move past").putString(MediaMetadata.METADATA_KEY_ARTIST, "Some Artist").putLong(MediaMetadata.METADATA_KEY_DURATION, 215_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build(),
            PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 65_000, 1f, SystemClock.elapsedRealtime()).setActions(PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS).build(), null)
    }

    protected fun rect(v: View): Rect { val p = IntArray(2); v.getLocationInWindow(p); return Rect(p[0], p[1], p[0] + v.width, p[1] + v.height) }
    protected fun save(name: String) { val dir = System.getenv("SHOTS") ?: return; val b = Bitmap.createBitmap(stage.width, stage.height, Bitmap.Config.ARGB_8888); stage.draw(Canvas(b)); File(dir, "whole-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }

    protected fun places() = listOf(rect(card)) + important.values.map(::rect)
    /** Waits until nothing has moved for a second; how long that took is in [took]. */
    protected fun still(): Int { var t = 0; var same = 0; var was = places(); while (same < 1000) { run(80); t += 80; val now = places(); if (now == was) same += 80 else { same = 0; was = now }; if (t > 15_000) fail("never still: $was") }; took = t - 1000; return t }
    protected var took = 0

    /** Saves a picture, then: nothing covered, all on the screen, and nothing moves any more. */
    protected fun check(name: String, open: Boolean = true, clear: Boolean = true) {
        still(); save(name)
        val c = rect(card); val all = rect(stage)
        val said = "$name (still after $took ms): card $c, " + important.entries.joinToString { it.key + " " + rect(it.value) } + "\n" + org.robolectric.shadows.ShadowLog.getLogs().filter { it.tag.startsWith("Maps") }.takeLast(14).joinToString("\n") { it.tag + ": " + it.msg + (it.throwable?.stackTraceToString()?.take(600) ?: "") } + "\n"
        assertEquals("$said: shown", View.VISIBLE, card.visibility)
        if (open) assertTrue("$said: on the screen", all.contains(c))
        val views = important.values.map(::rect)
        if (clear) for ((n, v) in important) { assertFalse("$said: $n is covered", Rect.intersects(rect(v), c)); assertTrue("$said: $n on the screen", all.contains(rect(v))) }
        if (clear) for (i in views.indices) for (j in 0 until i) assertFalse("$said: two of Maps' lie on each other", Rect.intersects(views[i], views[j]))
        repeat(12) { run(400); assertEquals("$said: it moves", c, rect(card)); assertEquals("$said: Maps' moves", views, important.values.map(::rect)) }
    }

    protected fun tap(x: Float, y: Float) {
        val t = SystemClock.uptimeMillis(); val root = stage.rootView
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)); run(48)
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 48, MotionEvent.ACTION_UP, x, y, 0)); run(48)
    }
    protected fun bottom() { assertTrue("at the bottom", rect(card).bottom > rect(stage).top + stage.height * 0.93f) }

    protected fun navigating(name: String, music: Boolean, car: Boolean, more: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        start(true, music, car, more); check(name); bottom()
        assertTrue("the trip card is above ours", rect(a.findViewById(R.id.trip_card)).bottom <= rect(card).top)
        for (id in listOf(R.id.trip_exit, R.id.recenter_button_container)) { val r = rect(a.findViewById(id)); val was = tapped; tap(r.exactCenterX(), r.exactCenterY()); assertEquals("it can still be tapped", was + 1, tapped) }
    }
    /** Navigation starts and ends with the cards open; the trip card goes back to its own place when they close. */
    /** Taps change the size, and swiping between pages runs. */
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class MusicWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, false); check("music"); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class MusicThirdWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, false) { putInt("portrait_size", 0) }; check("music-third"); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class CarWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, false, true); check("car"); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class CarThirdWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, false, true) { putInt("portrait_size", 0) }; check("car-third"); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class PairWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, true) { putBoolean("split", true) }; check("pair"); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class NavMusicWholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-music", true, false)
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class NavCarWholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-car", false, true)
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class NavPairWholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-pair", true, true) { putBoolean("split", true) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class NavStartsAndEndsWholeCardShotsTest : WholeCard() {
    @Test fun works() {
        start(false, true, true) { putBoolean("split", true) }
        navigate(true); still(); check("nav-started"); navigate(false); still(); check("nav-ended"); bottom()
        navigate(true); still()
        NowPlayingCard::class.java.getDeclaredMethod("setClosed", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.let { m ->
            m.invoke(card, true); still(); val trip = rect(a.findViewById(R.id.trip_card)); save("closed"); assertEquals("back at its own place", rect(stage).bottom - dp(16), trip.bottom)
            m.invoke(card, false); still(); check("opened-again"); bottom()
        }
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class TapToResizeWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, false); val r = rect(card); tap(r.left + dp(150).toFloat(), r.top + dp(14).toFloat()); run(2000); check("tapped"); assertTrue("smaller", rect(card).height() < r.height()); bottom() }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w720dp-h1280dp-port-night-240dpi")
internal class At240WholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-pair-240", true, true) { putBoolean("split", true) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-night-200dpi", fontScale = 1.3f)
internal class LargeTextWholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-pair-large-text", true, true) { putBoolean("split", true) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-night-200dpi", fontScale = 1.3f)
internal class LargeTextCarWholeCardShotsTest : WholeCard() {
    @Test fun works() = navigating("nav-car-large-text", false, true)
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w1536dp-h864dp-land-notnight-200dpi")
internal class LandscapeWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, true) { putBoolean("split", true) }; check("landscape", clear = false) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w1536dp-h864dp-land-notnight-200dpi")
internal class LandscapeNavWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(true, true, false); check("landscape-nav", clear = false) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class SwitchedOffWholeCardShotsTest : WholeCard() {
    @Test fun works() { start(false, true, true) { putBoolean("portrait_bottom", false) }; check("side", clear = false) }
}

/** Maps' search results open and close, a button that keeps coming and going, a page swipe, the lyrics' room. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [29], qualifiers = "w864dp-h1536dp-port-notnight-200dpi")
internal class RestlessWholeCardShotsTest : WholeCard() {
    @Test fun works() {
        start(true, true, true) { putBoolean("split", true) }
        val b = box("Alert", 0, Color.YELLOW, 300, 90, Gravity.BOTTOM or Gravity.LEFT, b = 260, tap = true); important.remove("Alert")
        // An alert of Maps' that comes and goes every 0.7 s: the cards may move at first, then they stay put, and they never lie on it.
        val seen = HashSet<Rect>()
        for (i in 0 until 60) { b.visibility = if (i % 2 == 0) View.VISIBLE else View.GONE; run(700); if (i > 25) seen.add(rect(card)) }
        assertTrue("still jumping: $seen", seen.size <= 3)
        b.visibility = View.GONE; run(12_000); check("restless-over"); bottom()
        // A page of Maps' over nearly the whole screen: the cards make room.
        val page = box("Search results", 0, Color.WHITE, -1, 1300, Gravity.BOTTOM, tap = true); still(); save("page"); assertTrue("clear of the page or closed: ${rect(card)} ${rect(page)}", !Rect.intersects(rect(card), rect(page)) || rect(card).width() < dp(120))
        assertTrue("it closes for now", rect(card).width() < dp(120)); maps.removeView(page); important.remove("Search results"); still(); check("page-closed"); bottom()
    }
}
