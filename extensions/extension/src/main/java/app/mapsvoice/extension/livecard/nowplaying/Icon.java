package app.mapsvoice.extension.livecard.nowplaying;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * The card's control icons, drawn as shapes (the extension has no image resources).
 * <p>
 * Play, pause, previous and next are copied from Google's own media card in Maps (2026): filled, with softly rounded
 * corners; the skip icons are a pill-shaped bar and a rounded triangle, mirror images of each other. They are drawn on
 * a 48-unit grid around the icon's centre (the screenshot's pixels). Like, shuffle and repeat are the same card's line
 * icons: round-capped strokes on a 24-unit grid, 2 units wide.
 */
final class Icon extends Drawable {
    static final int PLAY = 0, PAUSE = 1, PREVIOUS = 2, NEXT = 3, NOTE = 4, CLOSE = 5, LYRICS = 6;
    /** The layout button (one glyph for every layout: three rounded tiles, like Material's layout symbol). */
    static final int LAYOUT_BACKDROP = 7, LAYOUT_COVER = 8;
    /** The buttons above the progress line: like (outline / filled when liked), shuffle, repeat (all / one). */
    static final int LIKE = 9, LIKED = 10, SHUFFLE = 11, REPEAT = 12, REPEAT_ONE = 13;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Rounded triangles (play, previous, next): the corners are rounded as they are drawn. */
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Line icons: round caps and joins. */
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), bar = new Path(), tri = new Path(), strokes = new Path();
    private final Matrix turn = new Matrix();
    private int kind;
    /** How far the icon is drawn to the side of its place (a skip button's nudge), in pixels. */
    private float shift;
    private float cornerFor = -1;

    Icon(int kind, int color) {
        this.kind = kind;
        paint.setStyle(Paint.Style.FILL);
        soft.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setColor(color);
    }

    void setColor(int color) {
        paint.setColor(color);
        soft.setColor(color);
        line.setColor(color);
        invalidateSelf();
    }

    void setShift(float shift) {
        if (this.shift == shift) return;
        this.shift = shift;
        invalidateSelf();
    }

    void setKind(int kind) {
        if (this.kind == kind) return;
        this.kind = kind;
        invalidateSelf();
    }

    int kind() {
        return kind;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height());
        if (s <= 0) return;
        float x = b.centerX() - s / 2f, y = b.centerY() - s / 2f;
        float cx = b.centerX(), cy = b.centerY();
        float g = s / 48f;   // one unit of the 48-unit grid
        float u = s / 24f;   // one unit of the 24-unit grid
        if (cornerFor != s) {
            cornerFor = s;
            soft.setPathEffect(new CornerPathEffect(4f * g));
        }
        path.reset();
        tri.reset();
        strokes.reset();
        path.setFillType(Path.FillType.WINDING);
        boolean filledLine = false;
        switch (kind) {
            case PLAY:   // the triangle's centre of weight in the middle: its flat side 10 left, its tip 18.7 right
                tri.moveTo(cx - 10f * g, cy - 17.9f * g);
                tri.lineTo(cx + 18.7f * g, cy);
                tri.lineTo(cx - 10f * g, cy + 17.9f * g);
                tri.close();
                break;
            case PAUSE:   // two pills, as tall as the play triangle looks
                path.addRoundRect(cx - 13f * g, cy - 15f * g, cx - 4f * g, cy + 15f * g, 3f * g, 3f * g,
                        Path.Direction.CW);
                path.addRoundRect(cx + 4f * g, cy - 15f * g, cx + 13f * g, cy + 15f * g, 3f * g, 3f * g,
                        Path.Direction.CW);
                break;
            case PREVIOUS:   // a pill bar on the left, the triangle pointing left at it
                path.addRoundRect(cx - 18.5f * g, cy - 16.5f * g, cx - 12.5f * g, cy + 16.5f * g, 3f * g, 3f * g,
                        Path.Direction.CW);
                tri.moveTo(cx + 18.5f * g, cy - 15.9f * g);
                tri.lineTo(cx + 18.5f * g, cy + 15.9f * g);
                tri.lineTo(cx - 6.2f * g, cy);
                tri.close();
                break;
            case NEXT:   // the mirror image: the triangle pointing right at a pill bar on the right
                path.addRoundRect(cx + 12.5f * g, cy - 16.5f * g, cx + 18.5f * g, cy + 16.5f * g, 3f * g, 3f * g,
                        Path.Direction.CW);
                tri.moveTo(cx - 18.5f * g, cy - 15.9f * g);
                tri.lineTo(cx + 6.2f * g, cy);
                tri.lineTo(cx - 18.5f * g, cy + 15.9f * g);
                tri.close();
                break;
            case LIKED:
                filledLine = true;
                // fall through: the same thumb, filled
            case LIKE:   // a thumb up: the cuff on the left, the thumb rising from the palm
                strokes.moveTo(x + 2f * u, y + 13.4f * u);
                strokes.lineTo(x + 2f * u, y + 19f * u);
                strokes.quadTo(x + 2f * u, y + 19.75f * u, x + 2.8f * u, y + 19.8f * u);
                strokes.cubicTo(x + 6f * u, y + 20.2f * u, x + 9.6f * u, y + 22.4f * u, x + 13.2f * u, y + 22.4f * u);
                strokes.cubicTo(x + 15.6f * u, y + 22.4f * u, x + 17.3f * u, y + 22.3f * u, x + 18.4f * u, y + 21.6f * u);
                strokes.quadTo(x + 19.45f * u, y + 21f * u, x + 19.7f * u, y + 19.8f * u);
                strokes.lineTo(x + 21.4f * u, y + 12f * u);
                strokes.quadTo(x + 21.6f * u, y + 10.1f * u, x + 19.9f * u, y + 10.1f * u);
                strokes.lineTo(x + 13.4f * u, y + 10.1f * u);
                strokes.lineTo(x + 13.3f * u, y + 8.6f * u);
                strokes.lineTo(x + 13.85f * u, y + 4.6f * u);
                strokes.cubicTo(x + 14.05f * u, y + 2.9f * u, x + 12.9f * u, y + 1.75f * u, x + 11.6f * u, y + 1.75f * u);
                strokes.cubicTo(x + 10.6f * u, y + 1.75f * u, x + 9.9f * u, y + 2.4f * u, x + 9.65f * u, y + 3.1f * u);
                strokes.lineTo(x + 6.2f * u, y + 11.6f * u);
                strokes.quadTo(x + 5.9f * u, y + 12.42f * u, x + 5f * u, y + 12.42f * u);
                strokes.lineTo(x + 3f * u, y + 12.42f * u);
                strokes.quadTo(x + 2f * u, y + 12.42f * u, x + 2f * u, y + 13.4f * u);
                strokes.close();
                break;
            case SHUFFLE: {   // two crossing curves (the one behind broken where they cross), arrowheads on the right
                // In front: from the bottom left, up across the middle, to the top right.
                strokes.moveTo(x + 3.6f * u, y + 17.63f * u);
                strokes.lineTo(x + 5.6f * u, y + 17.63f * u);
                strokes.cubicTo(x + 7.4f * u, y + 17.63f * u, x + 8.6f * u, y + 14.7f * u, x + 9.6f * u, y + 13.2f * u);
                strokes.lineTo(x + 12.8f * u, y + 8.4f * u);
                strokes.cubicTo(x + 13.69f * u, y + 7.07f * u, x + 14.6f * u, y + 6.37f * u, x + 16f * u, y + 6.37f * u);
                strokes.lineTo(x + 20.4f * u, y + 6.37f * u);
                // Behind: from the top left, broken where it passes the other, to the bottom right.
                strokes.moveTo(x + 3.6f * u, y + 6.37f * u);
                strokes.lineTo(x + 5.6f * u, y + 6.37f * u);
                strokes.cubicTo(x + 7.1f * u, y + 6.37f * u, x + 7.9f * u, y + 8f * u, x + 8.4f * u, y + 9.2f * u);
                strokes.moveTo(x + 12.55f * u, y + 15.1f * u);
                strokes.lineTo(x + 12.8f * u, y + 15.6f * u);
                strokes.cubicTo(x + 13.69f * u, y + 16.93f * u, x + 14.6f * u, y + 17.63f * u, x + 16f * u, y + 17.63f * u);
                strokes.lineTo(x + 20.4f * u, y + 17.63f * u);
                chevron(x, y, u, 20.5f, 6.37f, -3.8f);
                chevron(x, y, u, 20.5f, 17.63f, -3.8f);
                break;
            }
            case REPEAT_ONE:
            case REPEAT: {   // a rounded loop, open at two corners, with an arrowhead at each open end
                float r = 3.2f;
                strokes.moveTo(x + 3.9f * u, y + 12.7f * u);
                strokes.lineTo(x + 3.9f * u, y + (5.33f + r) * u);
                strokes.quadTo(x + 3.9f * u, y + 5.33f * u, x + (3.9f + r) * u, y + 5.33f * u);
                strokes.lineTo(x + 20.1f * u, y + 5.33f * u);
                strokes.moveTo(x + 20.1f * u, y + 11.3f * u);
                strokes.lineTo(x + 20.1f * u, y + (18.67f - r) * u);
                strokes.quadTo(x + 20.1f * u, y + 18.67f * u, x + (20.1f - r) * u, y + 18.67f * u);
                strokes.lineTo(x + 3.9f * u, y + 18.67f * u);
                chevron(x, y, u, 20.1f, 5.33f, -2.9f);
                chevron(x, y, u, 3.9f, 18.67f, 2.9f);
                if (kind == REPEAT_ONE) {   // a small 1 in the middle of the loop
                    strokes.moveTo(x + 10.9f * u, y + 10.4f * u);
                    strokes.lineTo(x + 12.2f * u, y + 9.6f * u);
                    strokes.lineTo(x + 12.2f * u, y + 14.4f * u);
                }
                break;
            }
            case LAYOUT_BACKDROP:
            case LAYOUT_COVER: {   // the layout button: three rounded tiles (a tall one, two stacked), one glyph
                float r = s * 0.07f;
                path.addRoundRect(x + s * 0.18f, y + s * 0.2f, x + s * 0.44f, y + s * 0.8f, r, r, Path.Direction.CW);
                path.addRoundRect(x + s * 0.56f, y + s * 0.2f, x + s * 0.82f, y + s * 0.44f, r, r, Path.Direction.CW);
                path.addRoundRect(x + s * 0.56f, y + s * 0.56f, x + s * 0.82f, y + s * 0.8f, r, r, Path.Direction.CW);
                break;
            }
            case LYRICS: {   // lines of text
                float r = s * 0.05f;
                path.addRoundRect(x + s * 0.16f, y + s * 0.22f, x + s * 0.84f, y + s * 0.32f, r, r, Path.Direction.CW);
                path.addRoundRect(x + s * 0.16f, y + s * 0.45f, x + s * 0.84f, y + s * 0.55f, r, r, Path.Direction.CW);
                path.addRoundRect(x + s * 0.16f, y + s * 0.68f, x + s * 0.58f, y + s * 0.78f, r, r, Path.Direction.CW);
                break;
            }
            case CLOSE:   // an X: two bars turned 45 degrees
                for (float angle : new float[]{45f, -45f}) {
                    bar.reset();
                    bar.addRoundRect(x + s * 0.16f, y + s * 0.455f, x + s * 0.84f, y + s * 0.545f, s * 0.045f,
                            s * 0.045f, Path.Direction.CW);
                    turn.setRotate(angle, b.centerX(), b.centerY());
                    bar.transform(turn);
                    path.addPath(bar);
                }
                break;
            default:   // NOTE: a music note, for a song without a picture
                path.addCircle(x + s * 0.36f, y + s * 0.7f, s * 0.13f, Path.Direction.CW);
                path.addRect(x + s * 0.45f, y + s * 0.2f, x + s * 0.52f, y + s * 0.7f, Path.Direction.CW);
                path.moveTo(x + s * 0.45f, y + s * 0.2f);
                path.lineTo(x + s * 0.72f, y + s * 0.3f);
                path.lineTo(x + s * 0.45f, y + s * 0.4f);
                path.close();
                break;
        }
        int saved = shift != 0f ? canvas.save() : -1;
        if (saved >= 0) canvas.translate(shift, 0f);
        if (!path.isEmpty()) canvas.drawPath(path, paint);
        if (!tri.isEmpty()) canvas.drawPath(tri, soft);
        if (!strokes.isEmpty()) {
            line.setStrokeWidth(2f * u);
            line.setStyle(filledLine ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            canvas.drawPath(strokes, line);
        }
        if (saved >= 0) canvas.restoreToCount(saved);
    }

    /** An arrowhead (two arms at 45 degrees) with its tip at (tx, ty), its arms reaching [arm] across (- = left). */
    private void chevron(float x, float y, float u, float tx, float ty, float arm) {
        float a = Math.abs(arm);
        strokes.moveTo(x + (tx + arm) * u, y + (ty - a) * u);
        strokes.lineTo(x + tx * u, y + ty * u);
        strokes.lineTo(x + (tx + arm) * u, y + (ty + a) * u);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        soft.setAlpha(alpha);
        line.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        soft.setColorFilter(colorFilter);
        line.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
