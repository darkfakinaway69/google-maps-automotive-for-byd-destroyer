package app.mapsvoice.extension.nowplaying;

import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A song's lyrics, for the card's lyrics bar. Looked up on the car, when a song starts, from LRCLIB (lrclib.net, a
 * free public lyrics database): it sends the song's title, artist, album and length. Time-synced lyrics show the line
 * being sung; lyrics without times can't follow the song, so the bar then says so.
 * <p>
 * Call {@link #find} off the main thread.
 */
final class Lyrics {
    private static final String API = "https://lrclib.net/api/";
    private static final String USER_AGENT = "MapsNowPlaying/1.0";
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2}(?:[.:]\\d{1,3})?)]");
    /** "(Official Video)", "[Lyrics]", ... in video titles. */
    private static final Pattern VIDEO_NOISE = Pattern.compile(
            "\\s*[(\\[][^)\\]]*(official|video|lyric|audio|visuali[sz]er|\\bmv\\b|\\bhd\\b|\\b4k\\b)[^)\\]]*[)\\]]",
            Pattern.CASE_INSENSITIVE);
    /** Lines are shown this much early, so they appear as the singer starts them. */
    private static final long LEAD_MS = 250;

    static final Lyrics NONE = new Lyrics(new long[0], new String[0], false, false);

    final long[] times;
    final String[] lines;
    final boolean synced;
    final boolean instrumental;

    private Lyrics(long[] times, String[] lines, boolean synced, boolean instrumental) {
        this.times = times;
        this.lines = lines;
        this.synced = synced;
        this.instrumental = instrumental;
    }

    boolean isEmpty() {
        return lines.length == 0 && !instrumental;
    }

    /** The line being sung at [positionMs], "" before the first one; null without synced lyrics. */
    String lineAt(long positionMs) {
        if (!synced || times.length == 0) return null;
        int i = Arrays.binarySearch(times, positionMs + LEAD_MS);
        if (i < 0) i = -i - 2;
        return i < 0 ? "" : lines[i];
    }

    // Lookup.

    private static final Map<String, Lyrics> cache = new LinkedHashMap<String, Lyrics>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Lyrics> eldest) {
            return size() > 30;
        }
    };

    static String key(String title, String artist) {
        return (title + "\u0000" + artist).toLowerCase(Locale.ROOT);
    }

    /** The song's lyrics, or {@link #NONE}. Never null. */
    static Lyrics find(String title, String artist, String album, long durationMs) {
        if (TextUtils.isEmpty(title)) return NONE;
        String key = key(title, artist);
        synchronized (cache) {
            Lyrics known = cache.get(key);
            if (known != null) return known;
        }
        Lyrics found = NONE;
        try {
            String track = clean(title);
            String singer = artist == null ? "" : artist.replaceAll("(?i)\\s*-\\s*topic$", "").trim();
            long seconds = durationMs > 0 ? Math.round(durationMs / 1000.0) : 0;
            found = exact(track, singer, album, seconds);
            if (found.isEmpty()) found = search(track, singer, seconds);
            Log.i(NowPlaying.TAG, "lyrics for \"" + track + "\": " + (found.synced ? "synced"
                    : found.instrumental ? "instrumental" : found.isEmpty() ? "none" : "not synced"));
        } catch (Throwable t) {
            Log.w(NowPlaying.TAG, "lyrics lookup failed", t);
            return NONE;   // not cached: try again next time
        }
        synchronized (cache) {
            cache.put(key, found);
        }
        return found;
    }

    private static Lyrics exact(String track, String artist, String album, long seconds) throws Exception {
        if (TextUtils.isEmpty(artist)) return NONE;
        Uri.Builder uri = Uri.parse(API + "get").buildUpon()
                .appendQueryParameter("track_name", track)
                .appendQueryParameter("artist_name", artist);
        if (!TextUtils.isEmpty(album)) uri.appendQueryParameter("album_name", album);
        if (seconds > 0) uri.appendQueryParameter("duration", String.valueOf(seconds));
        String body = get(uri.build().toString());
        return body == null ? NONE : from(new JSONObject(body));
    }

    private static Lyrics search(String track, String artist, long seconds) throws Exception {
        Uri.Builder uri = Uri.parse(API + "search").buildUpon().appendQueryParameter("track_name", track);
        if (!TextUtils.isEmpty(artist)) uri.appendQueryParameter("artist_name", artist);
        String body = get(uri.build().toString());
        if (body == null) return NONE;
        JSONArray results = new JSONArray(body);
        // Synced lyrics of about the same length first, then any synced, then any.
        Lyrics synced = null, plain = null;
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) continue;
            Lyrics l = from(r);
            if (l.isEmpty()) continue;
            boolean sameLength = seconds <= 0 || Math.abs(r.optDouble("duration", 0) - seconds) <= 3;
            if (l.synced && sameLength) return l;
            if (l.synced && synced == null) synced = l;
            if (plain == null) plain = l;
        }
        return synced != null ? synced : plain != null ? plain : NONE;
    }

    private static Lyrics from(JSONObject r) {
        if (r.optBoolean("instrumental", false)) return new Lyrics(new long[0], new String[0], false, true);
        String lrc = r.isNull("syncedLyrics") ? null : r.optString("syncedLyrics", null);
        if (!TextUtils.isEmpty(lrc)) {
            Lyrics l = parse(lrc);
            if (!l.isEmpty()) return l;
        }
        String plain = r.isNull("plainLyrics") ? null : r.optString("plainLyrics", null);
        if (TextUtils.isEmpty(plain)) return NONE;
        return new Lyrics(new long[0], plain.split("\n"), false, false);
    }

    /** LRC: "[mm:ss.xx]line", several times per line allowed. */
    static Lyrics parse(String lrc) {
        List<long[]> order = new ArrayList<>();
        List<String> text = new ArrayList<>();
        for (String raw : lrc.split("\n")) {
            Matcher m = TIME.matcher(raw);
            int end = 0;
            List<Long> at = new ArrayList<>();
            while (m.find() && m.start() == end) {
                long min = Long.parseLong(m.group(1));
                double sec = Double.parseDouble(m.group(2).replace(':', '.'));
                at.add(min * 60_000 + Math.round(sec * 1000));
                end = m.end();
            }
            if (at.isEmpty()) continue;
            String line = raw.substring(end).trim();
            for (long t : at) {
                order.add(new long[]{t, text.size()});
                text.add(line);
            }
        }
        order.sort((a, b) -> Long.compare(a[0], b[0]));
        long[] times = new long[order.size()];
        String[] lines = new String[order.size()];
        for (int i = 0; i < times.length; i++) {
            times[i] = order.get(i)[0];
            lines[i] = text.get((int) order.get(i)[1]);
        }
        return times.length == 0 ? NONE : new Lyrics(times, lines, true, false);
    }

    private static String clean(String title) {
        String t = VIDEO_NOISE.matcher(title).replaceAll("").trim();
        return t.isEmpty() ? title : t;
    }

    /** The body of a 200 answer; null for 404. */
    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IllegalStateException("lrclib answered " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
