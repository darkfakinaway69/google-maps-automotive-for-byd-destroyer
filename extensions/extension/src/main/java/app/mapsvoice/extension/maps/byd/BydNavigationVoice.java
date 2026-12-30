package app.mapsvoice.extension.maps.byd;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.util.Log;

import app.mapsvoice.extension.settings.SettingsPage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Maps' spoken directions on the BYD head unit's navigation volume (patch "BYD navigation voice volume").
 * <p>
 * Maps plays its voice and alert sounds with MediaPlayer, as navigation guidance on the music stream. BYD's DiLink
 * routes that by the music stream, and whoever turned the music down no longer heard the directions.
 * DiLink has a stream for navigation (14), which has its own slider (the navigation volume in the car's sound
 * settings, and the volume keys while Maps speaks). A player takes the last stream it was told before it gets ready, so
 * {@link #prepare}, which Maps calls to get one ready, tells it stream 14 first.
 * <p>
 * Whether stream 14 is there is asked once per process (a volume range on BYD); elsewhere, or if the player refuses it,
 * the player keeps what Maps told it. Logs to the patch log (tag BydVoice).
 */
@SuppressWarnings("unused")
public final class BydNavigationVoice {
    private static final String TAG = "BydVoice";
    private static final int STREAM_NAVIGATION = 14;
    public static final String TITLE = "BYD navigation voice volume";
    private static final String PREFS = "byd_voice", KEY_ON = "on";

    /** Stream 14 is usable: null = not asked yet. */
    private static volatile Boolean navigationStream;
    private static volatile boolean refused;

    private BydNavigationVoice() {
    }

    /** Injection points: in place of MediaPlayer.prepare and prepareAsync, wherever Maps calls them. */
    public static void prepare(MediaPlayer player) throws IOException {
        speakOnNavigationVolume(player);
        player.prepare();
    }

    public static void prepareAsync(MediaPlayer player) {
        speakOnNavigationVolume(player);
        player.prepareAsync();
    }

    @SuppressWarnings("deprecation")
    private static void speakOnNavigationVolume(MediaPlayer player) {
        if (player == null || !useNavigationStream()) return;
        try {
            // Both: DiLink goes by the stream, Android by the attributes.
            player.setAudioStreamType(STREAM_NAVIGATION);
            player.setAudioAttributes(new AudioAttributes.Builder().setLegacyStreamType(STREAM_NAVIGATION).build());
        } catch (RuntimeException e) {
            refused = true;
            Log.w(TAG, "the player refused stream " + STREAM_NAVIGATION + ": Maps' own volume from now on", e);
        }
    }

    private static boolean useNavigationStream() {
        if (refused || !switchedOn()) return false;
        Boolean known = navigationStream;
        if (known != null) return known;
        boolean use = false;
        String why;
        if (!BydCar.isByd()) {
            why = "not a BYD head unit: Maps' own volume";
        } else {
            try {
                Context c = BydCar.context();
                AudioManager audio = c == null ? null : (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                int max = audio == null ? 0 : audio.getStreamMaxVolume(STREAM_NAVIGATION);
                use = max > 0;
                why = use ? "Maps speaks on the navigation volume (stream 14, volume "
                        + audio.getStreamVolume(STREAM_NAVIGATION) + " of " + max + ")"
                        : "this head unit has no navigation volume: Maps' own volume";
            } catch (RuntimeException e) {
                why = "no navigation stream (" + e + "): Maps' own volume";
            }
        }
        navigationStream = use;
        Log.i(TAG, why);
        return use;
    }

    /** Turned on by the BYD navigation voice volume patch: its settings are in BYD Settings. */
    public static boolean patched() {
        return false;
    }

    private static SharedPreferences prefs() {
        Context c = BydCar.context();
        return c == null ? null : c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean switchedOn() {
        SharedPreferences p = prefs();
        return p == null || p.getBoolean(KEY_ON, true);
    }

    public static String summary(Context context) {
        if (!BydCar.isByd()) return "Not a BYD head unit: Maps' own volume";
        if (!switchedOn()) return "Off: Maps speaks on the media volume";
        return refused ? "The head unit refused the navigation volume" : "Maps speaks on the navigation volume";
    }

    public static void openPage(Activity host) {
        SettingsPage.open(host, null, TITLE, () -> {
            List<SettingsPage.Row> rows = new ArrayList<>();
            addRows(host, rows);
            return rows;
        });
    }

    /** Its switch, on the main page's Voice group; the note is in its summary. */
    public static void addRows(Activity host, List<SettingsPage.Row> rows) {
        String state = !BydCar.isByd() ? "Not a BYD head unit: Maps' own volume"
                : refused && switchedOn() ? "The head unit refused the navigation volume"
                : switchedOn() ? "Maps' voice follows the car's navigation volume" : "Maps' voice follows the media volume";
        rows.add(SettingsPage.Row.toggle("Speak on the navigation volume", state + ". From the next spoken direction",
                switchedOn(), value -> {
                    SharedPreferences p = prefs();
                    if (p != null) p.edit().putBoolean(KEY_ON, value).apply();
                }));
    }
}
