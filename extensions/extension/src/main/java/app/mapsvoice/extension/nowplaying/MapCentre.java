package app.mapsvoice.extension.nowplaying;

import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;

/**
 * Maps' Settings → Now playing card → Map centre. Maps centres the map (and the car, while navigating) in its "safe
 * area": the part of its screen no panel covers. The "Now playing card" patch passes the map's part of it (Maps'
 * SafeArea, its route view bounds) through here as Maps builds it: while the card is open, the card's side of the map
 * is left out, so Maps centres the map in the rest and the card no longer covers the car. Maps' own buttons keep
 * their places (they follow the other, primary bounds).
 * <p>
 * The card tells it where it is ({@link #track}); when that changes, it asks Maps to build its safe area again.
 * Logcat tag: {@code MapsNowPlaying}.
 */
@SuppressWarnings("unused")
public final class MapCentre {
    private static final String TAG = "MapsNowPlaying";
    /** On (the default): the map centre moves beside the open card. Off: Maps' own centre. */
    static final String KEY = "map_centre";

    /** {left, right} of the open card in Maps' window (px), and the window's width; null: no card to keep clear. */
    private static volatile int[] card;

    private MapCentre() {
    }

    static boolean enabled(SharedPreferences preferences) {
        return preferences.getBoolean(KEY, true);
    }

    // Injection points: Maps' safe area for the map (left and right edge in its window, px), as Maps builds it.

    /** The map's left edge: right of the card when the card is open at the left of the map. */
    public static int mapLeft(int left, int right) {
        int result = left;
        int[] c = card;
        if (c != null && right - left > 0) {
            boolean cardOnLeft = c[0] + c[1] < c[2];   // its centre left of the window's
            if (cardOnLeft && c[1] > left) {
                result = Math.min(c[1], left + (right - left) * 2 / 3);   // keep at least a third of the map
            }
        }
        report(true, left, right, result);
        return result;
    }

    /** The map's right edge: left of the card when the card is open at the right of the map. */
    public static int mapRight(int left, int right) {
        int result = right;
        int[] c = card;
        if (c != null && right - left > 0) {
            boolean cardOnRight = c[0] + c[1] >= c[2];
            if (cardOnRight && c[0] < right) result = Math.max(c[0], right - (right - left) * 2 / 3);
        }
        report(false, left, right, result);
        return result;
    }

    // The log: one line each time Maps builds its safe area with a different result, so a log shows whether Maps
    // rebuilt it after the card moved ("safe area") and whether the card's side was left out ("narrowed").

    private static volatile String lastLeft, lastRight;

    private static void report(boolean leftEdge, int left, int right, int result) {
        try {
            int[] c = card;
            String line = "safe area " + (leftEdge ? "left" : "right") + " edge: map " + left + ".." + right
                    + (leftEdge ? (result != left ? ", narrowed to start at " + result : ", kept")
                                : (result != right ? ", narrowed to end at " + result : ", kept"))
                    + (c == null ? " (no open card)" : " (card at " + c[0] + ".." + c[1] + ")");
            if (line.equals(leftEdge ? lastLeft : lastRight)) return;
            if (leftEdge) lastLeft = line; else lastRight = line;
            Log.i(TAG, "map centre: " + line);
        } catch (Throwable ignored) {
        }
    }

    // The card.

    private static final int[] where = new int[2];

    /**
     * Called by the card as it draws: where it is now (nothing while it is closed, hidden or the setting is off).
     * A change asks Maps to work out its safe area again (it does when its window insets are applied).
     */
    static void track(View view, boolean open, SharedPreferences preferences) {
        int[] now = null;
        View root = view.getRootView();
        if (open && view.isShown() && view.getWidth() > 0 && root != null && root.getWidth() > 0
                && enabled(preferences)) {
            view.getLocationInWindow(where);
            now = new int[]{where[0], where[0] + view.getWidth(), root.getWidth()};
        }
        int[] before = card;
        if (same(before, now)) return;
        card = now;
        Log.i(TAG, "map centre: " + (now == null ? "Maps' own" : "beside the card at " + now[0] + ".." + now[1]));
        if (root != null) root.post(root::requestApplyInsets);
    }

    /** The card is gone (Maps' screen closed). */
    static void clear(View view) {
        if (card == null) return;
        card = null;
        View root = view.getRootView();
        if (root != null) root.post(root::requestApplyInsets);
    }

    /** Equal, or less than 2 px apart (the card's springs settle on fractions). */
    private static boolean same(int[] a, int[] b) {
        if (a == null || b == null) return a == b;
        return Math.abs(a[0] - b[0]) < 2 && Math.abs(a[1] - b[1]) < 2 && a[2] == b[2];
    }
}
