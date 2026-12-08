package app.mapsvoice.extension;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Added to the app's manifest by the "Rounded window corners" patch. Android creates it when the app starts; it then
 * watches the app's screens. While a screen is a floating window (a launcher placed it inside one of its screens),
 * the window is cut to rounded corners and made see-through outside them, so the launcher shows around the corners.
 * Full screen, nothing changes. It holds no data.
 * <p>
 * A launcher can choose the corner size with the float extra {@link #EXTRA_RADIUS} (in dp) on the intent that opens
 * the app; without it the corners are {@link #DEFAULT_RADIUS_DP} dp.
 * <p>
 * A floating window that covers the whole display (the Drive launcher's one-screen mode: Maps is the main app and the
 * launcher's rail is drawn on top of it) gets square corners, no Android caption bar (the grey strip with maximize /
 * close), and Maps' own buttons and cards move out from under the rail; the map itself stays full size. The rail's
 * side comes from the string extra {@link #EXTRA_RAIL_SIDE} ("left", "right" or "none"; default left) and the space it
 * covers from the float extra {@link #EXTRA_RAIL_INSET} (dp from that edge; default {@link #DEFAULT_RAIL_INSET_DP}).
 */
public final class RoundedWindow extends ContentProvider {
    static final String TAG = "RoundedWindow";

    /** Corner size in dp (float), sent by the launcher. */
    public static final String EXTRA_RADIUS = "ph.drive.launcher.extra.CORNER_RADIUS";
    public static final float DEFAULT_RADIUS_DP = 28f;

    /** Which edge the launcher's rail covers when the window fills the display: "left", "right" or "none" (String). */
    public static final String EXTRA_RAIL_SIDE = "ph.drive.launcher.extra.RAIL_SIDE";
    /** How far (dp, float) the rail reaches in from that edge, gaps included. */
    public static final String EXTRA_RAIL_INSET = "ph.drive.launcher.extra.RAIL_INSET";
    /** 10 dp gap + 72 dp rail + 10 dp gap. */
    public static final float DEFAULT_RAIL_INSET_DP = 92f;

    /** Maps' layer with its buttons, cards and messages (the map itself is beside it, so it stays put). */
    private static final String MAPS_UI = "snackbar_coordinator_container_view";
    /** Maps' left button column; its own margin counts as part of the gap next to the rail. */
    private static final String MAPS_BUTTONS = "map_buttons_view_container";

    private static volatile float radiusDp = DEFAULT_RADIUS_DP;
    /** -1 = left, 1 = right, 0 = none. */
    private static volatile int railSide = -1;
    private static volatile float railInsetDp = DEFAULT_RAIL_INSET_DP;
    /** Android's id of the caption bar (-1 = not looked up yet). */
    private static int captionId = -1;

    /** What we did to each screen's window. */
    private static final Map<View, Win> windows = new WeakHashMap<>();

    private static final class Win {
        Boolean rounded;
        Boolean filled;
        boolean captionHidden;
        WeakReference<View> ui;
        WeakReference<View> buttons;
        /** Maps' own padding of its UI layer, and what we added (left, top, right, bottom). */
        final int[] base = new int[4];
        final int[] add = new int[4];
        boolean uiMissingLogged;
        boolean pending;
    }

    @Override
    public boolean onCreate() {
        try {
            Context context = getContext();
            Context app = context == null ? null : context.getApplicationContext();
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new Watcher());
            }
        } catch (Throwable error) {
            Log.w(TAG, "start failed", error);
        }
        return true;
    }

    private static final class Watcher implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            readExtras(activity.getIntent());
        }

        @Override
        public void onActivityResumed(Activity activity) {
            try {
                readExtras(activity.getIntent());
                watch(activity);
            } catch (Throwable error) {
                Log.w(TAG, "could not watch " + activity, error);
            }
        }

        @Override public void onActivityStarted(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }

    private static void readExtras(Intent intent) {
        if (intent == null) return;
        try {
            // 0 ("square") is what a launcher sends for a window that fills the display; that is found from the
            // window's size instead, so it isn't kept: the same window made smaller later (one screen -> two screens,
            // without opening Maps again) must still be rounded.
            float r = intent.getFloatExtra(EXTRA_RADIUS, -1f);
            if (r > 0f) radiusDp = r;
            String side = intent.getStringExtra(EXTRA_RAIL_SIDE);
            if ("left".equals(side)) railSide = -1;
            else if ("right".equals(side)) railSide = 1;
            else if ("none".equals(side)) railSide = 0;
            float inset = intent.getFloatExtra(EXTRA_RAIL_INSET, -1f);
            if (inset >= 0f) railInsetDp = inset;
        } catch (Throwable error) {
            Log.w(TAG, "could not read the launcher's extras", error);
        }
    }

    /** Updates the window now, and again after every layout (moved, resized, maximized, caption shown again). */
    private static void watch(final Activity activity) {
        final Window window = activity.getWindow();
        final View decor = window == null ? null : window.peekDecorView();
        if (decor == null) return;
        final Win win;
        synchronized (windows) {
            Win known = windows.get(decor);
            if (known != null) {
                win = known;
            } else {
                win = new Win();
                windows.put(decor, win);
                decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> later(activity, window, decor, win));
            }
        }
        update(activity, window, decor, win);
    }

    /** Changes made during a layout wait for it to end. */
    private static void later(final Activity activity, final Window window, final View decor, final Win win) {
        if (win.pending) return;
        win.pending = true;
        decor.post(() -> {
            win.pending = false;
            try {
                update(activity, window, decor, win);
            } catch (Throwable error) {
                Log.w(TAG, "update failed", error);
            }
        });
    }

    private static void update(Activity activity, Window window, View decor, Win win) {
        boolean floating = activity.isInMultiWindowMode();
        boolean fills = floating && fillsDisplay(activity, decor);
        if (!Boolean.valueOf(fills).equals(win.filled)) {
            win.filled = fills;
            Log.i(TAG, "window " + decor.getWidth() + "x" + decor.getHeight()
                + (fills ? " fills the display" : " doesn't fill the display"));
        }
        corners(activity, window, decor, win, floating && !fills && radiusDp > 0f);
        caption(decor, win, fills, floating);
        int inset = fills && railSide != 0
            ? Math.round(railInsetDp * decor.getResources().getDisplayMetrics().density) : 0;
        int[] hidden = fills ? hiddenTopBottom(activity, decor) : new int[2];
        clearRail(activity, decor, win, new int[] {
            railSide < 0 ? inset : 0, hidden[0], railSide > 0 ? inset : 0, hidden[1] });
    }

    /**
     * How much of the window's top and bottom is behind Android's status bar and navigation bar. Android gives a
     * floating window no insets, so a window as tall as the display has its bottom (Maps' zoom buttons) hidden.
     */
    private static int[] hiddenTopBottom(Activity activity, View decor) {
        int[] out = new int[2];
        try {
            Point app = new Point();
            activity.getWindowManager().getDefaultDisplay().getSize(app);   // display without the navigation bar
            int statusId = decor.getResources().getIdentifier("status_bar_height", "dimen", "android");
            int status = statusId == 0 ? 0 : decor.getResources().getDimensionPixelSize(statusId);
            int[] at = new int[2];
            decor.getLocationOnScreen(at);
            out[0] = Math.max(0, status - at[1]);
            out[1] = Math.max(0, at[1] + decor.getHeight() - app.y);
            int max = decor.getHeight() / 4;
            if (out[0] > max) out[0] = 0;
            if (out[1] > max) out[1] = 0;
        } catch (Throwable error) {
            Log.w(TAG, "could not measure the hidden edges", error);
        }
        return out;
    }

    /** The window is as big as the whole display (where it sits doesn't matter). */
    private static boolean fillsDisplay(Activity activity, View decor) {
        int w = decor.getWidth();
        int h = decor.getHeight();
        if (w <= 0 || h <= 0) return false;
        Point size = new Point();
        activity.getWindowManager().getDefaultDisplay().getRealSize(size);
        return w >= size.x - 2 && h >= size.y - 2;
    }

    private static void corners(Activity activity, Window window, View decor, Win win, boolean round) {
        if (Boolean.valueOf(round).equals(win.rounded)) return;
        win.rounded = round;
        if (round) {
            final float px = radiusDp * decor.getResources().getDisplayMetrics().density;
            // See-through outside the rounded shape.
            window.setFormat(PixelFormat.TRANSLUCENT);
            decor.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px);
                }
            });
            decor.setClipToOutline(true);
            Log.i(TAG, "rounded corners on (" + radiusDp + " dp) for " + activity.getComponentName().getShortClassName());
        } else {
            decor.setClipToOutline(false);
            decor.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            Log.i(TAG, "rounded corners off for " + activity.getComponentName().getShortClassName());
        }
        decor.invalidateOutline();
    }

    /**
     * Android 10 always gives a floating window a caption bar (inside DecorCaptionView, which shows it again on every
     * configuration change). While the window fills the display it is hidden; the app's content then moves up into
     * its place.
     */
    private static void caption(View decor, Win win, boolean hide, boolean floating) {
        if (captionId == -1) captionId = decor.getResources().getIdentifier("caption", "id", "android");
        View caption = captionId == 0 ? null : decor.findViewById(captionId);
        if (caption == null) return;
        ViewParent parent = caption.getParent();
        if (parent == null || !parent.getClass().getName().endsWith("DecorCaptionView")) return;
        if (hide) {
            if (caption.getVisibility() != View.GONE) {
                caption.setVisibility(View.GONE);
                if (!win.captionHidden) Log.i(TAG, "caption bar hidden");
                win.captionHidden = true;
            }
        } else if (win.captionHidden) {
            win.captionHidden = false;
            // Android shows it again by itself on a resize; this covers a window that just got smaller.
            if (floating && caption.getVisibility() != View.VISIBLE) caption.setVisibility(View.VISIBLE);
            Log.i(TAG, "caption bar back");
        }
    }

    /**
     * Moves Maps' buttons and cards (not the map) out from under the launcher's rail and Android's bars.
     * {@code want} = left, top, right, bottom in px.
     */
    private static void clearRail(Activity activity, View decor, Win win, int[] want) {
        View ui = win.ui == null ? null : win.ui.get();
        if (ui == null || !ui.isAttachedToWindow()) {
            if (want[0] == 0 && want[1] == 0 && want[2] == 0 && want[3] == 0) return;
            ui = find(decor, MAPS_UI);
            if (ui == null) {
                if (!win.uiMissingLogged) {
                    win.uiMissingLogged = true;
                    Log.i(TAG, "no " + MAPS_UI + " in " + activity.getComponentName().getShortClassName());
                }
                return;
            }
            win.ui = new WeakReference<>(ui);
            int[] now = padding(ui);
            for (int i = 0; i < 4; i++) {
                win.base[i] = now[i];
                win.add[i] = 0;
            }
        }
        // Maps changed its own padding since: that is the new starting point.
        int[] now = padding(ui);
        for (int i = 0; i < 4; i++) {
            if (now[i] != win.base[i] + win.add[i]) {
                win.base[i] = now[i];
                win.add[i] = 0;
            }
        }

        // The button column has its own margin; it counts as part of the gap after the rail.
        int[] add = want.clone();
        if (add[0] > 0) add[0] = Math.max(0, add[0] - buttonMargin(decor, win, ui));

        if (java.util.Arrays.equals(add, win.add)) return;
        System.arraycopy(add, 0, win.add, 0, 4);
        ui.setPadding(win.base[0] + add[0], win.base[1] + add[1], win.base[2] + add[2], win.base[3] + add[3]);
        Log.i(TAG, "Maps' buttons moved: left " + add[0] + ", top " + add[1] + ", right " + add[2]
            + ", bottom " + add[3] + " px");
    }

    private static int[] padding(View view) {
        return new int[] { view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), view.getPaddingBottom() };
    }

    /** How far Maps' button column sits in from the edge of its layer, without our padding (0 if unknown). */
    private static int buttonMargin(View decor, Win win, View ui) {
        View buttons = win.buttons == null ? null : win.buttons.get();
        if (buttons == null || !buttons.isAttachedToWindow()) {
            buttons = find(decor, MAPS_BUTTONS);
            if (buttons == null) return 0;
            win.buttons = new WeakReference<>(buttons);
        }
        if (buttons.getWidth() <= 0 || buttons.getVisibility() != View.VISIBLE) return 0;
        int[] b = new int[2];
        int[] u = new int[2];
        buttons.getLocationInWindow(b);
        ui.getLocationInWindow(u);
        int margin = b[0] - u[0] - ui.getPaddingLeft();
        int max = Math.round(24 * decor.getResources().getDisplayMetrics().density);
        return margin < 0 || margin > max ? 0 : margin;
    }

    /** Finds a view of the app by its id's name. */
    private static View find(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        if (id != 0) {
            View found = root.findViewById(id);
            if (found != null) return found;
        }
        return findByName(root, name);
    }

    private static View findByName(View view, String name) {
        int id = view.getId();
        if (id != View.NO_ID && (id >>> 24) == 0x7f) {
            try {
                if (name.equals(view.getResources().getResourceEntryName(id))) return view;
            } catch (Throwable ignored) {
                // Not a named id.
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findByName(group.getChildAt(i), name);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
