package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import androidx.core.content.ContextCompat;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/** Channel sections activate on focus. Sorting options require a click. */
public class ChannelPills {
    private static final int NO_STROKE = 0;

    private static final long TAB_FOCUS_DELAY_MS = 220;

    public enum Style {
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

    public void bind(LinearLayout container, View divider) {
        if (container == null) {
            return;
        }

        int focused = container.hasFocus() ? container.indexOfChild(container.getFocusedChild()) : -1;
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

                Runnable activate = () -> {
                    if (onPillClicked != null && pill.hasFocus() && pill.getParent() == container
                            && pill.hasWindowFocus() && pill.isShown()) {
                        onPillClicked.onPillClicked(index);
                    }
                };
                pill.setOnClickListener(v -> {
                    pill.requestFocus();
                    pill.removeCallbacks(activate);
                    if (onPillClicked != null) {
                        onPillClicked.onPillClicked(index);
                    }
                });
                pill.setOnFocusChangeListener((v, hasFocus) -> {
                    applyStyle(pill, selected, hasFocus);
                    if (style == Style.TAB && !selected) {
                        pill.removeCallbacks(activate);
                        if (hasFocus) {
                            pill.postDelayed(activate, TAB_FOCUS_DELAY_MS);
                        }
                    }
                });

                container.addView(pill);
                added++;
            }
        }

        int visibility = added == 0 ? View.GONE : View.VISIBLE;

        container.setVisibility(visibility);
        if (focused >= 0 && focused < added) {
            container.getChildAt(focused).requestFocus();
        }

        if (divider != null) {
            divider.setVisibility(visibility);
        }
    }

    private void applyStyle(TextView pill, boolean isSelected, boolean hasFocus) {
        Context context = pill.getContext();

        float density = context.getResources().getDisplayMetrics().density;

        int fill;
        int text;
        int strokeWidth = NO_STROKE;
        int strokeColor = 0;

        if (isSelected || (style == Style.TAB && hasFocus)) {
            fill = ContextCompat.getColor(context, R.color.channel_sort_selected_bg);
            text = ContextCompat.getColor(context, R.color.channel_sort_selected_text);
        } else {
            fill = ContextCompat.getColor(context, R.color.channel_sort_unselected_bg);
            text = ContextCompat.getColor(context, R.color.channel_sort_unselected_text);
        }

        if (hasFocus) {
            strokeWidth = Math.round(density * 3);
            strokeColor = 0xFF61B7FF;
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