package app.mapsvoice.extension.livecard.nowplaying;

import app.mapsvoice.extension.livecard.MapCentre;

import app.mapsvoice.extension.settings.SettingsPage;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Morphe BYD Settings → "Live card: Now playing": the card's sizes (small, large; at least one stays on), where its lyrics
 * come from, and whether the map moves aside for it. The card listens to all three, so it changes at once.
 */
@SuppressWarnings("unused")
public final class NowPlayingSettings {
    public static final String TITLE = "Live card: Now playing";
    private static final String[] SIZE_LABELS = {
            "Small: song and buttons",
            "Large: also the picture and lyrics",
    };

    /** The driving side setting before 1.14.1 ("left" or "right"): only read, for the card's first side. */
    static final String OLD_DRIVE_KEY = "drive";

    private NowPlayingSettings() {
    }

    // Injection points: the row's title, subtitle and click action.

    public static String getSettingsTitle(Context context) {
        return TITLE;
    }

    public static String getSettingsSummary(Context context) {
        try {
            SharedPreferences preferences = prefs(context);
            return sizesText(preferences) + " · lyrics: " + Lyrics.label(Lyrics.source(preferences)).toLowerCase();
        } catch (Throwable error) {
            return "";
        }
    }

    /** Turned on by the Live card patch: its settings are in Morphe BYD Settings. */
    public static boolean patched() {
        return false;
    }

    /** "Small and large", "Small only" or "Large only". */
    private static String sizesText(SharedPreferences preferences) {
        boolean[] on = Styles.enabled(preferences);
        return on[0] && on[1] ? "Small and large" : on[0] ? "Small only" : "Large only";
    }

    /** The card's page in Morphe BYD Settings. */
    public static void openPage(Activity host) {
        final SharedPreferences preferences = prefs(host);
        SettingsPage.open(host, null, TITLE, () -> {
            List<SettingsPage.Row> rows = new ArrayList<>();
            rows.add(SettingsPage.Row.open("Card size", sizesText(preferences), () -> openSizes(host)));
            rows.add(SettingsPage.Row.toggle("Tap to change size",
                    "A tap on the card switches between small and large", TapResize.on(preferences),
                    on -> preferences.edit().putBoolean(TapResize.KEY, on).apply()));
            rows.add(SettingsPage.Row.open("Lyrics", Lyrics.label(Lyrics.source(preferences)), () -> {
                String[] labels = new String[Lyrics.SOURCES.length];
                int chosen = 0;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = Lyrics.description(Lyrics.SOURCES[i]);
                    if (Lyrics.SOURCES[i].equals(Lyrics.source(preferences))) chosen = i;
                }
                SettingsPage.choose(host, null, "Lyrics", labels, chosen,
                        which -> preferences.edit().putString(Lyrics.KEY, Lyrics.SOURCES[which]).apply());
            }));
            rows.add(SettingsPage.Row.open("Album art", ArtLayout.label(ArtLayout.get(preferences))
                    + " (or swipe the large card sideways)", () -> SettingsPage.choose(host, null, "Album art",
                    new String[]{
                            "Background: the picture fills the card",
                            "Cover: a square cover at the top, lyrics under it",
                    }, ArtLayout.COVER.equals(ArtLayout.get(preferences)) ? 1 : 0,
                    which -> preferences.edit().putString(ArtLayout.KEY,
                            which == 1 ? ArtLayout.COVER : ArtLayout.BACKGROUND).apply())));
            rows.add(SettingsPage.Row.toggle("Move the map aside",
                    MapCentre.enabled(preferences) ? "The car stays in view beside the card"
                            : "The card can cover the car", MapCentre.enabled(preferences),
                    on -> preferences.edit().putBoolean(MapCentre.KEY, on).apply()));
            return rows;
        });
    }

    /** Which sizes the card has: at least one. */
    private static void openSizes(Activity host) {
        final SharedPreferences preferences = prefs(host);
        SettingsPage.open(host, null, "Card size", () -> {
            final boolean[] on = Styles.enabled(preferences);
            List<SettingsPage.Row> rows = new ArrayList<>();
            for (int i = 0; i < SIZE_LABELS.length; i++) {
                final int index = i;
                String[] parts = SIZE_LABELS[i].split(": ", 2);
                rows.add(SettingsPage.Row.toggle(parts[0], parts[1], on[i], value -> {
                    boolean[] next = on.clone();
                    next[index] = value;
                    if (any(next)) Styles.save(preferences, next);   // at least one size
                }));
            }
            rows.add(SettingsPage.Row.info("Tap the card to switch", "At least one size stays on"));
            return rows;
        });
    }

    /** Whether a tap on the card changes its size (kept in the card's preferences). */
    static final class TapResize {
        static final String KEY = "tap_resize";

        private TapResize() {
        }

        static boolean on(SharedPreferences preferences) {
            return preferences.getBoolean(KEY, true);
        }
    }

    private static boolean any(boolean[] on) {
        for (boolean b : on) if (b) return true;
        return false;
    }

    /** Where the card's lyrics come from (kept in the card's preferences). */
    static final class Lyrics {
        static final String KEY = "lyrics_source";
        static final String BOTH = "both", THIRD_PARTY = "third_party", YOUTUBE = "youtube";
        static final String[] SOURCES = {BOTH, YOUTUBE, THIRD_PARTY};

        private Lyrics() {
        }

        static String source(SharedPreferences preferences) {
            String saved = preferences.getString(KEY, BOTH);
            for (String known : SOURCES) if (known.equals(saved)) return known;
            return BOTH;
        }

        static String label(String source) {
            return YOUTUBE.equals(source) ? "YouTube Music" : THIRD_PARTY.equals(source) ? "Third-party lyrics"
                    : "Best available";
        }

        static String description(String source) {
            return YOUTUBE.equals(source) ? "YouTube Music: the lyrics YouTube Music shows"
                    : THIRD_PARTY.equals(source) ? "Third-party lyrics: from Morphe's Third-party lyrics only"
                    : "Best available: Third-party lyrics, else YouTube Music's";
        }
    }

    /**
     * How the large card shows the album art (kept in the card's preferences): behind the whole card, or as a square
     * cover at its top. These are the card's layouts: swipe the large card sideways to switch.
     */
    static final class ArtLayout {
        static final String KEY = "art_layout";
        static final String BACKGROUND = "background", COVER = "cover";
        static final String[] LAYOUTS = {BACKGROUND, COVER};

        private ArtLayout() {
        }

        static String get(SharedPreferences preferences) {
            return COVER.equals(preferences.getString(KEY, BACKGROUND)) ? COVER : BACKGROUND;
        }

        static String label(String layout) {
            return COVER.equals(layout) ? "Cover" : "Background";
        }
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(NowPlayingCard.PREFERENCES, Context.MODE_PRIVATE);
    }

    /** The card styles and which are on (kept in the card's preferences). */
    static final class Styles {
        static final int SMALL = 0, LARGE = 1;
        static final String KEY = "styles";
        private static final String[] NAMES = {"small", "large"};

        private Styles() {
        }

        static boolean[] enabled(SharedPreferences preferences) {
            String saved = preferences.getString(KEY, "large");   // small is off until chosen
            boolean[] on = new boolean[NAMES.length];
            boolean any = false;
            for (String part : saved.split(",")) {
                int i = index(part.trim());
                if (i >= 0) {
                    on[i] = true;
                    any = true;
                }
            }
            if (!any) on = new boolean[]{false, true};
            return on;
        }

        static void save(SharedPreferences preferences, boolean[] on) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < NAMES.length; i++) {
                if (!on[i]) continue;
                if (text.length() > 0) text.append(',');
                text.append(NAMES[i]);
            }
            preferences.edit().putString(KEY, text.toString()).apply();
        }

        static int index(String name) {
            if ("medium".equals(name)) return LARGE;   // medium was removed (1.12.1)
            for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
            return -1;
        }

        static String name(int style) {
            return NAMES[style];
        }

        /** [style] if it is on, else the other one. */
        static int allowed(int style, boolean[] on) {
            if (on[style]) return style;
            for (int i = style; i >= 0; i--) if (on[i]) return i;
            for (int i = style; i < on.length; i++) if (on[i]) return i;
            return LARGE;
        }

        /** The style after [style] for a tap: large ↔ small, if the other one is on. */
        static int next(int style, boolean[] on) {
            for (int step = 1; step <= on.length; step++) {
                int i = ((style - step) % on.length + on.length) % on.length;
                if (on[i]) return i;
            }
            return style;
        }
    }
}
