package app.mapsvoice.extension.nowplaying;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

/**
 * Material 3 Expressive play/pause button: its shape morphs with a springy overshoot. Playing (pause icon): a
 * rounded square; paused (play icon): a full pill; pressed: squeezed to tighter corners.
 */
final class MorphButton extends ImageView {
    private final GradientDrawable shape = new GradientDrawable();
    private final RippleDrawable ripple;
    private final Icon icon;
    private boolean round = true;
    private float radius = -1;
    private ValueAnimator animator;

    MorphButton(Context context, Icon icon) {
        super(context);
        this.icon = icon;
        shape.setColor(0xFF9CE3F5);
        ripple = new RippleDrawable(ColorStateList.valueOf(0x33000000), shape, null);
        setBackground(ripple);
        setImageDrawable(icon);
        setScaleType(ScaleType.CENTER_INSIDE);
        setClickable(true);
        setFocusable(true);
    }

    void setColors(int container, int content) {
        shape.setColor(container);
        icon.setColor(content);
    }

    /** Playing: pause icon on a rounded square. Paused: play icon on a pill. */
    void setPlaying(boolean playing) {
        icon.setKind(playing ? Icon.PAUSE : Icon.PLAY);
        setContentDescription(playing ? "Pause" : "Play");
        if (round == !playing && radius >= 0) return;
        round = !playing;
        morph();
    }

    @Override
    public void setPressed(boolean pressed) {
        boolean changed = pressed != isPressed();
        super.setPressed(pressed);
        if (changed) morph();
    }

    private float target() {
        if (isPressed()) return dp(12);
        return round ? getHeight() / 2f : dp(22);
    }

    private void morph() {
        float to = target();
        if (getHeight() == 0 || radius < 0) {
            radius = to;
            shape.setCornerRadius(Math.max(0, to));
            return;
        }
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(radius, to);
        animator.setDuration(isPressed() ? 120 : 420);
        animator.setInterpolator(new OvershootInterpolator(1.6f));
        animator.addUpdateListener(a -> {
            radius = Math.max(0, (float) a.getAnimatedValue());
            shape.setCornerRadius(radius);
        });
        animator.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        radius = target();
        shape.setCornerRadius(radius);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
