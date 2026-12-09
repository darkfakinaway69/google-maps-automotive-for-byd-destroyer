package app.mapsvoice.extension.nowplaying;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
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
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/**
 * The card Maps shows on top of the map: the song's picture, title and artist, previous / play-pause / next, a seek
 * bar, and a small lyrics bar with the line being sung.
 * <p>
 * Drag it by its picture or title to move it (the place is kept). Tap the picture or title to make it small (picture,
 * title and play/pause only) or big again. It hides itself while nothing is playing or paused.
 */
@SuppressLint("ViewConstructor")
final class NowPlayingCard extends LinearLayout implements Player.Listener {
    static final String TAG_VIEW = "app.mapsvoice.nowplaying.card";
    private static final String PREFERENCES = "maps_now_playing";
    private static final int TEXT = Color.WHITE;
    private static final int TEXT_DIM = 0xB3FFFFFF;
    private static final int ACCENT = 0xFF8AB4F8;
    private static final long TICK_MS = 250;

    private final Player player;
    private final boolean lyricsOn;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences preferences;

    private final ImageView art;
    private final TextView title, artist, elapsed, total, lyricsLine;
    private final ImageView miniPlay, previous, play, next;
    private final Icon miniPlayIcon, playIcon, noteIcon;
    private final SeekBar seek;
    private final View seekRow, controlsRow;

    private MediaMetadata metadata;
    private PlaybackState state;
    private long duration;
    private boolean seeking;
    private boolean compact;
    private String artKey;
    private Bundle extras;
    private String shownLine;

    /** Where the card is, 0..1 across the room left beside it (-1 = not placed yet: the option's corner). */
    private float fx = -1, fy = -1;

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
        setOrientation(VERTICAL);
        int pad = dp(14);
        setPadding(pad, pad, pad, pad);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xF0202124);
        background.setCornerRadius(dp(22));
        setBackground(background);
        setElevation(dp(10));
        setClickable(true);   // touches on the card don't reach the map
        setVisibility(GONE);

        // Picture, title and artist (drag here to move, tap to make small / big), and play/pause while small.
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        art = new ImageView(context);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
            }
        });
        GradientDrawable artBackground = new GradientDrawable();
        artBackground.setColor(0x33FFFFFF);
        artBackground.setCornerRadius(dp(10));
        art.setBackground(artBackground);
        noteIcon = new Icon(Icon.NOTE, TEXT_DIM);
        int artPad = dp(10);
        art.setPadding(artPad, artPad, artPad, artPad);
        art.setImageDrawable(noteIcon);
        header.addView(art, new LayoutParams(dp(56), dp(56)));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        LayoutParams textsParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        textsParams.leftMargin = dp(12);
        textsParams.rightMargin = dp(4);
        header.addView(texts, textsParams);
        title = text(context, 17, TEXT, true);
        artist = text(context, 14, TEXT_DIM, false);
        texts.addView(title);
        texts.addView(artist);

        miniPlayIcon = new Icon(Icon.PLAY, TEXT);
        miniPlay = button(context, miniPlayIcon, "Play or pause", dp(48), dp(12));
        miniPlay.setOnClickListener(v -> player.playPause());
        header.addView(miniPlay, new LayoutParams(dp(48), dp(48)));

        // Seek bar.
        LinearLayout seekLayout = new LinearLayout(context);
        seekLayout.setOrientation(HORIZONTAL);
        seekLayout.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams seekParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        seekParams.topMargin = dp(8);
        addView(seekLayout, seekParams);
        seekRow = seekLayout;
        elapsed = text(context, 12, TEXT_DIM, false);
        total = text(context, 12, TEXT_DIM, false);
        elapsed.setMinWidth(dp(40));
        total.setMinWidth(dp(40));
        total.setGravity(Gravity.END);
        seek = new SeekBar(context);
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        seek.setThumbTintList(ColorStateList.valueOf(TEXT));
        seek.setPadding(dp(12), dp(10), dp(12), dp(10));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) elapsed.setText(time(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                seeking = false;
                player.seekTo(bar.getProgress());
            }
        });
        seekLayout.addView(elapsed);
        seekLayout.addView(seek, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        seekLayout.addView(total);

        // Previous, play/pause, next.
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        addView(controls, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        controlsRow = controls;
        previous = button(context, new Icon(Icon.PREVIOUS, TEXT), "Previous", dp(56), dp(14));
        playIcon = new Icon(Icon.PLAY, 0xFF202124);
        play = button(context, playIcon, "Play or pause", dp(60), dp(14));
        GradientDrawable playBackground = new GradientDrawable();
        playBackground.setShape(GradientDrawable.OVAL);
        playBackground.setColor(TEXT);
        play.setBackground(playBackground);
        next = button(context, new Icon(Icon.NEXT, TEXT), "Next", dp(56), dp(14));
        previous.setOnClickListener(v -> player.previous());
        play.setOnClickListener(v -> player.playPause());
        next.setOnClickListener(v -> player.next());
        LayoutParams side = new LayoutParams(dp(56), dp(56));
        LayoutParams middle = new LayoutParams(dp(60), dp(60));
        middle.leftMargin = dp(24);
        middle.rightMargin = dp(24);
        controls.addView(previous, side);
        controls.addView(play, middle);
        controls.addView(next, new LayoutParams(dp(56), dp(56)));

        // Lyrics bar.
        lyricsLine = text(context, 15, TEXT, false);
        lyricsLine.setGravity(Gravity.CENTER);
        lyricsLine.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable lyricsBackground = new GradientDrawable();
        lyricsBackground.setColor(0x26FFFFFF);
        lyricsBackground.setCornerRadius(dp(12));
        lyricsLine.setBackground(lyricsBackground);
        LayoutParams lyricsParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lyricsParams.topMargin = dp(10);
        addView(lyricsLine, lyricsParams);

        dragAndTap(header);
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
        setVisibility(show ? VISIBLE : GONE);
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
        title.setText(songTitle);
        artist.setText(songArtist == null ? "" : songArtist);
        artist.setVisibility(TextUtils.isEmpty(songArtist) ? GONE : VISIBLE);
        duration = Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
        seek.setMax((int) Math.min(Integer.MAX_VALUE, duration));
        seek.setEnabled(duration > 0 && Player.can(s, PlaybackState.ACTION_SEEK_TO));
        total.setText(duration > 0 ? time(duration) : "");

        boolean playing = Player.isPlaying(s);
        playIcon.setKind(playing ? Icon.PAUSE : Icon.PLAY);
        miniPlayIcon.setKind(playing ? Icon.PAUSE : Icon.PLAY);
        enable(previous, Player.can(s, PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        enable(next, Player.can(s, PlaybackState.ACTION_SKIP_TO_NEXT));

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
        if (!seeking) {
            seek.setProgress((int) Math.min(Integer.MAX_VALUE, pos));
            elapsed.setText(time(pos));
        }
    }

    // Picture.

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
        setArt(null);
        if (uri == null) return;
        final Context app = getContext().getApplicationContext();
        NowPlaying.background(() -> {
            Bitmap loaded = Art.load(app, uri);
            main.post(() -> {
                if (loaded != null && uri.equals(artKey)) setArt(loaded);
            });
        });
    }

    private void setArt(Bitmap bitmap) {
        if (bitmap == null) {
            int p = dp(10);
            art.setPadding(p, p, p, p);
            art.setImageDrawable(noteIcon);
        } else {
            art.setPadding(0, 0, 0, 0);
            art.setImageBitmap(bitmap);
        }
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
            lyricsLine.setAlpha(0.2f);
            lyricsLine.animate().alpha(1f).setDuration(220).start();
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
        int v = compact ? GONE : VISIBLE;
        seekRow.setVisibility(v);
        controlsRow.setVisibility(v);
        lyricsLine.setVisibility(compact || !lyricsOn ? GONE : VISIBLE);
        miniPlay.setVisibility(compact ? VISIBLE : GONE);
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null) {
            p.width = width();
            setLayoutParams(p);
        }
    }

    /** The card's width: 380 dp big, 300 dp small, at most 60% of Maps' screen. */
    int width() {
        int want = dp(compact ? 300 : 380);
        View parent = (View) getParent();
        if (parent != null && parent.getWidth() > 0) want = Math.min(want, (int) (parent.getWidth() * 0.6f));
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
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null && p.width != width()) {
            p.width = width();
            setLayoutParams(p);
        }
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
        super.onDetachedFromWindow();
    }

    /** The card sits at the top left of Maps' screen and is moved to its place with translation. */
    static FrameLayout.LayoutParams layoutParams(NowPlayingCard card) {
        return new FrameLayout.LayoutParams(card.width(), FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT);
    }

    // Helpers.

    private static String first(MediaMetadata m, String... keys) {
        for (String k : keys) {
            String v = m.getString(k);
            if (!TextUtils.isEmpty(v)) return v;
        }
        return null;
    }

    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.35f);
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
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private ImageView button(Context context, Icon icon, String description, int size, int padding) {
        ImageView b = new ImageView(context);
        b.setImageDrawable(icon);
        b.setPadding(padding, padding, padding, padding);
        b.setContentDescription(description);
        b.setClickable(true);
        b.setFocusable(true);
        TypedValue ripple = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            b.setBackgroundResource(ripple.resourceId);
        }
        b.setMinimumWidth(size);
        b.setMinimumHeight(size);
        return b;
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }
}
