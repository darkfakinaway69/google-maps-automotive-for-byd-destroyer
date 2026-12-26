package app.mapsvoice.extension.maps.byd;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The place card's rows "Arrive with 20% · 44%" and "Return with 20% · 43%" (owner, 2026-12-27: the battery icon stood before
 * the words). Maps writes their text as a plain String and shows its battery icon in a view of its own at the row's start.
 * {@link HybridBattery#arrivalSentence} puts a battery character beside the percentage; here, once Maps shows that text, the
 * characters become the drawn icons ({@link BatteryGlyph}, {@link FuelIcon}) and Maps' own icon in that row is hidden. A row that
 * gets another text has Maps' icon again. Nothing is looked for until Maps has written such a sentence.
 */
final class ArrivalRows {
    private static final String TAG = "MapsHybridBattery";
    private static final Pattern LEVEL = Pattern.compile(Pattern.quote(BatteryGlyph.FALLBACK) + "\\s*(\\d+)");
    /** How long after a sentence was written its row is looked for, and how often at most. */
    private static final long LOOK_MS = 4000, EVERY_MS = 100;
    private static final Handler main = new Handler(Looper.getMainLooper());
    /** The rows changed, and the icon hidden in each. */
    private static final Map<TextView, ImageView> rows = new WeakHashMap<>();
    private static volatile long writtenAt = Long.MIN_VALUE / 2;
    private static long lookedAt;
    private static boolean registered;
    private static volatile View root;
    private static final ViewTreeObserver.OnPreDrawListener follow = () -> {
        check();
        return true;
    };

    private ArrivalRows() {
    }

    /** Maps writes one of the sentences now (any thread). */
    static void written() {
        writtenAt = android.os.SystemClock.uptimeMillis();
        main.post(ArrivalRows::check);
    }

    /** Rows can be changed: a screen of Maps is followed. Otherwise the sentence keeps Maps' icon and gets none of ours. */
    static boolean on() {
        return root != null;
    }

    /** As Maps starts, before its first screen: follows the screen Maps shows. */
    static void start(Context context) {
        Context c = context == null ? null : context.getApplicationContext();
        if (registered || !(c instanceof Application)) return;
        registered = true;
        ((Application) c).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity a) {
                watch(a.getWindow().getDecorView());
            }

            @Override
            public void onActivityDestroyed(Activity a) {
                if (root != null && root == a.getWindow().peekDecorView()) watch(null);
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }
        });
    }

    private static void watch(View now) {
        if (root == now) return;
        if (root != null && root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(follow);
        root = now;
        rows.clear();
        if (root != null) root.getViewTreeObserver().addOnPreDrawListener(follow);
    }

    private static void check() {
        try {
            if (root == null) return;
            long time = android.os.SystemClock.uptimeMillis();
            for (Iterator<Map.Entry<TextView, ImageView>> i = rows.entrySet().iterator(); i.hasNext(); ) {
                Map.Entry<TextView, ImageView> row = i.next();
                CharSequence text = row.getKey().getText();
                ImageView icon = row.getValue();
                if (drawn(text)) {
                    if (icon != null && icon.getVisibility() != View.GONE) icon.setVisibility(View.GONE);   // Maps showed it again
                } else if (marked(text)) {
                    row.getKey().setText(draw(text));   // new numbers in the same row
                } else {
                    if (icon != null) icon.setVisibility(View.VISIBLE);
                    i.remove();
                }
            }
            if (time - writtenAt > LOOK_MS || time - lookedAt < EVERY_MS) return;
            lookedAt = time;
            look(root, 0);
        } catch (Throwable error) {
            Log.w(TAG, "arrival rows", error);
        }
    }

    private static boolean marked(CharSequence text) {
        return text != null && text.length() > 0 && text.toString().contains(BatteryGlyph.FALLBACK);
    }

    private static boolean drawn(CharSequence text) {
        return text instanceof Spanned && ((Spanned) text).getSpans(0, text.length(), BatteryGlyph.class).length > 0;
    }

    private static void look(View v, int depth) {
        if (depth > 60 || v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            CharSequence text = t.getText();
            if (rows.containsKey(t) || !marked(text) || drawn(text)) return;
            if (t.getWidth() == 0) return;   // not laid out yet: the next look
            ImageView icon = iconBefore(t);
            if (icon != null) {
                rows.put(t, icon);
                t.setText(draw(text));
                icon.setVisibility(View.GONE);
            } else t.setText(draw(text.toString().replace(BatteryGlyph.FALLBACK + " ", "")));   // Maps' icon stays: not two
            Log.i(TAG, "arrival row: \"" + text + "\", Maps' icon " + (icon == null ? "not found" : "hidden"));
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) look(group.getChildAt(i), depth + 1);
        }
    }

    private static CharSequence draw(CharSequence text) {
        SpannableString s = new SpannableString(text);
        String plain = text.toString();
        Matcher m = LEVEL.matcher(plain);
        if (m.find()) {
            s.setSpan(new BatteryGlyph(Integer.parseInt(m.group(1))), m.start(), m.start() + BatteryGlyph.FALLBACK.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int fuel = plain.indexOf(FuelIcon.FALLBACK);
        if (fuel >= 0) s.setSpan(new FuelIcon(), fuel, fuel + FuelIcon.FALLBACK.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Maps' icon at the start of [text]'s row: the only picture before it in the small part of the card that holds the row. */
    private static ImageView iconBefore(TextView text) {
        int[] at = new int[2];
        text.getLocationInWindow(at);
        int left = at[0], top = at[1], bottom = top + text.getHeight();
        View holder = text;
        for (int up = 0; up < 4 && holder.getParent() instanceof ViewGroup; up++) {
            holder = (View) holder.getParent();
            ImageView[] found = new ImageView[2];
            before(holder, left + text.getPaddingLeft(), top, bottom, text.getHeight() * 2, found, 0);
            if (found[1] != null) return null;   // more than one: not sure which
            if (found[0] != null) return found[0];
        }
        return null;
    }

    private static void before(View v, int left, int top, int bottom, int largest, ImageView[] found, int depth) {
        if (depth > 12 || v.getVisibility() != View.VISIBLE || v.getWidth() == 0) return;
        if (v instanceof ImageView) {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            int middle = at[1] + v.getHeight() / 2;
            if (at[0] + v.getWidth() <= left + 2 && middle > top && middle < bottom && v.getHeight() <= largest
                    && v.getWidth() <= largest && !v.isClickable()) {
                if (found[0] == null) found[0] = (ImageView) v; else found[1] = (ImageView) v;
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) before(group.getChildAt(i), left, top, bottom, largest, found, depth + 1);
        }
    }
}
