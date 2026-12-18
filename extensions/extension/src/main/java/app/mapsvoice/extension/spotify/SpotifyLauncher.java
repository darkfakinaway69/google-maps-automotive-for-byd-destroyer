package app.mapsvoice.extension.spotify;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

/**
 * "Head unit launcher" (Spotify Automotive): the app icon. Spotify Automotive has none, because Android Automotive's
 * media centre opens it.
 * <p>
 * Like a media centre, it first connects to Spotify's player (AutomotiveMediaBrowserService), which starts Spotify's
 * core: opened on its own, the sign-in screen keeps loading. The connection stays open while Spotify runs. Signed out,
 * the player reports an error with a sign-in action, which this opens; signed in, it opens Spotify's settings.
 * <p>
 * Logcat tag: {@code SpotifySignIn}.
 */
public final class SpotifyLauncher extends Activity {
    private static final String TAG = "SpotifySignIn";
    private static final String SERVICE = "com.spotify.automotive.mediabrowserservice.AutomotiveMediaBrowserService";
    private static final String SETTINGS = "com.spotify.automotive.settingspage.SettingsPageActivity";
    private static final String[] SIGN_IN = {
            "com.spotify.automotive.loginv2.view.QrCodeLoginActivityV2",
            "com.spotify.automotive.login.view.QrCodeLoginActivity",
    };
    private static final String ERROR_ACTION = "android.media.extras.ERROR_RESOLUTION_ACTION_INTENT";
    /** How long to wait for the player to report its state. */
    private static final long WAIT_MS = 15_000;
    private static final long STEP_MS = 250;

    /** The connection to Spotify's player, kept for as long as Spotify's process runs. */
    private static MediaBrowser browser;
    private static MediaController controller;

    private final Handler main = new Handler(Looper.getMainLooper());
    private long waited;
    private boolean done;

    /**
     * Injection point: the start of Spotify's caller check (package, user id). True for Spotify itself (this launcher
     * connecting to its own player): its allowlist checks Spotify's original signature, which a patched app no
     * longer has.
     */
    public static boolean selfCaller(int uid) {
        return uid == Process.myUid();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        connect(getApplicationContext());
        main.post(this::check);
    }

    @Override
    protected void onDestroy() {
        done = true;
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void check() {
        if (done) return;
        MediaController c = controller;
        PlaybackState state = c == null ? null : c.getPlaybackState();
        if (state != null && state.getState() == PlaybackState.STATE_ERROR) {
            Bundle extras = state.getExtras();
            Object action = extras == null ? null : extras.getParcelable(ERROR_ACTION);
            if (action instanceof PendingIntent) {
                try {
                    Log.i(TAG, "Signed out: opening Spotify's sign-in");
                    ((PendingIntent) action).send();
                    finishNow();
                    return;
                } catch (PendingIntent.CanceledException e) {
                    Log.w(TAG, "Spotify's sign-in action was cancelled", e);
                }
            }
        }
        if (StableSignIn.signedIn(this) && c != null) {
            Log.i(TAG, "Signed in: opening Spotify's settings");
            open(SETTINGS);
            finishNow();
            return;
        }
        waited += STEP_MS;
        if (waited < WAIT_MS) {
            main.postDelayed(this::check, STEP_MS);
            return;
        }
        // The player said nothing in time: open the sign-in (or the settings) directly.
        Log.w(TAG, "Spotify's player didn't report its state" + (c == null ? " (not connected)" : ""));
        if (StableSignIn.signedIn(this) && open(SETTINGS)) {
            finishNow();
            return;
        }
        for (String activity : SIGN_IN) if (open(activity)) break;
        finishNow();
    }

    private void finishNow() {
        done = true;
        finish();
    }

    private boolean open(String activity) {
        try {
            startActivity(new Intent().setClassName(getPackageName(), activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not open " + activity, e);
            return false;
        }
    }

    /** Connects to Spotify's player once; again after it's lost. Main thread. */
    static void connect(final Context app) {
        if (browser != null) return;
        final MediaBrowser[] holder = new MediaBrowser[1];
        holder[0] = new MediaBrowser(app, new ComponentName(app.getPackageName(), SERVICE),
                new MediaBrowser.ConnectionCallback() {
                    @Override
                    public void onConnected() {
                        try {
                            controller = new MediaController(app, holder[0].getSessionToken());
                            Log.i(TAG, "Connected to Spotify's player");
                        } catch (RuntimeException e) {
                            Log.w(TAG, "Spotify's player has no session", e);
                        }
                    }

                    @Override
                    public void onConnectionSuspended() {
                        drop();
                        later(app);
                    }

                    @Override
                    public void onConnectionFailed() {
                        Log.w(TAG, "Spotify's player refused the connection");
                        drop();
                    }
                }, null);
        browser = holder[0];
        try {
            browser.connect();
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not connect to Spotify's player", e);
            drop();
        }
    }

    private static void drop() {
        controller = null;
        MediaBrowser b = browser;
        browser = null;
        if (b != null) {
            try {
                b.disconnect();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void later(final Context app) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> connect(app), 3_000);
    }
}
