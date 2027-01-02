package app.mapsvoice.extension.livecard.carinfo;

import android.os.Bundle;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Whether the Car info page would look the same with other values. The module draws the whole page for every new set of them, also when nothing
 * on it changed, as on most readings (owner, 2027-01-02: nothing wasted).
 */
final class Shown {
    /** What BYD Destroyer Services also answers and the page doesn't show. Anything not named here counts, so a new value is never missed. */
    private static final Set<String> UNSEEN = new HashSet<>(Arrays.asList("message", "engine_rpm", "engine_power", "energy_state", "battery_energy",
            "battery_hold", "battery_save", "temp_outside", "temp_set", "ac_on", "fuel_use_text"));
    private static final List<String> UNSEEN_STARTS = Arrays.asList("learned_", "road_", "aux_");

    private Shown() {
    }

    static boolean same(Bundle a, Bundle b) {
        if (a == null || b == null) return a == b;
        Set<String> keys = new HashSet<>(a.keySet());
        keys.addAll(b.keySet());
        for (String key : keys) {
            if (unseen(key)) continue;
            if (a.containsKey(key) != b.containsKey(key)) return false;
            Object x = a.get(key), y = b.get(key);
            boolean same = x instanceof Bundle && y instanceof Bundle ? same((Bundle) x, (Bundle) y)
                    : Objects.deepEquals(x, y);      // arrays by what is in them
            if (!same) return false;
        }
        return true;
    }

    private static boolean unseen(String key) {
        if (UNSEEN.contains(key)) return true;
        for (String start : UNSEEN_STARTS) if (key.startsWith(start)) return true;
        return false;
    }
}
