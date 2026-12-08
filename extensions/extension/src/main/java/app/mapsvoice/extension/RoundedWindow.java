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
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;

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
 */
public final class RoundedWindow extends ContentProvider {
    static final String TAG = "RoundedWindow";

    /** Corner size in dp (float), sent by the launcher. */
    public static final String EXTRA_RADIUS = "ph.drive.launcher.extra.CORNER_RADIUS";
    public static final float DEFAULT_RADIUS_DP = 28f;

    private static volatile float radiusDp = DEFAULT_RADIUS_DP;

    /** Each screen's window we watch, and whether it is rounded now. */
    private static final Map<View, Boolean> rounded = new WeakHashMap<>();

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
            readRadius(activity.getIntent());
        }

        @Override
        public void onActivityResumed(Activity activity) {
            try {
                readRadius(activity.getIntent());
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

    private static void readRadius(Intent intent) {
        if (intent == null) return;
        float r = intent.getFloatExtra(EXTRA_RADIUS, -1f);
        if (r >= 0f) radiusDp = r;
    }

    /** Rounds the window now if needed, and again whenever it changes (moved, maximized, made floating). */
    private static void watch(final Activity activity) {
        final Window window = activity.getWindow();
        final View decor = window == null ? null : window.peekDecorView();
        if (decor == null) return;
        synchronized (rounded) {
            if (!rounded.containsKey(decor)) {
                rounded.put(decor, Boolean.FALSE);
                decor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> update(activity, window, v));
            }
        }
        update(activity, window, decor);
    }

    private static void update(Activity activity, Window window, View decor) {
        boolean round = activity.isInMultiWindowMode() && radiusDp > 0f;
        synchronized (rounded) {
            if (Boolean.valueOf(round).equals(rounded.get(decor))) return;
            rounded.put(decor, round);
        }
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
