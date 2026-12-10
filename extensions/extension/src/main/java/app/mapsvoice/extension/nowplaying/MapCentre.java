package app.mapsvoice.extension.nowplaying;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import java.util.Arrays;

/**
 * Maps' Settings → Now playing card → Map centre. Maps centres the map (and the car, while navigating) in its "safe
 * area": the part of its screen no panel covers. The "Now playing card" patch passes the map's part of it (Maps'
 * SafeArea, its route view bounds) through here as Maps builds it. While the card is open, Maps gets the widest strip
 * of the map that nothing covers:
 * <ul>
 * <li>navigating: between the card and Maps' navigation card (the next turn) with its Re-center button;</li>
 * <li>not navigating: between the card and the other edge of the screen.</li>
 * </ul>
 * Everything is measured where it is on the screen: even with the card and Maps' navigation card on the same side,
 * the centre lands in the part neither covers. (The card itself keeps to the side away from Maps' own controls, see
 * {@link #controlsOnRight}.) Maps' own buttons keep
 * their places (they follow the other, primary bounds), and so do Maps' panels (fixed margins).
 * <p>
 * The card tells it where everything is as it draws ({@link #track}); when that changes, it asks Maps to build its
 * safe area again. Logcat tag: {@code MapsNowPlaying}.
 */
@SuppressWarnings("unused")
public final class MapCentre {
    private static final String TAG = "MapsNowPlaying";
    /** On (the default): the map centre moves beside the open card. Off: Maps' own centre. */
    static final String KEY = "map_centre";
    /** Maps' navigation card (the next turn): shown while navigating. */
    static final String NAV_CARD = "nav_card_view";
    /** Maps' Re-center button: counted only while navigating (with the navigation card). */
    private static final String RECENTER = "recenter_button_container";

    /**
     * Strips of the map that are covered, {left, right} in Maps' window (px): the open card first, then Maps'
     * panels; null: no open card (Maps' own centre).
     */
    private static volatile int[][] covered;

    private MapCentre() {
    }

    static boolean enabled(SharedPreferences preferences) {
        return preferences.getBoolean(KEY, true);
    }

    // Injection points: Maps' safe area for the map (left and right edge in its window, px), as Maps builds it.

    /** The map's left edge: the left end of the widest strip nothing covers. */
    public static int mapLeft(int left, int right) {
        int result = edges(left, right)[0];
        report(true, left, right, result);
        return result;
    }

    /** The map's right edge: the right end of the widest strip nothing covers. */
    public static int mapRight(int left, int right) {
        int result = edges(left, right)[1];
        report(false, left, right, result);
        return result;
    }

    /**
     * The map's {left, right}: the widest gap between the covered strips, if it keeps at least a third of the map;
     * else the widest gap beside the card alone (Maps' panels left out); else the whole map.
     */
    static int[] edges(int left, int right) {
        int[][] c = covered;
        if (c == null || right - left <= 0) return new int[]{left, right};
        int least = (right - left) / 3;
        int[] gap = widestGap(left, right, c, c.length);
        if (gap[1] - gap[0] >= least) return gap;
        gap = widestGap(left, right, c, 1);
        if (gap[1] - gap[0] >= least) return gap;
        return new int[]{left, right};
    }

    /** The widest part of left..right that the first [count] strips don't cover. */
    private static int[] widestGap(int left, int right, int[][] strips, int count) {
        int[][] s = Arrays.copyOf(strips, count);
        Arrays.sort(s, (a, b) -> Integer.compare(a[0], b[0]));
        int bestL = left, bestR = left, at = left;
        for (int[] strip : s) {
            int l = Math.max(left, strip[0]), r = Math.min(right, strip[1]);
            if (r <= l) continue;
            if (l - at > bestR - bestL) {
                bestL = at;
                bestR = l;
            }
            at = Math.max(at, r);
        }
        if (right - at > bestR - bestL) {
            bestL = at;
            bestR = right;
        }
        return new int[]{bestL, bestR};
    }

    // The log: one line each time Maps builds its safe area with a different result.

    private static volatile String lastLeft, lastRight;

    private static void report(boolean leftEdge, int left, int right, int result) {
        try {
            String line = "safe area " + (leftEdge ? "left" : "right") + " edge: map " + left + ".." + right
                    + (leftEdge ? (result != left ? ", narrowed to start at " + result : ", kept")
                                : (result != right ? ", narrowed to end at " + result : ", kept"))
                    + " (" + describe(covered) + ")";
            if (line.equals(leftEdge ? lastLeft : lastRight)) return;
            if (leftEdge) lastLeft = line; else lastRight = line;
            Log.i(TAG, "map centre: " + line);
        } catch (Throwable ignored) {
        }
    }

    private static String describe(int[][] c) {
        if (c == null) return "no open card";
        StringBuilder text = new StringBuilder("card at " + c[0][0] + ".." + c[0][1]);
        for (int i = 1; i < c.length; i++) text.append(", Maps' panel at ").append(c[i][0]).append("..").append(c[i][1]);
        return text.toString();
    }

    // The card.

    private static final int[] where = new int[2];
    private static View navCard, recenter;
    private static long lookedUp;

    /**
     * Called by the card as it draws (Maps' screen draws whenever its panels change, so this follows them too): what
     * covers the map now (nothing while the card is closed, hidden or the setting is off). A change asks Maps to work
     * out its safe area again (it does when its window insets are applied).
     */
    static void track(View view, boolean open, SharedPreferences preferences) {
        int[][] now = null;
        View root = view.getRootView();
        if (open && view.isShown() && view.getWidth() > 0 && root != null && root.getWidth() > 0
                && enabled(preferences)) {
            view.getLocationInWindow(where);
            int[] card = {where[0], where[0] + view.getWidth()};
            findPanels(view, root);
            int[] nav = strip(navCard);
            if (nav == null) {
                now = new int[][]{card};
            } else {
                int[] button = strip(recenter);
                now = button == null ? new int[][]{card, nav} : new int[][]{card, nav, button};
            }
        }
        if (same(covered, now)) return;
        covered = now;
        Log.i(TAG, "map centre: " + (now == null ? "Maps' own" : "beside the open card, " + describe(now)));
        if (root != null) root.post(root::requestApplyInsets);
    }

    /** Maps' navigation card on the screen, {left, right} in the window; null when it isn't shown (not navigating). */
    static int[] navCardStrip(View view) {
        View root = view.getRootView();
        if (root == null) return null;
        findPanels(view, root);
        return strip(navCard);
    }

    /**
     * Maps' own controls, with how much each counts towards its side: the navigation card and the search box (3), and
     * the round map buttons (1 each).
     */
    private static final String[] CONTROLS = {NAV_CARD, "main_suggested_destinations_search_box",
            "map_buttons_view_settings_button", "map_buttons_view_mute_container", "map_buttons_view_zoom_in",
            "map_buttons_view_compass_container"};
    private static final int[] WEIGHTS = {3, 3, 1, 1, 1, 1};
    private static final View[] controls = new View[CONTROLS.length];
    private static long controlsLookedUp;

    /**
     * Which side of the screen Maps' own controls are on, as they are shown now: true at the right, false at the left,
     * null when none is shown or they are evenly on both sides.
     */
    static Boolean controlsOnRight(View view) {
        View root = view.getRootView();
        if (root == null || root.getWidth() == 0) return null;
        long now = SystemClock.uptimeMillis();
        boolean missing = false;
        for (View control : controls) missing |= control == null || !control.isAttachedToWindow();
        if (missing && now - controlsLookedUp >= 1000) {
            controlsLookedUp = now;
            for (int i = 0; i < CONTROLS.length; i++) {
                if (controls[i] == null || !controls[i].isAttachedToWindow()) controls[i] = find(view, root, CONTROLS[i]);
            }
        }
        int right = 0, left = 0;
        for (int i = 0; i < CONTROLS.length; i++) {
            int[] s = strip(controls[i]);
            // Skipped: not shown, or as wide as half the screen (an open search, say: no side).
            if (s == null || (s[1] - s[0]) * 2 > root.getWidth()) continue;
            if (s[0] + s[1] >= root.getWidth()) right += WEIGHTS[i]; else left += WEIGHTS[i];
        }
        if (right == left) return null;
        return right > left;
    }

    /** Looks Maps' panels up by their ids (again at most once a second while one is missing). */
    private static void findPanels(View view, View root) {
        boolean missing = navCard == null || !navCard.isAttachedToWindow()
                || recenter == null || !recenter.isAttachedToWindow();
        long now = SystemClock.uptimeMillis();
        if (!missing || now - lookedUp < 1000) return;
        lookedUp = now;
        navCard = find(view, root, NAV_CARD);
        recenter = find(view, root, RECENTER);
    }

    private static View find(View view, View root, String name) {
        try {
            int id = view.getResources().getIdentifier(name, "id", view.getContext().getPackageName());
            if (id == 0) id = view.getResources().getIdentifier(name, "id", "com.google.android.apps.maps");
            return id == 0 ? null : root.findViewById(id);
        } catch (Throwable error) {
            return null;
        }
    }
    /** Where [panel] is across the window, or null when it isn't shown. */
    private static int[] strip(View panel) {
        try {
            if (panel == null || !panel.isAttachedToWindow() || !panel.isShown() || panel.getWidth() == 0
                    || panel.getHeight() == 0 || panel.getAlpha() < 0.05f) return null;
            int[] at = new int[2];
            panel.getLocationInWindow(at);
            return new int[]{at[0], at[0] + panel.getWidth()};
        } catch (Throwable error) {
            return null;
        }
    }

    /** The card is gone (Maps' screen closed). */
    static void clear(View view) {
        if (covered == null) return;
        covered = null;
        View root = view.getRootView();
        if (root != null) root.post(root::requestApplyInsets);
    }

    /** Equal, or less than 2 px apart (the card's springs and Maps' panels settle on fractions). */
    private static boolean same(int[][] a, int[][] b) {
        if (a == null || b == null) return a == b;
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i][0] - b[i][0]) >= 2 || Math.abs(a[i][1] - b[i][1]) >= 2) return false;
        }
        return true;
    }
}
