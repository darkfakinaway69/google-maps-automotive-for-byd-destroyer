package app.mapsvoice.extension;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

/**
 * YouTube Music: plays the top result of a "play from search" request (MEDIA_PLAY_FROM_SEARCH) instead of only
 * showing the search results.
 *
 * YouTube Music's own media session already knows how to play from a search (Google Assistant and Android Auto use
 * it), but it only takes that command from apps on its allowlist. YouTube Music itself is always on the list, so this
 * connects to its own media browser service from inside the app and sends the command to its session.
 */
@SuppressWarnings("unused")
public final class AssistantAutoplay {
    private static final String TAG = "AssistantAutoplay";
    /** Sent by the BYD Gemini assistant (com.overlay.gemini.wrapper). */
    public static final String EXTRA_AUTOPLAY = "com.overlay.gemini.wrapper.extra.AUTOPLAY";
    private static final String PLAY_FROM_SEARCH = "android.media.action.MEDIA_PLAY_FROM_SEARCH";
    private static final String BROWSER_SERVICE =
            "com.google.android.apps.youtube.music.mediabrowser.MusicBrowserService";
    /** How long to keep the connection while waiting for the song to start. */
    private static final long WAIT_MS = 20_000;

    private static volatile boolean requested;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private AssistantAutoplay() {
    }

    /** Changed by the patch when "Every request" is chosen. */
    private static boolean everyRequest() {
        return false;
    }

    /** Injection point: the start of the method that handles the intent MusicActivity was opened with. */
    public static void onIntent(Intent intent) {
        try {
            requested = intent != null
                    && PLAY_FROM_SEARCH.equals(intent.getAction())
                    && (everyRequest() || intent.getBooleanExtra(EXTRA_AUTOPLAY, false));
        } catch (Throwable t) {
            requested = false;   // a bad extra from another app
        }
    }

    /**
     * Injection point: where MusicActivity is about to open the search for [query].
     * Returns true when the song is being played instead, so the search page is skipped.
     */
    public static boolean playInstead(String query) {
        if (!requested) return false;
        requested = false;
        if (TextUtils.isEmpty(query)) return false;
        Context context = context();
        if (context == null) return false;
        main.post(() -> play(context, query));
        return true;
    }

    private static void play(Context context, String query) {
        final MediaBrowser[] browser = new MediaBrowser[1];
        final boolean[] done = new boolean[1];
        final MediaController[] controller = new MediaController[1];
        final MediaController.Callback[] watch = new MediaController.Callback[1];

        Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            try {
                if (controller[0] != null && watch[0] != null) controller[0].unregisterCallback(watch[0]);
            } catch (Throwable ignored) {
            }
            try {
                browser[0].disconnect();
            } catch (Throwable ignored) {
            }
        };

        try {
            browser[0] = new MediaBrowser(context, new ComponentName(context, BROWSER_SERVICE),
                    new MediaBrowser.ConnectionCallback() {
                        @Override
                        public void onConnected() {
                            try {
                                MediaController c = new MediaController(context, browser[0].getSessionToken());
                                controller[0] = c;
                                watch[0] = new MediaController.Callback() {
                                    @Override
                                    public void onPlaybackStateChanged(PlaybackState state) {
                                        if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                                            finish.run();
                                        }
                                    }
                                };
                                c.registerCallback(watch[0], main);
                                c.getTransportControls().playFromSearch(query, new Bundle());
                                Log.i(TAG, "Playing the top result for: " + query);
                            } catch (Throwable t) {
                                Log.w(TAG, "Could not play, opening the search", t);
                                finish.run();
                                openSearch(context, query);
                            }
                        }

                        @Override
                        public void onConnectionFailed() {
                            Log.w(TAG, "Player connection refused, opening the search");
                            finish.run();
                            openSearch(context, query);
                        }

                        @Override
                        public void onConnectionSuspended() {
                            finish.run();
                        }
                    }, null);
            browser[0].connect();
            main.postDelayed(finish, WAIT_MS);
        } catch (Throwable t) {
            Log.w(TAG, "Could not connect, opening the search", t);
            finish.run();
            openSearch(context, query);
        }
    }

    /** What YouTube Music would have done without the patch. */
    private static void openSearch(Context context, String query) {
        try {
            context.startActivity(new Intent(Intent.ACTION_SEARCH)
                    .setPackage(context.getPackageName())
                    .putExtra("query", query)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) {
        }
    }

    private static Context context() {
        try {
            Object application = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (application instanceof Context) return (Context) application;
        } catch (Throwable ignored) {
        }
        return null;
    }
}
