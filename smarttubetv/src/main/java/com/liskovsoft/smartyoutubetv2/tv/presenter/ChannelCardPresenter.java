package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build.VERSION;
import android.util.Pair;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.presenter.base.LongClickPresenter;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.GridFragmentHelper;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

public class ChannelCardPresenter extends LongClickPresenter {
    private static final String TAG = VideoCardPresenter.class.getSimpleName();
    private int mDefaultBackgroundColor;
    private int mDefaultTextColor;
    private int mSelectedBackgroundColor;
    private int mNewContentBackgroundColor;
    private int mSelectedTextColor;
    private int mWidth;
    private int mHeight;

    @Override
    public ViewHolder onCreateViewHolder(ViewGroup parent) {
        Context context = parent.getContext();

        mDefaultBackgroundColor =
                ContextCompat.getColor(context, Helpers.getThemeAttr(context, R.attr.cardDefaultBackground));
        mDefaultTextColor =
                ContextCompat.getColor(context, R.color.card_default_text);
        mNewContentBackgroundColor =
                ContextCompat.getColor(context, R.color.dark_red);
        mSelectedBackgroundColor =
                ContextCompat.getColor(context, Helpers.getThemeAttr(context, R.attr.cardSelectedBackground));
        mSelectedTextColor =
                ContextCompat.getColor(context, R.color.card_selected_text_grey);

        updateDimensions(context);

        @SuppressLint("InflateParams")
        View container = LayoutInflater.from(context).inflate(R.layout.channel_card, null);

        // GRTubeYou: the pill is ONE view. The background used to be set twice - once on the
        // container and once on the title - so a row was drawn as the avatar on one piece and
        // the name on another, with no space between them and no rounded shape around the pair.
        // That is why the column read as a row of small tags: it was not one element, it was two
        // with nothing joining them.
        //
        // The container stays transparent on purpose: it carries the focus, and the gap between
        // rows is a margin on it, so painting it would make the pill 8dp taller than the row.
        View pill = container.findViewById(R.id.channel_card_wrapper);
        applyPillBackground(pill, mDefaultBackgroundColor);

        TextView textView = container.findViewById(R.id.channel_title);
        textView.setTextColor(mDefaultTextColor);

        makeAvatarRound(container.findViewById(R.id.channel_image));

        boolean autoScrollEnabled = isCardTextAutoScrollEnabled(context);
        if (autoScrollEnabled) {
            ViewUtil.setTextScrollSpeed(textView, getCardTextScrollSpeed(context));
        }

        container.setOnFocusChangeListener((v, hasFocus) -> {
            int backgroundColor = hasFocus ? mSelectedBackgroundColor :
                    textView.getTag(R.id.channel_new_content) != null ? mNewContentBackgroundColor : mDefaultBackgroundColor;
            int textColor = hasFocus ? mSelectedTextColor : mDefaultTextColor;

            applyPillBackground(pill, backgroundColor);
            textView.setTextColor(textColor);

            if (!autoScrollEnabled) {
                return;
            }

            if (hasFocus) {
                ViewUtil.enableMarquee(textView);
            } else {
                ViewUtil.disableMarquee(textView);
            }
        });

        return new ViewHolder(container);
    }

    /**
     * GRTubeYou: a fully rounded pill, corner radius equal to half the height.
     *
     * <p>Built in code rather than as a drawable resource with three colour variants, because the
     * three states are three colours of one shape and duplicating the shape three times in XML
     * would put the radius in three places that have to agree.
     *
     * <p>The colours are the ones the app already used - {@code cardDefaultBackground} for a
     * normal row, {@code R.color.dark_red} for a row with new content, and
     * {@code cardSelectedBackground} for focus. The scheme is not touched: red still means new
     * content and not "selected", which is what it meant before.
     */
    private void applyPillBackground(View pill, int color) {
        GradientDrawable drawable = new GradientDrawable();
        // 999dp is the reference's own "as round as it gets" value. GradientDrawable clamps the
        // radius to half the shorter side, so the result is a true capsule whatever the row
        // height turns out to be - no need to keep the two in step by hand.
        drawable.setCornerRadius(pill.getResources().getDisplayMetrics().density * 999);
        drawable.setColor(color);
        pill.setBackground(drawable);
    }

    /**
     * GRTubeYou: clip the avatar to a circle.
     *
     * <p>The avatar used to be {@code wrap_content} + {@code fitCenter}, so it was exactly as big
     * as the downloaded image and different for every channel. A fixed box plus an oval outline
     * makes them all the same size and round, which is what makes the row read as one element.
     *
     * <p>{@code clipToOutline} needs API 21 and the app's minSdk is 21, so there is no guard here
     * on purpose - a guard would be a version check for a condition the app cannot run under.
     */
    private void makeAvatarRound(ImageView imageView) {
        imageView.setClipToOutline(true);
        imageView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }

    @Override
    public void onBindViewHolder(ViewHolder viewHolder, Object item) {
        super.onBindViewHolder(viewHolder, item);

        Context context = viewHolder.view.getContext();
        Video video = (Video) item;

        View pill = viewHolder.view.findViewById(R.id.channel_card_wrapper);
        ViewUtil.setDimensions(pill, mWidth, -1); // don't do auto height

        TextView textView = viewHolder.view.findViewById(R.id.channel_title);
        textView.setText(video.getTitle());

        // We should setup props each time because object may be reused by the underlying RecyclerView
        //
        // GRTubeYou: the colour goes on the pill now, not on the title. It used to be set on both
        // this view and the text, which is what split a row into two visible pieces.
        applyPillBackground(pill, video.hasNewContent ? mNewContentBackgroundColor : mDefaultBackgroundColor);
        textView.setTag(R.id.channel_new_content, video.hasNewContent ? true : null);


        ImageView imageView = viewHolder.view.findViewById(R.id.channel_image);
        imageView.setVisibility(View.VISIBLE);

        Glide.with(context)
                .load(video.cardImageUrl)
                .apply(ViewUtil.glideOptions())
                .listener(mErrorListener)
                //.error(R.drawable.card_placeholder) // R.color.lb_grey
                .into(imageView);
    }

    @Override
    public void onUnbindViewHolder(ViewHolder viewHolder) {
        // Remove references to images so that the garbage collector can free up memory.
        ImageView imageView = viewHolder.view.findViewById(R.id.channel_image);
        imageView.setImageDrawable(null);
    }

    private void updateDimensions(Context context) {
        Pair<Integer, Integer> dimens = getCardDimensPx(context);

        mWidth = dimens.first;
        mHeight = dimens.second;
    }

    protected Pair<Integer, Integer> getCardDimensPx(Context context) {
        return GridFragmentHelper.getCardDimensPx(
                context, R.dimen.channel_card_width,
                R.dimen.channel_card_height,
                MainUIData.instance(context).getVideoGridScale(),
                true);
    }

    protected boolean isCardTextAutoScrollEnabled(Context context) {
        return MainUIData.instance(context).isCardTextAutoScrollEnabled();
    }

    protected float getCardTextScrollSpeed(Context context) {
        return MainUIData.instance(context).getCardTextScrollSpeed();
    }

    private final RequestListener<Drawable> mErrorListener = new RequestListener<Drawable>() {
        @Override
        public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Drawable> target, boolean isFirstResource) {
            Log.e(TAG, "Glide load failed: " + e);
            return false;
        }

        @Override
        public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target, DataSource dataSource, boolean isFirstResource) {
            return false;
        }
    };
}
