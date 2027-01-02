package app.mapsvoice.extension.settings;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Every question and message of the patches, as Material 3 1.5.0's dialog (owner, 2027-01-02: the "Restart Maps?" one was still
 * Android's old one). Used like Android's AlertDialog.Builder; text and buttons are larger, for the car.
 */
public final class M3Dialog {
    private static final int WIDTH_DP = 560, WIDE_DP = 960, BUTTON_DP = 56;

    private final Activity host;
    private final M3 m3;
    private final Dialog dialog;
    private CharSequence title, message;
    private View view;
    private boolean wide;
    private final TextView[] buttons = new TextView[3];

    public M3Dialog(Activity host) {
        this.host = host;
        m3 = new M3(host);
        dialog = new Dialog(host, SettingsPage.dialogTheme(host));
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
    }

    public M3Dialog setTitle(CharSequence text) {
        title = text;
        return this;
    }

    public M3Dialog setMessage(CharSequence text) {
        message = text;
        return this;
    }

    /** Its own content, which scrolls by itself, in a wider dialog. */
    public M3Dialog setView(View content) {
        view = content;
        wide = true;
        return this;
    }

    public M3Dialog setPositiveButton(CharSequence text, DialogInterface.OnClickListener action) {
        return button(2, text, DialogInterface.BUTTON_POSITIVE, action);
    }

    public M3Dialog setNegativeButton(CharSequence text, DialogInterface.OnClickListener action) {
        return button(1, text, DialogInterface.BUTTON_NEGATIVE, action);
    }

    public M3Dialog setNegativeButton(int text, DialogInterface.OnClickListener action) {
        return setNegativeButton(host.getText(text), action);
    }

    public M3Dialog setNeutralButton(CharSequence text, DialogInterface.OnClickListener action) {
        return button(0, text, DialogInterface.BUTTON_NEUTRAL, action);
    }

    public M3Dialog setOnCancelListener(DialogInterface.OnCancelListener listener) {
        dialog.setOnCancelListener(listener);
        return this;
    }

    public M3Dialog setOnDismissListener(DialogInterface.OnDismissListener listener) {
        dialog.setOnDismissListener(listener);
        return this;
    }

    private M3Dialog button(int place, CharSequence text, int which, DialogInterface.OnClickListener action) {
        TextView b = new TextView(host);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(m3.primary);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(m3.dp(20), 0, m3.dp(20), 0);
        b.setMinimumWidth(m3.dp(72));
        b.setBackground(m3.pressed(m3.shape(Color.TRANSPARENT, BUTTON_DP / 2f), m3.primary));
        b.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                info.setClassName("android.widget.Button");
            }
        });
        b.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.onClick(dialog, which);
        });
        buttons[place] = b;
        return this;
    }

    public Dialog show() {
        Rect frame = new Rect();
        host.getWindow().getDecorView().getWindowVisibleDisplayFrame(frame);
        android.util.DisplayMetrics metrics = host.getResources().getDisplayMetrics();
        final int tallest = Math.round((frame.height() > 0 ? frame.height() : metrics.heightPixels) * 0.9f);
        int room = frame.width() > 0 ? frame.width() : metrics.widthPixels;
        int width = Math.min(Math.round(room * 0.9f), m3.dp(wide ? WIDE_DP : WIDTH_DP));

        LinearLayout root = new LinearLayout(host) {
            @Override
            protected void onMeasure(int w, int h) {
                int max = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? tallest : Math.min(MeasureSpec.getSize(h), tallest);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(m3.shape(m3.dialog, 28));
        root.setClipToOutline(true);
        int side = m3.dp(24);
        root.setPadding(0, side, 0, m3.dp(16));
        root.setMinimumWidth(width);

        if (title != null) {
            TextView t = new TextView(host);
            t.setText(title);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            t.setTextColor(m3.text);
            t.setPadding(side, 0, side, m3.dp(16));
            if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
            root.addView(t);
            dialog.setTitle(title);
        }
        // The text scrolls when it is long; title and buttons stay.
        View middle = view;
        if (middle == null && message != null) {
            TextView t = new TextView(host);
            t.setText(message);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            t.setLineSpacing(0, 1.15f);
            t.setTextColor(m3.textVariant);
            t.setPadding(side, 0, side, 0);
            ScrollView scroll = new ScrollView(host);
            scroll.addView(t);
            middle = scroll;
        }
        if (middle != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (view != null) p.leftMargin = p.rightMargin = side;
            root.addView(middle, p);
        }
        View row = buttonRow(width - m3.dp(32));
        if (row != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = p.rightMargin = m3.dp(16);
            p.topMargin = m3.dp(16);
            root.addView(row, p);
        }

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
        return dialog;
    }

    /** At the end, side by side; one under the other, the main one on top, when they don't fit. */
    private View buttonRow(int room) {
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), needed = 0, count = 0;
        for (TextView b : buttons) {
            if (b == null) continue;
            b.measure(any, any);
            needed += b.getMeasuredWidth() + m3.dp(8);
            count++;
        }
        if (count == 0) return null;
        boolean stacked = needed > room;
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        for (int i = 0; i < buttons.length; i++) {
            TextView b = buttons[stacked ? buttons.length - 1 - i : i];
            if (b == null) continue;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, m3.dp(BUTTON_DP));
            if (!stacked) p.setMarginStart(m3.dp(8));
            row.addView(b, p);
            if (i == 0 && !stacked && count > 1) row.addView(new View(host), new LinearLayout.LayoutParams(0, 1, 1f));   // the extra one at the start
        }
        return row;
    }
}
