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
 * Maps' own panels on the other side - the navigation card (the next turn) and the Re-center button - are left out
 * too while the card is open: with the centre moved away from the card, they could cover the car instead. They are
 * found by their ids ({@link #PANELS}); Maps places them with fixed margins, not from this safe area, so leaving them
 * out doesn't move them. If one is renamed, the centre just stays beside the card.
 * <p>
 * The card tells it where it is ({@link #track}); when that changes, it asks Maps to build its safe area again.
 * Logcat tag: {@code MapsNowPlaying}.
 */
@SuppressWarnings("unused")
public final class MapCentre {
    private static final String TAG = "MapsNowPlaying";
    /** On (the default): the map centre moves beside the open card. Off: Maps' own centre. */
    static final String KEY = "map_centre";
    /** Maps' panels on the map: the navigation card and the Re-center button. */
    private static final String[] PANELS = {"nav_card_view", "recenter_button_container"};

    /**
     * {left, right} of the open card in Maps' window (px), the window's width, and the edge of Maps' panels on the
     * other side (the right edge of those at the left, or the left edge of those at the right; -1: none shown);
     * null: no card to keep clear.
     */
    private static volatile int[] card;

    private MapCentre() {
    }

    static boolean enabled(SharedPreferences preferences) {
        return preferences.getBoolean(KEY, true);
    }

    // Injection points: Maps' safe area for the map (left and right edge in its window, px), as Maps builds it.

    /** The map's left edge: right of the card or of Maps' panels, whichever is at the left. */
    public static int mapLeft(int left, int right) {
        int result = edges(left, right)[0];
        report(true, left, right, result);
        return result;
    }

    /** The map's right edge: left of the card or of Maps' panels, whichever is at the right. */
    public static int mapRight(int left, int right) {
        int result = edges(left, right)[1];
        report(false, left, right, result);
        return result;
    }

    /**
     * The map's {left, right} edges: the card's side left out (at least a third of the map kept), then Maps' panels
     * on the other side, if at least a quarter of the map is still left.
     */
    private static int[] edges(int left, int right) {
        int[] c = card;
        if (c == null || right - left <= 0) return new int[]{left, right};
        int l = left, r = right;
        boolean cardOnRight = c[0] + c[1] >= c[2];   // its centre right of the window's
        if (cardOnRight) {
            if (c[0] < r) r = Math.max(c[0], right - (right - left) * 2 / 3);
            if (c[3] > l && c[3] - l < r - l && r - c[3] >= (right - left) / 4) l = c[3];
        } else {
            if (c[1] > l) l = Math.min(c[1], left + (right - left) * 2 / 3);
            if (c[3] >= 0 && c[3] < r && c[3] - l >= (right - left) / 4) r = c[3];
        }
        return new int[]{l, r};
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
                    + (c == null ? " (no open card)" : " (card at " + c[0] + ".." + c[1]
                            + (c[3] >= 0 ? ", Maps' panels to " + c[3] : "") + ")");
            if (line.equals(leftEdge ? lastLeft : lastRight)) return;
            if (leftEdge) lastLeft = line; else lastRight = line;
            Log.i(TAG, "map centre: " + line);
        } catch (Throwable ignored) {
        }
    }

    // The card.

    private static final int[] where = new int[2];
    private static final View[] panels = new View[PANELS.length];
    private static long panelsLookedUp;

    /**
     * Called by the card as it draws (Maps' screen draws often, so this follows Maps' panels too): where the card is
     * now (nothing while it is closed, hidden or the setting is off). A change asks Maps to work out its safe area
     * again (it does when its window insets are applied).
     */
    static void track(View view, boolean open, SharedPreferences preferences) {
        int[] now = null;
        View root = view.getRootView();
        if (open && view.isShown() && view.getWidth() > 0 && root != null && root.getWidth() > 0
                && enabled(preferences)) {
            view.getLocationInWindow(where);
            int cardLeft = where[0], cardRight = where[0] + view.getWidth(), width = root.getWidth();
            boolean cardOnRight = cardLeft + cardRight >= width;
            now = new int[]{cardLeft, cardRight, width, panelsEdge(view, root, cardOnRight, width)};
        }
        int[] before = card;
        if (same(before, now)) return;
        card = now;
        Log.i(TAG, "map centre: " + (now == null ? "Maps' own" : "beside the card at " + now[0] + ".." + now[1]
                + (now[3] >= 0 ? ", clear of Maps' panels to " + now[3] : "")));
        if (root != null) root.post(root::requestApplyInsets);
    }

    /**
     * The edge of Maps' panels shown on the side away from the card: the rightmost right edge of those at the left
     * (card on the right), or the leftmost left edge of those at the right; -1 when none is shown.
     */
    private static int panelsEdge(View card, View root, boolean cardOnRight, int width) {
        try {
            long now = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i < PANELS.length; i++) {
                if ((panels[i] == null || !panels[i].isAttachedToWindow()) && now - panelsLookedUp > 1000) {
                    int id = card.getResources().getIdentifier(PANELS[i], "id", card.getContext().getPackageName());
                    if (id == 0) {
                        id = card.getResources().getIdentifier(PANELS[i], "id", "com.google.android.apps.maps");
                    }
                    panels[i] = id == 0 ? null : root.findViewById(id);
                }
            }
            if (now - panelsLookedUp > 1000) panelsLookedUp = now;
            int edge = -1;
            for (View panel : panels) {
                if (panel == null || !panel.isShown() || panel.getWidth() == 0 || panel.getHeight() == 0
                        || panel.getAlpha() < 0.05f) continue;
                panel.getLocationInWindow(where);
                int left = where[0], right = where[0] + panel.getWidth();
                boolean onLeft = left + right < width;
                if (cardOnRight && onLeft) edge = Math.max(edge, right);
                else if (!cardOnRight && !onLeft) edge = edge < 0 ? left : Math.min(edge, left);
            }
            return edge;
        } catch (Throwable error) {
            return -1;
        }
    }

    /** The card is gone (Maps' screen closed). */
    static void clear(View view) {
        if (card == null) return;
        card = null;
        View root = view.getRootView();
        if (root != null) root.post(root::requestApplyInsets);
    }

    /** Equal, or less than 2 px apart (the card's springs and Maps' panels settle on fractions). */
    private static boolean same(int[] a, int[] b) {
        if (a == null || b == null) return a == b;
        return Math.abs(a[0] - b[0]) < 2 && Math.abs(a[1] - b[1]) < 2 && a[2] == b[2] && Math.abs(a[3] - b[3]) < 2;
    }
}
