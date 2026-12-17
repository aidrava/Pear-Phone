package de.danoeh.antennapod.ui.screen.subscriptions;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.databinding.LibraryHeaderBinding;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.ui.common.ThemeUtils;
import de.danoeh.antennapod.ui.screen.AllEpisodesFragment;
import de.danoeh.antennapod.ui.screen.FavoritesFragment;
import de.danoeh.antennapod.ui.screen.PlaybackHistoryFragment;
import de.danoeh.antennapod.ui.screen.download.CompletedDownloadsFragment;
import de.danoeh.antennapod.ui.screen.queue.QueueFragment;

/**
 * The rows at the top of the Library tab.
 */
class LibraryHeaderAdapter extends RecyclerView.Adapter<LibraryHeaderAdapter.Holder> {
    private final MainActivity activity;
    private boolean hasShows = true;

    LibraryHeaderAdapter(MainActivity activity) {
        this.activity = activity;
    }

    void setHasShows(boolean hasShows) {
        if (this.hasShows != hasShows) {
            this.hasShows = hasShows;
            notifyItemChanged(0, Boolean.TRUE);
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LibraryHeaderBinding views = LibraryHeaderBinding.inflate(LayoutInflater.from(activity), parent, false);
        setUpRow(views.rowShows, SubscriptionFragment.newInstance(Feed.STATE_SUBSCRIBED));
        setUpRow(views.rowSaved, new FavoritesFragment());
        setUpRow(views.rowDownloaded, new CompletedDownloadsFragment());
        setUpRow(views.rowLatest, new AllEpisodesFragment());
        setUpRow(views.rowQueue, new QueueFragment());
        setUpRow(views.rowHistory, new PlaybackHistoryFragment());
        return new Holder(views);
    }

    private void setUpRow(TextView row, Fragment page) {
        row.setOnClickListener(v -> {
            if (!page.isAdded()) {
                activity.loadChildFragment(page);
            }
        });
        Drawable[] icons = row.getCompoundDrawablesRelative();
        if (icons[0] != null) {
            Drawable icon = DrawableCompat.wrap(icons[0]).mutate();
            DrawableCompat.setTintList(icon, ColorStateList.valueOf(
                    ThemeUtils.getColorFromAttr(activity, androidx.appcompat.R.attr.colorPrimary)));
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, icons[1], icons[2], icons[3]);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.views.updatedTitle.setVisibility(hasShows ? View.VISIBLE : View.GONE);
        holder.views.emptyLabel.setVisibility(hasShows ? View.GONE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return 1;
    }

    static class Holder extends RecyclerView.ViewHolder {
        private final LibraryHeaderBinding views;

        Holder(LibraryHeaderBinding views) {
            super(views.getRoot());
            this.views = views;
        }
    }
}
