package com.liskovsoft.smartyoutubetv2.tv.ui.channel;

import android.os.Bundle;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.misc.CrashRestorer;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeaderPresenter.ChannelHeaderCallback;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeroPresenter.ChannelHeroCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelPills;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelTab;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

import java.util.ArrayList;
import java.util.List;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.MultipleRowsFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.ProgressBarManager;
import com.liskovsoft.googlecommon.common.helpers.YouTubeHelper;

public class ChannelFragment extends MultipleRowsFragment implements ChannelView {
    private static final String TAG = ChannelFragment.class.getSimpleName();
    private ChannelPresenter mChannelPresenter;
    private ProgressBarManager mProgressBarManager;
    private boolean mIsFragmentCreated;
    private CrashRestorer mCrashRestorer;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(null); // Real restore takes place in the presenter

        if (getContext() == null) {
            return;
        }

        mCrashRestorer = new CrashRestorer(getContext(), savedInstanceState);
        mIsFragmentCreated = true;
        mChannelPresenter = ChannelPresenter.instance(getContext());
        mChannelPresenter.setView(this);

        // GRTubeYou: the hero, between the search bar and the videos: where am I, what is this channel,
        // then what is on it. The row is built HERE and not by the presenter, because its type
        // lives in this module and ChannelPresenter is in common, which cannot see it.
        addHero(createHeroRow());

        mProgressBarManager = new ProgressBarManager();
        if (MainUIData.instance(getContext()).isChannelSearchBarEnabled()) {
            addHeader(new ChannelHeaderCallback() {
                @Override
                public void onSearchSettingsClicked() {
                    mChannelPresenter.onSearchSettingsClicked();
                }

                @Override
                public boolean onSearchSubmit(String query) {
                    return mChannelPresenter.onSearchSubmit(query);
                }

                @Override
                public String getChannelTitle() {
                    if (mChannelPresenter.getChannel() == null) {
                        return Helpers.startsWith(mChannelPresenter.getChannelId(), "@") ? mChannelPresenter.getChannelId() : null;
                    }

                    String author = mChannelPresenter.getChannel().getAuthor();
                    String title = mChannelPresenter.getChannel().getTitle();
                    String subs = mChannelPresenter.getChannel().subscriberCount;

                    return Helpers.toString(YouTubeHelper.createInfo(Helpers.firstNonNull(author, title), subs));
                }
            });
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        // Called when the activity is paused
        mCrashRestorer.persistHeaderIndex(outState, getPosition());
    }

    @Override
    public void onActivityCreated(@Nullable Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        if (getActivity() == null) {
            return;
        }

        // Don't move to onCreateView
        mProgressBarManager.setRootView((ViewGroup) getActivity().findViewById(android.R.id.content).getRootView());

        mChannelPresenter.onViewInitialized();
        
        // Restore state after crash
        mCrashRestorer.restoreHeader((idx, video) -> {
            setPosition(idx);
        });
        mCrashRestorer.restorePlayback();
    }

    @Override
    protected VideoGroupPresenter getMainPresenter() {
        return ChannelPresenter.instance(getContext());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mChannelPresenter.onViewDestroyed();
    }

    public void onFinish() {
        mChannelPresenter.onFinish();
    }

    /**
     * GRTubeYou: the channel page shows its content as grids, not horizontal strips.
     *
     * <p>AN OVERRIDE AND NOT A CALL, and that is the whole fix for a crash on every channel open.
     * This began as useVerticalGridRows(int), invoked from onCreate with a check that it must
     * happen before the adapter exists. super.onCreate() is what builds the adapter, so the check
     * threw IllegalStateException on the normal path and the app died the moment a channel was
     * pressed. The check was meant to make a programming mistake loud; it made correct code fatal.
     *
     * <p>Declaring the layout by override removes the timing question entirely - the base class
     * reads this while building the adapter, so there is no such moment as too early or too late.
     */
    @Override
    protected int getContentCardWidthResId() {
        return R.dimen.card_width;
    }

    /**
     * GRTubeYou: the hero's subscribe button was pressed.
     *
     * <p>Delegated to the presenter, which owns the service call and the "we do not know yet"
     * case. The fragment does not touch the service itself: VideoMenuPresenter already does exactly
     * this for the long-press menu, and a second implementation is a second place to be wrong.
     *
     * <p>The hero is re-added afterwards so the button reads the new state immediately, rather than
     * waiting for an update that may never arrive - the channel page has no reason to refresh
     * itself after a subscribe.
     */
    private void onHeroSubscribeClicked(Video channel) {
        mChannelPresenter.onHeroSubscribe(channel);
        addHero(createHeroRow());
    }

    /**
     * GRTubeYou: build the hero row from whatever the presenter currently knows.
     *
     * <p>Built even when there is no channel yet, so the row exists from the first frame and the
     * content rows do not move when the data arrives. An empty hero that gets filled in is better
     * than a hero that appears late: appearing late shifts every row on the screen.
     *
     * <p>THE TABS AND THE FILTERS GO IN HERE TOO. They were two rows of their own, and a row in a
     * rows fragment is a screen tall - so the page was four screens: search, hero, tabs, filters,
     * then the videos. The screenshot after beta24 showed the hero pushed off the top entirely and
     * the filters present in the view tree but nowhere on the screen. One row fixes that, and it is
     * why every arrival below now calls addHero and not a row of its own.
     */
    private ChannelHeroCallback createHeroRow() {
        ChannelHeroCallback hero = new ChannelHeroCallback();
        hero.channel = mChannelPresenter.getChannel();
        hero.onSubscribeClicked = this::onHeroSubscribeClicked;
        hero.tabs = createTabPills();
        hero.filters = createSortPills();
        return hero;
    }

    /**
     * GRTubeYou: the sort options, or null when the open tab has none.
     *
     * <p>Null rather than an empty set on purpose: the option list is empty both while the request is
     * in flight and for good on a tab that has none, and an empty row between the hero and the
     * videos is a band of dead space. A tab that has no sort options should show no filters.
     */
    @Nullable
    private List<MediaGroup> createSortOptions() {
        List<MediaGroup> options = mChannelPresenter.getSortOptions();

        return options == null || options.isEmpty() ? null : options;
    }

    /**
     * GRTubeYou: a sort pill was pressed.
     *
     * <p>The presenter does the work and then the row is rebuilt, so the chosen pill lights up at
     * once instead of waiting for whatever refresh might eventually notice.
     */
    /**
     * GRTubeYou: the channel's tabs, or null when it has none.
     *
     * <p>Null rather than an empty set for the same reason the sort options are: a row with no pills
     * is a band of dead space, and one more thing for the remote to cross for nothing.
     */
    @Nullable
    private List<ChannelTab> createTabs() {
        List<ChannelTab> tabs = mChannelPresenter.getChannelTabs();

        return tabs == null || tabs.isEmpty() ? null : tabs;
    }

    /**
     * GRTubeYou: the tabs as pills.
     *
     * <p>THE CLICK LOOKS UP IN THE LIST THAT WAS CURRENT AT BIND TIME, not in whatever the presenter
     * holds now. The pill only knows its own index; the titles it was laid out from and the list the
     * presenter would hand back a moment later are two lists, and only the first one knows which tab
     * that index named. Indexing the present would mean a tab press after the list changed picks a
     * different tab than the one under the remote.
     *
     * <p>Not an overload of the sort version: both take a List, so one method could not tell them
     * apart after erasure.
     */
    @Nullable
    private ChannelPills createTabPills() {
        List<ChannelTab> tabs = createTabs();

        if (tabs == null) {
            return null;
        }

        List<String> titles = new ArrayList<>();

        for (ChannelTab tab : tabs) {
            titles.add(tab.getTitle());
        }

        ChannelPills pills = new ChannelPills();
        pills.titles = titles;
        pills.selectedIndex = mChannelPresenter.getSelectedTabIndex();
        pills.onPillClicked = mChannelPresenter::onChannelTabSelected;
        return pills;
    }

    /**
     * GRTubeYou: the sort options as pills, under the tabs.
     */
    @Nullable
    private ChannelPills createSortPills() {
        List<MediaGroup> options = createSortOptions();

        if (options == null) {
            return null;
        }

        List<String> titles = new ArrayList<>();

        for (MediaGroup option : options) {
            titles.add(option.getTitle());
        }

        ChannelPills pills = new ChannelPills();
        pills.titles = titles;
        pills.selectedIndex = mChannelPresenter.getSortIndex();
        pills.onPillClicked = index -> {
            if (index >= 0 && index < options.size()) {
                onSortSelected(options.get(index));
            }
        };
        return pills;
    }

    /**
     * GRTubeYou: the tabs arrived, or the open tab changed.
     *
     * <p>Rebuilds the hero, which carries the tabs and the filters with it. The filters are rebuilt
     * at the same time because the options belong to the tab that is open, and the presenter drops
     * them on a tab change - so a leftover filter row would be offering to sort content it cannot
     * sort.
     */
    @Override
    public void onChannelTabsChanged() {
        addHero(createHeroRow());
    }

    private void onSortSelected(MediaGroup option) {
        mChannelPresenter.onSortSelected(option);
        addHero(createHeroRow());
    }

    @Override
    public void onResume() {
        super.onResume();

        if (!mIsFragmentCreated) {
            mChannelPresenter.onViewResumed();
        }

        mIsFragmentCreated = false;
    }

    @Override
    public void showProgressBar(boolean show) {
        if (show) {
            mProgressBarManager.show();
        } else {
            mProgressBarManager.hide();
        }
    }

    /**
     * GRTubeYou: the sorting options arrived.
     *
     * <p>Rebuilds the hero, which carries them with it. A channel tab with no sort options gets no
     * filters - not an empty row, which would be a band of dead space between the hero and the
     * videos and one more thing for the remote to travel through for nothing.
     */
    @Override
    public void onSortingOptionsChanged() {
        addHero(createHeroRow());
    }
}
