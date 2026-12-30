package app.mapsvoice.extension.livecard.carinfo;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import app.mapsvoice.extension.livecard.MapCentre;

/**
 * Low tyre alert (owner, 2026-12-30; off until turned on): a short notice on the map when a tyre is low. Reads the tyres
 * from BYD Destroyer Services once a minute while Maps' map is on the screen, with or without the Car info card. The notice
 * is part of Maps' own screen, never a window over other apps, so it can't cover the reversing camera.
 */
public final class TyreAlert {
    /** In the Live cards' preferences. */
    public static final String KEY = "low_tyre_alert";
    private static final long FIRST_MS = 20_000, EVERY_MS = 60_000, AGAIN_MS = 10_000, SHOWN_MS = 15_000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final TyrePressure tyres = new TyrePressure();
    private static final Runnable look = TyreAlert::look;
    /** Maps' map screen while it is on the screen, and its preferences. */
    private static WeakReference<FrameLayout> screen;
    private static SharedPreferences preferences;
    private static boolean reading;

    private TyreAlert() {
    }

    private static boolean on() {
        return CarInfo.patched() && preferences != null && preferences.getBoolean(KEY, false);
    }

    /** Maps' map is on the screen, in [parent]. Main thread. */
    public static void start(FrameLayout parent, SharedPreferences cards) {
        preferences = cards;
        boolean new_ = screen == null || screen.get() != parent;
        screen = new WeakReference<>(parent);
        if (new_ && on()) next(FIRST_MS);
    }

    /** [activity] left the screen. */
    public static void stop(Activity activity) {
        FrameLayout parent = screen == null ? null : screen.get();
        if (parent == null || parent.getContext() != activity && parent.getRootView() != activity.getWindow().getDecorView()) return;
        screen = null;
        main.removeCallbacks(look);
    }

    /** The switch in BYD Settings. Asks for access to the car, if Maps doesn't have it yet. */
    public static void set(Activity host, SharedPreferences cards, boolean on) {
        cards.edit().putBoolean(KEY, on).apply();
        preferences = cards;
        main.removeCallbacks(look);
        if (!on) return;
        if (screen != null) next(FIRST_MS);
        final Context app = host.getApplicationContext();
        CarInfoCard.worker.execute(() -> {
            String status = CarInfo.read(app).getString("status");
            if ("not_allowed".equals(status)) CarInfo.requestAccess(host);
            else if ("missing".equals(status) || "old".equals(status)) main.post(() -> Toast.makeText(app, "missing".equals(status)
                    ? "Needs the BYD Destroyer Services app" : "Update BYD Destroyer Services first", Toast.LENGTH_LONG).show());
        });
    }

    private static void next(long wait) {
        main.removeCallbacks(look);
        main.postDelayed(look, wait);
    }

    private static void look() {
        FrameLayout parent = screen == null ? null : screen.get();
        if (parent == null || !on() || reading) return;
        reading = true;
        final Context app = parent.getContext().getApplicationContext();
        CarInfoCard.worker.execute(() -> {
            Bundle read = null;
            try {
                read = CarInfo.read(app);
            } catch (Throwable error) {
                Log.w(CarInfo.TAG, "tyres", error);
            }
            final Bundle car = read == null ? null : read.getBundle("car");
            main.post(() -> {
                reading = false;
                if (!on() || screen == null) return;
                try {
                    if (car != null) check(car);
                } catch (Throwable error) {
                    Log.w(CarInfo.TAG, "low tyre alert", error);
                }
                next(tyres.unsure() ? AGAIN_MS : EVERY_MS);
            });
        });
    }

    private static void check(Bundle car) {
        int[] kpa = numbers(car);
        List<Integer> low = tyres.read(kpa);
        if (low.isEmpty()) return;
        String text = TyrePressure.text(low, kpa, "kpa".equals(car.getString("pressure_unit")));
        Log.i(CarInfo.TAG, text);
        FrameLayout parent = screen.get();
        if (parent != null) show(parent, text);
    }

    private static int[] numbers(Bundle car) {
        int[] array = car.getIntArray("tyres");
        if (array != null) return array;
        List<Integer> list = car.getIntegerArrayList("tyres");
        if (list == null) return null;
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i) == null ? -1 : list.get(i);
        return out;
    }

    // The notice.

    /** Named after this package, so that the cards and the map centre don't take it for one of Maps' panels. */
    private static final class Notice extends TextView {
        Notice(Context context) {
            super(context);
        }
    }

    private static void show(FrameLayout parent, String text) {
        View old = parent.findViewWithTag(KEY);
        if (old != null) parent.removeView(old);
        final TextView v = new Notice(parent.getContext());
        v.setTag(KEY);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setTextColor(0xFF410E0B);   // Material's error container
        v.setGravity(Gravity.CENTER);
        int x = dp(v, 24), y = dp(v, 14);
        v.setPadding(x, y, x, y);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xFFF9DEDC);
        shape.setCornerRadius(dp(v, 28));
        v.setBackground(shape);
        v.setElevation(dp(v, 8));
        v.setHapticFeedbackEnabled(false);
        v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int[] room = room(parent);
        v.setMaxWidth(room[1] - room[0]);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        p.topMargin = top(parent) + dp(v, 16);
        parent.addView(v, p);
        v.setAlpha(0f);
        v.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) ->
                view.setTranslationX((room[0] + room[1] - (r - l)) / 2f - l));   // in the middle of its room
        v.animate().alpha(1f).setDuration(250);
        final Runnable hide = () -> v.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            if (v.getParent() == parent) parent.removeView(v);
        });
        v.setOnClickListener(view -> hide.run());
        v.postDelayed(hide, SHOWN_MS);
    }

    /** {left, right} of the widest part of the map's top that no panel or card covers; the whole width if none is wide enough. */
    private static int[] room(FrameLayout parent) {
        int edge = dp(parent, 16), width = parent.getWidth(), band = top(parent) + dp(parent, 96);
        List<Rect> taken = new ArrayList<>();
        int[] at = new int[2];
        parent.getLocationInWindow(at);
        for (Rect r : MapCentre.panels(parent)) {
            Rect p = new Rect(r);
            p.offset(-at[0], -at[1]);
            taken.add(p);
        }
        for (int i = 0; i < parent.getChildCount(); i++) {   // the Live cards
            View c = parent.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || !c.getClass().getName().startsWith("app.mapsvoice.")) continue;
            int l = Math.round(c.getX()), t = Math.round(c.getY());
            taken.add(new Rect(l, t, l + c.getWidth(), t + c.getHeight()));
        }
        int[] best = widest(taken, width, band);
        return best[1] - best[0] - 2 * edge >= dp(parent, 280) ? new int[]{best[0] + edge, best[1] - edge}
                : new int[]{edge, Math.max(edge + 1, width - edge)};
    }

    private static int[] widest(List<Rect> taken, int width, int band) {
        taken.sort((a, b) -> Integer.compare(a.left, b.left));
        int from = 0;
        int[] best = {0, 0};
        for (Rect r : taken) {
            if (r.top >= band || r.bottom <= 0 || r.isEmpty()) continue;
            if (r.left - from > best[1] - best[0]) best = new int[]{from, r.left};
            from = Math.max(from, r.right);
        }
        if (width - from > best[1] - best[0]) best = new int[]{from, width};
        return best;
    }

    /** How much of [parent]'s top lies under Android's status bar. */
    @SuppressWarnings("deprecation")
    private static int top(View parent) {
        WindowInsets insets = parent.getRootWindowInsets();
        int[] at = new int[2];
        parent.getLocationInWindow(at);
        return insets == null ? 0 : Math.max(0, insets.getSystemWindowInsetTop() - at[1]);
    }

    private static int dp(View v, float dp) {
        return Math.round(dp * v.getResources().getDisplayMetrics().density);
    }
}
