package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * GRTubeYou: a row of pills. Used for the channel's tabs and for its sort options.
 *
 * <p>One presenter for both because they are the same control: a short list of short labels, one of
 * which is active, chosen with the remote. Two presenters would have been two places to fix the
 * focus behaviour and the pill shape, and they would have drifted.
 *
 * <p>It shows labels, not meaning. It is told a list of strings and which index is active and it
 * hands back an index. It does not know what "Shorts" is, does not fetch anything and does not
 * decide what selecting one should do - the caller does, which is why the callback carries an index
 * and not an object.
 *
 * <p>Both users of this row are built from data rather than declared here: the number of tabs is
 * whatever the channel has (measured: nine on a real channel, fewer on others) and the number of
 * sort options is whatever its Videos tab returned. A fixed set of pills in the layout would either
 * show blanks or hide something the user expects, so the count is never hardcoded.
 *
 * <p>Empty states. No labels, or none usable, and the row collapses to nothing rather than leaving a
 * band of dead space above the videos. A label that is empty is skipped: a pill the remote can stop
 * on but not read is worse than no pill.
 */
public class ChannelPillsPresenter extends RowPresenter {
    private static final int NO_STROKE = 0;

    /**
     * GRTubeYou: the row object.
     *
     * <p>Equality is on the labels and the selection rather than identity, because these rows are
     * re-delivered as fresh objects every time the page refreshes. Compared by identity, every
     * refresh would look like new content and the pills would lose and regain focus for no reason.
     */
    public static class ChannelPillsCallback extends Row {
        public List<String> titles;
        /** Which pill is active. -1 means none chosen yet, which is the state before anything loads. */
        public int selectedIndex = -1;
        public OnPillClicked onPillClicked;

        public interface OnPillClicked {
            void onPillClicked(int index);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }

            if (!(other instanceof ChannelPillsCallback)) {
                return false;
            }

            ChannelPillsCallback that = (ChannelPillsCallback) other;

            if (selectedIndex != that.selectedIndex
                    || titles == null || that.titles == null
                    || titles.size() != that.titles.size()) {
                return false;
            }

            for (int i = 0; i < titles.size(); i++) {
                if (!android.text.TextUtils.equals(titles.get(i), that.titles.get(i))) {
                    return false;
                }
            }

            return true;
        }

        @Override
        public int hashCode() {
            return selectedIndex * 31 + (titles != null ? titles.hashCode() : 0);
        }
    }

    @Override
    protected ViewHolder createRowViewHolder(ViewGroup parent) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.channel_sort, parent, false);

        return new ViewHolder(view);
    }

    @Override
    protected void onBindRowViewHolder(ViewHolder viewHolder, Object item) {
        if (!(item instanceof ChannelPillsCallback)) {
            return;
        }

        ChannelPillsCallback pills = (ChannelPillsCallback) item;
        View root = viewHolder.view;
        LinearLayout container = root.findViewById(R.id.channel_sort_container);
        Context context = root.getContext();

        // Cleared on every bind, not only the first. Leanback recycles this holder, and without
        // this a bind of nine tabs followed by a bind of six would leave fifteen pills on screen.
        container.removeAllViews();

        if (pills.titles == null || pills.titles.isEmpty()) {
            root.setVisibility(View.GONE);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(context);
        int added = 0;

        for (int i = 0; i < pills.titles.size(); i++) {
            String title = pills.titles.get(i);

            if (title == null || title.trim().isEmpty()) {
                continue;
            }

            TextView pill = (TextView) inflater.inflate(R.layout.channel_sort_item, container, false);
            pill.setText(title);

            // Final, because `i` is the loop variable and cannot be closed over by a lambda, and
            // each pill needs to know its OWN index rather than the loop's.
            final int index = i;
            final boolean selected = i == pills.selectedIndex;

            applyStyle(pill, selected, pill.hasFocus());

            pill.setOnClickListener(v -> {
                if (!pill.hasFocus()) {
                    // Leanback focuses a row when the remote moves onto it, so a click that did not
                    // arrive through focus would be one the user never saw.
                    pill.requestFocus();
                }

                if (pills.onPillClicked != null) {
                    pills.onPillClicked.onPillClicked(index);
                }
            });

            pill.setOnFocusChangeListener((v, hasFocus) -> applyStyle(pill, selected, hasFocus));

            container.addView(pill);
            added++;
        }

        root.setVisibility(added == 0 ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onUnbindRowViewHolder(ViewHolder viewHolder) {
        ViewHolder viewHolderToClean = viewHolder;
        ((LinearLayout) viewHolderToClean.view.findViewById(R.id.channel_sort_container)).removeAllViews();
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
    private void applyStyle(TextView pill, boolean isSelected, boolean hasFocus) {
        Context context = pill.getContext();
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