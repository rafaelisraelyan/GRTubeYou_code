package com.liskovsoft.smartyoutubetv2.tv.ui.channel;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import android.view.ViewTreeObserver;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.leanback.widget.OnItemViewClickedListener;
import androidx.leanback.widget.OnItemViewSelectedListener;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;
import androidx.leanback.widget.VerticalGridView;

import com.liskovsoft.googlecommon.common.helpers.YouTubeHelper;
import com.liskovsoft.mediaserviceinterfaces.data.ChannelTab;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.misc.CrashRestorer;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.adapter.VideoGroupObjectAdapter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeaderPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeaderPresenter.ChannelHeaderCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeroPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeroPresenter.ChannelHeroCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelPills;
import com.liskovsoft.smartyoutubetv2.tv.presenter.CustomVerticalGridPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ShortsCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.VideoCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.base.OnItemLongPressedListener;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.GridFragmentHelper;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.ProgressBarManager;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

import java.util.ArrayList;
import java.util.List;

/** Channel tabs stay visible while the grid has focus. */
public class ChannelFragment extends Fragment implements ChannelView {
    private static final String TAG = ChannelFragment.class.getSimpleName();

    private ChannelPresenter mChannelPresenter;
    private ProgressBarManager mProgressBarManager;
    private boolean mIsFragmentCreated;
    private CrashRestorer mCrashRestorer;

    private ViewGroup mHeaderZone;
    private ViewGroup mHeroZone;
    private ViewGroup mContentZone;

    private final ViewTreeObserver.OnGlobalFocusChangeListener mFocusListener =
            (oldFocus, newFocus) -> updateHeaderVisibility();

    private Presenter.ViewHolder mHeaderHolder;
    private Presenter.ViewHolder mHeroHolder;

    private CustomVerticalGridPresenter mGridPresenter;
    private Presenter.ViewHolder mGridHolder;
    private VerticalGridView mContentGrid;
    private VideoGroupObjectAdapter mContentAdapter;

    private HeaderBinder mHeaderBinder;
    private HeroBinder mHeroBinder;

    private VideoCardPresenter mCardPresenter;
    private ShortsCardPresenter mShortsPresenter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_channel, container, false);

        mHeaderZone = root.findViewById(R.id.channel_header_zone);
        mHeroZone = root.findViewById(R.id.channel_hero_zone);
        mContentZone = root.findViewById(R.id.channel_content_zone);

        return root;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (getContext() == null) {
            return;
        }

        mCrashRestorer = new CrashRestorer(getContext(), savedInstanceState);
        mIsFragmentCreated = true;
        mChannelPresenter = ChannelPresenter.instance(getContext());
        mChannelPresenter.setView(this);

        mProgressBarManager = new ProgressBarManager();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (getActivity() == null) {
            return;
        }

        mProgressBarManager.setRootView(
                (ViewGroup) getActivity().findViewById(android.R.id.content).getRootView());

        // GRTubeYou: the two fixed zones, built once and never rebuilt on a tab change. That is the
        // whole reason the page stopped jumping.
        mountHeader();
        mountHero();
        mountContent();

        mChannelPresenter.onViewInitialized();

        mCrashRestorer.restoreHeader((idx, video) -> setPosition(idx));
        mCrashRestorer.restorePlayback();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        // Called when the activity is paused
        mCrashRestorer.persistHeaderIndex(outState, getPosition());
    }

    /**
     * GRTubeYou: a presenter that hands over its bare row view, with no RowContainerView around it.
     *
     * <p>RowPresenter.onCreateViewHolder ALWAYS wraps the row in a RowContainerView here -
     * {@code needsRowContainerView()} is final and its constructor leaves mHeaderPresenter non-null,
     * so the condition can never be false. That wrapper inflates lb_row_container, whose header dock
     * carries {@code ?attr/rowHeaderDockStyle}, and the dock's own spacing landed as a 102px band of
     * empty black above the channel banner - measured, and the reason the hero zone was 688px tall
     * with a 100px hole in it.
     *
     * <p>createRowViewHolder and initializeRowViewHolder are protected, so a subclass can reach them.
     * initializeRowViewHolder is not optional: onCreateViewHolder throws
     * IllegalStateException("super.initializeRowViewHolder() must be called") if it has not run.
     */
    private static final class HeroBinder extends ChannelHeroPresenter {
        ViewHolder createRow(ViewGroup parent) {
            ViewHolder vh = createRowViewHolder(parent);
            initializeRowViewHolder(vh);
            return vh;
        }
    }

    private static final class HeaderBinder extends ChannelHeaderPresenter {
        ViewHolder createRow(ViewGroup parent) {
            ViewHolder vh = createRowViewHolder(parent);
            initializeRowViewHolder(vh);
            return vh;
        }
    }

    /**
     * GRTubeYou: the search bar in the top zone, once.
     *
     * <p>Skipped entirely when the user has the channel search bar switched off - an absent bar must
     * take no space, and a gone-but-present one would leave a 114dp band of nothing.
     */
    private void mountHeader() {
        mHeaderZone.removeAllViews();

        if (!MainUIData.instance(requireContext()).isChannelSearchBarEnabled()) {
            mHeaderZone.setVisibility(View.GONE);
            return;
        }

        mHeaderBinder = new HeaderBinder();

        // parent = the zone, so the presenter measures against the zone rather than against the
        // screen. That is what keeps the bar's height the bar's own.
        mHeaderHolder = mHeaderBinder.createRow(mHeaderZone);
        mHeaderZone.addView(mHeaderHolder.view);
        // Sorting is available directly below the tabs.
        mHeaderHolder.view.findViewById(R.id.search_settings_orb).setVisibility(View.GONE);

        mHeaderBinder.onBindViewHolder(mHeaderHolder, createHeaderCallback());

        // On TV reaching the editor with the D-pad is separate from starting input.
        EditText editor = mHeaderZone.findViewById(R.id.lb_search_text_editor);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            editor.setShowSoftInputOnFocus(false);
        }
        editor.setOnFocusChangeListener((v, focused) -> {
            if (!focused) {
                Helpers.hideKeyboard(v.getContext(), v);
            }
        });
        editor.setOnKeyListener((v, key, event) -> {
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    Helpers.showKeyboardAlt(v.getContext(), v);
                }
                return true;
            }
            return false;
        });
        editor.setOnClickListener(v -> Helpers.showKeyboardAlt(v.getContext(), v));
    }

    private ChannelHeaderCallback createHeaderCallback() {
        return new ChannelHeaderCallback() {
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
                    return Helpers.startsWith(mChannelPresenter.getChannelId(), "@")
                            ? mChannelPresenter.getChannelId()
                            : null;
                }

                String author = mChannelPresenter.getChannel().getAuthor();
                String title = mChannelPresenter.getChannel().getTitle();
                String subs = mChannelPresenter.getChannel().subscriberCount;

                return Helpers.toString(YouTubeHelper.createInfo(Helpers.firstNonNull(author, title), subs));
            }
        };
    }

    /**
     * GRTubeYou: the hero - banner, avatar, name, tabs, sort options - in the second zone.
     *
     * <p>Rebound, not rebuilt, on a tab or sort change: the view instance is the one created here,
     * so its height and position are fixed for the lifetime of the screen.
     */
    private void mountHero() {
        // GRTubeYou: created ONCE, added ONCE. A previous version called removeAllViews() here and
        // only re-added the view inside the "holder is null" branch - so the second call, the one
        // that re-binds the hero when the channel arrives, REMOVED the hero and left the zone empty.
        // Measured: the zone had no node in the view tree at all and the content area started right
        // under the search bar, at y=228.
        //
        // Re-binding is all a later call has to do. The view instance stays the same, which is the
        // point: the zone's height and the hero's position are then fixed for the screen's lifetime.
        if (mHeroHolder == null) {
            mHeroBinder = new HeroBinder();
            mHeroHolder = mHeroBinder.createRow(mHeroZone);
            mHeroZone.addView(mHeroHolder.view);
        }

        mHeroBinder.onBindViewHolder(mHeroHolder, createHeroRow());
        connectHeaderFocus();
        updateHeaderVisibility();
    }

    private void connectHeaderFocus() {
        View subscribe = mHeroZone.findViewById(R.id.channel_hero_subscribe);
        ViewGroup tabs = mHeroZone.findViewById(R.id.channel_tabs_container);
        boolean available = subscribe.getVisibility() == View.VISIBLE;
        int selected = Math.max(0, mChannelPresenter.getSelectedTabIndex());
        View target = tabs.getChildAt(selected);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View tab = tabs.getChildAt(i);
            tab.setId(View.generateViewId());
            tab.setNextFocusUpId(available ? subscribe.getId() : View.NO_ID);
        }
        int tabId = target != null ? target.getId() : View.NO_ID;
        // Moving back up from a sort control should keep the current section open.
        ViewGroup filters = mHeroZone.findViewById(R.id.channel_filters_container);
        for (int i = 0; i < filters.getChildCount(); i++) {
            filters.getChildAt(i).setNextFocusUpId(tabId);
        }
        subscribe.setNextFocusDownId(tabId);
        if (mHeaderZone.getVisibility() == View.VISIBLE) {
            subscribe.setNextFocusUpId(R.id.lb_search_text_editor);
            int downId = available ? subscribe.getId() : tabId;
            for (int id : new int[]{R.id.lb_search_text_editor, R.id.lb_search_bar_speech_orb,
                    R.id.lb_search_bar_search_orb}) {
                mHeaderZone.findViewById(id).setNextFocusDownId(downId);
            }
        }
    }

    private ChannelHeroCallback createHeroRow() {
        ChannelHeroCallback hero = new ChannelHeroCallback();
        hero.channel = mChannelPresenter.getChannel();
        hero.header = mChannelPresenter.getChannelHeader();
        hero.onSubscribeClicked = this::onHeroSubscribeClicked;
        hero.tabs = createTabPills();
        hero.filters = createSortPills();
        return hero;
    }

    /**
     * GRTubeYou: the content area - the only scrolling part of the page.
     *
     * <p>The grid is created by its presenter rather than constructed here, for the reason in the
     * class comment: in this Leanback the view has no setAdapter and the adapter does not even extend
     * {@code Adapter}, so a hand-built {@code VerticalGridView} could not be given data at all.
     *
     * <p>The card layout is {@code lb_vertical_grid_row}, the same one beta25 used, so the card
     * geometry is unchanged and step 1 is about the shell only.
     */
    private void mountContent() {
        mContentZone.removeAllViews();

        mCardPresenter = new VideoCardPresenter();
        mShortsPresenter = new ShortsCardPresenter();

        mGridPresenter = new CustomVerticalGridPresenter(R.layout.lb_vertical_grid_row, R.id.row_content);

        // GRTubeYou: the column count is set on the PRESENTER, not on the view - and it must be set
        // before onCreateViewHolder, or the presenter throws
        // IllegalStateException("Number of columns must be set") from initializeGridViewHolder.
        // Measured on the emulator: 4 columns at 1920px and density 2.0, the same as the home screen
        // and the same as beta25 shipped.
        //
        // The number comes from the available WIDTH, through the same helper the home screen uses -
        // not from a device class. A "is this a TV" branch would give a different answer for the same
        // width and would be wrong the moment the window is resized.
        mGridPresenter.setNumberOfColumns(Math.max(
                GridFragmentHelper.getMaxColsNum(requireContext(), R.dimen.card_width,
                        MainUIData.instance(requireContext()).getVideoGridScale()), 1));

        mGridPresenter.setOnItemViewClickedListener(new OnItemViewClickedListener() {
            @Override
            public void onItemClicked(Presenter.ViewHolder itemViewHolder, Object item,
                                      RowPresenter.ViewHolder rowViewHolder, Row row) {
                if (item instanceof Video) {
                    mChannelPresenter.onVideoItemClicked((Video) item);
                }
            }
        });

        mGridPresenter.setOnItemViewSelectedListener(new OnItemViewSelectedListener() {
            @Override
            public void onItemSelected(Presenter.ViewHolder itemViewHolder, Object item,
                                       RowPresenter.ViewHolder rowViewHolder, Row row) {
                if (item instanceof Video) {
                    mChannelPresenter.onVideoItemSelected((Video) item);
                    checkScrollEnd((Video) item);
                }
            }
        });

        // Long press belongs on the CARD presenter, not on the grid presenter - the same split
        // VideoGridFragment uses on the home screen. The listener is the project's own
        // tv.presenter.base.OnItemLongPressedListener, two arguments; there is no leanback one.
        mCardPresenter.setOnItemViewLongPressedListener(new OnItemLongPressedListener() {
            @Override
            public void onItemLongPressed(Presenter.ViewHolder itemViewHolder, Object item) {
                if (item instanceof Video) {
                    mChannelPresenter.onVideoItemLongClicked((Video) item);
                }
            }
        });

        mGridHolder = mGridPresenter.onCreateViewHolder(mContentZone);
        mContentGrid = mGridHolder.view instanceof VerticalGridView
                ? (VerticalGridView) mGridHolder.view
                : null;

        if (mContentGrid != null) {
            // The Leanback style reserves space for a browse sidebar and a title.
            // Keep the side margins inside the viewport so the focused card can scale into them.
            int side = getResources().getDimensionPixelSize(R.dimen.channel_hero_padding);
            int vertical = Math.round(16 * getResources().getDisplayMetrics().density);
            mContentGrid.setClipToPadding(false);
            mContentGrid.setPadding(side, vertical, side, vertical);
            mContentGrid.setWindowAlignment(VerticalGridView.WINDOW_ALIGN_LOW_EDGE);
            mContentGrid.setWindowAlignmentOffsetPercent(0);
            mContentGrid.setWindowAlignmentOffset(vertical);
            mContentGrid.setItemAlignmentOffsetPercent(0);
        }
        mContentZone.addView(mGridHolder.view, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mContentZone.getViewTreeObserver().addOnGlobalFocusChangeListener(mFocusListener);

        // An empty adapter so the grid is measurable and the listeners are attached before the first
        // group arrives; update() replaces it with the real one.
        mContentAdapter = new VideoGroupObjectAdapter(mCardPresenter);
        bindContentAdapter();
    }

    private void updateHeaderVisibility() {
        if (mHeroHolder == null) {
            return;
        }
        View root = mHeroHolder.view;
        boolean browsing = mContentZone.hasFocus() || root.findViewById(R.id.channel_filters_container).hasFocus();
        boolean hasBanner = mChannelPresenter.getChannelHeader() != null
                && mChannelPresenter.getChannelHeader().getBannerUrl() != null;
        root.findViewById(R.id.channel_hero_banner).setVisibility(
                !browsing && hasBanner && (mChannelPresenter.getSelectedTabIndex() <= 0 || mHeaderZone.hasFocus()) ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.channel_hero_identity).setVisibility(
                !browsing && hasChannelInHero() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        mContentZone.getViewTreeObserver().removeOnGlobalFocusChangeListener(mFocusListener);
        mHeroHolder = null;
        super.onDestroyView();
    }

    /**
     * GRTubeYou: hand the adapter to the presenter, which is what actually feeds the grid.
     */
    private void bindContentAdapter() {
        if (mGridPresenter != null && mGridHolder != null) {
            mGridPresenter.onBindViewHolder(mGridHolder, mContentAdapter);
        }
    }

    /**
     * GRTubeYou: ask the presenter for more when the selection nears the end of the adapter.
     *
     * <p>Carried over in shape from the rows fragment it replaces, down to passing the adapter's own
     * last item rather than the selected one: {@code ROW_SCROLL_CONTINUE_NUM} entries at the end
     * cannot all be selected, so waiting for the selected one would stop loading a few items early.
     */
    private void checkScrollEnd(Video item) {
        if (mContentAdapter == null) {
            return;
        }

        int index = mContentAdapter.indexOf(item);

        if (index != -1) {
            int size = mContentAdapter.size();

            if (index > (size - ViewUtil.ROW_SCROLL_CONTINUE_NUM)) {
                mChannelPresenter.onScrollEnd((Video) mContentAdapter.get(size - 1));
            }
        }
    }

    private void onHeroSubscribeClicked(Video channel) {
        mChannelPresenter.onHeroSubscribe(channel);
        mountHero();
    }

    @Nullable
    private ChannelPills createTabPills() {
        List<ChannelTab> tabs = mChannelPresenter.getChannelTabs();

        if (tabs == null || tabs.isEmpty()) {
            return null;
        }

        List<String> titles = new ArrayList<>();

        for (ChannelTab tab : tabs) {
            titles.add(channelTabTitle(tab));
        }

        ChannelPills pills = new ChannelPills();
        pills.titles = titles;
        pills.selectedIndex = mChannelPresenter.getSelectedTabIndex();
        pills.onPillClicked = index -> {
            if (index != mChannelPresenter.getSelectedTabIndex() ||
                    mContentAdapter == null || mContentAdapter.size() == 0) {
                mChannelPresenter.onChannelTabSelected(index);
            }
        };
        // GRTubeYou: text with a rule, not a chip. See ChannelPills.Style.
        pills.style = ChannelPills.Style.TAB;
        return pills;
    }

    private String channelTabTitle(ChannelTab tab) {
        String language = getResources().getConfiguration().locale.getLanguage();
        if ("ru".equals(language) || "en".equals(language)) {
            // WEB tab params start with the encoded section name. The suffix varies by request.
            String params = tab.getParams();
            if (params.startsWith("EghmZWF0dXJlZ")) return getString(R.string.header_home);
            if (params.startsWith("EgZ2aWRlb3")) return getString(R.string.channel_tab_videos);
            if (params.startsWith("EgZzaG9ydH")) return getString(R.string.header_shorts);
            if (params.startsWith("EglwbGF5bGlzdH")) return getString(R.string.header_playlists);
        }
        return tab.getTitle();
    }

    @Nullable
    private ChannelPills createSortPills() {
        List<MediaGroup> options = mChannelPresenter.getSortOptions();

        if (options == null || options.isEmpty()) {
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

    private void onSortSelected(MediaGroup option) {
        mChannelPresenter.onSortSelected(option);
    }

    @Override
    public void onChannelTabsChanged() {
        mountHero();
    }

    @Override
    public void onChannelHeaderChanged() {
        // Same one call as the tabs and the sort options: the hero is one row, and mountHero
        // re-binds it in place rather than rebuilding the zone, so the banner arriving a moment
        // after the name does not move anything that was already on screen.
        mountHero();
    }

    @Override
    public void onSortingOptionsChanged() {
        mountHero();
    }

    @Override
    public void update(VideoGroup group) {
        if (group == null || group.isEmpty() || mGridPresenter == null) {
            return;
        }

        if (mContentAdapter != null && mContentAdapter.size() > 0) {
            switch (group.getAction()) {
                case VideoGroup.ACTION_SYNC:
                    mContentAdapter.sync(group);
                    return;
                case VideoGroup.ACTION_REMOVE:
                    mContentAdapter.remove(group);
                    return;
                case VideoGroup.ACTION_REMOVE_AUTHOR:
                    mContentAdapter.removeAuthor(group);
                    return;
                case VideoGroup.ACTION_APPEND:
                case VideoGroup.ACTION_PREPEND:
                    mContentAdapter.add(group);
                    return;
            }
        }
        if (mContentGrid != null) {
            int width = group.isShorts() ? R.dimen.shorts_card_width : R.dimen.card_width;
            mContentGrid.setNumColumns(Math.max(1, GridFragmentHelper.getMaxColsNum(
                    requireContext(), width, MainUIData.instance(requireContext()).getVideoGridScale())));
        }
        mContentAdapter = new VideoGroupObjectAdapter(group,
                group.isShorts() ? mShortsPresenter : mCardPresenter);
        bindContentAdapter();

        // GRTubeYou: THE HERO IS RE-BOUND HERE, and it has to be.
        //
        // The zones are built in onViewCreated, which runs BEFORE onViewInitialized() asks for the
        // channel - so the first mountHero() has no channel and binds an empty hero. In beta25 that
        // was invisible: the hero was a row in the rows adapter, and the adapter re-bound its visible
        // rows as soon as the content arrived. There is no adapter here any more, so nothing re-binds
        // the hero and it stayed blank - measured on the emulator as a black band where the banner,
        // the avatar and the tabs should be.
        //
        // The first group to arrive is proof the channel is known, which is the same signal the old
        // adapter used, and the re-bind is a no-op afterwards because the hero then has a channel.
        if (mHeroHolder != null && mHeroHolder.view.findViewById(R.id.channel_hero_title) != null
                && !hasChannelInHero()) {
            mountHero();
        }
    }

    /**
     * GRTubeYou: whether the hero on screen already has a channel in it.
     *
     * <p>Read from the bound title rather than from a flag, so it cannot disagree with what is
     * actually drawn: an empty hero hides the title view, a filled one shows it.
     */
    private boolean hasChannelInHero() {
        if (mHeroHolder == null) {
            return false;
        }

        View title = mHeroHolder.view.findViewById(R.id.channel_hero_title);

        return title != null && title.getVisibility() == View.VISIBLE;
    }

    @Override
    public void clear() {
        if (mGridPresenter != null && mGridHolder != null) {
            mContentAdapter = null;
            mGridPresenter.onUnbindViewHolder(mGridHolder);
        }

        setPosition(0);
    }

    @Override
    public void setPosition(int index) {
        // Every branch here is a possible NPE on this screen: clear() and the crash restorer both run
        // before the first group arrives. A NPE at this point comes back as "the channel page will not
        // open", which is exactly what beta21 and beta22 looked like.
        if (mContentGrid == null || mContentAdapter == null) {
            return;
        }

        if (index < 0 || index >= mContentAdapter.size()) {
            return;
        }

        mContentGrid.setSelectedPosition(index);
    }

    public int getPosition() {
        return mContentGrid != null ? mContentGrid.getSelectedPosition() : 0;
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
    public void onDestroy() {
        super.onDestroy();
        mChannelPresenter.onViewDestroyed();
    }

    public void onFinish() {
        mChannelPresenter.onFinish();
    }

    @Override
    public void showProgressBar(boolean show) {
        if (show) {
            mProgressBarManager.show();
        } else {
            mProgressBarManager.hide();
        }
    }
}
