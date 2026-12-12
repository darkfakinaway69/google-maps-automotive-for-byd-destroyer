package app.mapsvoice.extension.livecard;

import android.annotation.SuppressLint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

/**
 * Motion for a Live card's previous / next button (Material 3 Expressive). At rest it is just its icon. Pressed, a
 * shape fades in behind the icon (the pressed state), morphing from a circle to a rounded square, and the button
 * shrinks a little (fast spatial spring); let go, the shape fades out and the button springs back with a small
 * bounce. Tapped, the icon (only the icon) nudges the way it skips, left for previous, right for next, and springs
 * back.
 */
public final class SkipMotion {
    /** The shape's colour at rest (none: just the icon) and pressed (white at 24 %, on the card's dark scrim). */
    private static final int REST_COLOR = 0x00FFFFFF, PRESSED_COLOR = 0x3DFFFFFF;
    /** How small a pressed button gets, and its corners then. */
    private static final float PRESSED_SCALE = 0.9f, PRESSED_CORNER_DP = 14f;
    /** The shape sits this far inside the touch area (48 dp around the 28 dp icon in a 64 dp button). */
    private static final float SHAPE_INSET_DP = 8f;
    /** How far the icon nudges on a tap, and for how long it heads there before springing back. */
    private static final float NUDGE_DP = 8f;
    private static final long NUDGE_MS = 100;

    private final View view;
    private final float nudge, pressedCorner;
    private final int inset;
    private final GradientDrawable shape = new GradientDrawable();
    private final Spring scale, corner, tone, shift;
    private final Runnable back;
    private boolean pressed;

    private SkipMotion(View view, int direction, Spring.Update iconShift) {
        this.view = view;
        float dp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, view.getResources().getDisplayMetrics());
        nudge = direction * NUDGE_DP * dp;
        pressedCorner = PRESSED_CORNER_DP * dp;
        inset = Math.round(SHAPE_INSET_DP * dp);
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(REST_COLOR);
        // No ripple: the pressed shape is the feedback.
        view.setBackground(new InsetDrawable(shape, inset));
        scale = new Spring(Spring.SPATIAL_FAST, 0.002f, s -> {
            view.setScaleX(s);
            view.setScaleY(s);
        });
        scale.snapTo(1f);
        corner = new Spring(Spring.SPATIAL_DEFAULT, 0.5f, r -> shape.setCornerRadius(Math.max(0f, r)));
        tone = new Spring(Spring.EFFECTS_FAST, 0.004f, t -> shape.setColor(mix(REST_COLOR, PRESSED_COLOR, t)));
        tone.snapTo(0f);
        shift = new Spring(Spring.SPATIAL_FAST, 0.3f, iconShift);
        shift.snapTo(0f);
        back = () -> shift.animateTo(0f, Spring.SPATIAL_DEFAULT);
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot && !pressed) corner.snapTo(round());
        });
    }

    /**
     * Adds the motion to [view]: [direction] -1 for previous, 1 for next; [iconShift] moves its icon sideways
     * (in pixels) for the nudge. Its click listener is kept: call {@link #skipped} from it.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static SkipMotion attach(View view, int direction, Spring.Update iconShift) {
        SkipMotion motion = new SkipMotion(view, direction, iconShift);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (v.isEnabled()) motion.press(true);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    motion.press(false);
                    break;
                default:
                    break;
            }
            return false;   // the button still handles the touch (ripple, click)
        });
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                motion.stop();
            }
        });
        return motion;
    }

    /** The button was tapped: the icon nudges the way it skips, then springs back. */
    public void skipped() {
        view.removeCallbacks(back);
        shift.animateTo(nudge, Spring.SPATIAL_FAST);
        view.postDelayed(back, NUDGE_MS);
    }

    private void press(boolean down) {
        if (pressed == down) return;
        pressed = down;
        scale.animateTo(down ? PRESSED_SCALE : 1f, Spring.SPATIAL_FAST);
        corner.animateTo(down ? pressedCorner : round(), down ? Spring.SPATIAL_FAST : Spring.SPATIAL_DEFAULT);
        tone.animateTo(down ? 1f : 0f, Spring.EFFECTS_FAST);
    }

    private float round() {
        return Math.max(0f, Math.min(view.getWidth(), view.getHeight()) / 2f - inset);
    }

    private void stop() {
        view.removeCallbacks(back);
        pressed = false;
        scale.snapTo(1f);
        tone.snapTo(0f);
        shift.snapTo(0f);
        corner.snapTo(round());
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int alpha = Math.round((a >>> 24) + ((b >>> 24) - (a >>> 24)) * t);
        int red = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int green = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int blue = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
}
