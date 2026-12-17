package de.danoeh.antennapod.ui.episodeslist;

import android.app.Activity;
import android.text.Layout;
import android.util.Log;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;

import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.playback.PlaybackPositionEvent;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.playback.MediaType;
import de.danoeh.antennapod.playback.service.PlaybackStatus;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.ui.CoverLoader;
import de.danoeh.antennapod.ui.cleaner.HtmlToPlainText;
import de.danoeh.antennapod.ui.common.DateFormatter;
import de.danoeh.antennapod.ui.episodes.ImageResourceUtils;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Holds the view which shows FeedItems.
 */
public class EpisodeItemViewHolder extends RecyclerView.ViewHolder {
    private static final String TAG = "EpisodeItemViewHolder";
    private static final int DESCRIPTION_HTML_LENGTH = 1200;
    private static final int DESCRIPTION_LENGTH = 200;
    private static final LruCache<Long, String> DESCRIPTIONS = new LruCache<>(300);

    public final View container;
    public final ImageView dragHandle;
    public final TextView placeholder;
    public final ImageView cover;
    private final TextView title;
    private final TextView pubDate;
    private final TextView description;
    public final ImageView isInbox;
    public final ImageView isInQueue;
    private final ImageView isVideo;
    public final ImageView isFavorite;
    private final ImageView downloadedIcon;
    private final ImageView moreIcon;
    public final View secondaryActionButton;
    public final ImageView secondaryActionIcon;
    private final EpisodeCapsule capsule;
    private final TextView separatorIcons;
    private final View leftPadding;
    public final CardView coverHolder;

    private final Activity activity;
    private FeedItem item;
    private Disposable descriptionLoader;

    public EpisodeItemViewHolder(Activity activity, ViewGroup parent) {
        super(LayoutInflater.from(activity).inflate(R.layout.feeditemlist_item, parent, false));
        this.activity = activity;
        container = itemView.findViewById(R.id.container);
        dragHandle = itemView.findViewById(R.id.drag_handle);
        placeholder = itemView.findViewById(R.id.txtvPlaceholder);
        cover = itemView.findViewById(R.id.imgvCover);
        title = itemView.findViewById(R.id.txtvTitle);
        title.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        pubDate = itemView.findViewById(R.id.txtvPubDate);
        description = itemView.findViewById(R.id.txtvDescription);
        isInQueue = itemView.findViewById(R.id.ivInPlaylist);
        isVideo = itemView.findViewById(R.id.ivIsVideo);
        isInbox = itemView.findViewById(R.id.statusInbox);
        isFavorite = itemView.findViewById(R.id.isFavorite);
        separatorIcons = itemView.findViewById(R.id.separatorIcons);
        downloadedIcon = itemView.findViewById(R.id.downloadedIcon);
        moreIcon = itemView.findViewById(R.id.moreIcon);
        capsule = new EpisodeCapsule(itemView);
        secondaryActionButton = capsule.button;
        secondaryActionIcon = capsule.icon;
        coverHolder = itemView.findViewById(R.id.coverHolder);
        leftPadding = itemView.findViewById(R.id.left_padding);
        moreIcon.setOnClickListener(v -> itemView.performLongClick(
                itemView.getWidth() - moreIcon.getWidth(), itemView.getHeight() - moreIcon.getHeight()));
        itemView.setTag(this);
    }

    public void bind(FeedItem item) {
        this.item = item;
        placeholder.setText(item.getFeed().getTitle());
        title.setText(item.getTitle());
        if (item.isPlayed()) {
            leftPadding.setContentDescription(item.getTitle() + ". " + activity.getString(R.string.is_played));
        } else {
            leftPadding.setContentDescription(item.getTitle());
        }
        pubDate.setText(DateFormatter.formatAbbrev(activity, item.getPubDate()));
        pubDate.setContentDescription(DateFormatter.formatForAccessibility(item.getPubDate()));
        isInbox.setVisibility(View.GONE);
        isFavorite.setVisibility(item.isTagged(FeedItem.TAG_FAVORITE) ? View.VISIBLE : View.GONE);
        isInQueue.setVisibility(item.isTagged(FeedItem.TAG_QUEUE) ? View.VISIBLE : View.GONE);
        isVideo.setVisibility(item.getMedia() != null && item.getMedia().getMediaType() == MediaType.VIDEO
                ? View.VISIBLE : View.GONE);
        downloadedIcon.setVisibility(item.isDownloaded() ? View.VISIBLE : View.GONE);
        moreIcon.setVisibility(View.VISIBLE);
        itemView.setActivated(item.getMedia() != null && PlaybackStatus.isCurrentlyPlaying(item.getMedia()));
        capsule.bind(item, activity);

        if (coverHolder.getVisibility() == View.VISIBLE) {
            new CoverLoader()
                    .withUri(ImageResourceUtils.getEpisodeListImageLocation(item))
                    .withFallbackUri(item.getFeed().getImageUrl())
                    .withPlaceholderView(placeholder)
                    .withCoverView(cover)
                    .load();
        }
        bindDescription();
    }

    /**
     * Pages of a single show have no artwork in the rows, but the first lines of the description.
     */
    private void bindDescription() {
        if (descriptionLoader != null) {
            descriptionLoader.dispose();
            descriptionLoader = null;
        }
        if (coverHolder.getVisibility() == View.VISIBLE) {
            description.setVisibility(View.GONE);
            return;
        }
        String cached = DESCRIPTIONS.get(item.getId());
        if (cached != null) {
            description.setText(cached);
            description.setVisibility(cached.isEmpty() ? View.GONE : View.VISIBLE);
            return;
        }
        description.setText("\n"); // Reserves the two lines
        description.setVisibility(View.VISIBLE);
        final FeedItem loading = item;
        descriptionLoader = Single.fromCallable(() -> loadDescription(loading))
                .subscribeOn(Schedulers.computation())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(text -> {
                    description.setText(text);
                    description.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private static String loadDescription(FeedItem item) {
        if (item.getDescription() == null) {
            DBReader.loadDescriptionOfFeedItem(item);
        }
        String html = item.getDescription() == null ? "" : item.getDescription();
        html = html.substring(0, Math.min(html.length(), DESCRIPTION_HTML_LENGTH));
        String text = HtmlToPlainText.getPlainText(html).replaceAll("\\s+", " ").trim();
        text = text.substring(0, Math.min(text.length(), DESCRIPTION_LENGTH));
        DESCRIPTIONS.put(item.getId(), text);
        return text;
    }

    public void bindDummy() {
        item = new FeedItem();
        item.setFeed(new Feed("", ""));
        container.setAlpha(0.1f);
        isInbox.setVisibility(View.GONE);
        isVideo.setVisibility(View.GONE);
        isFavorite.setVisibility(View.GONE);
        isInQueue.setVisibility(View.GONE);
        downloadedIcon.setVisibility(View.GONE);
        moreIcon.setVisibility(View.INVISIBLE);
        description.setVisibility(View.GONE);
        title.setText("███████");
        pubDate.setText("████");
        capsule.bindDummy();
        dragHandle.setVisibility(View.GONE);
        itemView.setActivated(false);
        placeholder.setText("");
        if (coverHolder.getVisibility() == View.VISIBLE) {
            new CoverLoader()
                    .withResource(R.color.medium_gray)
                    .withPlaceholderView(placeholder)
                    .withCoverView(cover)
                    .load();
        }
    }

    public FeedItem getFeedItem() {
        return item;
    }

    public boolean isPlayingItem() {
        return item != null && item.getMedia() != null && PlaybackStatus.isPlaying(item.getMedia());
    }

    public void notifyPlaybackPositionUpdated(PlaybackPositionEvent event) {
        if (item.getMedia() != null) {
            item.getMedia().setPosition(event.getPosition());
            item.getMedia().setDuration(event.getDuration());
        }
        capsule.update(event);
    }

    /**
     * Hides the separator between date and icons if there are no icons.
     */
    public void hideSeparatorIfNecessary() {
        boolean hasIcons = isInQueue.getVisibility() == View.VISIBLE
                || isVideo.getVisibility() == View.VISIBLE
                || isFavorite.getVisibility() == View.VISIBLE;
        separatorIcons.setVisibility(hasIcons ? View.VISIBLE : View.GONE);
    }
}
