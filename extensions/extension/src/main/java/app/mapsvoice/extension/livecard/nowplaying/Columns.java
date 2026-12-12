package app.mapsvoice.extension.livecard.nowplaying;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A row of three buttons on the columns of Google's own media card in Maps: the first centred where the play button
 * is (its left edge on the row's left edge), the second in the middle, the third as far from the right edge as the
 * first is from the left. The play / previous / next row and the like / shuffle / repeat row above it use the same
 * columns, so their buttons line up.
 */
final class Columns extends ViewGroup {
    /** The play button's width: the first column's centre is half of it in from the left. */
    private final int anchorWidth;

    Columns(Context context, int anchorWidth) {
        super(context);
        this.anchorWidth = anchorWidth;
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            LayoutParams lp = c.getLayoutParams();
            c.measure(MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY));
            h = Math.max(h, c.getMeasuredHeight());
        }
        int hMode = MeasureSpec.getMode(heightSpec);
        if (hMode == MeasureSpec.EXACTLY) h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t;
        int first = anchorWidth / 2;
        int[] centres = {first, w / 2, w - first};
        for (int i = 0; i < getChildCount() && i < 3; i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
            int left = centres[i] - cw / 2, top = (h - ch) / 2;
            c.layout(left, top, left + cw, top + ch);
        }
    }

    /** Adds [v] as the next column, [w] x [h] px. */
    void addColumn(View v, int w, int h) {
        addView(v, new LayoutParams(w, h));
    }
}
