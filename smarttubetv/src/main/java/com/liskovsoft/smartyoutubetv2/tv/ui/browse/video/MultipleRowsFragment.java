package com.liskovsoft.smartyoutubetv2.tv.ui.browse.video;

import android.os.Bundle;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.leanback.app.RowsSupportFragment;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ClassPresenterSelector;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.OnItemViewSelectedListener;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;
import androidx.leanback.widget.RowPresenter.ViewHolder;
import androidx.leanback.widget.VerticalGridPresenter;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.adapter.VideoGroupObjectAdapter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeaderPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeaderPresenter.ChannelHeaderCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeroPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.CustomVerticalGridPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.VerticalGridRowPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelHeroPresenter.ChannelHeroCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelPillsPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ChannelPillsPresenter.ChannelPillsCallback;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ShortsCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.VideoCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.CustomListRowPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.base.OnItemLongPressedListener;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.interfaces.VideoSection;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.LeanbackActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.UriBackgroundManager;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public abstract class MultipleRowsFragment extends RowsSupportFragment implements VideoSection {
    private static final String TAG = MultipleRowsFragment.class.getSimpleName();
    private UriBackgroundManager mBackgroundManager;
    private ArrayObjectAdapter mRowsAdapter;
    private ListRowPresenter mRowPresenter;
    private Map<Integer, VideoGroupObjectAdapter> mVideoGroupAdapters;
    private final List<VideoGroup> mPendingUpdates = new ArrayList<>();
    private VideoGroupPresenter mMainPresenter;
    private VideoCardPresenter mCardPresenter;
    private ShortsCardPresenter mShortsPresenter;
    private int mSelectedRowIndex = -1;
    private ChannelHeaderCallback mChannelHeaderCallback;
    /** GRTubeYou: the channel hero row, null on every other screen that uses this fragment. */
    private ChannelHeroCallback mChannelHeroCallback;
    /** GRTubeYou: the channel's tabs, null until they arrive or if the channel has none. */
    private ChannelPillsCallback mChannelTabsCallback;
    /** GRTubeYou: the sort options, null when the open tab has none. */
    private ChannelPillsCallback mChannelSortCallback;
    /**
     * GRTubeYou: the value getContentCardWidthResId() returns for «no grid». A named constant
     * rather than a literal 0 at the return site, so the two places that mean «no grid» cannot
     * drift apart - they are compared against each other.
     */
    private static final int NO_GRID_CARD_WIDTH = 0;
    /**
     * GRTubeYou: groups whose explicit row position has already been shifted by the non-content
     * rows above them. Without this a group that is re-submitted with a position would be pushed
     * down by the same offset on every update - the row would walk towards the bottom of the screen
     * each time its contents refreshed.
     */
    private final Set<Integer> mPositionCorrected = new HashSet<>();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        mMainPresenter = getMainPresenter();
        mCardPresenter = new VideoCardPresenter();
        mShortsPresenter = new ShortsCardPresenter();
        mBackgroundManager = ((LeanbackActivity) getActivity()).getBackgroundManager();

        setupAdapter();
        setupEventListeners();
        applyPendingUpdates();
    }

    protected void addHeader(ChannelHeaderCallback callback) {
        mChannelHeaderCallback = callback;
        insertHeaderRows();
    }

    /**
     * GRTubeYou: put the channel hero above the content rows.
     *
     * <p>A row like any other, so the search header above it, the focus order and the scroll
     * behaviour are all untouched. The hero goes between the search row and the first video group.
     */
    protected void addHero(ChannelHeroCallback callback) {
        mChannelHeroCallback = callback;
        insertHeaderRows();
    }

    /**
     * GRTubeYou: put the sort row under the hero.
     *
     * <p>The sort options themselves come from the channel's Videos tab and are built into the
     * callback, so this row appears only on the tab that actually has them. That is why it is a
     * row and not a menu: on a television a menu means open, choose, dismiss, and the option the
     * user wants is usually the first one they looked for.
     */
    protected void addSortRow(ChannelPillsCallback callback) {
        mChannelSortCallback = callback;
        insertHeaderRows();
    }

    /**
     * GRTubeYou: put the channel's tabs between the hero and the sort options.
     *
     * <p>That order is the one the page reads in: who this is, then what parts of it there are,
     * then how to arrange the part you are looking at. Sort sits below the tabs because the sort
     * options belong to whichever tab is open - a channel's Playlists tab has no «Latest/ Popular/»r
     * and showing them there would be offering a choice that cannot be made.
     */
    protected void addTabsRow(ChannelPillsCallback callback) {
        mChannelTabsCallback = callback;
        insertHeaderRows();
    }

    /**
     * GRTubeYou: index of the first content row, counting the rows that are not content.
     *
     * <p>Everything that positions the fragment has to account for the hero, and forgetting to is
     * how a row ends up unscrollable or the first video skipped. One method, used everywhere.
     */
    protected int getFirstContentIndex() {
        int index = 0;
        if (mChannelHeaderCallback != null) index++;
        if (mChannelHeroCallback != null) index++;
        if (mChannelTabsCallback != null) index++;
        if (mChannelSortCallback != null) index++;
        return index;
    }

    protected abstract VideoGroupPresenter getMainPresenter();

    private void applyPendingUpdates() {
        // prevent modification within update method
        List<VideoGroup> copyArray = new ArrayList<>(mPendingUpdates);

        mPendingUpdates.clear();

        for (VideoGroup group : copyArray) {
            update(group);
        }
    }

    private void setupAdapter() {
        if (mVideoGroupAdapters == null) {
            mVideoGroupAdapters = new HashMap<>();
        }

        ensureAdapter();
    }

    /**
    /**
     * GRTubeYou: the card width the content rows are divided by, or 0 for horizontal strips.
     *
     * <p>Opt-in, and off by default, because two screens share this fragment and only one of them
     * wants it. VideoRowsFragment is a plain list of rows and switching it to grids would change
     * navigation on a screen nobody asked to have changed.
     *
     * <p>AN OVERRIDE AND NOT A CALL, because a call could be made too late and there was no way to
     * recover. This started as useVerticalGridRows(int) with a check that threw if the adapter
     * already existed, and that check killed the app on the normal path: super.onCreate() builds the
     * adapter, and the call was made after it - see ChannelFragment.onCreate. It was meant to fail
     * loudly on a programming mistake and instead failed loudly on correct code, which is worse.
     *
     * <p>It could not simply be re-registered either: the Leanback bundled here has no
     * ClassPresenterSelector.setPresenter, so a presenter registered after the adapter was built
     * would be silently ignored. The choice is therefore fixed at adapter construction by
     * construction, and declaring it by override means it cannot be made at the wrong time.
     *
     * @return a dimen resource id, or 0 for horizontal rows
     */
    protected int getContentCardWidthResId() {
        return NO_GRID_CARD_WIDTH;
    }

    private void ensureAdapter() {
        if (mRowsAdapter != null) {
            return;
        }

        ClassPresenterSelector presenterSelector = new ClassPresenterSelector();

        // GRTubeYou: a subclass that wants grids says so by overriding getContentCardWidthResId(),
        // which is read here - while the adapter is being built - so there is no call that can
        // arrive too late. Re-registration is not an option: this Leanback has no
        // ClassPresenterSelector.setPresenter, so a presenter added later would be ignored.
        int gridCardWidthResId = getContentCardWidthResId();

        if (gridCardWidthResId > 0) {
            // GRTubeYou: the grid. Built here rather than in the subclass because the column count
            // needs this fragment's context and the user's grid scale setting, and both are only
            // available once the fragment exists.
            VerticalGridPresenter gridPresenter = new CustomVerticalGridPresenter();

            float cardScale = MainUIData.instance(requireContext()).getVideoGridScale();

            gridPresenter.setNumberOfColumns(Math.max(
                    GridFragmentHelper.getMaxColsNum(requireContext(), gridCardWidthResId, cardScale), 1));
            gridPresenter.enableChildRoundedCorners(
                    getMainUIData().isUiTweakEnabled(MainUIData.UI_TWEAK_ROUNDED_CORNERS));

            presenterSelector.addClassPresenter(ListRow.class, new VerticalGridRowPresenter(gridPresenter));
        } else {
            mRowPresenter = new CustomListRowPresenter();
            mRowPresenter.enableChildRoundedCorners(getMainUIData().isUiTweakEnabled(MainUIData.UI_TWEAK_ROUNDED_CORNERS));
            presenterSelector.addClassPresenter(ListRow.class, mRowPresenter);
        }

        presenterSelector.addClassPresenter(ChannelHeaderCallback.class, new ChannelHeaderPresenter());
        // GRTubeYou: registered unconditionally so the hero can be added at any time, including
        // after the first content row has loaded.
        presenterSelector.addClassPresenter(ChannelHeroCallback.class, new ChannelHeroPresenter());
        // GRTubeYou: same reasoning - registered unconditionally so the sort row can arrive after
        // the first content row has already loaded, which is when the options turn up.
        presenterSelector.addClassPresenter(ChannelPillsCallback.class, new ChannelPillsPresenter());

        mRowsAdapter = new ArrayObjectAdapter(presenterSelector);
        setAdapter(mRowsAdapter);
    }

    /**
     * GRTubeYou: put the non-content rows on top, in order: search bar, then hero.
     *
     * <p>ONE method for both, because they are added at different times and in a fixed order -
     * addHero runs before addHeader, so whichever inserted itself at "index 1" would land in the
     * wrong place depending on call order rather than on what the user sees.
     *
     * <p>Existing copies are replaced, never duplicated, and the content rows are not touched:
     * rebuilding them would reload every video row from the network on each call.
     */
    private void insertHeaderRows() {
        ensureAdapter();

        if (mRowsAdapter == null) {
            return;
        }

        removeHeaderRow(ChannelHeaderCallback.class);
        removeHeaderRow(ChannelHeroCallback.class);
        removeHeaderRow(ChannelPillsCallback.class);

        // One counter, not a hardcoded index per row. With three non-content rows the "insert at
        // index 1 if the header exists" arithmetic was three chances to be wrong, and the order
        // below is the order the user sees, not the order the methods happened to be called in.
        int index = 0;

        if (mChannelHeaderCallback != null) {
            mRowsAdapter.add(index++, mChannelHeaderCallback);
        }

        if (mChannelHeroCallback != null) {
            mRowsAdapter.add(index++, mChannelHeroCallback);
        }

        if (mChannelTabsCallback != null) {
            mRowsAdapter.add(index++, mChannelTabsCallback);
        }

        if (mChannelSortCallback != null) {
            mRowsAdapter.add(index, mChannelSortCallback);
        }
    }

    /** GRTubeYou: drop every copy of one kind of non-content row, by type rather than by index. */
    private void removeHeaderRow(Class<?> type) {
        for (int i = mRowsAdapter.size() - 1; i >= 0; i--) {
            if (type.isInstance(mRowsAdapter.get(i))) {
                mRowsAdapter.remove(mRowsAdapter.get(i));
            }
        }
    }

    private void setupEventListeners() {
        setOnItemViewClickedListener(new ItemViewClickedListener());
        setOnItemViewSelectedListener(new ItemViewSelectedListener());
        mCardPresenter.setOnItemViewLongPressedListener(new ItemViewLongPressedListener());
        mShortsPresenter.setOnItemViewLongPressedListener(new ItemViewLongPressedListener());
    }

    @Override
    public void clear() {
        if (mRowsAdapter != null) {
            mRowsAdapter.clear();
            // GRTubeYou: both non-content rows come back. Without this a cleared channel page would
            // show no channel at all - no name, no avatar, no subscribe button - until the next video
            // group arrived.
            insertHeaderRows();
        }

        if (mVideoGroupAdapters != null) {
            mVideoGroupAdapters.clear();
        }

        // Reset the position (bug appeared after fragment been reused)
        setPosition(getFirstContentIndex());
    }

    private void removeByIndex(int idx) {
        if (mRowsAdapter != null && mRowsAdapter.size() > idx) {
            ListRow row = (ListRow) mRowsAdapter.get(idx);
            mRowsAdapter.remove(row);
            VideoGroupObjectAdapter group = (VideoGroupObjectAdapter) row.getAdapter();
            mVideoGroupAdapters.values().remove(group);
        }
    }

    private void removeById(int id) {
        if (mRowsAdapter != null) {
            VideoGroupObjectAdapter needed = mVideoGroupAdapters.get(id);
            for (int i = 0; i < mRowsAdapter.size(); i++) {
                Object row = mRowsAdapter.get(i);

                if (row instanceof ListRow) {
                    VideoGroupObjectAdapter adapter = (VideoGroupObjectAdapter) ((ListRow) row).getAdapter();
                    if (adapter == needed) {
                        mRowsAdapter.remove(row);
                        mVideoGroupAdapters.remove(id);
                    }
                }
            }
        }
    }

    private int findPositionById(int id) {
        if (mRowsAdapter != null) {
            VideoGroupObjectAdapter needed = mVideoGroupAdapters.get(id);
            for (int i = 0; i < mRowsAdapter.size(); i++) {
                Object row = mRowsAdapter.get(i);

                if (row instanceof ListRow) {
                    VideoGroupObjectAdapter adapter = (VideoGroupObjectAdapter) ((ListRow) row).getAdapter();
                    if (adapter == needed) {
                        return i;
                    }
                }
            }
        }

        return -1;
    }

    private boolean isComputingLayout(VideoGroup group) {
        int action = group.getAction();

        // Attempt to fix: IllegalStateException: Cannot call this method while RecyclerView is computing a layout or scrolling
        if ((action == VideoGroup.ACTION_SYNC || action == VideoGroup.ACTION_REPLACE) && getVerticalGridView() != null) {
            if (getVerticalGridView().isComputingLayout()) {
                return true;
            }
            int position = findPositionById(group.getId());
            if (position != -1) {
                RecyclerView.ViewHolder viewHolder = getVerticalGridView().findViewHolderForAdapterPosition(position);
                if (viewHolder != null) {
                    Object nestedRecyclerView = Helpers.getField(viewHolder, "mNestedRecyclerView");
                    if (nestedRecyclerView instanceof WeakReference) {
                        Object recyclerView = ((WeakReference<?>) nestedRecyclerView).get();
                        return recyclerView instanceof RecyclerView && ((RecyclerView) recyclerView).isComputingLayout();
                    }
                }
            }
        }

        return false;
    }

    @Override
    public boolean isEmpty() {
        if (mRowsAdapter == null) {
            return mPendingUpdates.isEmpty();
        }

        return mRowsAdapter.size() == 0;
    }

    @Override
    public void update(VideoGroup group) {
        if (isComputingLayout(group)) {
            return;
        }

        if (mVideoGroupAdapters == null) {
            mPendingUpdates.add(group);
            return;
        }

        // Correct position depending on the non-content rows above the videos.
        //
        // GRTubeYou: this used to add ONE when the search bar was present, and it added nothing
        // when it was not - which is why the search bar had to be optional and why the arithmetic
        // could not survive a second row above the content. The hero is exactly that second row,
        // so the offset is now the number of rows that are not content, from one method.
        //
        // It is applied only to a position the caller set (not -1, meaning "append"), and only
        // once: if a group is re-submitted with the same explicit position, the same +2 would
        // otherwise be applied twice and the row would drift further down on every update.
        if (group.getPosition() != -1 && !mPositionCorrected.contains(group.getId())) {
            int offset = getFirstContentIndex();

            if (offset > 0) {
                group.setPosition(group.getPosition() + offset);
            }

            mPositionCorrected.add(group.getId());
        }

        int action = group.getAction();

        if (action == VideoGroup.ACTION_REPLACE) {
            if (group.getPosition() == -1) {
                clear();
            } else {
                removeById(group.getId());
            }
        } else if (action == VideoGroup.ACTION_REMOVE) {
            VideoGroupObjectAdapter adapter = mVideoGroupAdapters.get(group.getId());
            if (adapter != null) {
                adapter.remove(group);
            }
            return;
        } else if (action == VideoGroup.ACTION_SYNC) {
            VideoGroupObjectAdapter adapter = mVideoGroupAdapters.get(group.getId());
            if (adapter != null) {
                freeze(true);
                adapter.sync(group);
                freeze(false);
            }
            return;
        }

        if (group.isEmpty()) {
            return;
        }

        VideoGroupObjectAdapter existingAdapter = GridFragmentHelper.findRelatedAdapter(mVideoGroupAdapters, group, this::freeze);

        if (existingAdapter == null) {
            HeaderItem rowHeader = new HeaderItem(group.getTitle());
            int videoGroupId = group.getId(); // Create unique int from category.

            VideoGroupObjectAdapter videoGroupAdapter = new VideoGroupObjectAdapter(group, group.isShorts() ? mShortsPresenter : mCardPresenter);

            mVideoGroupAdapters.put(videoGroupId, videoGroupAdapter);

            ListRow row = new ListRow(rowHeader, videoGroupAdapter);

            if (group.getPosition() == -1 || group.getPosition() > mRowsAdapter.size()) {
                mRowsAdapter.add(row);
            } else {
                mRowsAdapter.add(group.getPosition(), row);
            }
        } else {
            Log.d(TAG, "Continue row %s %s", group.getTitle(), System.currentTimeMillis());

            freeze(true);

            existingAdapter.add(group); // continue

            freeze(false);
        }

        restorePosition();
    }

    private void restorePosition() {
        setPosition(mSelectedRowIndex);

        // Maybe we don't need to load next group since all rows already fetched?
    }

    @Override
    public int getPosition() {
        return getSelectedPosition();
    }

    @Override
    public void setPosition(int index) {
        if (index < 0) {
            return;
        }

        if (mRowsAdapter != null && index < mRowsAdapter.size()) {
            setSelectedPosition(index, false);
            mSelectedRowIndex = -1;
        } else {
            mSelectedRowIndex = index;
        }
    }

    @Override
    public void selectItem(Video item) {
        // NOP
    }

    /**
     * Disable scrolling on partially updated rows. This prevent cards from misbehaving.
     */
    private void freeze(boolean freeze) {
        // Disable scrolling on partially updated rows. This prevent controls from misbehaving.
        if (mRowPresenter != null) {
            ViewHolder vh = getRowViewHolder(getSelectedPosition());
            if (vh instanceof ListRowPresenter.ViewHolder) {
                mRowPresenter.freeze(vh, freeze);
            }
        }
    }

    private MainUIData getMainUIData() {
        return MainUIData.instance(getContext());
    }

    private final class ItemViewLongPressedListener implements OnItemLongPressedListener {
        @Override
        public void onItemLongPressed(Presenter.ViewHolder itemViewHolder, Object item) {

            if (item instanceof Video) {
                mMainPresenter.onVideoItemLongClicked((Video) item);
            } else {
                Toast.makeText(getActivity(), item.toString(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private final class ItemViewClickedListener implements androidx.leanback.widget.OnItemViewClickedListener {
        @Override
        public void onItemClicked(Presenter.ViewHolder itemViewHolder, Object item,
                                  RowPresenter.ViewHolder rowViewHolder, Row row) {

            if (item instanceof Video) {
                mMainPresenter.onVideoItemClicked((Video) item);
            } else {
                Toast.makeText(getActivity(), item.toString(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private final class ItemViewSelectedListener implements OnItemViewSelectedListener {
        @Override
        public void onItemSelected(Presenter.ViewHolder itemViewHolder, Object item,
                                   RowPresenter.ViewHolder rowViewHolder, Row row) {
            if (item instanceof Video) {
                mBackgroundManager.setBackgroundFrom((Video) item);

                mMainPresenter.onVideoItemSelected((Video) item);

                checkScrollEnd((Video)item);
            }
        }

        private void checkScrollEnd(Video item) {
            for (VideoGroupObjectAdapter adapter : mVideoGroupAdapters.values()) {
                int index = adapter.indexOf(item);

                if (index != -1) {
                    int size = adapter.size();
                    if (index > (size - ViewUtil.ROW_SCROLL_CONTINUE_NUM)) {
                        mMainPresenter.onScrollEnd((Video) adapter.get(size - 1));
                    }
                    break;
                }
            }
        }
    }
}
