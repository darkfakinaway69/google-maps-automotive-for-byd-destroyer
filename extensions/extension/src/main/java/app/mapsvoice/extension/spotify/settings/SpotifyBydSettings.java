package app.mapsvoice.extension.spotify.settings;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

import app.mapsvoice.extension.settings.SettingsPage;
import app.mapsvoice.extension.spotify.cluster.ClusterRelay;
import app.mapsvoice.extension.spotify.layout.PlayerLocation;

/**
 * "Spotify BYD Settings": the settings of this bundle's Spotify patches, in Spotify, opened from its own icon in the
 * head unit's app list (Spotify's own settings can't take a row). Shows only the patches that were applied.
 * <p>
 * The values live in Spotify's preferences and apply at once: Spotify's screen reads the player location before every
 * frame, and the instrument cluster relay starts or stops.
 */
public final class SpotifyBydSettings extends Activity {
    public static final String TITLE = "Spotify BYD Settings";
    private static final String PREFERENCES = "mapsvoice_spotify_byd";
    private static final String KEY_PLAYER_LEFT = "player_left";
    private static final String KEY_CLUSTER = "instrument_cluster";

    /** Cached for Spotify's screen, which asks before every frame. */
    private static volatile Boolean playerLeft;

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    /** Player location: on the left (the default) or the right. */
    public static boolean playerLeft(Context context) {
        Boolean value = playerLeft;
        if (value != null) return value;
        try {
            value = prefs(context).getBoolean(KEY_PLAYER_LEFT, true);
        } catch (Throwable t) {
            value = true;
        }
        playerLeft = value;
        return value;
    }

    static void setPlayerLeft(Context context, boolean left) {
        playerLeft = left;
        prefs(context).edit().putBoolean(KEY_PLAYER_LEFT, left).apply();
    }

    /** Song on the BYD instrument cluster: on by default. */
    public static boolean clusterOn(Context context) {
        try {
            return prefs(context).getBoolean(KEY_CLUSTER, true);
        } catch (Throwable t) {
            return true;
        }
    }

    static void setClusterOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_CLUSTER, on).apply();
        if (on) ClusterRelay.start(context.getApplicationContext());
        else ClusterRelay.stop();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SettingsPage.open(this, null, TITLE, () -> rows(this)).whenClosed(this::finish);
    }

    private static List<SettingsPage.Row> rows(Activity host) {
        List<SettingsPage.Row> rows = new ArrayList<>();
        if (PlayerLocation.patched()) {
            rows.add(SettingsPage.Row.header("Player"));
            rows.add(SettingsPage.Row.segmented("Player location",
                    "Where Spotify's player and its side panel are on the screen",
                    new String[]{"Left", "Right"}, playerLeft(host) ? 0 : 1,
                    which -> setPlayerLeft(host, which == 0)));
        }
        if (ClusterRelay.patched()) {
            rows.add(SettingsPage.Row.header("BYD instrument cluster"));
            rows.add(SettingsPage.Row.toggle("Song on the BYD instrument cluster",
                    "The song, play / pause and its progress on the BYD instrument cluster",
                    clusterOn(host), on -> setClusterOn(host, on)));
        }
        if (rows.isEmpty()) rows.add(SettingsPage.Row.info("Nothing to set",
                "None of the Spotify patches with settings was applied."));
        return rows;
    }
}
