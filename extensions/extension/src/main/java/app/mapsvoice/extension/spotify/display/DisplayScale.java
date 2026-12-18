package app.mapsvoice.extension.spotify.display;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.Log;

/**
 * "Interface scale": Spotify's own display density, for Spotify only, so its text, buttons and covers are larger (or
 * smaller) on the head unit, like BYD Multi Patcher's interface scale. The scale is chosen when patching
 * ({@link #scalePercent()}). Screen-size qualifiers (Spotify's large-screen layout) are kept as they are: only the
 * density changes.
 * <p>
 * Logcat tag: {@code SpotifyBydScale}.
 */
@SuppressWarnings("unused")
public final class DisplayScale {
    private static final String TAG = "SpotifyBydScale";
    private static boolean logged;

    private DisplayScale() {
    }

    /** The scale in percent; the patch replaces this method's body with the chosen value. */
    public static int scalePercent() {
        return 100;
    }

    /** Injection point: the start of Spotify's Application attachBaseContext. */
    public static Context wrap(Context base) {
        return configured(base);
    }

    /**
     * Injection point: the first attachBaseContext in Spotify's activities' hierarchy. The activity keeps its own
     * context and takes only the resources, assets and theme of the configured one.
     */
    public static Context wrapActivity(Context base) {
        Context configured = configured(base);
        if (configured == base || configured == null) return configured;
        return new Configured(base, configured);
    }

    private static Context configured(Context base) {
        if (base == null) return null;
        try {
            int percent = scalePercent();
            if (percent == 100 || percent < 50 || percent > 200) return base;
            Configuration current = base.getResources().getConfiguration();
            int system = Resources.getSystem().getConfiguration().densityDpi;
            int target = Math.round(system * percent / 100f);
            if (current.densityDpi == target) return base;
            Configuration override = new Configuration();
            override.densityDpi = target;
            Context wrapped = base.createConfigurationContext(override);
            if (!logged) {
                logged = true;
                Log.i(TAG, "interface scale " + percent + "%: " + target + " dpi (system " + system + " dpi)");
            }
            return wrapped;
        } catch (Throwable t) {
            Log.w(TAG, "could not apply the interface scale", t);
            return base;
        }
    }

    /** An activity's own context with the resources of the configured one. */
    private static final class Configured extends ContextWrapper {
        private final Context configured;

        Configured(Context base, Context configured) {
            super(base);
            this.configured = configured;
        }

        @Override
        public Resources getResources() {
            return configured.getResources();
        }

        @Override
        public AssetManager getAssets() {
            return configured.getAssets();
        }

        @Override
        public Resources.Theme getTheme() {
            return configured.getTheme();
        }
    }
}
