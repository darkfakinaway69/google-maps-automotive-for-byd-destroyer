package app.mapsvoice.extension.maps.byd;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.util.Log;

/**
 * Maps' spoken directions on the BYD head unit's navigation volume (patch "BYD navigation voice volume"). Based on
 * fangkampanat's "BYD navigation volume" (github.com/fangkampanat/google-maps-automotive-patches, GPL-3.0).
 * <p>
 * Maps plays its voice and alert sounds with MediaPlayer, as navigation guidance on the music stream. BYD's DiLink
 * routes that by the music stream, so the voice followed the media volume: turn the music down and Maps went quiet.
 * DiLink has its own navigation stream (14) with a volume of its own (the navigation volume in the car's sound
 * settings, and the volume keys while Maps speaks). Every MediaPlayer stream or attributes call in Maps goes through
 * here, and the player gets stream 14 when the head unit has it.
 * <p>
 * Whether stream 14 is there is asked once per process (a volume range on BYD); elsewhere, or if the player refuses it,
 * Maps' own call runs unchanged, with its own errors. Logs to the patch log (tag BydVoice).
 */
@SuppressWarnings("unused")
public final class BydNavigationVoice {
    private static final String TAG = "BydVoice";
    private static final int STREAM_NAVIGATION = 14;

    /** Stream 14 is usable: null = not asked yet. */
    private static volatile Boolean navigationStream;
    private static volatile boolean refused;

    private BydNavigationVoice() {
    }

    /** Injection point: instead of MediaPlayer.setAudioStreamType in Maps. */
    public static void setAudioStreamType(MediaPlayer player, int stream) {
        if (useNavigationStream()) {
            try {
                player.setAudioStreamType(STREAM_NAVIGATION);
                return;
            } catch (RuntimeException e) {
                refuse("stream " + STREAM_NAVIGATION + " refused; Maps' stream " + stream, e);
            }
        }
        player.setAudioStreamType(stream);   // outside the try: Maps sees its own call's errors
    }

    /** Injection point: instead of MediaPlayer.setAudioAttributes in Maps. */
    public static void setAudioAttributes(MediaPlayer player, AudioAttributes attributes) {
        if (useNavigationStream()) {
            try {
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setLegacyStreamType(STREAM_NAVIGATION)
                        .build());
                return;
            } catch (RuntimeException e) {
                refuse("stream " + STREAM_NAVIGATION + " attributes refused; Maps' attributes", e);
            }
        }
        player.setAudioAttributes(attributes);
    }

    private static boolean useNavigationStream() {
        if (refused) return false;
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

    private static void refuse(String what, Throwable error) {
        if (!refused) Log.w(TAG, what, error);
        refused = true;
    }
}
