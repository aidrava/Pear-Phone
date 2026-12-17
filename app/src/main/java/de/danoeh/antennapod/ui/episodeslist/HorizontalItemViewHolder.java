package de.danoeh.antennapod.ui.episodeslist;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.ui.CoverLoader;
import de.danoeh.antennapod.ui.common.DateFormatter;
import de.danoeh.antennapod.playback.service.PlaybackStatus;
import de.danoeh.antennapod.event.playback.PlaybackPositionEvent;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.ui.common.SquareImageView;
import de.danoeh.antennapod.ui.episodes.ImageResourceUtils;

public class HorizontalItemViewHolder extends RecyclerView.ViewHolder {
    public final CardView card;
    public final ImageView secondaryActionIcon;
    private final SquareImageView cover;
    private final TextView title;
    private final TextView show;
    private final TextView date;
    private final EpisodeCapsule capsule;

    private final Activity activity;
    private FeedItem item;

    public HorizontalItemViewHolder(Activity activity, ViewGroup parent) {
        super(LayoutInflater.from(activity).inflate(R.layout.horizontal_itemlist_item, parent, false));
        this.activity = activity;

        card = itemView.findViewById(R.id.card);
        cover = itemView.findViewById(R.id.cover);
        title = itemView.findViewById(R.id.titleLabel);
        show = itemView.findViewById(R.id.showLabel);
        date = itemView.findViewById(R.id.dateLabel);
        capsule = new EpisodeCapsule(itemView);
        secondaryActionIcon = capsule.icon;
        View more = itemView.findViewById(R.id.moreIcon);
        more.setOnClickListener(v -> card.performLongClick(
                card.getWidth() - more.getWidth(), card.getHeight() - more.getHeight()));
        itemView.setTag(this);
    }

    public void bind(FeedItem item) {
        this.item = item;

        card.setAlpha(1.0f);
        new CoverLoader()
                .withUri(ImageResourceUtils.getEpisodeListImageLocation(item))
                .withFallbackUri(item.getFeed().getImageUrl())
                .withCoverView(cover)
                .load();
        title.setText(item.getTitle());
        show.setText(item.getFeed().getTitle());
        date.setText(DateFormatter.formatAbbrev(activity, item.getPubDate()));
        date.setContentDescription(DateFormatter.formatForAccessibility(item.getPubDate()));
        capsule.bind(item, activity);
    }

    public void bindDummy() {
        item = null;
        card.setAlpha(0.1f);
        new CoverLoader()
                .withResource(android.R.color.transparent)
                .withCoverView(cover)
                .load();
        title.setText("████ █████");
        show.setText("██████");
        date.setText("███");
        capsule.bindDummy();
    }

    public boolean isCurrentlyPlayingItem() {
        return item != null && item.getMedia() != null && PlaybackStatus.isPlaying(item.getMedia());
    }

    public void notifyPlaybackPositionUpdated(PlaybackPositionEvent event) {
        capsule.update(event);
    }
}
