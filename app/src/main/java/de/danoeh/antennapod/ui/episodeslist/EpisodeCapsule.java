package de.danoeh.antennapod.ui.episodeslist;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.actionbutton.ItemActionButton;
import de.danoeh.antennapod.event.playback.PlaybackPositionEvent;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface;
import de.danoeh.antennapod.playback.service.PlaybackStatus;
import de.danoeh.antennapod.ui.common.CircularProgressBar;

/**
 * The rounded play button of an episode with the length, or the progress and the time that is left.
 */
public class EpisodeCapsule {
    public final View button;
    public final ImageView icon;
    private final CircularProgressBar downloadProgress;
    private final ProgressBar playProgress;
    private final TextView label;

    EpisodeCapsule(View itemView) {
        button = itemView.findViewById(R.id.secondaryActionButton);
        icon = itemView.findViewById(R.id.secondaryActionIcon);
        downloadProgress = itemView.findViewById(R.id.secondaryActionProgress);
        playProgress = itemView.findViewById(R.id.progressBar);
        label = itemView.findViewById(R.id.capsuleLabel);
    }

    void bind(FeedItem item, Context context) {
        ItemActionButton actionButton = ItemActionButton.forItem(item);
        actionButton.configure(button, icon, context);
        button.setFocusable(false);
        FeedMedia media = item.getMedia();
        playProgress.setVisibility(View.GONE);
        if (media == null) {
            downloadProgress.setPercentage(0, item);
            downloadProgress.setIndeterminate(false);
            label.setText(actionButton.getLabel());
            return;
        }
        boolean isDownloading = DownloadServiceInterface.get().isDownloadingEpisode(media.getDownloadUrl());
        if (isDownloading) {
            float percent = 0.01f * DownloadServiceInterface.get().getProgress(media.getDownloadUrl());
            downloadProgress.setPercentage(Math.max(percent, 0.01f), item);
            downloadProgress.setIndeterminate(
                    DownloadServiceInterface.get().isEpisodeQueued(media.getDownloadUrl()));
        } else {
            downloadProgress.setPercentage(media.isDownloaded() ? 1 : 0, item);
            downloadProgress.setIndeterminate(false);
        }
        if (media.getDuration() > 0 && (PlaybackStatus.isPlaying(media) || item.isInProgress())) {
            showProgress(media.getPosition(), media.getDuration());
        } else if (isDownloading) {
            label.setText(R.string.pear_downloading);
        } else if (item.isPlayed()) {
            label.setText(R.string.pear_played);
        } else if (media.getDuration() > 0) {
            label.setText(formatLength(context, media.getDuration()));
        } else {
            label.setText(R.string.pear_play);
        }
    }

    void bindDummy() {
        icon.setImageDrawable(null);
        downloadProgress.setPercentage(0, null);
        downloadProgress.setIndeterminate(false);
        playProgress.setVisibility(View.GONE);
        label.setText("████");
    }

    void update(PlaybackPositionEvent event) {
        if (event.getDuration() > 0 && event.getPosition() != FeedMedia.INVALID_TIME) {
            showProgress(event.getPosition(), event.getDuration());
        }
    }

    private void showProgress(int position, int duration) {
        playProgress.setVisibility(View.VISIBLE);
        playProgress.setProgress(Math.max(6, (int) (100.0 * position / duration)));
        Context context = label.getContext();
        label.setText(context.getString(R.string.pear_left, formatLength(context, Math.max(duration - position, 0))));
    }

    public static String formatLength(Context context, int milliseconds) {
        int minutes = Math.max(1, Math.round(milliseconds / 60000f));
        if (minutes < 60) {
            return context.getString(R.string.pear_min, minutes);
        } else if (minutes % 60 == 0) {
            return context.getString(R.string.pear_hr, minutes / 60);
        }
        return context.getString(R.string.pear_hr_min, minutes / 60, minutes % 60);
    }
}
