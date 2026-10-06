package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Pair;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.leanback.widget.Presenter;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.GridFragmentHelper;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

public class SearchFieldPresenter extends Presenter {
    private static final String TAG = SearchFieldPresenter.class.getSimpleName();
    private int mWidth;
    private int mHeight;
    /** GRTubeYou: the filter's own height and the air under it, so raising the channel row
     *  does not turn this into a tall search bar. See onCreateViewHolder. */
    private int mFilterHeightPx;
    private int mFilterGapPx;

    public static class SearchFieldCallback {
        private String mText;

        public void onTextChanged(String text) {
            mText = text;
        }

        public String getText() {
            return mText;
        }
    }

    @Override
    public ViewHolder onCreateViewHolder(ViewGroup parent) {
        updateDimensions(parent.getContext());

        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View contentView = inflater.inflate(R.layout.search_field, parent, false);

        EditText editField = contentView.findViewById(R.id.simple_edit_value);
        ViewUtil.setDimensions(editField, mWidth, mFilterHeightPx); // don't do auto height

        // GRTubeYou: the filter gets its own height, not the row height.
        //
        // The field used to take channel_card_height, so raising the row to fit the channel pills
        // would have made the filter a tall search bar. The brief asks for the filter to stay as
        // it was - only aligned to the new column width - so the height moved to a dimen of its
        // own instead of following the row.
        //
        // The width still comes from getCardDimensPx, because that is what puts the field at
        // exactly the same width as the column below it, which is what "aligned to the new width"
        // means. Only the height is separate.
        contentView.setPadding(0, 0, 0, mFilterGapPx);

        contentView.setOnFocusChangeListener((v, hasFocus) -> {
            Log.d(TAG, "On edit field focused");
            if (hasFocus) {
                editField.requestFocus();
            }
        });

        editField.setOnClickListener(v -> {
            Log.d(TAG, "On click");
            Helpers.showKeyboardAlt(v.getContext(), v);
        });

        return new ViewHolder(contentView);
    }

    @Override
    public void onBindViewHolder(ViewHolder viewHolder, Object item) {
        SearchFieldCallback callback = (SearchFieldCallback) item;
        EditText editField = viewHolder.view.findViewById(R.id.simple_edit_value);
        if (editField.getTag() != null) {
            editField.removeTextChangedListener((TextWatcher) editField.getTag());
        }
        editField.setText(callback.getText());
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                callback.onTextChanged(s.toString());
            }
        };
        editField.addTextChangedListener(watcher);
        editField.setTag(watcher);
    }

    @Override
    public void onUnbindViewHolder(ViewHolder viewHolder) {

    }

    private void updateDimensions(Context context) {
        Pair<Integer, Integer> dimens = getCardDimensPx(context);

        mWidth = dimens.first;
        mHeight = dimens.second;

        // GRTubeYou: read the filter's own size. Deliberately NOT getCardDimensPx: that returns the
        // channel row's height, which is now large on purpose, and a filter as tall as a channel row
        // is a search bar the brief did not ask for.
        android.content.res.Resources res = context.getResources();
        mFilterHeightPx = res.getDimensionPixelSize(R.dimen.channel_card_filter_height);
        mFilterGapPx = res.getDimensionPixelSize(R.dimen.channel_card_filter_gap);
    }

    private Pair<Integer, Integer> getCardDimensPx(Context context) {
        return GridFragmentHelper.getCardDimensPx(
                context, R.dimen.channel_card_width,
                R.dimen.channel_card_height,
                MainUIData.instance(context).getVideoGridScale(),
                true);
    }
}
