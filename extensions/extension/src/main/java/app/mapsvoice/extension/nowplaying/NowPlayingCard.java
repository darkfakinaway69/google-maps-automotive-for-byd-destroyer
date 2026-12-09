package app.mapsvoice.extension.nowplaying;

import android.animation.ArgbEvaluator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The card Maps shows on top of the map, in the Material 3 Expressive media style: the song's picture fills the card
 * under a scrim tinted from it; the music app's icon; a small lyrics bar with the line being sung; title and artist;
 * a wavy progress line (drag to seek); a shape-morphing play/pause button, previous and next.
 * <p>
 * Drag it by its picture or title to move it (the place is kept). Tap the picture or title to make it small (title,
 * artist and play/pause) or big again. It hides itself while nothing is playing or paused.
 */
@SuppressLint("ViewConstructor")
final class NowPlayingCard extends FrameLayout implements Player.Listener {
    static final String TAG_VIEW = "app.mapsvoice.nowplaying.card";
    private static final String PREFERENCES = "maps_now_playing";
    private static final int TEXT = Color.WHITE;
    private static final int TEXT_DIM = 0xCCFFFFFF;
    private static final long TICK_MS = 250;
    /** Material 3 extra-large corner. */
    private static final int CORNER_DP = 28;

    private final Player player;
    private final boolean lyricsOn;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences preferences;

    private final ImageView art, appIcon;
    private final GradientDrawable scrim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[3]);
    private final View big, small;
    private final TextView title, artist, smallTitle, smallArtist, elapsed, total, lyricsLine;
    private final WavyProgress progress;
    private final MorphButton play, smallPlay;
    private final ImageView previous, next;
    private final Icon previousIcon, nextIcon;

    private MediaMetadata metadata;
    private PlaybackState state;
    private Bundle extras;
    private long duration;
    private boolean compact;
    private String artKey;
    private String iconPackage;
    private String shownLine;
    private ArtColors colors = ArtColors.DEFAULT, colorsFrom = ArtColors.DEFAULT;
    private final ArgbEvaluator mix = new ArgbEvaluator();

    // Spring motion (Material 3 Expressive): spatial springs bounce a little, effect springs don't.
    /** 0..1 from the last song's colours to this one's. */
    private final Spring colorSpring = new Spring(Spring.EFFECTS_SLOW, 0.002f, this::mixColors);
    private final Spring artAlpha;
    private Spring lyricRise, lyricAlpha;
    /** The card growing in when a song starts. */
    private final Spring appear = new Spring(Spring.SPATIAL_DEFAULT, 0.001f, v -> {
        setScaleX(0.9f + 0.1f * v);
        setScaleY(0.9f + 0.1f * v);
        setAlpha(clamp(v));
    });

    /** Where the card is, 0..1 across the room left beside it (-1 = not placed yet: the option's corner). */
    private float fx, fy;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            if (getVisibility() == VISIBLE && Player.isPlaying(state)) main.postDelayed(this, TICK_MS);
        }
    };

    NowPlayingCard(Context context, Player player) {
        super(context);
        this.player = player;
        this.lyricsOn = NowPlaying.lyricsEnabled();
        this.preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        compact = preferences.getBoolean("compact", false);
        fx = preferences.getFloat("x", -1);
        fy = preferences.getFloat("y", -1);

        setTag(TAG_VIEW);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(CORNER_DP));
            }
        });
        setElevation(dp(8));
        setClickable(true);   // touches on the card don't reach the map
        setVisibility(GONE);

        // The picture, and a scrim over it (lighter at the top, where the picture shows).
        art = new ImageView(context);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(art, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        artAlpha = new Spring(Spring.EFFECTS_DEFAULT, 0.002f, a -> art.setAlpha(clamp(a)));
        View scrimView = new View(context);
        scrimView.setBackground(scrim);
        addView(scrimView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Big.
        LinearLayout bigLayout = new LinearLayout(context);
        bigLayout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        bigLayout.setPadding(pad, pad, pad, dp(16));
        addView(bigLayout, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        big = bigLayout;

        // The handle: everything above the progress line (drag to move, tap to make small).
        LinearLayout handle = new LinearLayout(context);
        handle.setOrientation(LinearLayout.VERTICAL);
        bigLayout.addView(handle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        appIcon = new ImageView(context);
        handle.addView(appIcon, new LinearLayout.LayoutParams(dp(32), dp(32)));
        handle.addView(new View(context), new LinearLayout.LayoutParams(1, 0, 1f));

        lyricsLine = text(context, 15, TEXT, false);
        lyricsLine.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable lyricsBackground = new GradientDrawable();
        lyricsBackground.setColor(0x2EFFFFFF);
        lyricsBackground.setCornerRadius(dp(100));
        lyricsLine.setBackground(lyricsBackground);
        LinearLayout.LayoutParams lyricsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lyricsParams.bottomMargin = dp(12);
        handle.addView(lyricsLine, lyricsParams);
        lyricsLine.setVisibility(lyricsOn ? VISIBLE : GONE);
        lyricRise = new Spring(Spring.SPATIAL_DEFAULT, 0.3f, y -> lyricsLine.setTranslationY(y));
        lyricAlpha = new Spring(Spring.EFFECTS_DEFAULT, 0.002f, a -> lyricsLine.setAlpha(clamp(a)));

        title = text(context, 24, TEXT, true);
        artist = text(context, 16, TEXT_DIM, false);
        handle.addView(title);
        handle.addView(artist);

        progress = new WavyProgress(context);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        progressParams.topMargin = dp(8);
        bigLayout.addView(progress, progressParams);

        LinearLayout times = new LinearLayout(context);
        times.setOrientation(LinearLayout.HORIZONTAL);
        bigLayout.addView(times, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        elapsed = text(context, 12, TEXT_DIM, false);
        total = text(context, 12, TEXT_DIM, false);
        total.setGravity(Gravity.END);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(total, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        progress.setOnSeek((pos, done) -> {
            elapsed.setText(time(pos));
            if (done) player.seekTo(pos);
        });

        // Play/pause (a big morphing pill), previous, next.
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(72));
        controlsParams.topMargin = dp(10);
        bigLayout.addView(controls, controlsParams);
        play = new MorphButton(context, new Icon(Icon.PLAY, 0xFF003544));
        play.setPadding(dp(22), dp(22), dp(22), dp(22));
        play.setOnClickListener(v -> player.playPause());
        controls.addView(play, new LinearLayout.LayoutParams(dp(128), dp(72)));
        controls.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        previousIcon = new Icon(Icon.PREVIOUS, TEXT);
        previous = iconButton(context, previousIcon, "Previous");
        previous.setOnClickListener(v -> player.previous());
        controls.addView(previous, new LinearLayout.LayoutParams(dp(64), dp(64)));
        controls.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        nextIcon = new Icon(Icon.NEXT, TEXT);
        next = iconButton(context, nextIcon, "Next");
        next.setOnClickListener(v -> player.next());
        controls.addView(next, new LinearLayout.LayoutParams(dp(64), dp(64)));

        // Small: title, artist and play/pause.
        LinearLayout smallLayout = new LinearLayout(context);
        smallLayout.setOrientation(LinearLayout.HORIZONTAL);
        smallLayout.setGravity(Gravity.CENTER_VERTICAL);
        smallLayout.setPadding(dp(20), dp(14), dp(14), dp(14));
        addView(smallLayout, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        small = smallLayout;
        LinearLayout smallTexts = new LinearLayout(context);
        smallTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams smallTextsParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        smallTextsParams.rightMargin = dp(12);
        smallLayout.addView(smallTexts, smallTextsParams);
        smallTitle = text(context, 18, TEXT, true);
        smallArtist = text(context, 14, TEXT_DIM, false);
        smallTexts.addView(smallTitle);
        smallTexts.addView(smallArtist);
        smallPlay = new MorphButton(context, new Icon(Icon.PLAY, 0xFF003544));
        smallPlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        smallPlay.setOnClickListener(v -> player.playPause());
        smallLayout.addView(smallPlay, new LinearLayout.LayoutParams(dp(80), dp(56)));

        dragAndTap(handle);
        dragAndTap(smallTexts);
        applyColors(ArtColors.DEFAULT, false);
        applyCompact();
        addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) place();
        });
    }

    // Player.

    @Override
    public void onPlayerChanged(MediaMetadata m, PlaybackState s, Bundle e) {
        metadata = m;
        state = s;
        extras = e;
        String songTitle = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        int st = s == null ? PlaybackState.STATE_NONE : s.getState();
        boolean show = !TextUtils.isEmpty(songTitle) && st != PlaybackState.STATE_NONE
                && st != PlaybackState.STATE_STOPPED && st != PlaybackState.STATE_ERROR;
        boolean appearing = show && getVisibility() != VISIBLE;
        setVisibility(show ? VISIBLE : GONE);
        if (appearing) {
            appear.snapTo(0f);
            appear.animateTo(1f);
        }
        if (!show) {
            main.removeCallbacks(tick);
            return;
        }

        String songArtist = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        // Morphe's lyrics can show the sung line as the session's title ("lyrics in media session"): YouTube Music
        // then also sends the real title and artist.
        String realTitle = extra(NowPlayingAccess.KEY_TITLE), realArtist = extra(NowPlayingAccess.KEY_ARTIST);
        if (!TextUtils.isEmpty(realTitle)) {
            songTitle = realTitle;
            songArtist = realArtist;
        }
        boolean hasArtist = !TextUtils.isEmpty(songArtist);
        title.setText(songTitle);
        smallTitle.setText(songTitle);
        artist.setText(hasArtist ? songArtist : "");
        smallArtist.setText(hasArtist ? songArtist : "");
        artist.setVisibility(hasArtist ? VISIBLE : GONE);
        smallArtist.setVisibility(hasArtist ? VISIBLE : GONE);

        duration = Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
        progress.setEnabled(duration > 0 && Player.can(s, PlaybackState.ACTION_SEEK_TO));
        total.setText(duration > 0 ? time(duration) : "");

        boolean playing = Player.isPlaying(s);
        play.setPlaying(playing);
        smallPlay.setPlaying(playing);
        enable(previous, Player.can(s, PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        enable(next, Player.can(s, PlaybackState.ACTION_SKIP_TO_NEXT));

        showAppIcon();
        showArt(m);
        updateTime();
        if (lyricsOn) showLine(songTitle);
        main.removeCallbacks(tick);
        if (playing) main.postDelayed(tick, TICK_MS);
    }

    private void updateTime() {
        if (metadata == null) return;
        long pos = Player.position(state);
        if (duration > 0) pos = Math.min(pos, duration);
        progress.set(pos, duration, Player.isPlaying(state));
        if (!progress.isDragging()) elapsed.setText(time(pos));
    }

    private void showAppIcon() {
        String pkg = player.connectedPackage();
        if (pkg == null || pkg.equals(iconPackage)) return;
        iconPackage = pkg;
        try {
            Drawable icon = getContext().getPackageManager().getApplicationIcon(pkg);
            appIcon.setImageDrawable(icon);
            appIcon.setVisibility(VISIBLE);
        } catch (Throwable t) {
            appIcon.setVisibility(INVISIBLE);
        }
    }

    // Picture and colours.

    private void showArt(MediaMetadata m) {
        final Bitmap bitmap = Art.bitmapOf(m);
        final String uri = Art.uriOf(m);
        String key = bitmap != null ? "bitmap:" + System.identityHashCode(bitmap) : uri;
        if (key != null && key.equals(artKey)) return;
        artKey = key;
        if (bitmap != null) {
            setArt(bitmap);
            return;
        }
        Bitmap cached = Art.cached(uri);
        if (cached != null) {
            setArt(cached);
            return;
        }
        if (uri == null) {
            setArt(null);
            return;
        }
        final Context app = getContext().getApplicationContext();
        NowPlaying.background(() -> {
            Bitmap loaded = Art.load(app, uri);
            ArtColors c = ArtColors.of(loaded);
            main.post(() -> {
                if (uri.equals(artKey)) setArt(loaded, c);
            });
        });
    }

    private void setArt(Bitmap bitmap) {
        setArt(bitmap, ArtColors.of(bitmap));
    }

    private void setArt(Bitmap bitmap, ArtColors c) {
        art.setImageBitmap(bitmap);
        if (bitmap != null) {
            artAlpha.snapTo(0f);
            artAlpha.animateTo(1f);
        }
        applyColors(c, true);
    }

    /** Scrim, wave and play button in the picture's colours (springing from the last ones). */
    private void applyColors(ArtColors to, boolean animate) {
        if (!animate) {
            colorsFrom = colors = to;
            colorSpring.snapTo(1f);
            return;
        }
        // Start from the colours on screen now, even if the last change hasn't finished.
        colorsFrom = blend(colorsFrom, colors, clamp(colorSpring.value()));
        colors = to;
        colorSpring.snapTo(0f);
        colorSpring.animateTo(1f);
    }

    private void mixColors(float f) {
        f = clamp(f);
        paint((int) mix.evaluate(f, colorsFrom.accent, colors.accent),
                (int) mix.evaluate(f, colorsFrom.onAccent, colors.onAccent),
                (int) mix.evaluate(f, colorsFrom.scrim, colors.scrim),
                (int) mix.evaluate(f, colorsFrom.track, colors.track));
    }

    private ArtColors blend(ArtColors a, ArtColors b, float f) {
        return ArtColors.mixed((int) mix.evaluate(f, a.accent, b.accent), (int) mix.evaluate(f, a.onAccent, b.onAccent),
                (int) mix.evaluate(f, a.scrim, b.scrim), (int) mix.evaluate(f, a.track, b.track));
    }

    private void paint(int accent, int onAccent, int scrimColor, int track) {
        // Lighter at the top so the picture shows; dark enough at the bottom for white text (4.5:1 or more).
        scrim.setColors(new int[]{withAlpha(scrimColor, 0x59), withAlpha(scrimColor, 0xB3),
                withAlpha(scrimColor, 0xF0)});
        setBackgroundColor(scrimColor);
        progress.setColors(accent, track);
        play.setColors(accent, onAccent);
        smallPlay.setColors(accent, onAccent);
    }

    // Lyrics: the line YouTube Music's Morphe "Third-party lyrics" is showing, sent in the session's extras.

    private void showLine(String songTitle) {
        String lyricsState = extra(NowPlayingAccess.KEY_STATE);
        String line;
        int color = TEXT_DIM;
        if (lyricsState == null || NowPlayingAccess.MISSING.equals(lyricsState)) {
            line = "Lyrics need Morphe's Third-party lyrics in YouTube Music";
        } else if (NowPlayingAccess.OFF.equals(lyricsState)) {
            line = "Lyrics are turned off in YouTube Music";
        } else if (NowPlayingAccess.LOADING.equals(lyricsState)) {
            line = "Looking for lyrics…";
        } else if (NowPlayingAccess.UNSYNCED.equals(lyricsState)) {
            line = "Lyrics for this song aren't timed";
        } else if (NowPlayingAccess.SYNCED.equals(lyricsState)) {
            line = extra(NowPlayingAccess.KEY_LINE);
            // Before the first line (and in long breaks) Morphe shows the song's title.
            if (TextUtils.isEmpty(line) || line.equals(songTitle)) {
                line = "♪";
            } else {
                color = TEXT;
            }
        } else {
            line = "No lyrics found";
        }
        if (line.equals(shownLine)) return;
        boolean first = shownLine == null;
        shownLine = line;
        lyricsLine.setTextColor(color);
        lyricsLine.setText(line);
        if (!first) {
            // The new line rises into place.
            lyricRise.snapTo(dp(10));
            lyricRise.animateTo(0f);
            lyricAlpha.snapTo(0f);
            lyricAlpha.animateTo(1f);
        }
    }

    private String extra(String key) {
        try {
            return extras == null ? null : extras.getString(key);
        } catch (Throwable t) {
            return null;
        }
    }

    // Small / big, moving.

    private void applyCompact() {
        big.setVisibility(compact ? GONE : VISIBLE);
        small.setVisibility(compact ? VISIBLE : GONE);
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null) {
            p.width = width();
            p.height = height();
            setLayoutParams(p);
        }
    }

    /** 400 dp big, 320 dp small, at most 60% of Maps' screen. */
    int width() {
        int want = dp(compact ? 320 : 400);
        View parent = (View) getParent();
        if (parent != null && parent.getWidth() > 0) want = Math.min(want, (int) (parent.getWidth() * 0.6f));
        return want;
    }

    /** Big: 380 dp tall, at most 85% of Maps' screen. Small: as tall as its row. */
    int height() {
        if (compact) return ViewGroup.LayoutParams.WRAP_CONTENT;
        int want = dp(380);
        View parent = (View) getParent();
        if (parent != null && parent.getHeight() > 0) want = Math.min(want, (int) (parent.getHeight() * 0.85f));
        return want;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void dragAndTap(View handle) {
        final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        final float[] down = new float[4];
        final boolean[] dragging = new boolean[1];
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    down[2] = getTranslationX();
                    down[3] = getTranslationY();
                    dragging[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    if (!dragging[0] && Math.hypot(dx, dy) > slop) dragging[0] = true;
                    if (dragging[0]) moveTo(down[2] + dx, down[3] + dy);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging[0]) {
                        preferences.edit().putFloat("x", fx).putFloat("y", fy).apply();
                    } else {
                        compact = !compact;
                        preferences.edit().putBoolean("compact", compact).apply();
                        applyCompact();
                        v.performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return false;
            }
        });
    }

    private void moveTo(float x, float y) {
        int[] room = room();
        if (room == null) return;
        int m = dp(16);
        fx = room[0] <= 0 ? 0 : clamp((x - m) / room[0]);
        fy = room[1] <= 0 ? 0 : clamp((y - m) / room[1]);
        place();
    }

    /** Puts the card at its place, inside Maps' screen. Called again when Maps' screen or the card changes size. */
    void place() {
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null && (p.width != width() || p.height != height())) {
            p.width = width();
            p.height = height();
            setLayoutParams(p);
        }
        int[] room = room();
        if (room == null) return;
        if (fx < 0 || fy < 0) {
            String corner = NowPlaying.position();
            fx = corner.endsWith("left") ? 0f : 1f;
            fy = corner.startsWith("bottom") ? 1f : 0f;
        }
        int m = dp(16);
        setTranslationX(m + fx * Math.max(0, room[0]));
        setTranslationY(m + fy * Math.max(0, room[1]));
    }

    /** The free space beside the card (width, height), margins left out. */
    private int[] room() {
        View parent = (View) getParent();
        if (parent == null || parent.getWidth() == 0 || getWidth() == 0) return null;
        int m = dp(16);
        return new int[]{parent.getWidth() - getWidth() - 2 * m, parent.getHeight() - getHeight() - 2 * m};
    }

    // Attached / detached.

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        player.addListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        player.removeListener(this);
        main.removeCallbacks(tick);
        for (Spring spring : new Spring[]{colorSpring, artAlpha, appear, lyricRise, lyricAlpha}) spring.stop();
        super.onDetachedFromWindow();
    }

    /** The card sits at the top left of Maps' screen and is moved to its place with translation. */
    static FrameLayout.LayoutParams layoutParams(NowPlayingCard card) {
        return new FrameLayout.LayoutParams(card.width(), card.height(), Gravity.TOP | Gravity.LEFT);
    }

    // Helpers.

    private static String first(MediaMetadata m, String... keys) {
        for (String k : keys) {
            String v = m.getString(k);
            if (!TextUtils.isEmpty(v)) return v;
        }
        return null;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.38f);   // Material's disabled content opacity
    }

    private static float clamp(float f) {
        return Math.max(0f, Math.min(1f, f));
    }

    private static String time(long ms) {
        long s = ms / 1000;
        if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private TextView text(Context context, int sp, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        if (bold) t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private ImageView iconButton(Context context, Icon icon, String description) {
        ImageView b = new ImageView(context);
        b.setImageDrawable(icon);
        int p = dp(18);
        b.setPadding(p, p, p, p);
        b.setContentDescription(description);
        b.setClickable(true);
        b.setFocusable(true);
        TypedValue ripple = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            b.setBackgroundResource(ripple.resourceId);
        }
        return b;
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }
}
