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
import android.os.SystemClock;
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
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.Objects;

/**
 * The card Maps shows on top of the map, in the Material 3 Expressive media style: the song's picture fills the card
 * under a scrim tinted from it; the music app's icon; the lyrics, scrolling with the song (the line being sung lit;
 * tap a line to go to it; lyrics that aren't timed can be scrolled by hand); title and artist;
 * a wavy progress line (drag to seek); a shape-morphing play/pause button, previous and next.
 * <p>
 * Drag it by its picture or title to move it (the place is kept). Tap the picture or title to make it small (title,
 * artist and play/pause) or big again. Its X closes it to a round music button (drag it too; tap it to open the card
 * again). It hides itself while nothing is playing or paused.
 */
@SuppressLint("ViewConstructor")
final class NowPlayingCard extends FrameLayout implements Player.Listener {
    static final String TAG_VIEW = "app.mapsvoice.nowplaying.card";
    private static final String PREFERENCES = "maps_now_playing";
    private static final int TEXT = Color.WHITE;
    private static final int TEXT_DIM = 0xCCFFFFFF;
    /** Lyrics lines not being sung. */
    private static final int LYRIC_DIM = 0x73FFFFFF;
    private static final long TICK_MS = 250;
    /** Material 3 extra-large corner. */
    private static final int CORNER_DP = 28;

    private final Player player;
    private final boolean lyricsOn;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences preferences;

    private final ImageView art, appIcon;
    private final GradientDrawable scrim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[3]);
    private final View big, small, art0, scrim0;
    private final ImageView bubble;
    private final GradientDrawable bubbleBackground = new GradientDrawable();
    private final Icon bubbleIcon = new Icon(Icon.NOTE, Color.WHITE);
    private final TextView title, artist, smallTitle, smallArtist, elapsed, total;
    private final ScrollView lyricsScroll;
    private final LinearLayout lyricsList;
    private final View lyricsSpace;
    private final WavyProgress progress;
    private final MorphButton play, smallPlay;
    private final ImageView previous, next, smallPrevious, smallNext;
    private final Icon previousIcon, nextIcon;

    private MediaMetadata metadata;
    private PlaybackState state;
    private Bundle extras;
    private long duration;
    private boolean compact, closed;
    private String artKey;
    private String iconPackage;
    private String lyricsId;
    private boolean lyricsSynced;
    private int litLine = -1;
    /** When the lyrics were last scrolled by hand (they don't follow the song for a moment after). */
    private long scrolledAt;
    /** How long after a scroll by hand the lyrics go back to the line being sung. */
    private static final long READ_MS = 1500;
    private final Runnable backToLine = () -> follow(true);
    private ArtColors colors = ArtColors.DEFAULT, colorsFrom = ArtColors.DEFAULT;
    private final ArgbEvaluator mix = new ArgbEvaluator();

    // Spring motion (Material 3 Expressive): spatial springs bounce a little, effect springs don't.
    /** 0..1 from the last song's colours to this one's. */
    private final Spring colorSpring = new Spring(Spring.EFFECTS_SLOW, 0.002f, this::mixColors);
    private final Spring artAlpha;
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
        closed = preferences.getBoolean("closed", false);
        fx = preferences.getFloat("x", -1);
        fy = preferences.getFloat("y", -1);

        setTag(TAG_VIEW);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                // Closed: a circle.
                float radius = closed ? Math.min(view.getWidth(), view.getHeight()) / 2f : dp(CORNER_DP);
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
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
        art0 = art;
        scrim0 = scrimView;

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
        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        handle.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        appIcon = new ImageView(context);
        top.addView(appIcon, new LinearLayout.LayoutParams(dp(32), dp(32)));
        top.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        ImageView close = closeButton(context);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        closeParams.rightMargin = -dp(10);
        closeParams.topMargin = -dp(8);
        top.addView(close, closeParams);
        // The room between the icon and the title: the lyrics, or the picture when there are none.
        lyricsSpace = new View(context);
        handle.addView(lyricsSpace, new LinearLayout.LayoutParams(1, 0, 1f));
        lyricsScroll = new ScrollView(context);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        lyricsScroll.setVerticalFadingEdgeEnabled(true);
        lyricsScroll.setFadingEdgeLength(dp(36));
        lyricsList = new LinearLayout(context);
        lyricsList.setOrientation(LinearLayout.VERTICAL);
        lyricsScroll.addView(lyricsList, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lyricsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lyricsParams.topMargin = dp(8);
        lyricsParams.bottomMargin = dp(12);
        handle.addView(lyricsScroll, lyricsParams);
        lyricsScroll.setVisibility(GONE);
        lyricsScroll.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                scrolledAt = SystemClock.uptimeMillis();
                main.removeCallbacks(backToLine);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                // Back to the line being sung shortly after the finger lifts (a fling has ended by then).
                scrolledAt = SystemClock.uptimeMillis();
                if (lyricsSynced) main.postDelayed(backToLine, READ_MS);
            }
            return false;
        });
        lyricsScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) {
                padLyrics();
                if (litLine >= 0) lyricsScroll.post(() -> follow(false));
            }
        });

        title = scrolling(context, 24, TEXT, true);
        artist = scrolling(context, 16, TEXT_DIM, false);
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
        smallLayout.setOrientation(LinearLayout.VERTICAL);
        smallLayout.setPadding(dp(20), dp(12), dp(10), dp(14));
        addView(smallLayout, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        small = smallLayout;
        LinearLayout smallTop = new LinearLayout(context);
        smallTop.setOrientation(LinearLayout.HORIZONTAL);
        smallTop.setGravity(Gravity.CENTER_VERTICAL);
        smallLayout.addView(smallTop, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout smallTexts = new LinearLayout(context);
        smallTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams smallTextsParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        smallTextsParams.rightMargin = dp(4);
        smallTop.addView(smallTexts, smallTextsParams);
        smallTitle = scrolling(context, 20, TEXT, true);
        smallArtist = scrolling(context, 15, TEXT_DIM, false);
        smallTexts.addView(smallTitle);
        smallTexts.addView(smallArtist);
        smallTop.addView(closeButton(context), new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout smallControls = new LinearLayout(context);
        smallControls.setOrientation(LinearLayout.HORIZONTAL);
        smallControls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams smallControlsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        smallControlsParams.topMargin = dp(8);
        smallControlsParams.rightMargin = dp(10);
        smallLayout.addView(smallControls, smallControlsParams);
        smallPlay = new MorphButton(context, new Icon(Icon.PLAY, 0xFF003544));
        smallPlay.setPadding(dp(18), dp(18), dp(18), dp(18));
        smallPlay.setOnClickListener(v -> player.playPause());
        smallControls.addView(smallPlay, new LinearLayout.LayoutParams(dp(112), dp(60)));
        smallControls.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        smallPrevious = iconButton(context, new Icon(Icon.PREVIOUS, TEXT), "Previous");
        smallPrevious.setOnClickListener(v -> player.previous());
        smallControls.addView(smallPrevious, new LinearLayout.LayoutParams(dp(60), dp(60)));
        smallControls.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        smallNext = iconButton(context, new Icon(Icon.NEXT, TEXT), "Next");
        smallNext.setOnClickListener(v -> player.next());
        smallControls.addView(smallNext, new LinearLayout.LayoutParams(dp(60), dp(60)));

        // Closed: a round music button (drag to move, tap to open the card).
        bubble = new ImageView(context);
        bubbleBackground.setShape(GradientDrawable.OVAL);
        bubble.setBackground(bubbleBackground);
        bubble.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bubble.setImageDrawable(bubbleIcon);   // until the music app's icon is known
        int bubblePad = dp(16);
        bubble.setPadding(bubblePad, bubblePad, bubblePad, bubblePad);
        bubble.setContentDescription("Open the music card");
        addView(bubble, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        dragAndTap(handle, this::toggleCompact);
        dragAndTap(smallTexts, this::toggleCompact);
        dragAndTap(bubble, () -> setClosed(false));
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
        enable(smallPrevious, Player.can(s, PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        enable(smallNext, Player.can(s, PlaybackState.ACTION_SKIP_TO_NEXT));

        showAppIcon();
        showArt(m);
        updateTime();
        if (lyricsOn) showLyrics();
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
            // The round button (card closed) shows the music app's icon as it is now.
            Drawable bubbleImage = getContext().getPackageManager().getApplicationIcon(pkg);
            bubble.setImageDrawable(bubbleImage);
            bubble.setPadding(0, 0, 0, 0);
        } catch (Throwable t) {
            appIcon.setVisibility(INVISIBLE);
            bubble.setImageDrawable(bubbleIcon);
            int pad = dp(16);
            bubble.setPadding(pad, pad, pad, pad);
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
        bubbleBackground.setColor(accent);
        bubbleIcon.setColor(onAccent);
    }

    // Lyrics: the lyrics YouTube Music's Morphe "Third-party lyrics" has for the song, sent in the session's extras.
    // Nothing shows while there are none (no Morphe lyrics, turned off, looking, not found): the picture shows instead.

    private void showLyrics() {
        String state = extra(NowPlayingAccess.KEY_STATE);
        boolean synced = NowPlayingAccess.SYNCED.equals(state);
        String[] lines = synced || NowPlayingAccess.UNSYNCED.equals(state) ? stringArray(NowPlayingAccess.KEY_LINES)
                : null;
        if (lines == null || lines.length == 0) {
            lyricsId = null;
            setLyricsShown(false);
            return;
        }
        String id = extra(NowPlayingAccess.KEY_LYRICS_ID);
        if (!Objects.equals(id, lyricsId) || synced != lyricsSynced) {
            lyricsId = id;
            lyricsSynced = synced;
            buildLyrics(lines, longArray(NowPlayingAccess.KEY_TIMES), synced);
        }
        setLyricsShown(true);
        if (synced) light(intExtra(NowPlayingAccess.KEY_INDEX));
    }

    private void setLyricsShown(boolean shown) {
        lyricsScroll.setVisibility(shown ? VISIBLE : GONE);
        lyricsSpace.setVisibility(shown ? GONE : VISIBLE);
    }

    private void buildLyrics(String[] lines, long[] times, boolean synced) {
        lyricsList.removeAllViews();
        litLine = -1;
        scrolledAt = 0;
        for (int i = 0; i < lines.length; i++) {
            TextView t = new TextView(getContext());
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setLineSpacing(0, 1.1f);
            t.setText(TextUtils.isEmpty(lines[i]) ? "♪" : lines[i]);   // long lines wrap, nothing is cut off
            t.setTextColor(synced ? LYRIC_DIM : TEXT_DIM);
            t.setPadding(0, dp(5), 0, dp(5));
            final long time = times != null && i < times.length ? times[i] : -1;
            if (synced && time >= 0) {
                // Tap a line to go to it.
                t.setOnClickListener(v -> {
                    scrolledAt = 0;
                    player.seekTo(time);
                });
            }
            lyricsList.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        padLyrics();
        lyricsScroll.scrollTo(0, 0);
    }

    /** Timed lyrics get room above and below, so the first and last lines can be in the middle too. */
    private void padLyrics() {
        int pad = lyricsSynced ? lyricsScroll.getHeight() / 2 : 0;
        if (lyricsList.getPaddingTop() != pad) lyricsList.setPadding(0, pad, 0, pad);
    }

    /** Lights the line being sung and scrolls it to the middle. */
    private void light(int index) {
        if (index == litLine) return;
        if (litLine >= 0 && litLine < lyricsList.getChildCount()) {
            ((TextView) lyricsList.getChildAt(litLine)).setTextColor(LYRIC_DIM);
        }
        litLine = index;
        if (index >= 0 && index < lyricsList.getChildCount()) {
            ((TextView) lyricsList.getChildAt(index)).setTextColor(TEXT);
        }
        lyricsScroll.post(() -> follow(true));
    }

    private void follow(boolean smooth) {
        if (SystemClock.uptimeMillis() - scrolledAt < READ_MS - 50) return;   // the user is reading by hand
        if (lyricsScroll.getHeight() == 0) return;
        int y = 0;
        if (litLine >= 0 && litLine < lyricsList.getChildCount()) {
            View line = lyricsList.getChildAt(litLine);
            y = line.getTop() + line.getHeight() / 2 - lyricsScroll.getHeight() / 2;
        }
        if (smooth) lyricsScroll.smoothScrollTo(0, Math.max(0, y));
        else lyricsScroll.scrollTo(0, Math.max(0, y));
    }

    private String[] stringArray(String key) {
        try {
            return extras == null ? null : extras.getStringArray(key);
        } catch (Throwable t) {
            return null;
        }
    }

    private long[] longArray(String key) {
        try {
            return extras == null ? null : extras.getLongArray(key);
        } catch (Throwable t) {
            return null;
        }
    }

    private int intExtra(String key) {
        try {
            return extras == null ? -1 : extras.getInt(key, -1);
        } catch (Throwable t) {
            return -1;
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

    private void toggleCompact() {
        compact = !compact;
        preferences.edit().putBoolean("compact", compact).apply();
        applyCompact();
    }

    private void setClosed(boolean close) {
        closed = close;
        preferences.edit().putBoolean("closed", closed).apply();
        applyCompact();
        appear.snapTo(0.6f);   // a small pop, like the card appearing
        appear.animateTo(1f);
    }

    private void applyCompact() {
        big.setVisibility(!closed && !compact ? VISIBLE : GONE);
        small.setVisibility(!closed && compact ? VISIBLE : GONE);
        art0.setVisibility(closed ? GONE : VISIBLE);
        scrim0.setVisibility(closed ? GONE : VISIBLE);
        bubble.setVisibility(closed ? VISIBLE : GONE);
        invalidateOutline();
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null) {
            p.width = width();
            p.height = height();
            setLayoutParams(p);
        }
    }

    /** 440 dp, big or small, at most 60% of Maps' screen. Closed: a 64 dp circle. */
    int width() {
        if (closed) return dp(64);
        int want = dp(440);
        View parent = (View) getParent();
        if (parent != null && parent.getWidth() > 0) want = Math.min(want, (int) (parent.getWidth() * 0.6f));
        return want;
    }

    /** Big: 440 dp tall with lyrics (380 without), at most 85% of Maps' screen. Small: as tall as its row. */
    int height() {
        if (closed) return dp(64);
        if (compact) return ViewGroup.LayoutParams.WRAP_CONTENT;
        int want = dp(lyricsOn ? 440 : 380);
        View parent = (View) getParent();
        if (parent != null && parent.getHeight() > 0) want = Math.min(want, (int) (parent.getHeight() * 0.85f));
        return want;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void dragAndTap(View handle, Runnable onTap) {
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
                        onTap.run();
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

    /** Small: as tall as its row (the picture behind it must not make the card grow to its own height). */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (compact && !closed && MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) {
            small.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            heightSpec = MeasureSpec.makeMeasureSpec(small.getMeasuredHeight(), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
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
        main.removeCallbacks(backToLine);
        for (Spring spring : new Spring[]{colorSpring, artAlpha, appear}) spring.stop();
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

    /** A line that scrolls sideways when it is too long (song titles and artists), instead of ending in "…". */
    private TextView scrolling(Context context, int sp, int color, boolean bold) {
        TextView t = text(context, sp, color, bold);
        t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        t.setMarqueeRepeatLimit(-1);
        t.setHorizontalFadingEdgeEnabled(true);
        t.setFadingEdgeLength(dp(16));
        t.setSelected(true);   // marquee runs while selected
        return t;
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

    private ImageView closeButton(Context context) {
        ImageView b = iconButton(context, new Icon(Icon.CLOSE, TEXT), "Close the music card");
        b.setPadding(dp(14), dp(14), dp(14), dp(14));
        b.setOnClickListener(v -> setClosed(true));
        return b;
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
