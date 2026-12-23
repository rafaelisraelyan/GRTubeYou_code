package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelHeader;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelPageInfo;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelTab;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.helpers.Helpers;
import android.text.TextUtils;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.VideoActionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.misc.BrowseProcessorManager;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadingManager;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

import java.util.ArrayList;
import java.util.List;

public class ChannelPresenter extends BasePresenter<ChannelView> implements VideoGroupPresenter {
    private static final String TAG = ChannelPresenter.class.getSimpleName();
    @SuppressLint("StaticFieldLeak")
    private static ChannelPresenter sInstance;
    private final BrowseProcessorManager mBrowseProcessor;
    private String mChannelId;
    private final List<List<MediaGroup>> mPendingGroups = new ArrayList<>();
    private Disposable mUpdateAction;
    private Disposable mScrollAction;
    /** GRTubeYou: the in-flight subscribe request from the channel hero's button, so a
     *  second press cancels the first instead of stacking two calls. */
    private Disposable mSubscribeAction;
    private int mSortIdx = -1;
    private Disposable mSortRequest;
    /**
     * GRTubeYou: the sorting options of the open channel's Videos tab, for the pills on the page.
     * Empty until they arrive, and empty for good on a tab that has none - in which case the pills
     * are not shown at all rather than shown empty.
     */
    private final List<MediaGroup> mSortOptions = new ArrayList<>();
    /** GRTubeYou: the in-flight request for those options, so a second channel cancels the first. */
    private Disposable mSortingAction;
    /** GRTubeYou: the open channel's tabs, and which one is open. */
    private final List<ChannelTab> mChannelTabs = new ArrayList<>();
    private int mSelectedTabIndex = -1;
    private Disposable mTabsAction;
    /**
     * GRTubeYou: what the channel says about itself. Null until the web-side request lands,
     * and null for good on a channel whose response carried none - the hero then falls back to what
     * the search card already gave it.
     */
    private ChannelHeader mChannelHeader;
    /**
     * GRTubeYou: the in-flight web request for the tabs and the header together, so a second
     * channel cancels the first.
     *
     * <p>Replaces two separate actions. One request, one action, one cancellation.
     */
    private Disposable mPageInfoAction;
    private Video mChannel;

    private interface OnChannelId {
        void onChannelId(String channelId);
    }

    public interface OnUploadsRow {
        void onUploadsRow(Observable<MediaGroup> row);
    }

    public ChannelPresenter(Context context) {
        super(context);
        mBrowseProcessor = new BrowseProcessorManager(getContext(), this::syncItem);
    }

    public static ChannelPresenter instance(Context context) {
        if (sInstance == null) {
            sInstance = new ChannelPresenter(context);
        }

        sInstance.setContext(context);

        return sInstance;
    }

    @Override
    public void onViewInitialized() {
        super.onViewInitialized();

        if (mChannelId != null) {
            getView().clear();
            updateRows(obtainChannelObservable(mChannelId));
        } else if (!mPendingGroups.isEmpty()) {
            getView().clear();
            for (List<MediaGroup> group : mPendingGroups) {
                updateRows(group);
            }
            mPendingGroups.clear();
        }

        // GRTubeYou: the tabs and the sort options, loaded once, whichever route got us here.
        //
        // They were called inside the first branch only, and a channel opened from search results
        // arrives by the second one - through mPendingGroups, not mChannelId. So on that path they
        // were never requested at all, and the rows were not merely invisible: they were absent
        // from the view tree, which is how it was found. A screenshot of a page whose tabs are
        // missing cannot tell you whether they failed to load or failed to draw; the view hierarchy
        // can, and it said channel_sort_container 0 and channel_hero_title 1.
        loadChannelPageInfo();
        loadSortingOptions();
    }

    @Override
    public void onViewDestroyed() {
        super.onViewDestroyed();
        disposeActions();
    }

    @Override
    public void onFinish() {
        super.onFinish();

        // Destroy the cache only (!) when user pressed back (e.g. wants to explicitly kill the activity)
        // Otherwise keep the cache to easily restore in case activity is killed by the system.
        mChannelId = null;
        mPendingGroups.clear();
        disposeActions();
    }

    @Override
    public void onVideoItemSelected(Video item) {
        // NOP
    }

    @Override
    public void onVideoItemClicked(Video item) {
        VideoActionPresenter.instance(getContext()).apply(item);
    }

    @Override
    public void onVideoItemLongClicked(Video item) {
        VideoMenuPresenter.instance(getContext()).showMenu(item);
    }

    @Override
    public void onScrollEnd(Video item) {
        if (item == null) {
            Log.e(TAG, "Can't scroll. Video is null.");
            return;
        }

        if (item.getGroup() == null) {
            Log.e(TAG, "Can't scroll. Video group is null.");
            return;
        }

        VideoGroup group = item.getGroup();

        Log.d(TAG, "onScrollEnd: Group title: " + group.getTitle());

        continueGroup(group);
    }

    @Override
    public boolean hasPendingActions() {
        return RxHelper.isAnyActionRunning(mScrollAction, mUpdateAction);
    }

    public static boolean canOpenChannel(Video item) {
        if (item == null) {
            return false;
        }

        return item.videoId != null || item.channelId != null || item.belongsToChannelUploads();
    }

    public void openChannel(Video item) {
        mChannel = item;
        extractChannelId(item, this::openChannel);
    }

    public void openChannel(String channelId) {
        if (channelId == null) {
            return;
        }

        disposeActions();

        mChannelId = channelId;

        // GRTubeYou: the header belongs to a channel, so it cannot outlive the switch. Left in
        // place it would paint the previous channel's banner and description over the new one
        // for as long as the new request took.
        mChannelHeader = null;

        if (getView() != null) {
            getView().clear();
            updateRows(obtainChannelObservable(channelId));
            // Fix double results. Prevent from doing the same in onViewInitialized()
            //mChannelId = null;
        }

        getViewManager().startView(ChannelView.class);
    }

    /**
     * GRTubeYou: the hero's subscribe button was pressed.
     *
     * <p>The same service call the long-press menu makes (VideoMenuPresenter.toggleSubscribe), and
     * for the same reason: one implementation of "subscribe" in the app rather than two.
     *
     * <p>The "do not know yet" branch is taken from there too. Until metadata has loaded, an
     * unsynced channel cannot be told apart from an unsubscribed one, and guessing would flip the
     * wrong way - so metadata is fetched and the action retried against the real state.
     *
     * <p>The hero ROW is built by the fragment, not here: the row type lives in the TV module and
     * this class is in common, and common cannot see it.
     */
    public void onHeroSubscribe(Video channel) {
        if (channel == null || channel.channelId == null) {
            return;
        }

        if (channel.isSynced || channel.isSubscribed || channel.isChannel()
                || (!getSignInService().isSigned() && channel.channelId != null)) {
            toggleSubscribe(channel);
        } else {
            MessageHelpers.showMessage(getContext(), getContext().getString(R.string.wait_data_loading));

            MediaServiceManager.instance().loadMetadata(channel, metadata -> {
                channel.sync(metadata);
                toggleSubscribe(channel);
            });
        }
    }

    private void toggleSubscribe(Video channel) {
        RxHelper.disposeActions(mSubscribeAction);

        MediaItemService mediaItemService = YouTubeServiceManager.instance().getMediaItemService();

        Observable<Void> observable = channel.isSubscribed ?
                mediaItemService.unsubscribeObserve(channel.channelId) :
                mediaItemService.subscribeObserve(channel.channelId);

        mSubscribeAction = RxHelper.execute(observable);

        channel.isSubscribed = !channel.isSubscribed;

        MessageHelpers.showMessage(getContext(), getContext().getString(
                !channel.isSubscribed ? R.string.unsubscribed_from_channel : R.string.subscribed_to_channel));
    }

    public String getChannelId() {
        return mChannel != null && mChannel.channelId != null ? mChannel.channelId : mChannelId;
    }

    public void setChannelId(String channelId) {
        mChannelId = channelId;
    }

    public Video getChannel() {
        return mChannel;
    }

    /**
     * GRTubeYou: what the channel says about itself, or null if that has not arrived (or never will).
     *
     * <p>Nullable on purpose rather than an empty object: the hero treats "no header" and "a header
     * with nothing in it" differently - the first keeps the name the search card supplied, and only
     * the second hides rows.
     */
    public ChannelHeader getChannelHeader() {
        return mChannelHeader;
    }

    public void setChannel(Video channel) {
        mChannel = channel;
    }

    private void disposeActions() {
        // mHeaderAction is here so that switching channel or tab abandons a header still in flight rather
        // than letting it land on a page it has nothing to do with. The channelId check inside
        // loadChannelHeader catches that too; this avoids spending the request at all.
        RxHelper.disposeActions(mUpdateAction, mScrollAction, mSortingAction, mSubscribeAction, mPageInfoAction);
        getServiceManager().disposeActions();
        RxHelper.disposeActions(mSortRequest);
        mSortOptions.clear();
        mSortIdx = -1;
        mBrowseProcessor.dispose();
    }

    private void updateRows(Observable<List<MediaGroup>> group) {
        Log.d(TAG, "updateRows: Start loading...");

        disposeActions();

        getView().showProgressBar(true);

        mUpdateAction = group
                .subscribe(
                        this::updateRows,
                        error -> {
                            Log.e(TAG, "updateRows error: %s", error.getMessage());
                            getView().showProgressBar(false);
                        }
                 );
    }

    public Observable<List<MediaGroup>> obtainChannelObservable(String channelId) {
        return getContentService().getChannelObserve(channelId);
    }

    public void updateRows(List<MediaGroup> mediaGroups) {
        if (getView() == null) { // starting from outside (e.g. MediaServiceManager)
            mChannelId = null;
            mPendingGroups.add(mediaGroups);
            getViewManager().startView(ChannelView.class);
            return;
        }

        // The view could be running in the background
        getViewManager().startView(ChannelView.class);

        for (MediaGroup mediaGroup : mediaGroups) {
            if (mediaGroup.getMediaItems() == null) {
                Log.e(TAG, "updateRowsHeader: MediaGroup is empty. Group Name: " + mediaGroup.getTitle());
                continue;
            }

            VideoGroup group = VideoGroup.from(mediaGroup);
            getView().update(group);
            mBrowseProcessor.process(group);
        }

        getView().showProgressBar(false);
    }

    private void continueGroup(VideoGroup group) {
        boolean scrollInProgress = mScrollAction != null && !mScrollAction.isDisposed();

        if (scrollInProgress) {
            return;
        }

        if (getView() == null) {
            Log.e(TAG, "Can't continue group. The view is null.");
            return;
        }

        if (group == null) {
            Log.e(TAG, "Can't continue group. The group is null.");
            return;
        }

        Log.d(TAG, "continueGroup: start continue group: " + group.getTitle());

        getView().showProgressBar(true);

        MediaGroup mediaGroup = group.getMediaGroup();

        mScrollAction = getContentService().continueGroupObserve(mediaGroup)
                .subscribe(
                        continueMediaGroup -> {
                            VideoGroup newGroup = VideoGroup.from(group, continueMediaGroup);
                            getView().update(newGroup);
                            mBrowseProcessor.process(newGroup);
                        },
                        error -> {
                            Log.e(TAG, "continueGroup error: %s", error.getMessage());
                            if (getView() != null) {
                                getView().showProgressBar(false);
                            }
                        },
                        () -> getView().showProgressBar(false)
                );
    }

    /**
     * Sort channel content: move Uploads on top.
     */
    private void moveToTopIfNeeded(List<MediaGroup> mediaGroups) {
        moveToTop(mediaGroups, R.string.playlists_row_name);
        moveToTop(mediaGroups, R.string.popular_uploads_row_name);
        moveToTop(mediaGroups, R.string.uploads_row_name);
        moveToTop(mediaGroups, R.string.live_now_row_name);
    }

    private void moveToTop(List<MediaGroup> mediaGroups, int rowNameResId) {
        if (rowNameResId <= 0) {
            return;
        }

        String rowName = getContext().getString(rowNameResId);

        List<MediaGroup> group = Helpers.removeIf(mediaGroups, value -> rowName.equals(value.getTitle()));

        if (group != null) {
            mediaGroups.addAll(0, group);
        }
    }

    public void clear() {
        if (getView() != null) {
            getView().clear();
        }
        mChannel = null;
        mChannelId = null;
    }

    private void extractChannelId(Video item, OnChannelId callback) {
        if (item != null) {
            if (item.channelId != null) {
                callback.onChannelId(item.channelId);
            } else if (item.videoId != null) {
                LoadingManager.showLoading(getContext(), true);
                getServiceManager().loadMetadata(item, metadata -> {
                    LoadingManager.showLoading(getContext(), false);
                    callback.onChannelId(metadata.getChannelId());
                    item.channelId = metadata.getChannelId();
                },
                e -> LoadingManager.showLoading(getContext(), false),
                () -> LoadingManager.showLoading(getContext(), false));
            } else if (item.belongsToChannelUploads()) {
                LoadingManager.showLoading(getContext(), true);
                // Maybe this is subscribed items view
                ChannelUploadsPresenter.instance(getContext())
                        .obtainGroup(item, group -> {
                            LoadingManager.showLoading(getContext(), false);
                            // Some uploads groups doesn't contain channel button.
                            // Use data from first item instead.
                            if (group.getChannelId() == null) {
                                List<MediaItem> mediaItems = group.getMediaItems();

                                // Filter collaborative items
                                MediaItem first = Helpers.findFirst(mediaItems, mediaItem -> Helpers.startsWith(mediaItem.getAuthor(), item.getAuthor()));

                                if (first == null && mediaItems != null && !mediaItems.isEmpty()) {
                                    first = mediaItems.get(0);
                                }

                                if (first != null) {
                                    extractChannelId(Video.from(first), callback);
                                }

                                return;
                            }

                            callback.onChannelId(group.getChannelId());
                            item.channelId = group.getChannelId();
                        },
                        e -> LoadingManager.showLoading(getContext(), false),
                        () -> LoadingManager.showLoading(getContext(), false));
            }
        }
    }

    public void onSearchSettingsClicked() {
        Observable<List<MediaGroup>> sorting = getContentService().getChannelSortingOptionsObserve(getChannelId());
        Disposable result = sorting.subscribe(
                items -> {
                    AppDialogPresenter dialogPresenter = AppDialogPresenter.instance(getContext());
                    List<OptionItem> options = new ArrayList<>();
                    int idx = 0;
                    for (MediaGroup group : items) {
                        final int tempIdx = idx;
                        options.add(UiOptionItem.from(group.getTitle(), item -> {
                            //dialogPresenter.closeDialog();
                            applySorting(tempIdx, group);
                        }, mSortIdx == idx));
                        idx++;
                    }
                    dialogPresenter.appendRadioCategory(getContext().getString(R.string.search_sorting), options);
                    dialogPresenter.showDialog();
                },
                error -> Log.e(TAG, "onSearchSettingsClicked error: %s", error.getMessage())
        );
    }

    /**
     * GRTubeYou: follow the continuation that came with a sorting option and swap the channel's
     * videos for the sorted ones.
     *
     * <p>One implementation, called from BOTH the long-press menu and the sort pills on the page.
     * They are the same action - "show this channel's videos in this order" - and having them as
     * two implementations would mean the row and the menu could disagree about what a click does.
     *
     * <p>The id 144 and position 0 are NOT arbitrary and NOT a guess: they are what the menu has
     * always used, copied exactly so that choosing "Popular" from either place produces an identical
     * screen. A different id would removeById a row that does not exist and leave the unsorted videos
     * underneath the sorted ones.
     */
    /**
     * GRTubeYou: fetch the sorting options once, so the page can show them straight away.
     *
     * <p>A failure here is swallowed on purpose and leaves the list empty. Sorting is a convenience,
     * not the page: if this request fails the user should still get their videos, exactly as they
     * did before this row existed. Logging it is enough - there is nothing to retry into, because
     * the only retry the user can trigger is a press on a pill, and there are no pills without this.
     */
    /**
     * GRTubeYou: fetch the channel's tabs.
     *
     * <p>A separate request from the videos, and that is not an oversight: the tabs only exist in
     * the web client's response. The tv client returns a flat list of sections for a channel with
     * no tab layer at all, so there is nothing to read them from on the call that loads the videos.
     *
     * <p>A failure leaves the list empty and the page simply has no tab row, which is what it did
     * before this existed. Sorting and the videos do not depend on it.
     */
    /**
     * GRTubeYou: fetch what the channel says about itself.
     *
     * <p>A separate request from the videos and from the tabs, and all three are needed: the tv
     * client's response carries neither the tab layer nor a channel header, so both of those come
     * from the web client, and the videos still have to come from the tv client to look the way this
     * app expects. The header is not merged into the tabs call even though both fetch the same
     * response, because they are wanted at different moments and one failing must not blank the other.
     *
     * <p>A failure leaves the previous header in place, which for a channel opened from search is
     * nothing at all - the hero then keeps the name and counts it already had from the search card.
     * That is the right failure: a banner that never loaded should not also cost the channel its name.
     */
    private void loadChannelPageInfo() {
        // getChannelId(), not the field: it falls back to the channel the rows gave us,
        // which is the only source of an id on the route where the page is opened from
        // search results. Reading the field here would return null on exactly that route
        // and quietly skip the load - the same bug one level down from where it was.
        String channelId = getChannelId();

        if (channelId == null) {
            return;
        }

        RxHelper.disposeActions(mPageInfoAction);
        mPageInfoAction = getContentService().getChannelPageInfoObserve(channelId).subscribe(
                info -> {
                    // The view may have moved on to another channel while this was in flight.
                    // Anything fetched for the previous channel would switch or relabel the wrong
                    // page.
                    if (!TextUtils.equals(channelId, getChannelId())) {
                        return;
                    }

                    if (info == null) {
                        // GRTubeYou: say so out loud.
                        //
                        // A failed read and a channel YouTube did not describe look IDENTICAL on
                        // screen - no tabs, no header, no name - and that is not an accident of my
                        // own observation, it is what the code does: both leave the previous values
                        // in place. Two reports came in saying the page was empty, and neither the
                        // reports nor the screenshots could say which case had happened.
                        //
                        // This is the line that makes the next one answerable, and it is why it logs
                        // the CHANNEL ID as well: "no header" is a different bug for a channel that
                        // has one on the website than for one that does not.
                        Log.d(TAG, "loadChannelPageInfo: no readable page info for channel %s", channelId);
                        return;
                    }

                    Log.d(TAG, "loadChannelPageInfo: channel %s, tabs=%s, header=%s", channelId,
                            info.getTabs() != null ? String.valueOf(info.getTabs().size()) : "null",
                            info.getHeader() != null && !info.getHeader().isEmpty() ? "yes" : "no");

                    // The two halves are applied SEPARATELY, and each one keeps what it had when the
                    // response carries nothing for it. That is deliberate and it is the reason the
                    // request is shared rather than merged at the presenter: a channel with no
                    // banner must not cost itself its tabs, and a channel YouTube did not describe
                    // must not cost itself the name the card the user pressed already gave us.
                    applyTabs(info.getTabs());
                    applyHeader(info.getHeader());
                },
                error -> Log.e(TAG, "loadChannelPageInfo error: %s", error.getMessage())
        );
    }

    private void applyTabs(List<ChannelTab> items) {
        // Null means the response had no tab layer, which is different from a channel that has no
        // tabs. Clearing on null would make a failed read look like a deliberate empty row.
        if (items == null) {
            return;
        }

        mChannelTabs.clear();

        for (ChannelTab tab : items) {
            if (tab != null && tab.getTitle() != null && tab.getParams() != null) {
                mChannelTabs.add(tab);
            }
        }

        // GRTubeYou: the first tab is the open one, not "none".
        //
        // It was -1 here, which is true and useless: it said "nothing is selected", and
        // the view then drew every section in the inactive colour with no rule under any
        // of them - measured on the emulator, six grey labels and nothing lit. Which tab
        // is open is knowable without asking anyone: the content on screen came from
        // getChannelObserve(channelId) with NO params, and that is precisely what tab
        // zero asks for. So zero is not a guess, it is the request already in flight.
        mSelectedTabIndex = mChannelTabs.isEmpty() ? -1 : 0;

        if (getView() != null) {
            getView().onChannelTabsChanged();
        }
    }

    private void applyHeader(ChannelHeader header) {
        // Null or empty means the response had no header we recognise. Keeping whatever we had
        // is deliberate: replacing a working heading with a blank one would be a
        // visible regression caused by a field that was never there.
        if (header == null || header.isEmpty()) {
            return;
        }

        mChannelHeader = header;

        if (getView() != null) {
            getView().onChannelHeaderChanged();
        }
    }

    /** GRTubeYou: the channel's tabs, empty when they are not known or there are none. */
    public List<ChannelTab> getChannelTabs() {
        return mChannelTabs;
    }

    /** GRTubeYou: which tab is open, -1 when the page is showing the channel rather than a tab. */
    public int getSelectedTabIndex() {
        return mSelectedTabIndex;
    }

    /**
     * GRTubeYou: a tab pill was pressed.
     *
     * <p>The tab's own opaque parameter is what gets requested - YouTube has no tab id, only that
     * string, and decoding or rebuilding it would silently load a different tab. It is carried on a
     * Video purely as a carrier: getChannelObserve(MediaItem) already reads params from an item, so
     * this reuses the public interface rather than adding a method that takes a String.
     *
     * <p>The rows are cleared first, because tabs show entirely different content - a grid of
     * videos against a list of playlists - and leaving the old rows underneath would mix them.
     * Clearing re-inserts the hero and the tab row, so the page does not lose its header.
     *
     * <p>The sort options are dropped rather than carried over: they belong to the tab that was
     * open, and showing the previous tab's options over the new tab's content would offer a choice
     * that sorts nothing. They are requested again for the new tab.
     */
    public void onChannelTabSelected(int index) {
        if (index < 0 || index >= mChannelTabs.size()) {
            return;
        }

        ChannelTab tab = mChannelTabs.get(index);
        mSelectedTabIndex = index;

        mSortOptions.clear();
        mSortIdx = -1;

        if (getView() == null) {
            return;
        }

        getView().clear();
        updateRows(getContentService().getChannelObserve(getChannelId(), tab.getParams()));
        loadSortingOptions();

        if (getView() != null) {
            getView().onChannelTabsChanged();
        }
    }
    private void loadSortingOptions() {
        // getChannelId(), not the field: it falls back to the channel the rows gave us,
        // which is the only source of an id on the route where the page is opened from
        // search results. Reading the field here would return null on exactly that route
        // and quietly skip the load - the same bug one level down from where it was.
        String channelId = getChannelId();

        if (channelId == null) {
            return;
        }
        RxHelper.disposeActions(mSortingAction);
        mSortingAction = getContentService().getChannelSortingOptionsObserve(channelId).subscribe(
                items -> {
                    // The view may have moved to another channel while the request was in flight.
                    // Applying options fetched for the previous channel would sort the wrong videos,
                    // so they are dropped rather than shown.
                    if (!TextUtils.equals(channelId, getChannelId())) {
                        return;
                    }

                    mSortOptions.clear();

                    if (items != null) {
                        for (MediaGroup item : items) {
                            if (item != null) {
                                mSortOptions.add(item);
                            }
                        }
                    }

                    mSortIdx = -1;

                    if (getView() != null) {
                        getView().onSortingOptionsChanged();
                    }
                },
                error -> Log.e(TAG, "loadSortingOptions error: %s", error.getMessage())
        );
    }

    /** GRTubeYou: the options for the sort row, empty when the open tab has none. */
    public List<MediaGroup> getSortOptions() {
        return mSortOptions;
    }

    /** GRTubeYou: which option is active, -1 when none has been chosen yet. */
    public int getSortIndex() {
        return mSortIdx;
    }

    /**
     * GRTubeYou: a sort pill was pressed.
     *
     * <p>Thin on purpose: it looks the option up in the list it came from, so the row cannot pass a
     * group that was never one of the offered options, and then does exactly what the menu does.
     */
    public void onSortSelected(MediaGroup option) {
        if (option == null) {
            return;
        }

        int index = mSortOptions.indexOf(option);

        if (index >= 0) {
            applySorting(index, option);
        }
    }

    private void applySorting(int index, MediaGroup group) {
        if (group == null) {
            return;
        }

        RxHelper.disposeActions(mSortRequest);
        Observable<MediaGroup> continuation = getContentService().continueGroupObserve(group);

        mSortRequest = continuation.subscribe(mediaGroup -> {
            if (getView() == null) {
                return;
            }

            VideoGroup replace = VideoGroup.from(mediaGroup);
            replace.setId(144);
            replace.setPosition(0);
            replace.setAction(VideoGroup.ACTION_REPLACE);
            if (replace.isEmpty()) {
                return;
            }
            mSortIdx = index;
            getView().update(replace);
            if (getView() != null) {
                getView().onSortingOptionsChanged();
            }
        }, error -> Log.e(TAG, "applySorting error: %s", error.getMessage()));
    }

    public boolean onSearchSubmit(String query) {
        Observable<MediaGroup> search = getContentService().getChannelSearchObserve(getChannelId(), query);
        Disposable result = search.subscribe(
                items -> {
                    if (getView() == null) {
                        return;
                    }

                    VideoGroup update = VideoGroup.from(items);

                    if (update.isEmpty()) {
                        MessageHelpers.showMessage(getContext(), R.string.nothing_found);
                        return;
                    }

                    update.setId(112);
                    update.setPosition(0);
                    update.setAction(VideoGroup.ACTION_REPLACE);
                    getView().update(update);
                    getView().setPosition(1);
                },
                error -> Log.e(TAG, "onSearchSubmit error: %s", error.getMessage())
        );

        return true;
    }
}
