package app.mapsvoice.extension.spotify.layout;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import app.mapsvoice.extension.spotify.settings.SpotifyBydSettings;

/**
 * "Player location" (Spotify): on Spotify's large-screen layout (large_main.xml) the player and its side panel are on
 * the right; on the left (the default, chosen in Spotify BYD Settings) they move to the left, for left-hand-drive cars.
 * Ported from BYD Multi Patcher's LhsLayoutHook (MIT, see NOTICE).
 * <p>
 * The patch replaces the FrameLayout display_cutout_placeholder_start of large_main.xml with this class. Once attached,
 * before every frame, it mirrors its parent (Spotify's main layout) left to right and mirrors each child of the main
 * layout back around its own centre: every panel moves to the other side while its content still reads left to right.
 * Spotify's own layout and animations stay as they are. On the right, nothing is mirrored (Spotify's own layout).
 */
public final class PlayerLocation extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    private ViewGroup mainLayout;

    public PlayerLocation(Context context) {
        super(context);
    }

    public PlayerLocation(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public PlayerLocation(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public PlayerLocation(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    /** Turned on by the patch (Spotify BYD Settings lists it). */
    public static boolean patched() {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewParent parent = getParent();
        if (!(parent instanceof ViewGroup)) return;
        mainLayout = (ViewGroup) parent;
        getViewTreeObserver().addOnPreDrawListener(this);
        apply(mainLayout, SpotifyBydSettings.playerLeft(getContext()));
    }

    @Override
    protected void onDetachedFromWindow() {
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        mainLayout = null;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        ViewGroup root = mainLayout;
        if (root != null) apply(root, SpotifyBydSettings.playerLeft(getContext()));
        return true;
    }

    /** Mirrored (player on the left) or Spotify's own layout (on the right). */
    private static void apply(ViewGroup root, boolean left) {
        int width = root.getWidth();
        if (width <= 0) return;
        float scale = left ? -1f : 1f;
        root.setPivotX(width * 0.5f);
        if (root.getScaleX() != scale) root.setScaleX(scale);
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            child.setPivotX(child.getWidth() * 0.5f);
            if (child.getScaleX() != scale) child.setScaleX(scale);
        }
    }
}
