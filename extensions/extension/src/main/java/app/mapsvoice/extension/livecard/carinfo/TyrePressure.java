package app.mapsvoice.extension.livecard.carinfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Which tyres to warn of, from the car's readings in kPa (left front, right front, left rear, right rear; less than 0: not
 * reported). A tyre counts as low once two readings in a row say so, and is told once, until it has been filled again.
 */
final class TyrePressure {
    /** Under this a tyre is low: 27.6 psi, about a fifth under the usual 33 to 35 psi. Filled again from the second on. */
    static final int LOW = 190, FILLED = 205;
    /** The highest of the four must be a pressure in kPa, or the reading isn't used (another unit, or the car isn't ready). */
    private static final int LEAST = 150, MOST = 450;
    static final float KPA_PER_PSI = 6.894757f;
    private static final String[] NAMES = {"front left", "front right", "rear left", "rear right"};

    private final boolean[] low = new boolean[4], told = new boolean[4], seen = new boolean[4];

    /** A new reading. The tyres to warn of now, usually none. */
    synchronized List<Integer> read(int[] kpa) {
        List<Integer> now = new ArrayList<>();
        int highest = 0;
        if (kpa != null) for (int i = 0; i < Math.min(4, kpa.length); i++) highest = Math.max(highest, kpa[i]);
        if (highest < LEAST || highest > MOST) {
            java.util.Arrays.fill(low, false);
            return now;
        }
        for (int i = 0; i < 4; i++) {
            int p = i < kpa.length ? kpa[i] : -1;
            // 0 is a flat tyre only once its sensor has given a pressure: before, it has none yet.
            boolean isLow = p >= 0 && p < LOW && (p > 0 || seen[i]);
            if (p > 0) seen[i] = true;
            if (p >= FILLED) told[i] = false;
            if (isLow && low[i] && !told[i]) {
                told[i] = true;
                now.add(i);
            }
            low[i] = isLow;
        }
        return now;
    }

    /** A tyre read low once: worth another look soon. */
    synchronized boolean unsure() {
        for (int i = 0; i < 4; i++) if (low[i] && !told[i]) return true;
        return false;
    }

    /** What the notice says. */
    static String text(List<Integer> tyres, int[] kpa, boolean inKpa) {
        StringBuilder t = new StringBuilder(tyres.size() == 1 ? "Low tyre: " : "Low tyres: ");
        for (int i = 0; i < tyres.size(); i++) {
            int tyre = tyres.get(i);
            if (i > 0) t.append(", ");
            t.append(NAMES[tyre]).append(' ').append(inKpa ? kpa[tyre] + " kPa"
                    : String.format(Locale.US, "%.1f psi", kpa[tyre] / KPA_PER_PSI));
        }
        return t.toString();
    }
}
