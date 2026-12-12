package app.mapsvoice.extension.livecard.nowplaying;

import app.mapsvoice.extension.livecard.Spring;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.widget.ImageView;

/**
 * A Material 3 Expressive toggle button for like, shuffle and repeat: a line icon. On, a circle in the play button's
 * colour springs in behind it (a little past its size, then back) and the icon takes the colour on it; off, the circle
 * shrinks away. Pressed, the button squeezes a little (fast spring); tapped, the icon pops (a quick grow and settle).
 * A button the music app doesn't offer is dimmed and does nothing.
 */
final class ActionButton extends ImageView {
    private final Icon icon;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int offColor, onColor = 0xFF9CE3F5, onContent = 0xFF003544;
    private boolean on, available = true;
    /** 0 = off, 1 = on: the circle's size and the icon's colour. */
    private float onV;
    private final Spring onSpring = new Spring(Spring.SPATIAL_DEFAULT, 0.002f, v -> {
        onV = v;
        tint();
        invalidate();
    });
    private final Spring press = new Spring(Spring.SPATIAL_FAST, 0.001f, s -> {
        setScaleX(s);
        setScaleY(s);
    });
    /** The icon's pop when tapped (1 = at rest). */
    private final Spring pop = new Spring(Spring.SPATIAL_FAST, 0.001f, s -> invalidate());

    ActionButton(Context context, Icon icon, int offColor, String description) {
        super(context);
        this.icon = icon;
        this.offColor = offColor;
        setImageDrawable(icon);
        setScaleType(ScaleType.FIT_CENTER);
        setContentDescription(description);
        setClickable(true);
        setFocusable(true);
        press.snapTo(1f);
        pop.snapTo(1f);
        onSpring.snapTo(0f);
        tint();
    }

    /** Off: the card's text colour. On: the play button's colours (its container, and the colour on it). */
    void setColors(int offColor, int onColor, int onContent) {
        this.offColor = offColor;
        this.onColor = onColor;
        this.onContent = onContent;
        tint();
        invalidate();
    }

    /** On or off, springing there (or at once). */
    void setOn(boolean on, boolean animate) {
        if (this.on == on && (animate || onSpring.value() == (on ? 1f : 0f))) return;
        this.on = on;
        if (animate && isAttachedToWindow()) onSpring.animateTo(on ? 1f : 0f);
        else onSpring.snapTo(on ? 1f : 0f);
    }

    boolean isOn() {
        return on;
    }

    void setKind(int kind) {
        icon.setKind(kind);
    }

    /** Whether the music app offers this action now (dimmed and not tappable when it doesn't). */
    void setAvailable(boolean available) {
        this.available = available;
        setEnabled(available);
        setAlpha(available ? 1f : 0.38f);
    }

    boolean isAvailable() {
        return available;
    }

    /** The tap's pop: the icon grows a little and springs back. */
    void popIcon() {
        pop.snapTo(1.18f);
        pop.animateTo(1f);
    }

    @Override
    public void setPressed(boolean pressed) {
        boolean changed = pressed != isPressed();
        super.setPressed(pressed);
        if (changed && press != null) press.animateTo(pressed ? 0.88f : 1f, Spring.SPATIAL_FAST);
    }

    private void tint() {
        float f = Math.max(0f, Math.min(1f, onV));
        icon.setColor(mix(offColor, onContent, f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = Math.min(getWidth(), getHeight()) / 2f;
        if (onV > 0.001f) {   // the circle behind the icon (it may pass its size a little as it springs in)
            fill.setColor(onColor);
            fill.setAlpha(Math.round(255 * Math.min(1f, onV) * (Color.alpha(onColor) / 255f)));
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r * Math.max(0f, onV), fill);
        }
        float p = pop.value();
        if (p != 1f) {
            int saved = canvas.save();
            canvas.scale(p, p, getWidth() / 2f, getHeight() / 2f);
            super.onDraw(canvas);
            canvas.restoreToCount(saved);
        } else {
            super.onDraw(canvas);
        }
    }

    private static int mix(int a, int b, float f) {
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * f) << 24) | (Math.round(ar + (br - ar) * f) << 16)
                | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
    }

}
