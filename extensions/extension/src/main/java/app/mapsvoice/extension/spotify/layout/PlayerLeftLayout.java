package app.mapsvoice.extension.spotify.layout;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/**
 * "Player on the left": on Spotify's large-screen layout (large_main.xml) the player and its side panel are on the
 * right; this puts them on the left, for left-hand-drive cars. Ported from BYD Multi Patcher's LhsLayoutHook (MIT, see
 * NOTICE).
 * <p>
 * The patch replaces the FrameLayout display_cutout_placeholder_start of large_main.xml with this class. Once attached,
 * it mirrors its parent (Spotify's main layout) left to right, and mirrors each child of the main layout back around
 * its own centre, so every panel moves to the other side while its content still reads left to right. Spotify's own
 * layout and animations stay as they are; this runs before every frame, so there is no flash on the right side.
 */
public final class PlayerLeftLayout extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    private ViewGroup mirroredRoot;
    private boolean active;

    public PlayerLeftLayout(Context context) {
        super(context);
    }

    public PlayerLeftLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public PlayerLeftLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public PlayerLeftLayout(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewParent parent = getParent();
        if (!(parent instanceof ViewGroup)) return;
        mirroredRoot = (ViewGroup) parent;
        active = true;
        getViewTreeObserver().addOnPreDrawListener(this);
        mirror(mirroredRoot);
    }

    @Override
    protected void onDetachedFromWindow() {
        active = false;
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        mirroredRoot = null;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        if (active && mirroredRoot != null) mirror(mirroredRoot);
        return true;
    }

    private static void mirror(ViewGroup root) {
        int width = root.getWidth();
        if (width <= 0) return;
        root.setPivotX(width * 0.5f);
        if (root.getScaleX() != -1f) root.setScaleX(-1f);
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            child.setPivotX(child.getWidth() * 0.5f);
            if (child.getScaleX() != -1f) child.setScaleX(-1f);
        }
    }
}
