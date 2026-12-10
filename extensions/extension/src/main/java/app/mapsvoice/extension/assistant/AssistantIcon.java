package app.mapsvoice.extension.assistant;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import java.util.Locale;

/**
 * Maps' own assistant button shows Gemini's star (the BYD Destroyer Assistant's spark image) in place of Maps' mic.
 * Only the icon changes: the button, its circle and what it does stay Maps' own.
 * <p>
 * The button is found on Maps' screen by its id's name (it has "assistant", "mic", "voice" or "gemini" in it), else by
 * its description, and only among small square buttons. Maps may set its icon again (day / night, listening): the icon
 * is checked each time Maps' screen draws. Logcat tag: {@code MapsAssistant}.
 */
final class AssistantIcon implements ViewTreeObserver.OnPreDrawListener {
    private static final String TAG = "MapsAssistant";
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final String[] NAMES = {"assistant", "mic", "voice", "gemini"};
    private static final String[] DESCRIPTIONS = {"assistant", "gemini", "microphone", "voice"};

    private final Activity activity;
    private final Drawable spark;
    private ImageView button;
    private long lookedAt;

    private AssistantIcon(Activity activity, Drawable spark) {
        this.activity = activity;
        this.spark = spark;
    }

    /** Called when Maps looks up its assistant screen (its button is about to show): once for each Maps screen. */
    static void watch(Activity activity) {
        try {
            // Not before Maps' screen exists (making it early could upset Maps' own window set-up): a moment later.
            View decor = activity.getWindow() == null ? null : activity.getWindow().peekDecorView();
            if (decor == null) {
                if (!activity.isFinishing()) MAIN.postDelayed(() -> watch(activity), 500);
                return;
            }
            if (decor.getTag(R_TAG) != null) return;
            Drawable spark = spark(activity);
            if (spark == null) {
                Log.i(TAG, "no Gemini star in " + AssistantButton.APP + ": Maps' own icon stays");
                return;
            }
            AssistantIcon icon = new AssistantIcon(activity, spark);
            decor.setTag(R_TAG, icon);
            decor.getViewTreeObserver().addOnPreDrawListener(icon);
        } catch (Throwable error) {
            Log.w(TAG, "assistant icon", error);
        }
    }

    /** A tag key (any id of the framework's will do: only these patches use it on Maps' screen). */
    private static final int R_TAG = android.R.id.icon2;

    /** The assistant app's spark image (Gemini's star) only: not its app icon. */
    private static Drawable spark(Activity activity) {
        try {
            Resources res = activity.getPackageManager().getResourcesForApplication(AssistantButton.APP);
            for (String name : new String[]{"ic_gemini_spark", "ic_sparkle"}) {
                int id = res.getIdentifier(name, "drawable", AssistantButton.APP);
                if (id != 0) return res.getDrawable(id, null);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (activity.isDestroyed()) return true;
            if (button == null || !button.isAttachedToWindow()) {
                button = null;
                long now = SystemClock.uptimeMillis();
                if (now - lookedAt < 1000) return true;
                lookedAt = now;
                View decor = activity.getWindow().getDecorView();
                button = find(decor, decor.getResources().getDisplayMetrics().density, 0);
                if (button != null) Log.i(TAG, "Gemini star on Maps' assistant button (" + name(button) + ")");
            }
            if (button != null && button.getDrawable() != spark) {
                button.setImageTintList(null);
                button.setImageDrawable(spark);
            }
        } catch (Throwable error) {
            button = null;
        }
        return true;
    }

    /** Maps' assistant button's image, or null. */
    private static ImageView find(View v, float density, int depth) {
        if (depth > 60 || v.getVisibility() != View.VISIBLE) return null;
        if (v.getClass().getName().startsWith("app.mapsvoice.")) return null;
        if (isAssistant(v, density)) {
            ImageView image = firstImage(v, 0);
            if (image != null) return image;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = find(group.getChildAt(i), density, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A small, about square button named or described as the assistant (not Maps' mute button). */
    private static boolean isAssistant(View v, float density) {
        int w = v.getWidth(), h = v.getHeight();
        if (w == 0 || w > 120 * density || h > 120 * density || Math.abs(w - h) > Math.max(w, h) / 4) return false;
        String name = name(v).toLowerCase(Locale.ROOT);
        if (name.contains("mute")) return false;
        for (String n : NAMES) if (name.contains(n)) return true;
        CharSequence d = v.getContentDescription();
        if (d == null || !(v instanceof ImageView || v.isClickable())) return false;
        String description = d.toString().toLowerCase(Locale.ROOT);
        for (String n : DESCRIPTIONS) if (description.contains(n)) return true;
        return false;
    }

    private static ImageView firstImage(View v, int depth) {
        if (v instanceof ImageView) return (ImageView) v;
        if (depth > 4 || !(v instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) v;
        for (int i = 0; i < group.getChildCount(); i++) {
            ImageView found = firstImage(group.getChildAt(i), depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    private static String name(View v) {
        try {
            if (v.getId() != View.NO_ID) return v.getResources().getResourceEntryName(v.getId());
        } catch (Throwable ignored) {
        }
        return "";
    }
}
