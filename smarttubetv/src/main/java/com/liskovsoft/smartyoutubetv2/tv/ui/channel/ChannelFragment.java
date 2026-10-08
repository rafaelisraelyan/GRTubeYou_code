package com.liskovsoft.smartyoutubetv2.tv.ui.channel;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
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

/**
 * GRTubeYou: the channel screen. STEP 1 of the rework - the shell.
 *
 * <p>WHAT CHANGED AND WHY THIS IS NOT A SUBCLASS OF MultipleRowsFragment ANY MORE.
 *
 * <p>The page used to be a {@code RowsSupportFragment}: the search bar, the hero and the videos were
 * all ROWS inside one scrolling container. On a rows fragment a row is a screen tall, which is
 * right for one row of videos and wrong for everything else - it meant three rows stood between the
 * top of the screen and the first video, and the header scrolled away with them.
 *
 * <p>The shell is now an ordinary non-scrolling LinearLayout (fragment_channel.xml) with three zones:
 * the search bar, the hero, and one content area carrying the leftover height. The first two are
 * fixed and never scroll. Only the third scrolls, so there is exactly one scroll container on the
 * screen and it cannot overlap the two above it - not because of an offset, but because it was
 * measured with weight=1.
 *
 * <p>HOW THE GRID IS WIRED, because it is not the obvious way round in this Leanback. Listeners and
 * the object adapter belong to the {@code VerticalGridPresenter}, not to the grid view:
 * {@code BaseGridView} here has no setOnItemViewClickedListener and no setAdapter at all, and
 * {@code ObjectAdapter} does not even extend {@code Adapter}. So the view is created by the
 * presenter, added to the zone, and the adapter is given to the presenter - which is exactly what
 * {@code GridFragment.updateAdapter()} does on the home screen. That file is the reference for every
 * line of it.
 *
 * <p>STEP 1 SCOPE, STATED PLAINLY. The videos still arrive as a {@code VideoGroup} and are shown in
 * a vertical grid, as in beta25 - step 3 turns that grid into one video per page. What step 1
 * changes is the shell: a fixed header, a fixed hero, one content area that cannot overlap them,
 * and no row measuring at all.
 */
public class ChannelFragment extends Fragment implements ChannelView {
    private static final String TAG = ChannelFragment.class.getSimpleName();

    private ChannelPresenter mChannelPresenter;
    private ProgressBarManager mProgressBarManager;
    private boolean mIsFragmentCreated;
    private CrashRestorer mCrashRestorer;

    private ViewGroup mHeaderZone;
    private ViewGroup mHeroZone;
    private ViewGroup mContentZone;

    /**
     * GRTubeYou: how far the hero has been slid away, in pixels. Never negative and never more than
     * the hero's own height.
     *
     * <p>Kept as a field rather than read back from {@code getTranslationY()} because the hero's
     * height changes while the page is open - the tabs arrive, then the header from its own request -
     * and the collapse has to be re-clamped against the NEW height. Clamping a stored value does
     * that; re-deriving it from the current translation could not.
     */
    private int mHeroCollapse;

    /**
     * GRTubeYou: re-pads the grid whenever the hero's height changes. Added once, kept for the life
     * of the fragment, because the hero grows more than once - the tabs arrive, then the header from
     * its own request - and a one-shot listener would only ever catch the first of them.
     */
    @Nullable
    private View.OnLayoutChangeListener mHeroLayoutListener;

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

        mHeaderBinder.onBindViewHolder(mHeaderHolder, createHeaderCallback());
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
        syncHeroCollapse();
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

        mContentZone.addView(mGridHolder.view, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        attachHeroCollapse();

        // An empty adapter so the grid is measurable and the listeners are attached before the first
        // group arrives; update() replaces it with the real one.
        mContentAdapter = new VideoGroupObjectAdapter(mCardPresenter);
        bindContentAdapter();
    }

    /**
     * GRTubeYou: make the hero slide away as the videos scroll.
     *
     * <p>HOW IT WORKS, and why there is still only one scroller. The content fills the whole body
     * and the hero floats over it. The content's top padding is set to the hero's height, so the
     * first row starts BELOW the hero instead of behind it, and the grid does not clip inside that
     * padding - which is what lets a card be revealed under the hero as it moves rather than being
     * cut off at the body's top edge. Then the hero is translated up by however far the content has
     * scrolled, capped at its own height.
     *
     * <p>The hero's offset is therefore a function of the scroll position and nothing else. It is
     * never set independently, so it cannot drift from the content - which is the failure mode of
     * a second, nested scroller, and the reason this is done this way rather than by putting the
     * hero and the grid inside one scrolling column.
     *
     * <p>Scrolling back up brings it back. Not a one-way hide: on a page whose header is taller than
     * the space left for content, hiding it permanently would leave no way to see who the channel is
     * again without leaving and re-entering the page.
     */
    private void attachHeroCollapse() {
        if (mContentGrid == null || mHeroZone == null) {
            return;
        }

        // clipToPadding=false is the load-bearing line here. With the default, cards are clipped at
        // the padding edge and the space the hero vacates stays empty black as it slides up.
        mContentGrid.setClipToPadding(false);
        mContentGrid.setPadding(0, currentHeroHeight(), 0, 0);

        mContentGrid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // dy is the change; the collapse is an absolute position, so it moves by dy and is
                // then clamped. Reading the absolute value here instead would make the header lag
                // one frame behind the content.
                mHeroCollapse = clampCollapse(mHeroCollapse + dy);
                applyHeroCollapse();
            }
        });
    }

    /**
     * GRTubeYou: the hero's height, or 0 before it has been measured.
     *
     * <p>Zero rather than a guess. Using a guess here would put the first row at the wrong place on
     * the very first frame and then move it once the real height arrived.
     */
    private int currentHeroHeight() {
        return mHeroZone != null && mHeroZone.getHeight() > 0 ? mHeroZone.getHeight() : 0;
    }

    private int clampCollapse(int value) {
        return Math.max(0, Math.min(value, currentHeroHeight()));
    }

    private void applyHeroCollapse() {
        if (mHeroZone == null) {
            return;
        }

        mHeroZone.setTranslationY(-mHeroCollapse);
    }

    /**
     * GRTubeYou: re-clamp and re-pad after the hero has been re-bound.
     *
     * <p>Called from mountHero, because the hero's height changes when the tabs arrive and again
     * when the header from its own request arrives. Without this the padding would be left at
     * whatever the hero measured the first time, and a hero that grew would either cover the first
     * row or leave a gap under itself - both depending on which way the numbers moved.
     *
     * <p>The padding only ever moves when the hero's height changed. Re-applying the same padding on
     * an unrelated re-bind would be harmless for the grid, but the collapse is re-clamped in the
     * same place so that a hero that SHRANK - a channel with no description and no links - cannot
     * leave the header stuck half off the screen.
     */
    private void syncHeroCollapse() {
        if (mHeroZone == null || mContentGrid == null) {
            return;
        }

        // getHeight() is still the old one here: this runs during the re-bind, before layout, so the
        // height the hero is ABOUT to have is not known either. A post() was tried first and was
        // not reliable - measured on the emulator the padding stayed 0 and the first row of cards
        // was drawn over the tab row, because the runnable landed before the hero had been laid out
        // on that pass. So the number is taken from the layout pass itself, whenever it happens and
        // however many times the hero's height changes.
        //
        // The listener is added once and stays: the hero's height changes at least twice while the
        // page is open - the tabs arrive, then the header from its own request - and a one-shot would
        // only ever catch the first of them.
        if (mHeroLayoutListener == null) {
            mHeroLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (bottom - top > 0 && mContentGrid != null) {
                    mContentGrid.setPadding(0, bottom - top, 0, 0);
                    mHeroCollapse = clampCollapse(mHeroCollapse);
                    applyHeroCollapse();
                }
            };

            mHeroZone.addOnLayoutChangeListener(mHeroLayoutListener);
        }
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
            titles.add(tab.getTitle());
        }

        ChannelPills pills = new ChannelPills();
        pills.titles = titles;
        pills.selectedIndex = mChannelPresenter.getSelectedTabIndex();
        pills.onPillClicked = mChannelPresenter::onChannelTabSelected;
        // GRTubeYou: text with a rule, not a chip. See ChannelPills.Style.
        pills.style = ChannelPills.Style.TAB;
        return pills;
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
        mountHero();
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

        // The group knows whether it is videos or shorts; that choice is made by the data, not by the
        // layout. Step 4 gives shorts their own grid in this same zone - for now they arrive here,
        // exactly as they did in beta25.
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