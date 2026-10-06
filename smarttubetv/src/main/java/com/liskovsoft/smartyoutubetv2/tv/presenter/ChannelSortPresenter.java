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

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * GRTubeYou: the sort pills on a channel page.
 *
 * <p>Why a row and not a menu. The app could already sort a channel's videos - the long-press menu's
 * "sort by" does it - but it lived behind a dialog that opens on top of the page and has to be
 * dismissed afterwards. On a television, where moving between elements costs a button press, a row
 * of pills is the cheaper place for the same choice: the options are visible, one press takes you
 * to the next, one press chooses.
 *
 * <p>Where the options come from. {@code BrowseService2.getChannelSortingOptions} reads the chip bar
 * of the channel's Videos tab and returns them as media groups that already carry a continuation.
 * Nothing here knows what "Popular" means or how to ask for it: it is given titles and continuations
 * and passes the chosen one back. A new request is therefore NOT made when a pill is pressed - the
 * continuation that arrived with the options is followed, which is what the existing menu does too.
 *
 * <p>How many pills. Not fixed here. The count is whatever the channel returns - measured on a live
 * response, three for a normal channel - so the pills are created from the list rather than declared
 * in the layout.
 *
 * <p>Empty states. No options, or no title on one of them, and that option is skipped: a pill with no
 * text is a blank the remote can stop on. If nothing survives, the row collapses to zero height
 * rather than leaving a gap.
 */
public class ChannelSortPresenter extends RowPresenter {
    private static final int NO_STROKE = 0;

    /**
     * GRTubeYou: the row object. Carries the options and what to do with the chosen one, so this
     * class has no opinion about loading videos - the fragment supplies the action.
     */
    public static class ChannelSortCallback extends Row {
        public List<MediaGroup> options;
        /** Which option is active. -1 means none yet, which happens before the first load finishes. */
        public int selectedIndex = -1;
        public OnSortSelected onSortSelected;

        public interface OnSortSelected {
            void onSortSelected(MediaGroup option);
        }

        @Override
        public boolean equals(Object other) {
            // Compared on the selected index and the size, not identity: the same three options
            // re-delivered as a fresh list is the same row, and treating it as new would make the
            // pills lose and regain focus every time the channel refreshed.
            if (this == other) {
                return true;
            }

            if (!(other instanceof ChannelSortCallback)) {
                return false;
            }

            ChannelSortCallback that = (ChannelSortCallback) other;

            return selectedIndex == that.selectedIndex
                    && options != null && that.options != null
                    && options.size() == that.options.size();
        }

        @Override
        public int hashCode() {
            return selectedIndex * 31 + (options != null ? options.size() : 0);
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
        if (!(item instanceof ChannelSortCallback)) {
            return;
        }

        ChannelSortCallback sort = (ChannelSortCallback) item;
        View root = viewHolder.view;
        LinearLayout container = root.findViewById(R.id.channel_sort_container);
        Context context = root.getContext();

        // Cleared every bind, not just on the first one. The row is recycled by Leanback, and
        // without this a bind with three options followed by a bind with two would leave five
        // pills on the screen, two of them no longer attached to anything.
        container.removeAllViews();

        if (sort.options == null || sort.options.isEmpty()) {
            root.setVisibility(View.GONE);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(context);
        int added = 0;

        for (int i = 0; i < sort.options.size(); i++) {
            MediaGroup option = sort.options.get(i);
            String title = option != null ? option.getTitle() : null;

            // A pill the remote can stop on but not read is worse than no pill: an option without a
            // title is skipped rather than shown blank.
            if (title == null || title.trim().isEmpty()) {
                continue;
            }

            TextView pill = (TextView) inflater.inflate(R.layout.channel_sort_item, container, false);
            pill.setText(title);
            applyStyle(pill, i == sort.selectedIndex, pill.hasFocus());

            final MediaGroup chosen = option;
            pill.setOnClickListener(v -> {
                if (!pill.hasFocus()) {
                    // Leanback focuses a row when the remote moves onto it, so a click that did
                    // not arrive through focus would be one the user never saw.
                    pill.requestFocus();
                }

                if (sort.onSortSelected != null) {
                    sort.onSortSelected.onSortSelected(chosen);
                }
            });

            // Copied because `i` is the loop variable and is not effectively final, so a lambda
            // cannot close over it - and each pill needs to know its OWN index, not the loop's.
            final boolean selected = i == sort.selectedIndex;

            pill.setOnFocusChangeListener((v, hasFocus) -> applyStyle(pill, selected, hasFocus));

            container.addView(pill);
            added++;
        }

        // Nothing usable: collapse rather than leave an empty band above the videos.
        root.setVisibility(added == 0 ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onUnbindRowViewHolder(ViewHolder viewHolder) {
        View root = viewHolder.view;
        LinearLayout container = root.findViewById(R.id.channel_sort_container);
        container.removeAllViews();
    }

    /**
     * GRTubeYou: a pill's three looks.
     *
     * <p>Selected is a light pill with dark text, unselected is the surface with light text, and
     * focus adds an outline. Focus does NOT change size or move anything: a focus target that grows
     * shifts its neighbours, and a row of these that jitters while the user moves along it is
     * exactly the "focus should not shift the layout" requirement being broken.
     *
     * <p>Built in code because all three states share one shape and a selector would have to repeat
     * it three times.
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