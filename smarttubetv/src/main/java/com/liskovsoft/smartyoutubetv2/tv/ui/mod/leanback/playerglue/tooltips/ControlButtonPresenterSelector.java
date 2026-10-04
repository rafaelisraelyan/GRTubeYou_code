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
package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tooltips;

import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.leanback.R;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.PlaybackControlsRow;
import androidx.leanback.widget.PlaybackControlsRow.MultiAction;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.PresenterSelector;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.CountBadgeAction;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.IconBadgeDrawable;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.PaddingAction;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.TwoStateAction;

/**
 * Displays primary and secondary controls for a {@link PlaybackControlsRow}.
 *
 * Binds to items of type {@link Action}.
 */
public class ControlButtonPresenterSelector extends PresenterSelector {
    private final ControlButtonPresenter mPrimaryPresenter =
            new ControlButtonPresenter(R.layout.lb_control_button_primary);
    private final ControlButtonPresenter mSecondaryPresenter =
            new ControlButtonPresenter(R.layout.lb_control_button_secondary);
    private final Presenter[] mPresenters = new Presenter[]{mPrimaryPresenter};

    public ControlButtonPresenterSelector(boolean tooltipsEnabled) {
        mPrimaryPresenter.tooltipsEnabled = mSecondaryPresenter.tooltipsEnabled = tooltipsEnabled;
    }

    /**
     * Returns the presenter for primary controls.
     */
    public Presenter getPrimaryPresenter() {
        return mPrimaryPresenter;
    }

    /**
     * Returns the presenter for secondary controls.
     */
    public Presenter getSecondaryPresenter() {
        return mSecondaryPresenter;
    }

    /**
     * Always returns the presenter for primary controls.
     */
    @Override
    public Presenter getPresenter(Object item) {
        return mPrimaryPresenter;
    }

    @Override
    public Presenter[] getPresenters() {
        return mPresenters;
    }

    static class ActionViewHolder extends Presenter.ViewHolder {
        ImageView mIcon;
        TextView mLabel;
        View mFocusableView;
        /**
         * GRTubeYou: the icon box geometry from the inflated layout, remembered so it can be
         * put back. Width zero means "use whatever the layout says".
         */
        int mDefaultIconWidth;
        int mDefaultIconGravity;
        int mDefaultIconMarginStart;
        /**
         * GRTubeYou: same for the button view behind the icon (the circle). The pill
         * halves and only they change it, and holders are recycled across every
         * button on the row, so the layout values are remembered here to be restored.
         */
        int mDefaultButtonWidth;
        int mDefaultButtonHeight;
        int mDefaultButtonGravity;
        int mDefaultButtonMarginStart;

        /**
         * GRTubeYou: the backing this button was inflated with, so it can be put back.
         *
         * One holder class serves both presenters - the primary buttons inflate
         * lb_control_button_primary and the secondary ones inflate lb_control_button_secondary -
         * and the two have different backings. restoreButton used to name the primary one
         * outright, which meant a recycled secondary button got a 90x64 primary backing clipped
         * into its own 48x48 bounds.
         *
         * That was invisible while the primary drawable drew nothing when unfocused, which is
         * what leanback's does. Adding a permanent fill to it turned the mistake into a blocky
         * square behind every button in the bottom row. Remembering the drawable is the fix that
         * survives the next change of either file.
         */
        android.graphics.drawable.Drawable mDefaultButtonDrawable;

        public ActionViewHolder(View view) {
            super(view);
            mIcon = (ImageView) view.findViewById(R.id.icon);
            mLabel = (TextView) view.findViewById(R.id.label);
            mFocusableView = view.findViewById(R.id.button);

            if (mFocusableView instanceof ImageView) {
                mDefaultButtonDrawable = ((ImageView) mFocusableView).getDrawable();
            }

            ViewGroup.LayoutParams lp = mIcon.getLayoutParams();
            mDefaultIconWidth = lp.width;
            if (lp instanceof FrameLayout.LayoutParams) {
                mDefaultIconGravity = ((FrameLayout.LayoutParams) lp).gravity;
                mDefaultIconMarginStart = ((FrameLayout.LayoutParams) lp).leftMargin;
            }

            ViewGroup.LayoutParams blp = mFocusableView.getLayoutParams();
            mDefaultButtonWidth = blp.width;
            mDefaultButtonHeight = blp.height;
            if (blp instanceof FrameLayout.LayoutParams) {
                mDefaultButtonGravity = ((FrameLayout.LayoutParams) blp).gravity;
                mDefaultButtonMarginStart = ((FrameLayout.LayoutParams) blp).leftMargin;
            }
        }
    }

    public static class ControlButtonPresenter extends Presenter {
        private int mLayoutResourceId;
        private boolean tooltipsEnabled;

        /**
         * GRTubeYou: how much bigger the play/pause button draws than its neighbours.
         *
         * <p>Was 1.25f. Now 1: play is the same size as prev and next, so the row has one
         * baseline and the outline on all three keeps the relation to the backing that the
         * rounded shapes need. It stays a constant rather than a literal 1f because the branch
         * applying it runs on every bind and is what resets the scale on a recycled holder.
         */
        private static final float PLAY_BUTTON_SCALE = 1f;

        ControlButtonPresenter(int layoutResourceId) {
            mLayoutResourceId = layoutResourceId;
        }

        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(mLayoutResourceId, parent, false);
            return new ActionViewHolder(v);
        }

        // Used inside: com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks.ControlBarPresenter.ViewHolder.bindControlToAction()
        // Restore focus: com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks.ControlBar.onRequestFocusInDescendants()
        @Override
        public void onBindViewHolder(ViewHolder viewHolder, Object item) {
            Action action = (Action) item;
            ActionViewHolder vh = (ActionViewHolder) viewHolder;

            // GRTubeYou: the like and dislike buttons carry their count beside the icon.
            //
            // The icon box is a fixed 32dp, so a wider image is scaled down to fit and the
            // thumb would shrink to make room. The box is therefore widened for these two
            // actions only, and put back for every other one - which matters because the
            // holders are recycled: a holder that once showed a count is reused for the gear
            // button a moment later, and without the reset every control after it would stay
            // wider than it should be.
            CharSequence badge = badgeOf(action);

            if (badge != null && action.getIcon() != null) {
                // The circle behind the button is a fixed 48dp and the icon 32dp, so the icon
                // carries 8dp of slack on each side inside it. The number goes into that slack
                // and then past the circle, which keeps the thumb exactly where it was instead
                // of letting the wider image shift it off the centre.
                int circle = vh.mFocusableView.getResources()
                        .getDimensionPixelSize(R.dimen.lb_control_button_secondary_diameter);
                int inset = Math.max(0, (circle - action.getIcon().getIntrinsicWidth()) / 2);

                // GRTubeYou: the like half carries extra trailing space, and only the like half.
                //
                // Its right edge is the one that carries the divider, so that is the only gap a
                // viewer compares side by side. Equal padding on both sides of the seam makes the
                // layout symmetric but not the appearance, because ink does not start where the
                // box does - measured, the count ended 5px short of what the thumb-down icon
                // needed. IconBadgeDrawable explains the numbers and why the balance is
                // approximate.
                int seamInset = 0;
            if (action.getId() == com.liskovsoft.smartyoutubetv2.tv.R.id.action_thumbs_up) {
                seamInset = vh.mFocusableView.getResources().getDimensionPixelSize(
                        com.liskovsoft.smartyoutubetv2.tv.R.dimen.grtubeyou_control_pill_seam_inset);
            }

            IconBadgeDrawable composed = new IconBadgeDrawable(action.getIcon(), badge, inset, inset + seamInset);
                int width = composed.getIntrinsicWidth();

                vh.mIcon.setImageDrawable(composed);

                // Left-aligned with a margin of half the overflow: the frame grows to the right,
                // the circle stays centred in it, and the thumb - which now begins after the
                // inset - lands back on the circle's centre.
                int overflow = Math.max(0, width - circle);
                setIconGeometry(vh, width, Gravity.TOP | Gravity.START, overflow / 2);
            } else {
                vh.mIcon.setImageDrawable(action.getIcon());
                setIconGeometry(vh, 0, vh.mDefaultIconGravity, 0);
            }

            // GRTubeYou: like and dislike read as one segmented pill, and play reads
            // bigger - the two things the reference overlay does that this row does not.
            //
            // The pill: the button view (the circle every other button sits in) gets a
            // half-pill background instead, spanning exactly the icon-plus-number it
            // sits under, so the count ends up INSIDE the pill. The two buttons overlap
            // in the row - ControlBar centres sit closer than the view widths - so the
            // same dark colour on both halves joints them with no seam. The focused
            // half brightens through its own selector state, which is also what keeps
            // D-pad focus visible on the pill.
            //
            // Play: scaled up on its own centre, like the reference's larger middle
            // circle. Scale does not move layout (ControlBar measures unscaled), and
            // the primary row runs the widest margins, so the grown circle keeps its
            // gap to the neighbours.
            //
            // Holders are recycled across every button on both rows, so each branch
            // restores what the others change: background, image, geometry, scale.
            long actionId = action.getId();

            // GRTubeYou: whether this vote has been cast, read from the action's own two-state
            // index rather than from a new source of truth. PlayerUIController already toggles
            // that index on press and re-syncs it from the video's like status when the item
            // loads, TwoStateAction already keeps the two halves mutually exclusive, and
            // setButtonState calls invalidateUi - so this row is re-bound with the answer before
            // we are ever called. Nothing had to be added; the pill simply never asked.
            //
            // It becomes the view's selected state, which the existing selector draws, so neither
            // half needed a second drawable. restoreButton clears it with the rest of the pill
            // state, because the holders are recycled and a gear button carrying a lit background
            // from its life as the like button would be worse than no mark at all.
            boolean voted = action instanceof MultiAction
                    && ((MultiAction) action).getIndex() == TwoStateAction.INDEX_ON;

            if (actionId == com.liskovsoft.smartyoutubetv2.tv.R.id.action_thumbs_up) {
                applyPillHalf(vh, com.liskovsoft.smartyoutubetv2.tv.R.drawable.grtubeyou_pill_left, false, voted);
            } else if (actionId == com.liskovsoft.smartyoutubetv2.tv.R.id.action_thumbs_down) {
                applyPillHalf(vh, com.liskovsoft.smartyoutubetv2.tv.R.drawable.grtubeyou_pill_right, true, voted);
            } else {
                restoreButton(vh);
            }

            // GRTubeYou: the play button is deliberately NOT scaled up.
            //
            // It used to be, at PLAY_BUTTON_SCALE = 1.25, on the argument that the reference
            // overlay has a larger middle circle. On a television it reads as a defect rather
            // than as emphasis: setScaleX/Y scales the whole view INCLUDING its backing, so the
            // play button drew a 1.25x circle while prev and next drew their own - the row no
            // longer had one baseline, and the odd one out was the middle. The scale also
            // breaks the two things this file just fixed: the outline stops matching the
            // backing's radius relation, and the spacing formula in ControlBar measures the
            // UNSCALLED width, so the gap around play is no longer the gap around its
            // neighbours.
            //
            // The scale is kept as a named constant set to 1 rather than deleted, because the
            // branch that resets it on every other action is what stops the value leaking into
            // a recycled holder, and that branch has to keep working either way.
            vh.view.setScaleX(PLAY_BUTTON_SCALE);
            vh.view.setScaleY(PLAY_BUTTON_SCALE);

            if (action instanceof PaddingAction) {
                int padding = ((PaddingAction) action).getPadding();
                if (padding > 0) {
                    vh.mIcon.setPadding(padding, padding, padding, padding);
                }
            }
            if (vh.mLabel != null) {
                if (action.getIcon() == null) {
                    vh.mLabel.setText(action.getLabel1());
                } else {
                    vh.mLabel.setText(null);
                }
            }
            CharSequence contentDescription = TextUtils.isEmpty(action.getLabel2())
                    ? action.getLabel1() : action.getLabel2();
            if (!TextUtils.equals(vh.mFocusableView.getContentDescription(), contentDescription)) {
                vh.mFocusableView.setContentDescription(contentDescription);
                vh.mFocusableView.sendAccessibilityEvent(
                        AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);

                // MOD: enable control tooltips
                if (tooltipsEnabled) {
                    TooltipCompatHandler.setTooltipText(vh.mFocusableView, action.getLabel1());
                }
            }
        }

        @Override
        public void onUnbindViewHolder(ViewHolder viewHolder) {
            ActionViewHolder vh = (ActionViewHolder) viewHolder;
            vh.mIcon.setImageDrawable(null);
            if (vh.mLabel != null) {
                vh.mLabel.setText(null);
            }
            vh.mFocusableView.setContentDescription(null);
        }

        @Override
        public void setOnClickListener(ViewHolder viewHolder,
                                       View.OnClickListener listener) {
            ActionViewHolder vh = (ActionViewHolder) viewHolder;
            vh.mFocusableView.setOnClickListener(listener);

            // GRTubeYou: the icon sits on top of the clickable circle, so a press on the thumb
            // - or on the number beside it - has to reach the same listener. Without this only
            // the ring around the icon reacts and pressing the number itself does nothing.
            // Clickable but NOT focusable on purpose: the D-pad focus stays on the circle, so
            // the focus ring and the focus behaviour are exactly what they were.
            vh.mIcon.setClickable(true);
            vh.mIcon.setFocusable(false);
            vh.mIcon.setOnClickListener(listener);
        }

        public void setOnLongClickListener(ViewHolder viewHolder,
                                       View.OnLongClickListener listener) {
            ActionViewHolder vh = (ActionViewHolder) viewHolder;
            vh.mFocusableView.setOnLongClickListener(listener);
            vh.mIcon.setOnLongClickListener(listener);
        }

        /**
         * GRTubeYou: dress the button view as one half of the like/dislike pill.
         *
         * <p>The half spans exactly the icon box the badge logic laid out above it -
         * same width, same start margin - so the thumb and its number sit on the
         * pill rather than beside it. With no badge the icon box is the layout's
         * own, and the half falls back to the button's default size, which is a
         * plain round-ended button rather than anything broken.
         *
         * <p>The circle image is removed for the pill's lifetime (the pill carries
         * its own focused state) and the layout default is put back by
         * {@link #restoreButton} when the holder is recycled onto another action.
         */
        private void applyPillHalf(ActionViewHolder vh, int pillDrawable, boolean isRightHalf, boolean voted) {
            ViewGroup.LayoutParams iconLp = vh.mIcon.getLayoutParams();
            int span = iconLp.width;
            int marginStart = vh.mDefaultButtonMarginStart;
            if (iconLp instanceof FrameLayout.LayoutParams) {
                marginStart = ((FrameLayout.LayoutParams) iconLp).leftMargin;
            }
            if (span <= 0 || span < vh.mDefaultButtonWidth) {
                span = vh.mDefaultButtonWidth;
                marginStart = vh.mDefaultButtonMarginStart;
            }

            // GRTubeYou: the right half starts at the seam, not a rounded-cap's width in from it.
            //
            // That margin is the half-overflow that keeps a SHORT count centred on the 48dp
            // circle the button used to be. On the left half that is what we want - the pill's
            // round cap sits in from the row's edge. On the right half the same offset lands on
            // the SEAM and reopens the gap this work just closed, by more for a longer number:
            // "352" is narrower than the circle and overflows zero, so it looked joined, while a
            // six-digit count pushed the fill away from like's cap and the two halves split again.
            //
            // Zero, therefore, and for the right half only. The content keeps its own even
            // padding inside the pill - IconBadgeDrawable adds the inset on both sides - so the
            // icon and its number still sit centred in their own half.
            if (isRightHalf) {
                marginStart = 0;
            }

            // The badge box sits at the top of the 64dp frame while neighbours'
            // glyphs sit centred. On the full-height pill that would park the thumb
            // in the pill's upper half, so the box is centred vertically. The badge
            // branch above recomputes this box on every bind, so nothing leaks into
            // recycled holders beyond this action.
            //
            // The left margin is written here too, and not only the gravity: the icon box and the
            // pill are two SIBLINGS inside the same frame, so a change to one and not the other
            // slides the number out from under its own backing. The badge branch already set
            // them equal for the left half; zeroing it above for the right half has to be
            // mirrored here or the two halves no longer line up.
            if (iconLp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams fip = (FrameLayout.LayoutParams) iconLp;
                if (fip.gravity != (Gravity.CENTER_VERTICAL | Gravity.START)
                        || fip.leftMargin != marginStart) {
                    fip.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
                    fip.leftMargin = marginStart;
                    vh.mIcon.setLayoutParams(fip);
                }
            }

            ((ImageView) vh.mFocusableView).setImageDrawable(null);
            vh.mFocusableView.setBackgroundResource(pillDrawable);

            // GRTubeYou: this half is lit while the vote it stands for is cast.
            //
            // Applied with the background that draws it, and unconditionally rather than on
            // change: View.setSelected dispatches its own state-change notification only when
            // the value actually flips, so a per-bind write costs a comparison and the caller
            // does not have to remember what the holder was showing last time.
            //
            // This is the mark a glance reads. Without it the two halves are identical until
            // YouTube's own like status arrives, and after a press the only thing that says
            // the vote landed is the icon's tint - which a 30% fill over an already dark scrim
            // is far easier to notice than.
            vh.mFocusableView.setSelected(voted);

            // GRTubeYou: the divider belongs to the left half, because that half's right edge IS
            // the seam - the right half's leading edge is only ever a seam when this half exists
            // too, and would otherwise stand alone against the screen edge on a video where the
            // like button is switched off.
            //
            // Set as a foreground rather than as another layer of the pill's own drawable: the
            // layer form compiled correctly and drew nothing, three different ways of writing
            // it, and PillDividerDrawable says why in its own comment. A foreground is handed
            // the view's full bounds, so the line places itself and there is no intrinsic size
            // for a parent to fail to report.
            if (pillDrawable == com.liskovsoft.smartyoutubetv2.tv.R.drawable.grtubeyou_pill_left) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    vh.mFocusableView.setForeground(new PillDividerDrawable(
                            vh.mFocusableView.getResources().getDimensionPixelSize(
                                    com.liskovsoft.smartyoutubetv2.tv.R.dimen.grtubeyou_control_divider_width)));
                }
            }
            // GRTubeYou: so ControlBar can joint this half to the other one exactly. Set here and
            // cleared in restoreButton, on every bind, because holders are recycled.
            vh.mFocusableView.setTag(
                    com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks.ControlBar.TAG_PILL_HALF);

            ViewGroup.LayoutParams lp = vh.mFocusableView.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) lp;
                fp.width = span;
                fp.height = vh.mDefaultButtonHeight;
                fp.gravity = Gravity.TOP | Gravity.START;
                fp.leftMargin = marginStart;
                vh.mFocusableView.setLayoutParams(fp);
            }
        }

        /**
         * GRTubeYou: undo {@link #applyPillHalf} when a holder moves on to a button
         * that is not a pill half. The circle image comes back and the button view
         * returns to the geometry the layout inflated it with.
         */
        private void restoreButton(ActionViewHolder vh) {
            vh.mFocusableView.setBackground(null);
            // The lit half goes with the pill: a holder that once was the like button must not
            // keep a vote lit while it is showing the gear. Only reachable for the non-vote
            // buttons, but the flag is the holder's state and the holder is recycled.
            vh.mFocusableView.setSelected(false);
            // The divider came with the pill and goes with it: a holder that once was the left
            // half must not keep a seam drawn on it while it is showing the gear button.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                vh.mFocusableView.setForeground(null);
            }
            // Cleared with the rest of the pill state: a holder that was a pill half and is now
            // an ordinary button must not go on being treated as half of the segmented pill.
            vh.mFocusableView.setTag(null);
            // The drawable this holder was inflated with, NOT the primary one: the two presenters
            // share this holder class and only one of them is primary. Naming the primary here
            // put a 90x64 backing on every 48x48 button in the bottom row.
            if (vh.mFocusableView instanceof ImageView) {
                ((ImageView) vh.mFocusableView).setImageDrawable(vh.mDefaultButtonDrawable);
            }

            ViewGroup.LayoutParams lp = vh.mFocusableView.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) lp;
                fp.width = vh.mDefaultButtonWidth;
                fp.height = vh.mDefaultButtonHeight;
                fp.gravity = vh.mDefaultButtonGravity;
                fp.leftMargin = vh.mDefaultButtonMarginStart;
                vh.mFocusableView.setLayoutParams(fp);
            }
        }

        /** GRTubeYou: the number this action wants beside its icon, or null if it wants none. */
        private CharSequence badgeOf(Action action) {
            if (!(action instanceof CountBadgeAction)) {
                return null;
            }

            CharSequence badge = ((CountBadgeAction) action).getBadgeText();
            if (badge == null || badge.toString().trim().isEmpty()) {
                return null;
            }

            return badge;
        }

        /**
         * GRTubeYou: resize and reposition the icon box, or restore it.
         *
         * <p>A width of zero means "use the layout's width", which is how the original
         * geometry comes back without a second copy of it lying around. The restore matters
         * because these holders are recycled: one that once showed a count is reused for the
         * gear button moments later, and without it every following control would keep the
         * wider box and the left margin.
         */
        private void setIconGeometry(ActionViewHolder vh, int widthPx, int gravity, int marginStart) {
            ViewGroup.LayoutParams lp = vh.mIcon.getLayoutParams();
            int width = widthPx > 0 ? widthPx : vh.mDefaultIconWidth;
            boolean changed = lp.width != width;

            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) lp;
                int g = widthPx > 0 ? gravity : vh.mDefaultIconGravity;
                int ms = widthPx > 0 ? marginStart : vh.mDefaultIconMarginStart;

                if (fp.gravity != g) {
                    fp.gravity = g;
                    changed = true;
                }
                if (fp.leftMargin != ms) {
                    fp.leftMargin = ms;
                    changed = true;
                }
            }

            if (changed) {
                lp.width = width;
                vh.mIcon.setLayoutParams(lp);
            }
        }
    }
}
