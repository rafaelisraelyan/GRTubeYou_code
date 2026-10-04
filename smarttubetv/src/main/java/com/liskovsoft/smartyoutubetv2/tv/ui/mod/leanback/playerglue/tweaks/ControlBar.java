/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.ArrayList;

// GRTubeYou: made public. It was package-private, which left the presenter - a different
// package - unable to name it. Only the TAG_PILL_HALF constant and the isPillHalf helper are
// used from outside, and both exist for the pill join in onMeasure.
public class ControlBar extends LinearLayout {

    public interface OnChildFocusedListener {

        public void onChildFocusedListener(View child, View focused);
    }

    private int mChildMarginFromCenter;
    private OnChildFocusedListener mOnChildFocusedListener;
    // Can't set to static. Because we have two control bars.
    private int mLastFocusIndex = -1;
    // MOD: Sync focus index between rows
    private static int sSharedFocusIndex = -1;
    private boolean mIsSharedFocusEnabled = true;
    private boolean mDefaultFocusToMiddle = true;
    private boolean mFocusRecovery = true;

    public ControlBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        resetFocus(); // MOD: reset global focus index
    }

    public ControlBar(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        resetFocus(); // MOD: reset global focus index
    }

    void setDefaultFocusToMiddle(boolean defaultFocusToMiddle) {
        mDefaultFocusToMiddle = defaultFocusToMiddle;
    }

    /**
     * MOD: enable/disable focus restoration
     */
    void setFocusRecovery(boolean focusRecovery) {
        mFocusRecovery = focusRecovery;
    }

    /**
     * MOD: synced navigation between rows
     */
    void setSharedFocusEnabled(boolean enabled) {
        mIsSharedFocusEnabled = enabled;
    }

    void resetFocus() {
        setFocusIndex(-1);
    }

    int getDefaultFocusIndex() {
        return mDefaultFocusToMiddle ? getChildCount() / 2 : 0;
    }

    @Override
    protected boolean onRequestFocusInDescendants(int direction, Rect previouslyFocusedRect) {
        if (getChildCount() > 0) {
            // MOD: fix situation when rows have different length
            if (getFocusIndex() >= getChildCount()) {
                setFocusIndex(getChildCount() - 1);
            }

            int index = getFocusIndex() >= 0 && getFocusIndex() < getChildCount()
                    ? getFocusIndex() : getDefaultFocusIndex();

            if (getChildAt(index).requestFocus(direction, previouslyFocusedRect)) {
                return true;
            }
        }
        return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if ((direction == ViewGroup.FOCUS_UP || direction == ViewGroup.FOCUS_DOWN)) {
            if (getFocusIndex() >= 0 && getFocusIndex() < getChildCount()) {
                views.add(getChildAt(getFocusIndex()));
            } else if (getChildCount() > 0) {
                views.add(getChildAt(getDefaultFocusIndex()));
            }
        } else {
            super.addFocusables(views, direction, focusableMode);
        }
    }

    public void setOnChildFocusedListener(OnChildFocusedListener listener) {
        mOnChildFocusedListener = listener;
    }

    public void setChildMarginFromCenter(int marginFromCenter) {
        mChildMarginFromCenter = marginFromCenter;
    }

    /**
     * GRTubeYou: marks a button as one half of the vote pill, so {@link #onMeasure} can join
     * the two halves to each other without disturbing the spacing of everything else.
     *
     * <p>A tag rather than a type check or a width comparison: the halves look like ordinary
     * views once laid out, and their widths change with the number beside them, so neither of
     * those identifies them. The presenter sets and clears it on every bind, which is what stops
     * it surviving on a recycled holder.
     */
    public static final String TAG_PILL_HALF = "grtubeyou_pill_half";

    /**
     * Reads that tag off a child of this ControlBar.
     *
     * <p>The tag is set on {@code mFocusableView}, and that is NOT the view this class is given.
     * The inflated layout lb_control_button_secondary.xml is a FrameLayout wrapping two
     * ImageViews, {@code @id/button} and {@code @id/icon}; the RecyclerView hands the ROOT of
     * that layout to the row, so {@code getChildAt(i)} here is the FrameLayout while the tag
     * sits one level down on the button.
     *
     * <p>Checking only the outer view therefore matched nothing, ever: the pill join was dead
     * code from the moment it was written, the margin fell through to the spacing formula, and
     * the two halves kept the gap that was supposed to have been removed. Hence the descent -
     * the frame has exactly two children, so this costs nothing and does not depend on which of
     * them the presenter happened to decorate.
     */
    static boolean isPillHalf(View v) {
        if (TAG_PILL_HALF.equals(v.getTag())) {
            return true;
        }

        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (TAG_PILL_HALF.equals(group.getChildAt(i).getTag())) {
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        if (mFocusRecovery) {
            setFocusIndex(indexOfChild(child));
        }
        if (mOnChildFocusedListener != null) {
            mOnChildFocusedListener.onChildFocusedListener(child, focused);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (mChildMarginFromCenter <= 0) {
            return;
        }

        int totalExtraMargin = 0;
        for (int i = 0; i < getChildCount() - 1; i++) {
            View first = getChildAt(i);
            View second = getChildAt(i+1);
            int measuredWidth = first.getMeasuredWidth() + second.getMeasuredWidth();

            // Clamped at zero.
            //
            // The margin is derived from a single spacing value that works only while every
            // child is the same width: margin = value - (w1 + w2) / 2 keeps adjacent CENTRES a
            // constant distance apart. Two children of equal width therefore always get a
            // positive gap, and for every ordinary button in the row this clamp changes nothing.
            //
            // The like and dislike buttons break the assumption. Each is as wide as its icon
            // plus its number, so (w1 + w2) / 2 grows past the spacing value and the formula
            // returns a NEGATIVE margin - the two halves are drawn on top of each other. The
            // earlier design leaned into that and used the overlap to hide the seam between the
            // halves; it also meant one pill's fill sat under the other's text.
            //
            // Zero is the right clamp rather than any real gap: the halves are drawn rounded
            // left and square right, and square left and rounded right, so at zero they meet in a
            // clean seam and still read as one segmented pill.
            int marginStart = Math.max(0, mChildMarginFromCenter - measuredWidth / 2);

            // GRTubeYou: the two halves of the vote pill are butted together exactly.
            //
            // Clamping at zero is not enough, because whether it bites depends on the width:
            // the formula is value - (w1 + w2) / 2, and a pill is only ~55-60dp wide, so
            // instead of going negative the margin lands on a small POSITIVE value and the two
            // halves are drawn a visible gap apart. On screen that reads as two rounded
            // rectangles rather than one segmented pill, which is the thing that was wrong.
            //
            // So the two halves are told apart from every other button and joined directly,
            // rather than by a formula that happens to produce the right number for circles.
            // Everything else keeps the formula, so the spacing between the ordinary buttons is
            // untouched and stays even - which was the other half of the request.
            if (isPillHalf(first) && isPillHalf(second)) {
                marginStart = 0;
            }

            LayoutParams lp = (LayoutParams) second.getLayoutParams();
            int extraMargin = marginStart - lp.getMarginStart();
            lp.setMarginStart(marginStart);
            second.setLayoutParams(lp);
            totalExtraMargin += extraMargin;
        }
        setMeasuredDimension(getMeasuredWidth() + totalExtraMargin, getMeasuredHeight());
    }

    private void setFocusIndex(int index) {
        mLastFocusIndex = index;
        if (index != -1) // don't reset global focus between player launches
            sSharedFocusIndex = index;
    }

    private int getFocusIndex() {
        return mIsSharedFocusEnabled ? sSharedFocusIndex : mLastFocusIndex;
    }
}
