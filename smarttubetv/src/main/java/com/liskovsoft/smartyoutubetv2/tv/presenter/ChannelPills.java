package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * GRTubeYou: a short row of pills - the channel's tabs, or its sort options.
 *
 * <p>WHAT CHANGED AND WHY. These were two separate Leanback rows with a presenter of their own, and
 * a whole extra screen's worth of height between the videos and everything above them. On a rows
 * fragment every row fills the screen, so three rows meant the hero was a screen of its own, the
 * tabs were another, the filters a third, and the videos a fourth. The screenshot after beta24 showed
 * the consequence plainly: the hero had been pushed off the screen entirely, the filters existed in
 * the view tree but not on the screen, and there was a band of dead black between the tabs and the
 * grid.
 *
 * <p>So this is no longer a row at all. It is a list of labels and the code that draws them into a
 * container the hero already owns, and the hero is one screen again.
 *
 * <p>It shows labels, not meaning. It is told a list of strings and which index is active and it
 * hands back an index. It does not know what "Shorts" is, does not fetch anything and does not decide
 * what selecting one should do - the caller does, which is why {@link OnPillClicked} carries an index
 * and not an object.
 *
 * <p>Both users are built from data rather than declared here: the number of tabs is whatever the
 * channel has (measured: nine on a real channel, fewer on others) and the number of sort options is
 * whatever its Videos tab returned. A fixed set of pills in the layout would either show blanks or
 * hide something the user expects, so the count is never hardcoded.
 *
 * <p>Empty states. No labels, or none usable, and the container goes away rather than leaving a band
 * of dead space above the videos. A label that is empty is skipped: a pill the remote can stop on but
 * not read is worse than no pill.
 */
public class ChannelPills {
    private static final int NO_STROKE = 0;

    /**
     * GRTubeYou: what one of these labels looks like.
     *
     * <p>They are not the same control, and drawing them the same was a mistake: the reference draws
     * the channel's sections as plain text with a short white rule under the active one, and the
     * sort options as filled chips. Rendering the sections as chips too was the single most visible
     * way the page stopped looking like the design - and the brief asks for the underline as well,
     * in as many words, so it was wrong twice over.
     */
    public enum Style {
        /** Plain text, muted, with a short white rule under the active label. The channel's tabs. */
        TAB,
        /** Filled chip, light when active, dark when not. The sort options. */
        CHIP
    }

    public List<String> titles;
    /** Which pill is active. -1 means none chosen yet, which is the state before anything loads. */
    public int selectedIndex = -1;
    public OnPillClicked onPillClicked;
    public Style style = Style.CHIP;

    public interface OnPillClicked {
        void onPillClicked(int index);
    }

    /**
     * GRTubeYou: draw the pills into a container, replacing whatever was in it.
     *
     * <p>Cleared on every call, not only the first. These containers live inside a recycled row
     * holder, and without this a bind of nine tabs followed by a bind of six would leave fifteen
     * pills on screen.
     *
     * <p>A NULL container hides the row it sits in - the filter row has a divider above it, and
     * hiding only the pills would leave a rule with nothing under it.
     *
     * @param container where the pills go, or null when this row has none
     * @param divider   a rule that belongs to this row, hidden with it
     */
    public void bind(LinearLayout container, View divider) {
        if (container == null) {
            return;
        }

        container.removeAllViews();

        int added = 0;

        if (titles != null) {
            Context context = container.getContext();
            LayoutInflater inflater = LayoutInflater.from(context);

            for (int i = 0; i < titles.size(); i++) {
                String title = titles.get(i);

                if (title == null || title.trim().isEmpty()) {
                    continue;
                }

                TextView pill = (TextView) inflater.inflate(
                        style == Style.TAB ? R.layout.channel_tab_item : R.layout.channel_sort_item,
                        container, false);
                pill.setText(title);

                // Final, because `i` is the loop variable and cannot be closed over by a lambda,
                // and each pill needs to know its OWN index rather than the loop's.
                final int index = i;
                final boolean selected = i == selectedIndex;

                applyStyle(pill, selected, pill.hasFocus());

                pill.setOnClickListener(v -> {
                    if (!pill.hasFocus()) {
                        // Leanback focuses a row when the remote moves onto it, so a click that did
                        // not arrive through focus would be one the user never saw.
                        pill.requestFocus();
                    }

                    if (onPillClicked != null) {
                        onPillClicked.onPillClicked(index);
                    }
                });

                pill.setOnFocusChangeListener((v, hasFocus) -> applyStyle(pill, selected, hasFocus));

                container.addView(pill);
                added++;
            }
        }

        int visibility = added == 0 ? View.GONE : View.VISIBLE;

        container.setVisibility(visibility);

        if (divider != null) {
            divider.setVisibility(visibility);
        }
    }

    /**
     * GRTubeYou: a pill's three looks.
     *
     * <p>Active is a light pill with dark text, inactive is the surface with light text, focus adds
     * an outline. Focus does NOT change size or move anything: a focus target that grows shifts its
     * neighbours, and a row of these that jitters as the user moves along it is exactly the "focus
     * must not shift the layout" requirement being broken.
     *
     * <p>Built in code because all three states share one shape, and a selector would repeat that
     * shape three times.
     */
    /**
     * GRTubeYou: a channel section - plain text with a short white rule under the active one.
     *
     * <p>The rule is 4px and sits at the very bottom of the label, as in the reference, and it is
     * drawn as a layer rather than as a second view so that moving between tabs cannot change the
     * height of the row - a rule that appeared and disappeared would resize the row it sits in,
     * which is the jump this screen is being rebuilt to stop.
     *
     * <p>Focus is the label turning white, and nothing else. On a chip, focus is allowed to be a
     * visible fill because the chip has room for it; here the active label is already white, so a
     * focus that changed nothing would make the row unreachable with a remote.
     */
    private void applyTabStyle(Context context, TextView pill, boolean isSelected) {
        int textColor = context.getColor(isSelected || pill.hasFocus()
                ? R.color.channel_tab_active_text
                : R.color.channel_tab_inactive_text);

        // GRTubeYou: the rule is a BACKGROUND layer, not a compound drawable and not a second view.
        //
        // A compound drawable needs an intrinsic size, and a GradientDrawable given only a colour
        // has none (-1), so it drew nothing at all - measured on the emulator, the open tab came out
        // white with no line under it. Giving it a fixed size instead would make the line the same
        // length under every label, which is not what the reference draws. A second view would have
        // worked visually and would have been wrong structurally: the row would grow by 4px on the
        // tab that has the line and not on the others.
        //
        // As a background the rule is 4px at the bottom of the label, exactly as wide as the word
        // above it, and it costs the layout nothing. The space it sits in is padding that is always
        // there (channel_tab_item.xml), so the row is the same height whichever tab is open.
        pill.setBackground(isSelected
                ? ContextCompat.getDrawable(context, R.drawable.channel_tab_active)
                : null);

        pill.setTextColor(textColor);
    }

    private void applyStyle(TextView pill, boolean isSelected, boolean hasFocus) {
        Context context = pill.getContext();

        if (style == Style.TAB) {
            applyTabStyle(context, pill, isSelected);
            return;
        }

        float density = context.getResources().getDisplayMetrics().density;

        int fill;
        int text;
        int strokeWidth = NO_STROKE;
        int strokeColor = 0;

        if (isSelected) {
            fill = context.getColor(R.color.channel_sort_selected_bg);
            text = context.getColor(R.color.channel_sort_selected_text);
        } else {
            fill = context.getColor(R.color.channel_sort_unselected_bg);
            text = context.getColor(R.color.channel_sort_unselected_text);
        }

        if (hasFocus) {
            strokeWidth = Math.round(density * 3);
            strokeColor = context.getColor(R.color.channel_sort_selected_bg);
        }

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(context.getResources().getDimension(R.dimen.channel_sort_corner_radius));
        if (strokeWidth > NO_STROKE) {
            drawable.setStroke(strokeWidth, strokeColor);
        }

        pill.setBackground(drawable);
        pill.setTextColor(text);
    }
}