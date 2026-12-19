package app.mapsvoice.extension.maps.byd;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.mapsvoice.extension.settings.SettingsPage;

/**
 * Battery on arrival for a plug-in hybrid (owner, 2026-12-19: Maps' electric-car planner, fed the car's battery, counts
 * down to well below 0% on his DM-i, which never runs its battery flat: the engine takes over and keeps it charged).
 * <p>
 * Maps shows every battery-on-arrival percentage through one constructor (BatteryOnArrivalInfo: the guidance card, the
 * stops, the search results); the patch passes its text through {@link #arrivalText}. Maps' own figure assumes the
 * battery is the car's only power, so it is right until the battery reaches the level the car keeps in hybrid mode;
 * from there the car holds that level and burns fuel instead. So the estimate is Maps' figure, but never below that
 * level (or below the battery now, when it is already lower: the car keeps it about where it is). A first version: the
 * level is a setting until the owner's drive logs show what the car really keeps.
 * <p>
 * The car's battery comes from BYD Destroyer Services (get_car_info, the same as the Car info card; Maps must be allowed
 * there), read at most every 30 s off the main thread. Unknown, the kept level alone is used.
 * <p>
 * Logcat tag: {@code MapsHybridBattery}.
 */
@SuppressWarnings("unused")
public final class HybridBattery {
    private static final String TAG = "MapsHybridBattery";
    public static final String TITLE = "Battery";
    private static final String PREFS = "byd_hybrid_battery";
    private static final String KEY_ON = "on", KEY_HOLD = "hold";
    /** The levels to choose from (%), and the one before a choice. */
    static final int[] HOLDS = {15, 20, 25, 30, 40, 50};
    private static final int DEFAULT_HOLD = 25;

    private static final Uri SERVICES = Uri.parse("content://com.overlay.byd.destroyer.services.car");
    private static final long BATTERY_MS = 30_000;
    /** A percentage in Maps' text: "66%", "-12 %", "−12%". */
    private static final Pattern PERCENT = Pattern.compile("([-\u2212]?)(\\d+)(\\s*%)");

    private static volatile int battery = -1;
    private static volatile long batteryAt = -BATTERY_MS;
    private static volatile boolean reading;
    private static volatile String lastLog;

    private HybridBattery() {
    }

    /** Turned on by the patch: its settings are in BYD Settings. */
    public static boolean patched() {
        return false;
    }

    private static SharedPreferences prefs() {
        Context c = BydCar.context();
        return c == null ? null : c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean on() {
        SharedPreferences p = prefs();
        return p == null || p.getBoolean(KEY_ON, true);
    }

    static int hold() {
        SharedPreferences p = prefs();
        return p == null ? DEFAULT_HOLD : p.getInt(KEY_HOLD, DEFAULT_HOLD);
    }

    /** Injection point: the start of Maps' battery-on-arrival constructor, its percentage text. */
    public static CharSequence arrivalText(CharSequence text) {
        try {
            if (text == null || !on()) return text;
            String s = text.toString();
            Matcher m = PERCENT.matcher(s);
            if (!m.find()) return text;
            int maps = Integer.parseInt(m.group(2)) * (m.group(1).isEmpty() ? 1 : -1);
            refreshBattery();
            int estimate = estimate(maps, battery, hold());
            if (estimate == maps) return text;
            String note = "Maps " + maps + "% -> " + estimate + "% (battery now " + battery + "%, kept " + hold() + "%)";
            if (!note.equals(lastLog)) {
                lastLog = note;
                Log.i(TAG, note);
            }
            return s.substring(0, m.start()) + estimate + m.group(3) + s.substring(m.end());
        } catch (Throwable t) {
            return text;
        }
    }

    /**
     * [maps]: Maps' battery on arrival as for an electric car; [now]: the battery now (-1 unknown); [hold]: the level the
     * car keeps in hybrid mode. Maps' figure until it reaches that level, then that level; already below it, about where
     * it is now.
     */
    static int estimate(int maps, int now, int hold) {
        int floor = now >= 0 ? Math.min(now, hold) : hold;
        return Math.min(100, Math.max(maps, floor));
    }

    /** The car's battery from BYD Destroyer Services, read again at most every 30 s, off the main thread. */
    private static void refreshBattery() {
        long t = SystemClock.elapsedRealtime();
        if (reading || t - batteryAt < BATTERY_MS) return;
        final Context c = BydCar.context();
        if (c == null) return;
        reading = true;
        batteryAt = t;
        new Thread(() -> {
            try {
                Bundle car = c.getContentResolver().call(SERVICES, "get_car_info", null, null);
                int b = car != null && car.getBoolean("ok") ? car.getInt("battery", -1) : -1;
                battery = b >= 0 && b <= 100 ? b : -1;
            } catch (Throwable missing) {   // BYD Destroyer Services isn't installed, or Maps isn't allowed there
                battery = -1;
            } finally {
                reading = false;
            }
        }, "MapsHybridBattery").start();
    }

    // ---- Settings ----

    public static String summary(Context context) {
        return on() ? "Hybrid: never below " + hold() + "% on arrival" : "Maps' own battery on arrival";
    }

    public static void openPage(Activity host) {
        SettingsPage.open(host, null, TITLE, () -> {
            List<SettingsPage.Row> rows = new ArrayList<>();
            SharedPreferences p = prefs();
            rows.add(SettingsPage.Row.toggle("Battery on arrival for a hybrid",
                    on() ? "Maps' estimate stops at the level the car keeps, instead of going below 0%"
                            : "Off: Maps' own estimate, as for an electric car",
                    on(), value -> { if (p != null) p.edit().putBoolean(KEY_ON, value).apply(); }));
            String[] labels = new String[HOLDS.length];
            int chosen = 0;
            for (int i = 0; i < HOLDS.length; i++) {
                labels[i] = HOLDS[i] + "%";
                if (HOLDS[i] == hold()) chosen = i;
            }
            rows.add(SettingsPage.Row.segmented("Battery the car keeps",
                    "In hybrid mode the engine keeps the battery at about this level", labels, chosen,
                    i -> { if (p != null) p.edit().putInt(KEY_HOLD, HOLDS[i]).apply(); }));
            rows.add(SettingsPage.Row.note("Works where Maps shows the battery on arrival (guidance card, stops, search). "
                    + "Uses the car's battery from BYD Destroyer Services. A test version: the kept level will be set "
                    + "from drive logs."));
            return rows;
        });
    }
}
