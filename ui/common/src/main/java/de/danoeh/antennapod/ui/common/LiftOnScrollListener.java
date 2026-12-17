package de.danoeh.antennapod.ui.common;

import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

/**
 * The bars of this app stay flat and keep their colour when the page below them scrolls.
 */
public class LiftOnScrollListener extends RecyclerView.OnScrollListener
        implements NestedScrollView.OnScrollChangeListener {

    public LiftOnScrollListener(@Nullable View appBar) {
    }

    @Override
    public void onScrollChange(@NonNull NestedScrollView v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
    }
}
