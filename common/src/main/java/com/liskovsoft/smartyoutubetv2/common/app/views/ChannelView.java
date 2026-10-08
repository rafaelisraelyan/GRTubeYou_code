package com.liskovsoft.smartyoutubetv2.common.app.views;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;

public interface ChannelView {
    void update(VideoGroup videoGroup);
    void setPosition(int index);
    void showProgressBar(boolean show);
    void clear();
    /**
     * GRTubeYou: the channel's sorting options have arrived or changed, so the sort row can be
     * built or rebuilt.
     *
     * <p>A separate call rather than another {@link #update} because the options are not video
     * content: pushing them through update would make them a row of videos. And not a field the
     * view polls either, because the options arrive after the view is already on screen and
     * nothing else would move the row into place.
     */
    void onSortingOptionsChanged();

    /**
     * GRTubeYou: the channel's tabs have arrived, or the open tab has changed.
     *
     * <p>One method rather than an argument because the view rebuilds the row from whatever
     * the presenter currently knows, and passing a list would let the two disagree - the row would
     * show tabs from the moment of the call while the presenter had already moved on.
     */
    void onChannelTabsChanged();

    /**
     * GRTubeYou: the channel's own header has arrived - banner, name, counts, description, links.
     *
     * <p>No arguments, for the same reason {@link #onChannelTabsChanged()} has none: the view reads
     * what it needs from the presenter, so a list the presenter has already replaced cannot be drawn
     * against. Passing the header as an argument would allow exactly that - a banner from the
     * previous channel arriving after the page had moved on to the next one.
     */
    void onChannelHeaderChanged();
}
