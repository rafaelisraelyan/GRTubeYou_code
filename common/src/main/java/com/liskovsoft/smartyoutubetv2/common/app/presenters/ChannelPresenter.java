package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelHeader;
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
    /** GRTubeYou: the open channel's tabs, and which one is open. */
    private final List<ChannelTab> mChannelTabs = new ArrayList<>();
    private int mSelectedTabIndex = -1;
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
    private int mOpenRequest;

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
            loadPage(-1);
        } else if (!mPendingGroups.isEmpty()) {
            getView().clear();
            for (List<MediaGroup> group : mPendingGroups) {
                updateRows(group);
            }
            mPendingGroups.clear();
        }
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
        resetChannel();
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
        return RxHelper.isAnyActionRunning(mScrollAction, mUpdateAction, mPageInfoAction, mSortRequest);
    }

    public static boolean canOpenChannel(Video item) {
        if (item == null) {
            return false;
        }

        return item.videoId != null || item.channelId != null || item.belongsToChannelUploads();
    }

    public void openChannel(Video item) {
        int request = ++mOpenRequest;
        extractChannelId(item, id -> {
            if (request == mOpenRequest && id != null) {
                item.channelId = id;
                showChannel(id, item);
            }
        });
    }

    public void openChannel(String channelId) {
        if (channelId != null) {
            showChannel(channelId, null);
        }
    }

    private void resetChannel() {
        ++mOpenRequest;
        disposeActions();
        RxHelper.disposeActions(mSubscribeAction);
        mChannel = null;
        mChannelId = null;
        mPendingGroups.clear();
        mChannelHeader = null;
        mChannelTabs.clear();
        mSelectedTabIndex = -1;
    }

    private void showChannel(String channelId, Video channel) {
        resetChannel();
        mChannelId = channelId;
        mChannel = channel;

        if (getView() != null) {
            loadPage(-1);
            // Fix double results. Prevent from doing the same in onViewInitialized()
            //mChannelId = null;
        }

        getViewManager().startView(ChannelView.class);
    }

    private boolean isCurrentChannel(Video channel) {
        return channel != null && channel == mChannel && channel.channelId != null
                && TextUtils.equals(channel.channelId, getChannelId());
    }

    public void onHeroSubscribe(Video channel) {
        if (!isCurrentChannel(channel) || RxHelper.isAnyActionRunning(mSubscribeAction)) {
            return;
        }

        MediaItemService service = YouTubeServiceManager.instance().getMediaItemService();
        String id = channel.channelId;
        Observable<Void> action;
        if (channel.isSynced || channel.isSubscribed || channel.isChannel() || !getSignInService().isSigned()) {
            action = subscriptionRequest(service, id, channel.isSubscribed);
        } else {
            MessageHelpers.showMessage(getContext(), getContext().getString(R.string.wait_data_loading));
            action = (channel.mediaItem != null ? service.getMetadataObserve(channel.mediaItem)
                    : service.getMetadataObserve(channel.videoId, channel.getPlaylistId(), channel.playlistIndex, channel.playlistParams))
                    .firstOrError().flatMapObservable(metadata -> {
                        if (!isCurrentChannel(channel) || !TextUtils.equals(id, metadata.getChannelId())) {
                            return Observable.error(new IllegalStateException("Channel changed"));
                        }
                        channel.sync(metadata);
                        return subscriptionRequest(service, id, channel.isSubscribed);
                    });
        }
        mSubscribeAction = action.subscribe(ignored -> {}, error -> {
            if (isCurrentChannel(channel)) {
                MessageHelpers.showMessage(getContext(), getContext().getString(R.string.channel_subscription_failed));
            }
        }, () -> {
            if (isCurrentChannel(channel) && TextUtils.equals(id, channel.channelId)) {
                channel.isSubscribed = !channel.isSubscribed;
                if (getView() != null) {
                    getView().onChannelHeaderChanged();
                }
                MessageHelpers.showMessage(getContext(), getContext().getString(
                        channel.isSubscribed ? R.string.subscribed_to_channel : R.string.unsubscribed_from_channel));
            }
        });
    }

    private Observable<Void> subscriptionRequest(MediaItemService service, String id, boolean subscribed) {
        return subscribed ? service.unsubscribeObserve(id) : service.subscribeObserve(id);
    }

    public String getChannelId() {
        return mChannelId != null ? mChannelId : mChannel != null ? mChannel.channelId : null;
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
        // Tab changes cancel page loads, but a subscription belongs to the whole channel.
        RxHelper.disposeActions(mUpdateAction, mScrollAction, mPageInfoAction);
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
                },
                () -> {
                    if (getView() != null) {
                        getView().showProgressBar(false);
                    }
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
        if (RxHelper.isAnyActionRunning(mScrollAction, mSortRequest)) {
            return;
        }

        if (getView() == null) {
            Log.e(TAG, "Can't continue group. The view is null.");
            return;
        }

        if (group == null || TextUtils.isEmpty(group.getNextPageKey())) {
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
                        () -> {
                            if (getView() != null) {
                                getView().showProgressBar(false);
                            }
                        }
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
        resetChannel();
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
        if (mSortOptions.isEmpty()) {
            return;
        }
        AppDialogPresenter dialog = AppDialogPresenter.instance(getContext());
        List<OptionItem> options = new ArrayList<>();
        for (MediaGroup group : mSortOptions) {
            options.add(UiOptionItem.from(group.getTitle(), item -> onSortSelected(group),
                    mSortIdx == options.size()));
        }
        dialog.appendRadioCategory(getContext().getString(R.string.search_sorting), options);
        dialog.showDialog();
    }

    private void loadPage(int index) {
        String channelId = getChannelId();
        if (channelId == null || getView() == null) {
            return;
        }
        String params = index < 0 ? null : mChannelTabs.get(index).getParams();
        disposeActions();
        mSelectedTabIndex = index;
        getView().clear();
        getView().onChannelTabsChanged();
        getView().showProgressBar(true);
        mPageInfoAction = getContentService().getChannelPageInfoObserve(channelId, params).subscribe(
                info -> {
                    if (getView() == null || !TextUtils.equals(channelId, getChannelId())) {
                        return;
                    }
                    if (index < 0) {
                        applyTabs(info.getTabs());
                        applyHeader(info.getHeader());
                    }
                    if (info.getGroups().isEmpty()) {
                        onPageEmpty(channelId, index);
                        return;
                    }
                    mSortOptions.addAll(info.getFilters());
                    mSortIdx = mSortOptions.isEmpty() ? -1 : 0;
                    getView().onSortingOptionsChanged();
                    updateRows(info.getGroups());
                },
                error -> {
                    Log.e(TAG, "loadPage: %s", error.getMessage());
                    onPageEmpty(channelId, index);
                });
    }

    private void onPageEmpty(String channelId, int index) {
        if (getView() == null || !TextUtils.equals(channelId, getChannelId())) {
            return;
        }
        if (index < 0) {
            // Keep the TV fallback for channels without a readable WEB landing page.
            updateRows(obtainChannelObservable(channelId));
        } else {
            getView().showProgressBar(false);
            MessageHelpers.showMessage(getContext(), R.string.nothing_found);
        }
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

    public void onChannelTabSelected(int index) {
        // OK may arrive after the focus timer has started loading the same tab.
        if (index == mSelectedTabIndex && RxHelper.isAnyActionRunning(mPageInfoAction)) {
            return;
        }
        if (index >= 0 && index < mChannelTabs.size()) {
            loadPage(index);
        }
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

        RxHelper.disposeActions(mSortRequest, mScrollAction);
        // A cancelled pagination request never runs its completion handler.
        if (getView() != null) {
            getView().showProgressBar(false);
        }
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
            RxHelper.disposeActions(mScrollAction);
            getView().showProgressBar(false);
            mSortIdx = index;
            getView().update(replace);
            if (getView() != null) {
                getView().onSortingOptionsChanged();
            }
        }, error -> Log.e(TAG, "applySorting error: %s", error.getMessage()));
    }

    public boolean onSearchSubmit(String query) {
        Observable<MediaGroup> search = getContentService().getChannelSearchObserve(getChannelId(), query);
        RxHelper.disposeActions(mUpdateAction, mPageInfoAction, mScrollAction, mSortRequest);
        getView().showProgressBar(false);
        mUpdateAction = search.subscribe(
                items -> {
                    if (getView() == null) {
                        return;
                    }

                    VideoGroup update = VideoGroup.from(items);

                    if (update.isEmpty()) {
                        MessageHelpers.showMessage(getContext(), R.string.nothing_found);
                        return;
                    }

                    RxHelper.disposeActions(mScrollAction);
                    mSortOptions.clear();
                    mSelectedTabIndex = -1;
                    getView().onChannelTabsChanged();
                    update.setId(112);
                    update.setPosition(0);
                    update.setAction(VideoGroup.ACTION_REPLACE);
                    getView().update(update);
                    getView().setPosition(0);
                },
                error -> Log.e(TAG, "onSearchSubmit error: %s", error.getMessage())
        );

        return true;
    }
}
