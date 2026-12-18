package app.mapsvoice.extension.spotify;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

/**
 * "Stable sign-in" (Spotify Automotive): keeps Spotify signed in on head units.
 * <p>
 * Spotify ties its saved login to the device ID, which it reads from ANDROID_ID. Some head unit firmware gives a new
 * ANDROID_ID (after an update or a settings reset, or at every start), and Spotify then rejects its saved login and
 * signs out. Here Spotify always gets the first ANDROID_ID it saw. Spotify also signs out when any Android account of
 * its type is removed; here it signs out only when no Spotify account is left.
 * <p>
 * The idea comes from Spotify for Android Head Units (github.com/romanchukg-cloud/spotify-android-head-units).
 * <p>
 * Logcat tag: {@code SpotifySignIn}.
 */
@SuppressWarnings("unused")
public final class StableSignIn {
    private static final String TAG = "SpotifySignIn";
    private static final String PREFS = "mapsvoice_stable_sign_in";
    private static final String KEY_DEVICE_ID = "android_id";
    private static final String ACTION_ACCOUNT_REMOVED = "android.accounts.action.ACCOUNT_REMOVED";

    /** The device ID Spotify gets, once known. */
    private static String pinned;

    private StableSignIn() {
    }

    /**
     * Spotify's Android account type: "com.spotify", or the new package name if "Package name" renamed the app (the
     * patch replaces this method's body).
     */
    public static String accountType() {
        return "com.spotify";
    }

    /**
     * Injection point: replaces Spotify's Settings.Secure.getString(resolver, "android_id") calls. Other names are
     * passed through.
     */
    public static String secureString(ContentResolver resolver, String name) {
        String current = Settings.Secure.getString(resolver, name);
        if (!Settings.Secure.ANDROID_ID.equals(name)) return current;
        return deviceId(current);
    }

    private static synchronized String deviceId(String current) {
        if (pinned != null) return pinned;
        Context context = context();
        if (context == null) return current;
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String stored = prefs.getString(KEY_DEVICE_ID, null);
            if (stored == null || stored.isEmpty()) {
                if (current == null || current.isEmpty()) return current;
                if (!prefs.edit().putString(KEY_DEVICE_ID, current).commit()) return current;
                pinned = current;
                Log.i(TAG, "Device ID kept for sign-in");
                return current;
            }
            if (!stored.equals(current)) {
                Log.w(TAG, "The head unit's ANDROID_ID changed; Spotify keeps the device ID it signed in with");
            }
            pinned = stored;
            return stored;
        } catch (RuntimeException e) {
            Log.w(TAG, "Device ID store unavailable", e);
            return current;
        }
    }

    /**
     * Injection point: the start of AccountRemovedBroadcastReceiver.onReceive. True (ignore it) when another Spotify
     * account is still there, so the removed one wasn't the account Spotify is signed in with.
     */
    public static boolean ignoreRemoval(Context context, Intent intent) {
        try {
            if (context == null || intent == null || !ACTION_ACCOUNT_REMOVED.equals(intent.getAction())) return false;
            String type = intent.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE);
            if (type != null && !accountType().equals(type)) return false;
            String removed = intent.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
            Account[] left = AccountManager.get(context).getAccountsByType(accountType());
            for (Account account : left) {
                if (account != null && !account.name.equals(removed)) {
                    Log.i(TAG, "An old Spotify account was removed; staying signed in");
                    return true;
                }
            }
            Log.i(TAG, "The Spotify account was removed; Spotify signs out");
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not check the removed account", e);
        }
        return false;
    }

    /** Whether Spotify has an Android account, i.e. someone is signed in. */
    static boolean signedIn(Context context) {
        try {
            return AccountManager.get(context).getAccountsByType(accountType()).length > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Context context() {
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return app instanceof Context ? (Context) app : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
