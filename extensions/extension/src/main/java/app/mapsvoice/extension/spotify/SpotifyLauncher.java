package app.mapsvoice.extension.spotify;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/**
 * "Head unit launcher" (Spotify Automotive): the app icon. Spotify Automotive has none, because Android Automotive's
 * media centre opens it. Opens Spotify's sign-in (QR code) while signed out, and Spotify's settings page once signed
 * in. Shows nothing itself.
 * <p>
 * Logcat tag: {@code SpotifySignIn}.
 */
public final class SpotifyLauncher extends Activity {
    private static final String TAG = "SpotifySignIn";
    private static final String SETTINGS = "com.spotify.automotive.settingspage.SettingsPageActivity";
    private static final String[] SIGN_IN = {
            "com.spotify.automotive.loginv2.view.QrCodeLoginActivityV2",
            "com.spotify.automotive.login.view.QrCodeLoginActivity",
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean signedIn = StableSignIn.signedIn(this);
        if (!(signedIn && open(SETTINGS))) {
            boolean opened = false;
            for (String activity : SIGN_IN) {
                if (open(activity)) {
                    opened = true;
                    break;
                }
            }
            if (!opened && !signedIn) open(SETTINGS);
        }
        finish();
    }

    private boolean open(String activity) {
        try {
            startActivity(new Intent().setClassName(getPackageName(), activity)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not open " + activity, e);
            return false;
        }
    }
}
