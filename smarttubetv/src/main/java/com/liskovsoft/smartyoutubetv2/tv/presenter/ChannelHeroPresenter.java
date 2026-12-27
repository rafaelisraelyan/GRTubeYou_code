package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import androidx.core.content.ContextCompat;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelHeader;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

/**
 * GRTubeYou: the block at the top of every channel page.
 *
 * <p>Why it is a row and not a new screen. The channel page is a Leanback rows fragment, and the
 * search bar above it is a separate row that the user asked to leave alone. A hero added the same
 * way - an object in the rows adapter with its own presenter - slots in above the content rows
 * without touching navigation, focus order or the search. Replacing the whole fragment would have
 * meant reimplementing the search bar, which is 449 lines of voice recognition.
 *
 * <p>What it shows, and where each piece comes from:
 * <ul>
 *     <li>avatar - {@code Video.cardImageUrl}</li>
 *     <li>name - {@code Video.author}</li>
 *     <li>subscriber count - {@code Video.subscriberCount}</li>
 *     <li>subscribe state - {@code Video.isSubscribed}</li>
 * </ul>
 *
 * <p>What it deliberately does NOT show: banner image, description, links, video count. The
 * browse response is not parsed for a channel header anywhere in this project - measured across
 * the whole browse module: {@code c4TabbedHeaderRenderer} 0, {@code pageHeaderRenderer} 0,
 * {@code banner} 0, {@code vanityChannelUrl} 0 - so there is nothing to put there. The banner is a
 * plain surface rather than a hole where an image should be.
 *
 * <p>Empty states, because the brief asks for them and a channel here really can be missing half
 * of what it usually has. Every part hides itself: no name, no avatar, no subscriber count, and
 * the button goes away with nothing to subscribe to. Nothing leaves a gap.
 */
public class ChannelHeroPresenter extends RowPresenter {
    /**
     * GRTubeYou: the row object. Carries the channel and what to do when the button is pressed,
     * so the presenter has no opinion about subscribing - the fragment supplies the action and
     * re-binds afterwards.
     */
    public static class ChannelHeroCallback extends Row {
        public Video channel;
        /**
         * GRTubeYou: what the channel says about itself, from the web client's channel header.
         *
         * <p>Nullable, and null for the first moments of the page - it arrives on its own request,
         * after the videos. Null means "keep what the search card already gave us": the name and the
         * counts are on there, so the heading reads correctly before the banner lands, and a header
         * that never arrives costs the banner, the description and the links rather than the page.
         */
        public ChannelHeader header;
        public OnSubscribeClicked onSubscribeClicked;

        /**
         * GRTubeYou: the tabs and the sort options, drawn into this row instead of rows of their own.
         *
         * <p>EQUALS DOES NOT LOOK AT THEM, and that is deliberate. The row is identified by the
         * channel, and the tabs change without the channel changing - so comparing them would make
         * every tab press look like a different channel and throw away the loaded avatar. The row is
         * re-added on every change, which re-binds it, which is what actually redraws the pills.
         */
        public ChannelPills tabs;
        public ChannelPills filters;

        public interface OnSubscribeClicked {
            void onSubscribeClicked(Video channel);
        }

        @Override
        public boolean equals(Object other) {
            // A Row is compared by identity by default, which means a re-bind of the SAME channel
            // would look like a new row and the avatar would be loaded again from scratch. The
            // channel id is what actually identifies this row.
            if (this == other) {
                return true;
            }
            if (!(other instanceof ChannelHeroCallback)) {
                return false;
            }
            Video a = channel;
            Video b = ((ChannelHeroCallback) other).channel;
            return a != null && b != null && Helpers.equals(a.channelId, b.channelId);
        }

        @Override
        public int hashCode() {
            return channel != null && channel.channelId != null ? channel.channelId.hashCode() : 0;
        }
    }

    private static final int[] NO_COLORS = new int[0];
    private static final int NO_STROKE = 0;

    @Override
    protected ViewHolder createRowViewHolder(ViewGroup parent) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.channel_hero, parent, false);

        makeRound(view.findViewById(R.id.channel_hero_avatar));

        return new ViewHolder(view);
    }

    @Override
    protected void onBindRowViewHolder(ViewHolder viewHolder, Object item) {
        if (!(item instanceof ChannelHeroCallback)) {
            return;
        }

        ChannelHeroCallback hero = (ChannelHeroCallback) item;
        Video channel = hero.channel;

        View root = viewHolder.view;
        Context context = root.getContext();

        ImageView avatar = root.findViewById(R.id.channel_hero_avatar);
        TextView title = root.findViewById(R.id.channel_hero_title);
        TextView meta = root.findViewById(R.id.channel_hero_meta);
        TextView description = root.findViewById(R.id.channel_hero_description);
        TextView links = root.findViewById(R.id.channel_hero_links);
        TextView subscribe = root.findViewById(R.id.channel_hero_subscribe);

        ChannelHeader header = hero.header;
        String name = resolveName(channel, header);

        bindBanner(context, root.findViewById(R.id.channel_hero_banner), header);
        bindAvatar(context, avatar, channel, header);
        bindTitle(title, name);
        bindMeta(meta, channel, header, name);
        bindDescription(description, header);
        bindLinks(links, header);
        bindSubscribe(subscribe, channel, hero);

        // GRTubeYou: no name and no header means this row has nothing to say, and an empty row is
        // worse than a missing one. Measured on a real device with the web request returning
        // nothing: a banner, an avatar, and then 160px of blank beside it - which reads as a broken
        // page, not as one that is still loading. The row goes away whole, because the height is
        // the avatar's and hiding only the text leaves the band exactly where it was.
        root.findViewById(R.id.channel_hero_identity).setVisibility(
                name == null && header == null ? View.GONE : View.VISIBLE);

        // GRTubeYou: the tabs and the filters, in the same row as the hero. bind() hides a
        // container it has nothing for, so a channel with neither shows neither - which is the
        // reason the old separate rows returned null instead of an empty row.
        if (hero.tabs != null) {
            hero.tabs.bind(root.findViewById(R.id.channel_tabs_container), null);
        } else {
            root.findViewById(R.id.channel_tabs_container).setVisibility(View.GONE);
        }

        if (hero.filters != null) {
            LinearLayout filters = root.findViewById(R.id.channel_filters_container);
            hero.filters.bind(filters, root.findViewById(R.id.channel_hero_divider));
            LinearLayout tabs = root.findViewById(R.id.channel_tabs_container);
            for (int i = 0; i < tabs.getChildCount(); i++) {
                tabs.getChildAt(i).setOnKeyListener((v, key, event) ->
                        key == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                                && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                                && filters.getChildCount() > 0
                                && filters.getChildAt(Math.max(0, Math.min(hero.filters.selectedIndex,
                                        filters.getChildCount() - 1))).requestFocus());
            }
        } else {
            root.findViewById(R.id.channel_filters_container).setVisibility(View.GONE);
            root.findViewById(R.id.channel_hero_divider).setVisibility(View.GONE);
        }
    }

    @Override
    protected void onUnbindRowViewHolder(ViewHolder viewHolder) {
        View root = viewHolder.view;

        // Drop the bitmap reference so the decoder can have the memory back. A channel page is
        // left and re-entered often, and these are the two large images on it.
        ImageView avatar = root.findViewById(R.id.channel_hero_avatar);
        avatar.setImageDrawable(null);

        // The banner goes too, and it matters more: it is the widest image on the page, and a
        // holder reused for another channel would otherwise keep showing the old one until its
        // own request landed.
        ImageView banner = root.findViewById(R.id.channel_hero_banner);
        banner.setImageDrawable(null);

        TextView description = root.findViewById(R.id.channel_hero_description);
        description.setText("");
        description.setVisibility(View.GONE);

        TextView links = root.findViewById(R.id.channel_hero_links);
        links.setText("");
        links.setVisibility(View.GONE);

        // The identity row is restored on every bind, so an unbound holder cannot keep the page
        // without a heading just because the holder it came from was shown empty once.
        root.findViewById(R.id.channel_hero_identity).setVisibility(View.VISIBLE);

        TextView subscribe = root.findViewById(R.id.channel_hero_subscribe);
        subscribe.setOnClickListener(null);
        subscribe.setOnFocusChangeListener(null);

        // GRTubeYou: the pills go too, and for the same reason the avatar does. This row holder is
        // reused, and nine tabs left in a container are nine views still holding their text and their
        // click listeners when the next channel's row is bound here.
        ((LinearLayout) root.findViewById(R.id.channel_tabs_container)).removeAllViews();
        ((LinearLayout) root.findViewById(R.id.channel_filters_container)).removeAllViews();
    }

    /**
     * GRTubeYou: the channel's banner.
     *
     * <p>Cleared before loading, because this view is reused across channels: leaving the previous
     * channel's banner on screen while the next one downloads would show one creator's artwork over
     * another's name. The placeholder drawable underneath is what shows in the meantime, and it is
     * what a channel with no banner shows for good.
     */
    private void bindBanner(Context context, ImageView banner, ChannelHeader header) {
        banner.setImageDrawable(null);

        if (header == null || header.getBannerUrl() == null) {
            return;
        }

        Glide.with(context)
                .load(header.getBannerUrl())
                .apply(ViewUtil.glideOptions())
                .into(banner);
    }

    /**
     * GRTubeYou: the description line, or nothing.
     *
     * <p>Hidden rather than left blank. An empty row on screen reads as a row whose text failed to
     * arrive, which is a different and wrong thing to tell the viewer.
     */
    private void bindDescription(TextView view, ChannelHeader header) {
        bindOptionalLine(view, header != null ? header.getDescription() : null);
    }

    /**
     * GRTubeYou: the links line - the first link, then the suffix about the rest.
     *
     * <p>Shown only when there is at least a link. The suffix alone is not enough to draw a row:
     * "and 3 more links" with nothing before it would be a line about links that are not shown.
     *
     * <p>Not focusable and not clickable yet. The addresses are on there to be read; opening them
     * needs a real navigation and a browser, and a link that cannot be followed is worse than a
     * line of text - so this is deliberately text for now.
     */
    private void bindLinks(TextView view, ChannelHeader header) {
        String text = null;

        if (header != null && header.getFirstLink() != null) {
            String link = header.getFirstLink().trim();
            String suffix = header.getLinksSuffix();

            text = suffix != null && !suffix.trim().isEmpty()
                    ? link + "  ·  " + suffix.trim()
                    : link;
        }

        bindOptionalLine(view, text);
    }

    private void bindOptionalLine(TextView view, String text) {
        if (text == null || text.trim().isEmpty()) {
            view.setVisibility(View.GONE);
            return;
        }

        view.setText(text.trim());
        view.setVisibility(View.VISIBLE);
    }

    private void bindAvatar(Context context, ImageView avatar, Video channel, ChannelHeader header) {
        // GRTubeYou: the header's own avatar when it arrived, and the search card's otherwise.
        // The header is the better source - it is the largest the response offers - but it lands on a
        // later request, so the card's smaller one holds the place until then rather than the avatar
        // appearing late.
        String url = header != null && header.getAvatarUrl() != null
                ? header.getAvatarUrl()
                : channel != null ? channel.cardImageUrl : null;

        // The ring behind the picture is what separates it from the banner; without a picture the
        // ring alone would look like a loading state, so it goes too.
        if (url == null) {
            avatar.setVisibility(View.GONE);
            return;
        }

        avatar.setVisibility(View.VISIBLE);
        Glide.with(context)
                .load(url)
                .apply(ViewUtil.glideOptions())
                .into(avatar);
    }

    /**
     * GRTubeYou: the channel's NAME, which is its title - not its author field.
     *
     * <p>{@code author} is the wrong source and it was showing. For a channel,
     * {@code BaseMediaItem.getAuthor()} returns the second line of the card, and on the current
     * response that line is the byline: "@MrBeast • 520M subscribers". Measured on the emulator, the
     * heading read exactly that - the handle and the subscriber count, with no channel name anywhere
     * - and the line below it repeated the same string, because bindMeta was assembling the same
     * byline out of the same field a second time.
     *
     * <p>The name arrives separately, in the title, and YouTube puts it there: the TV client's
     * {@code lockupViewModel} carries {@code metadata.lockupMetadataViewModel.title} = "MrBeast"
     * beside a metadata block of "@MrBeast" and "520M subscribers".
     *
     * <p>The isChannel() guard is there because this presenter is also handed channels that were
     * never parsed as channels. For one of those the title is a video's title, and showing that as
     * the channel's name would be worse than showing nothing - so those fall back to author, which
     * is what this method used before.
     */
    private String resolveName(Video channel, ChannelHeader header) {
        // GRTubeYou: the header's own name first. It is the authoritative one - it comes from the
        // channel's page rather than from whatever a search card happened to say about it.
        if (header != null && header.getName() != null && !header.getName().trim().isEmpty()) {
            return header.getName().trim();
        }

        if (channel == null) {
            return null;
        }

        if (channel.isChannel()) {
            String title = channel.getTitle();

            if (title != null && !title.trim().isEmpty()) {
                return title.trim();
            }
        }

        return channel.author != null && !channel.author.trim().isEmpty() ? channel.author : null;
    }

    private void bindTitle(TextView title, String name) {
        if (name == null) {
            title.setVisibility(View.GONE);
            return;
        }

        title.setVisibility(View.VISIBLE);
        title.setText(name);
    }

    /**
     * GRTubeYou: the line under the name, which YouTube has already assembled.
     *
     * <p>This used to be rebuilt here from {@code author} and {@code subscriberCount}. That was
     * building the same byline twice from one field, and the measured result on the emulator was the
     * heading and the line under it showing an identical string - "@MrBeast • 520M subscribers" in
     * both. The channel's own card is the authority on this line: it is where the handle, the
     * subscriber count and the video count come from, and its delimiter is the one this locale uses.
     *
     * <p>The fallback keeps the old assembly for a channel whose card carried no second line, and the
     * equality check is the guard against the duplicate returning by that route.
     */
    private void bindMeta(TextView meta, Video channel, ChannelHeader header, String name) {
        String text = null;

        // GRTubeYou: the header's own line first, because it is the only source that has all three
        // parts. The search card's byline carries the handle and the subscriber count but not the
        // video count, and the reference shows "@handle • N подписчиков • N видео".
        if (header != null) {
            text = header.getMetadataLine();
        }

        if (text == null || text.trim().isEmpty()) {
            if (channel != null) {
                CharSequence byline = channel.getSecondTitleFull();

                if (byline != null && !byline.toString().trim().isEmpty()) {
                    text = byline.toString().trim();
                }
            }
        }

        if (text == null || Helpers.equals(text.trim(), name)) {
            text = assembleMeta(channel);
        }

        if (text == null || Helpers.equals(text.trim(), name)) {
            meta.setVisibility(View.GONE);
            return;
        }

        meta.setVisibility(View.VISIBLE);
        meta.setText(text.trim());
    }

    /**
     * GRTubeYou: joined with the separator only between present parts.
     *
     * <p>Writing "@ • 5 тыс." for a channel with no handle would be exactly the stray placeholder
     * the brief says to avoid, and the separator is the thing that shows it most obviously.
     */
    private String assembleMeta(Video channel) {
        if (channel == null) {
            return null;
        }

        StringBuilder sb = new StringBuilder();

        if (channel.author != null && channel.author.startsWith("@")) {
            sb.append(channel.author);
        }

        if (channel.subscriberCount != null && !channel.subscriberCount.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(" • ");
            }
            sb.append(channel.subscriberCount);
        }

        return sb.length() == 0 ? null : sb.toString();
    }

    private void bindSubscribe(TextView button, Video channel, ChannelHeroCallback hero) {
        // No channel, or no channel id: there is nothing to subscribe to, so no button.
        if (channel == null || channel.channelId == null || hero.onSubscribeClicked == null) {
            button.setVisibility(View.GONE);
            return;
        }

        button.setVisibility(View.VISIBLE);
        applySubscribeStyle(button, channel.isSubscribed);
        // The short forms, not subscribe_to_channel / subscribed_to_channel: those read
        // "Subscribe to the channel" / "Подписаться на канал" and are sized for a menu row.
        button.setText(channel.isSubscribed
                ? button.getContext().getString(R.string.channel_hero_subscribed)
                : button.getContext().getString(R.string.channel_hero_subscribe));

        button.setOnClickListener(v -> {
            if (!button.hasFocus()) {
                // Leanback only focuses a row when the remote moves onto it, so a click that did
                // not come through focus would otherwise be a click the user cannot see.
                button.requestFocus();
            }
            hero.onSubscribeClicked.onSubscribeClicked(channel);
        });

        button.setOnFocusChangeListener((v, hasFocus) -> applySubscribeStyle(button, channel.isSubscribed, hasFocus));
    }

    /**
     * GRTubeYou: white pill for "subscribe", dark pill for "subscribed", and a visible outline on
     * focus.
     *
     * <p>Focus is a change of colours, not a scale or a move. The brief asks for focus that is
     * noticeable but not aggressive, and - more importantly - that does not shift the layout: a
     * scaled button moves its neighbours and makes a grid of these jitter as the user scrolls.
     *
     * <p>Built in code because the three states share one shape and a selector would either
     * duplicate that shape three times or leave the focus state ambiguous.
     */
    private void applySubscribeStyle(TextView button, boolean isSubscribed) {
        applySubscribeStyle(button, isSubscribed, button.hasFocus());
    }

    private void applySubscribeStyle(TextView button, boolean isSubscribed, boolean hasFocus) {
        Context context = button.getContext();

        int fill;
        int text;
        int strokeWidth = 0;
        int strokeColor = 0;

        if (isSubscribed) {
            fill = ContextCompat.getColor(context, R.color.channel_hero_subscribed_bg);
            text = ContextCompat.getColor(context, R.color.channel_hero_subscribed_text);
        } else {
            fill = ContextCompat.getColor(context, R.color.channel_hero_subscribe);
            text = ContextCompat.getColor(context, R.color.channel_hero_subscribe_text);
        }

        if (hasFocus) {
            strokeWidth = Math.round(context.getResources().getDisplayMetrics().density * 3);
            fill = 0xFF61B7FF;
            text = 0xFF101010;
            strokeColor = 0xFFFFFFFF;
        }

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(context.getResources().getDisplayMetrics().density * 999);
        if (strokeWidth > 0) {
            drawable.setStroke(strokeWidth, strokeColor);
        }

        button.setBackground(drawable);
        button.setTextColor(text);
    }

    /**
     * GRTubeYou: clip the avatar to a circle.
     *
     * <p>No version guard: {@code clipToOutline} arrives at API 21 and the app's minSdk is 21, so
     * a guard here would be a check for a condition the app cannot run under. Same reasoning as
     * the channel pill's avatar in ChannelCardPresenter.
     */
    private void makeRound(ImageView imageView) {
        imageView.setClipToOutline(true);
        imageView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }
}