package app.mapsvoice.extension.livecard.nowplaying;

import app.mapsvoice.extension.livecard.MapCentre;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Button;

/**
 * Maps' Settings → "Live card: Now playing": the card's sizes (small, large; at least one stays on), where its lyrics
 * come from, and whether the map moves aside for it. The card listens to all three, so it changes at once.
 */
@SuppressWarnings("unused")
public final class NowPlayingSettings {
    private static final int THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;
    static final String TITLE = "Live card: Now playing";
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

    public static Runnable getSettingsAction(Context context, View container) {
        return () -> {
            Activity activity = activity(context);
            if (activity == null && container != null) activity = activity(container.getContext());
            if (activity == null || activity.isFinishing()) return;
            showMenu(activity);
        };
    }

    /** "Small and large", "Small only" or "Large only". */
    private static String sizesText(SharedPreferences preferences) {
        boolean[] on = Styles.enabled(preferences);
        return on[0] && on[1] ? "Small and large" : on[0] ? "Small only" : "Large only";
    }

    private static void showMenu(Activity host) {
        final SharedPreferences preferences = prefs(host);
        String[] items = {
                "Card size: " + sizesText(preferences).toLowerCase(),
                "Tap to change size: " + (TapResize.on(preferences) ? "on" : "off"),
                "Lyrics: " + Lyrics.label(Lyrics.source(preferences)).toLowerCase(),
                "Album art: " + ArtLayout.label(ArtLayout.get(preferences)).toLowerCase(),
                "Move the map aside: " + (MapCentre.enabled(preferences) ? "on" : "off"),
        };
        new AlertDialog.Builder(host, THEME)
                .setTitle(TITLE)
                .setItems(items, (d, which) -> {
                    if (which == 0) showSizes(host);
                    else if (which == 1) showTapResize(host);
                    else if (which == 2) showLyrics(host);
                    else if (which == 3) showArtLayout(host);
                    else showMapCentre(host);
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** Map centre: beside the open card (the default), or Maps' own centre, which the card can cover. */
    private static void showMapCentre(Activity host) {
        final SharedPreferences preferences = prefs(host);
        String[] labels = {
                "On: the car stays in view beside the card",
                "Off: the card can cover the car",
        };
        new AlertDialog.Builder(host, THEME)
                .setTitle("Move the map aside")
                .setSingleChoiceItems(labels, MapCentre.enabled(preferences) ? 0 : 1, (d, which) -> {
                    preferences.edit().putBoolean(MapCentre.KEY, which == 0).apply();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Tap to change size: a tap on the card switches small / large (the default), or does nothing. */
    private static void showTapResize(Activity host) {
        final SharedPreferences preferences = prefs(host);
        String[] labels = {
                "On: a tap on the card switches between the sizes",
                "Off: the card keeps its size",
        };
        new AlertDialog.Builder(host, THEME)
                .setTitle("Tap to change size")
                .setSingleChoiceItems(labels, TapResize.on(preferences) ? 0 : 1, (d, which) -> {
                    preferences.edit().putBoolean(TapResize.KEY, which == 0).apply();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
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

    /** Album art: behind the whole card (the default), or as a cover at the top. */
    private static void showArtLayout(Activity host) {
        final SharedPreferences preferences = prefs(host);
        String[] labels = {
                "Background: the picture fills the card",
                "Cover: a square cover at the top, lyrics under it",
        };
        new AlertDialog.Builder(host, THEME)
                .setTitle("Album art (or swipe the large card sideways)")
                .setSingleChoiceItems(labels, ArtLayout.COVER.equals(ArtLayout.get(preferences)) ? 1 : 0,
                        (d, which) -> {
                            preferences.edit().putString(ArtLayout.KEY, which == 1 ? ArtLayout.COVER
                                    : ArtLayout.BACKGROUND).apply();
                            d.dismiss();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Lyrics: Third-party lyrics, else YouTube Music's own (the default), or only one of the two. */
    private static void showLyrics(Activity host) {
        final SharedPreferences preferences = prefs(host);
        String[] labels = new String[Lyrics.SOURCES.length];
        int checked = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Lyrics.description(Lyrics.SOURCES[i]);
            if (Lyrics.SOURCES[i].equals(Lyrics.source(preferences))) checked = i;
        }
        new AlertDialog.Builder(host, THEME)
                .setTitle("Lyrics")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    preferences.edit().putString(Lyrics.KEY, Lyrics.SOURCES[which]).apply();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showSizes(Activity host) {
        final SharedPreferences preferences = prefs(host);
        final boolean[] on = Styles.enabled(preferences);
        AlertDialog dialog = new AlertDialog.Builder(host, THEME)
                .setTitle("Card size (tap the card to switch)")
                .setMultiChoiceItems(SIZE_LABELS, on, null)
                .setPositiveButton("Save", (d, which) -> Styles.save(preferences, on))
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnShowListener(d -> {
            final Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setEnabled(any(on));
            dialog.getListView().setOnItemClickListener((parent, view, position, id) -> {
                on[position] = dialog.getListView().isItemChecked(position);
                save.setEnabled(any(on));   // at least one size
            });
        });
        dialog.show();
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

    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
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
