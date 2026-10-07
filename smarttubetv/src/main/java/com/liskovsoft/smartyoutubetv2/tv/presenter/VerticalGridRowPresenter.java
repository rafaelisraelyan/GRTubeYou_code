package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.view.View;
import android.view.ViewGroup;

import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.RowPresenter;
import androidx.leanback.widget.VerticalGridPresenter;

import java.util.HashMap;
import java.util.Map;

/**
 * GRTubeYou: shows a row's items as a vertical grid instead of a horizontal strip.
 *
 * <p>Why this exists. The channel page is a Leanback rows fragment - one horizontal strip per
 * section - and the reference is a grid. Leanback has no grid row presenter in the version bundled
 * here ({@code GridRowPresenter} is absent; only {@code ListRowPresenter} and friends), so the two
 * have to be bridged rather than switched on.
 *
 * <p>Why a Map. {@link VerticalGridPresenter#onBindViewHolder} casts its argument straight to its
 * own ViewHolder - {@code ViewHolder vh = (ViewHolder) viewHolder;} - so handing it the ViewHolder
 * that {@link RowPresenter} gives us throws ClassCastException at runtime. The grid's holder is
 * therefore kept here and looked up by its view, which is stable across recycling. A subclass field
 * would be simpler and wrong: Leanback reuses one holder for several rows, so the last row bound
 * would win.
 *
 * <p>Entries are never removed, and that is deliberate: the map is keyed by view and a view is
 * created once per row slot, so the map is bounded by the number of row slots and grows no further.
 * Clearing it on unbind would drop a holder that is about to be reused, and the next bind would find
 * nothing.
 */
public class VerticalGridRowPresenter extends RowPresenter {
    private final VerticalGridPresenter mGridPresenter;
    private final Map<View, Presenter.ViewHolder> mGridHolders = new HashMap<>();
    private final int mRowHeightPx;

    public VerticalGridRowPresenter(VerticalGridPresenter gridPresenter, int rowHeightPx) {
        if (gridPresenter == null) {
            throw new IllegalArgumentException("gridPresenter is null");
        }

        mGridPresenter = gridPresenter;
        mRowHeightPx = rowHeightPx;
    }

    @Override
    protected ViewHolder createRowViewHolder(ViewGroup parent) {
        // onCreateViewHolder, not createView: we want the holder itself, because it is the thing the
        // grid casts to. createView would hand back only the View and the cast would fail later.
        Presenter.ViewHolder gridHolder = mGridPresenter.onCreateViewHolder(parent);

        mGridHolders.put(gridHolder.view, gridHolder);

        // GRTubeYou: THE ROW'S HEIGHT IS DECLARED HERE, and everything about the channel page
        // drawing on top of itself follows from not having been.
        //
        // The rows fragment measures a row BEFORE the adapter is attached to it. At that moment the
        // grid has no children, a RecyclerView with wrap_content therefore measures to nothing, and
        // the row collapses to whatever is left - the row header, measured at 102px. The cards are
        // then bound and lay out at 461px, in a 102px box, and every line overflows into the next.
        //
        // Measured, not assumed: the home screen was checked against the same VideoCardPresenter
        // and the same card_width/card_height, with two-line titles, and it does not overlap - which
        // is what rules out the card and leaves this.
        //
        // Leanback offers no way to say this from XML for a vertical grid: GridLayoutManager:838
        // setRowHeight() is package-private and its only caller is HorizontalGridView, which is why
        // lb:rowHeight="wrap_content" (the attribute the horizontal rows use) does nothing here.
        // RowContainerView, the per-row wrapper, is itself wrap_content, so a number is the only
        // thing that can stand in for a measurement that has not happened yet.
        //
        // ONE LINE OF CARDS, plus the vertical spacing between lines. Enough to stop the overlap;
        // whether the channel page should show one line or fill the rest of the screen is a layout
        // decision, and it is taken by changing this number rather than by re-diagnosing.
        ViewGroup.LayoutParams lp = gridHolder.view.getLayoutParams();

        if (lp == null) {
            lp = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        lp.height = mRowHeightPx;
        gridHolder.view.setLayoutParams(lp);

        // Wraps the same View. RowPresenter needs its own type, and both holders refer to one view,
        // so the row and the grid stay describing the same thing.
        return new ViewHolder(gridHolder.view);
    }

    @Override
    protected void onBindRowViewHolder(ViewHolder viewHolder, Object item) {
        Presenter.ViewHolder gridHolder = mGridHolders.get(viewHolder.view);

        if (gridHolder == null) {
            return;
        }

        // The row's ADAPTER, not the row.
        //
        // VerticalGridPresenter.onBindViewHolder does two unchecked casts, and the first one hid the
        // second:
        //     ViewHolder vh = (ViewHolder) viewHolder;          <- bridged with the map above
        //     vh.mItemBridgeAdapter.setAdapter((ObjectAdapter) item);   <- this one
        // It wants an adapter, and what a rows fragment hands a row presenter is a ListRow. Passing
        // the ListRow through is a ClassCastException on the first content row - which is exactly
        // what happened on the emulator, and what the crash fix for the channel page did not cover
        // because it never reached this code until the ordering bug was out of the way.
        if (item instanceof ListRow) {
            mGridPresenter.onBindViewHolder(gridHolder, ((ListRow) item).getAdapter());
        } else if (item instanceof ObjectAdapter) {
            // Not expected from a rows fragment, but the grid's own contract is an ObjectAdapter and
            // anything else is a cast waiting to happen.
            mGridPresenter.onBindViewHolder(gridHolder, item);
        }
    }

    @Override
    protected void onUnbindRowViewHolder(ViewHolder viewHolder) {
        Presenter.ViewHolder gridHolder = mGridHolders.get(viewHolder.view);

        if (gridHolder != null) {
            // Detaches the grid's adapter, so a recycled row does not keep showing the previous
            // section's videos between binds.
            mGridPresenter.onUnbindViewHolder(gridHolder);
        }
    }

    @Override
    protected void onRowViewSelected(ViewHolder viewHolder, boolean selected) {
        // Deliberately NOT forwarded. The grid runs its own selection: the user's focus is on a
        // card inside the grid, and telling the row it was selected as well would move the row
        // highlight a second time, fighting the grid for the same focus.
    }
}