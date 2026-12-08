package app.mapsvoice.extension.nowplaying;

/**
 * YouTube Music's side of the "Now playing card": lets Google Maps connect to YouTube Music's player.
 * <p>
 * YouTube Music only lets apps on its allowlist connect to its player. Google's own Maps is on it, but it is checked
 * by Google's signature, which a patched Maps no longer has, so the patched Maps is refused without this.
 */
@SuppressWarnings("unused")
public final class NowPlayingAccess {
    private static final String MAPS = "com.google.android.apps.maps";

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
            return MAPS.equals(name) || name.endsWith(".android.apps.maps");
        } catch (Throwable t) {
            return false;
        }
    }
}
