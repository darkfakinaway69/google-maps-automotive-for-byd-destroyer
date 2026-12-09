package app.mapsvoice.extension.nowplaying;

import android.media.session.MediaSession;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;

/**
 * YouTube Music's side of the "Now playing card".
 * <ul>
 * <li>Lets Google Maps connect to YouTube Music's player. YouTube Music only lets apps on its allowlist connect;
 * Google's own Maps is on it, but it is checked by Google's signature, which a patched Maps no longer has.</li>
 * <li>Lyrics: once Maps has connected, the line being sung is copied every moment from Morphe's "Third-party lyrics"
 * patch (its LyricsManager, the same line its miniplayer shows, with the user's lyrics offset applied) into the
 * extras of YouTube Music's media session, where Maps reads it. Without that patch, Maps is told so.</li>
 * </ul>
 * Morphe's classes are reached by name, so this works (without lyrics) when that patch isn't in the app.
 */
@SuppressWarnings("unused")
public final class NowPlayingAccess {
    private static final String TAG = "MapsNowPlaying";
    private static final String MAPS = "com.google.android.apps.maps";

    /** Session extras read by Maps (Player). */
    static final String KEY_STATE = "app.mapsvoice.nowplaying.LYRICS_STATE";
    static final String KEY_LINE = "app.mapsvoice.nowplaying.LYRICS_LINE";
    static final String KEY_TITLE = "app.mapsvoice.nowplaying.TITLE";
    static final String KEY_ARTIST = "app.mapsvoice.nowplaying.ARTIST";
    /** KEY_STATE values. */
    static final String MISSING = "missing", OFF = "off", LOADING = "loading", NONE = "none",
            UNSYNCED = "unsynced", SYNCED = "synced";

    private static final String MORPHE_LYRICS = "app.morphe.extension.music.patches.lyrics.";
    private static final String MORPHE_SETTINGS = "app.morphe.extension.music.settings.Settings";
    private static final long FAST_MS = 200, SLOW_MS = 1000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile boolean running;
    private static boolean reflected;
    private static Object manager;
    private static Method hasLyrics, synced, currentLine, rawTitle, rawArtist, mediaSession, isPlaying;
    private static Field stateField;
    private static Object enabledSetting;
    private static Method settingGet;
    private static String lastState, lastLine;

    private NowPlayingAccess() {
    }

    /**
     * Injection point: the start of YouTube Music's player allowlist check. True = let this app connect.
     * [caller] is YouTube Music's own "calling app" object; its toString() is the package name.
     */
    public static boolean allowCaller(Object caller) {
        try {
            if (caller == null) return false;
            String name = caller.toString();
            // Patched Maps Automotive is renamed to app.morphe.android.apps.maps.automotive.
            boolean maps = MAPS.equals(name) || name.endsWith(".android.apps.maps")
                    || name.endsWith(".android.apps.maps.automotive");
            if (maps && !running) {
                running = true;
                main.post(NowPlayingAccess::tick);
            }
            return maps;
        } catch (Throwable t) {
            return false;
        }
    }

    // Lyrics into the session's extras.

    private static void tick() {
        long next = SLOW_MS;
        try {
            next = publish();
        } catch (Throwable t) {
            Log.w(TAG, "lyrics for Maps failed", t);
        }
        main.postDelayed(NowPlayingAccess::tick, next);
    }

    /** Puts the lyrics state and line in the session's extras if they changed; returns when to look again. */
    private static long publish() throws Exception {
        reflect();
        MediaSession session = mediaSession == null ? null : (MediaSession) mediaSession.invoke(null);
        if (session == null) return SLOW_MS;   // no song yet (or no Morphe lyrics patch: Maps sees no state)

        String state, line = null, title = null, artist = null;
        boolean playing = false;
        if (manager == null) {
            state = MISSING;
        } else if (enabledSetting != null && Boolean.FALSE.equals(settingGet.invoke(enabledSetting))) {
            state = OFF;
        } else {
            title = (String) rawTitle.invoke(manager);
            artist = (String) rawArtist.invoke(manager);
            playing = isPlaying != null && Boolean.TRUE.equals(isPlaying.invoke(manager));
            if (Boolean.TRUE.equals(hasLyrics.invoke(manager))) {
                if (Boolean.TRUE.equals(synced.invoke(manager))) {
                    state = SYNCED;
                    line = (String) currentLine.invoke(manager);
                    if (line == null) line = "";
                } else {
                    state = UNSYNCED;
                }
            } else {
                Object s = stateField == null ? null : stateField.get(manager);
                String name = s == null ? "" : s.toString();
                state = "LOADING".equals(name) || "IDLE".equals(name) ? LOADING : NONE;
            }
        }

        Bundle current = session.getController().getExtras();
        boolean ours = current != null && current.containsKey(KEY_STATE);
        if (ours && state.equals(lastState) && Objects.equals(line, lastLine)) {
            return playing ? FAST_MS : SLOW_MS;
        }
        Bundle extras = current == null ? new Bundle() : new Bundle(current);
        extras.putString(KEY_STATE, state);
        extras.putString(KEY_LINE, line);
        extras.putString(KEY_TITLE, title);
        extras.putString(KEY_ARTIST, artist);
        session.setExtras(extras);
        lastState = state;
        lastLine = line;
        return playing ? FAST_MS : SLOW_MS;
    }

    /** Finds Morphe's lyrics classes once. */
    private static void reflect() {
        if (reflected) return;
        reflected = true;
        ClassLoader loader = NowPlayingAccess.class.getClassLoader();
        try {
            Class<?> session = Class.forName(MORPHE_LYRICS + "session.LockScreenLyrics", true, loader);
            mediaSession = session.getMethod("mediaSession");
            Class<?> m = Class.forName(MORPHE_LYRICS + "LyricsManager", true, loader);
            manager = m.getMethod("getInstance").invoke(null);
            hasLyrics = m.getMethod("hasLyrics");
            synced = m.getMethod("areLyricsSynced");
            currentLine = m.getMethod("getCurrentLineText");
            rawTitle = m.getMethod("getCurrentRawTitle");
            rawArtist = m.getMethod("getCurrentRawArtist");
            try {
                isPlaying = m.getMethod("isPlaying");
            } catch (Throwable ignored) {
            }
            try {
                stateField = m.getDeclaredField("state");
                stateField.setAccessible(true);
            } catch (Throwable ignored) {
            }
            try {
                Class<?> settings = Class.forName(MORPHE_SETTINGS, true, loader);
                enabledSetting = settings.getField("LYRICS_ENABLED").get(null);
                settingGet = enabledSetting.getClass().getMethod("get");
            } catch (Throwable ignored) {
                enabledSetting = null;
            }
            Log.i(TAG, "lyrics for Maps from Morphe's Third-party lyrics");
        } catch (Throwable t) {
            Log.i(TAG, "Morphe's Third-party lyrics isn't in this YouTube Music: no lyrics for Maps");
            manager = null;
        }
    }
}
