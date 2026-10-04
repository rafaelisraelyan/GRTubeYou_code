package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tooltips;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * GRTubeYou: the hairline between the like and dislike halves of the pill.
 *
 * <p>This exists as code rather than as XML because all three XML ways of expressing it failed
 * the same way, and the failure was measured rather than guessed at. A second {@code <item>} in
 * the pill's {@code <layer-list>} produced correct compiled XML every time - gravity
 * {@code 0x15} (RIGHT|CENTER_VERTICAL), height 25dp, width from a dimen, drawable resolving to
 * the right resource - and drew nothing at any height of the pill. Tried in turn: an
 * {@code <inset>} wrapping a sized shape, a standalone drawable carrying its own
 * {@code <size>}, and explicit {@code android:width}/{@code android:height} on the item. The
 * {@code size}-reporting chain of a nested shape inside a layer is evidently not something to
 * build a hairline on, and no amount of describing it more precisely made it appear.
 *
 * <p>What this does instead is take the whole view as its bounds - which is what a foreground
 * gets by default - and place the line itself. Nothing about the geometry is negotiated with a
 * parent, so there is no size for a parent to fail to report.
 *
 * <p>Geometry: the line sits flush against the RIGHT edge, because this is the left half of the
 * pill and the right edge is the seam between the two halves. Its height is a share of the
 * bounds rather than a fixed dp, so it stays a line on a third of the pill whatever the pill
 * height is, with equal clear space above and below.
 *
 * <p>White at 20%. Enough to read as a line drawn on the surface, not enough to look like a
 * bright seam cut through the pill - and deliberately faint, because on the focused half the
 * backing is already 40% white and anything heavier would disappear against it.
 */
public class PillDividerDrawable extends Drawable {
    /**
     * Share of the bounds height the line occupies. 25dp on the 48dp pill this was drawn for,
     * which leaves 11.5dp clear above and below.
     */
    private static final float HEIGHT_FRACTION = 0.52f;

    private static final int COLOR = 0x33FFFFFF;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mBounds = new Rect();
    private final float mWidthPx;

    public PillDividerDrawable(float widthPx) {
        mWidthPx = widthPx;
        mPaint.setColor(COLOR);
        mPaint.setStyle(Paint.Style.FILL);
        // Without this a 1dp line lands on a half pixel at some densities and antialiasing
        // smears it to roughly half the intended strength, which on a 20% white line is the
        // difference between a hairline and nothing at all.
        mPaint.setStrokeWidth(1f);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        // The no-argument form. The one that takes an out-Rect would read into a field this
        // class keeps for that purpose, and that call did not compile - the parameter form is
        // not resolving here for reasons that had nothing to do with this drawable's job, and
        // the no-argument form is the one every Drawable subclass actually reaches for.
        Rect bounds = getBounds();

        int width = bounds.width();
        int height = bounds.height();
        if (width <= 0 || height <= 0) {
            return;
        }

        float lineHeight = Math.round(height * HEIGHT_FRACTION);
        float top = (height - lineHeight) / 2f;
        float left = width - mWidthPx;

        canvas.drawRect(left, top, width, top + lineHeight, mPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /**
     * Zero by {@link android.graphics.drawable.Drawable} convention for a decoration.
     *
     * <p>It matters here: a non-zero intrinsic width would let the parent lay out around a
     * decorative line, which is exactly the negotiation this class was written to avoid. The
     * line is flush to the edge by definition, so it needs no room reserved for it.
     */
    @Override
    public int getIntrinsicWidth() {
        return 0;
    }

    @Override
    public int getIntrinsicHeight() {
        return 0;
    }
}
