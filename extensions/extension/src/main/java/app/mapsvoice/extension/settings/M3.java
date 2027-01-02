package app.mapsvoice.extension.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/**
 * Google's Material 3 colours, dark or light as the system is, and the shapes the settings and dialogs share. Drawn with Android's
 * own views after Material 3 1.5.0's values: Compose can't be merged into Maps (only the cards bring their own).
 */
final class M3 {
    final boolean dark;
    /** A page behind its rows; a row; a dialog; what isn't chosen on a row. */
    final int page, row, dialog, raised;
    final int text, textVariant, primary, onPrimary, outline, chosen, onChosen;
    private final float density;

    M3(Context c) {
        dark = SettingsPage.systemDark(c);
        density = c.getResources().getDisplayMetrics().density;
        page = dark ? 0xFF1B1B1B : 0xFFF0F4F9;
        row = dark ? 0xFF282A2C : 0xFFFFFFFF;
        dialog = dark ? 0xFF282A2C : 0xFFE9EEF6;
        raised = dark ? 0xFF37393B : 0xFFDDE3EA;
        text = dark ? 0xFFE3E3E3 : 0xFF1F1F1F;
        textVariant = dark ? 0xFFC4C7C5 : 0xFF444746;
        primary = dark ? 0xFFA8C7FA : 0xFF0B57D0;
        onPrimary = dark ? 0xFF062E6F : 0xFFFFFFFF;
        outline = dark ? 0xFF8E918F : 0xFF747775;
        chosen = dark ? 0xFF004A77 : 0xFFC2E7FF;
        onChosen = dark ? 0xFFC2E7FF : 0xFF001D35;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    /** A filled shape with these corners (top left, top right, bottom right, bottom left; in dp). */
    GradientDrawable shape(int color, float tl, float tr, float br, float bl) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        float a = dp(tl), b = dp(tr), c = dp(br), d = dp(bl);
        shape.setCornerRadii(new float[]{a, a, b, b, c, c, d, d});
        return shape;
    }

    GradientDrawable shape(int color, float corner) {
        return shape(color, corner, corner, corner, corner);
    }

    /** The shape with a ripple in [on] when pressed; a see-through [shape] only gives the ripple its corners. */
    RippleDrawable pressed(GradientDrawable shape, int on) {
        GradientDrawable mask = shape(0xFFFFFFFF, 0);
        float[] corners = shape.getCornerRadii();
        if (corners != null) mask.setCornerRadii(corners);
        return new RippleDrawable(ColorStateList.valueOf(on & 0x00FFFFFF | 0x29000000), shape, mask);
    }
}
