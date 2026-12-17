package de.danoeh.antennapod.ui.discovery;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.FitCenter;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import de.danoeh.antennapod.net.discovery.ItunesTopListLoader;
import de.danoeh.antennapod.net.discovery.PodcastSearchResult;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.ui.appstartintent.OnlineFeedviewActivityStarter;
import de.danoeh.antennapod.ui.common.ImagePlaceholder;
import de.danoeh.antennapod.ui.discovery.databinding.ChartShelfBinding;
import de.danoeh.antennapod.ui.discovery.databinding.ChartShelfItemBinding;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sideways scrolling row of shows out of the public charts.
 */
public class ChartShelf extends LinearLayout {
    /** iTunes genre ids and their names, in the order in which they are shown. */
    public static final int[][] GENRES = {
            {1489, R.string.pear_genre_news}, {1303, R.string.pear_genre_comedy},
            {1488, R.string.pear_genre_true_crime}, {1324, R.string.pear_genre_society},
            {1321, R.string.pear_genre_business}, {1318, R.string.pear_genre_technology},
            {1304, R.string.pear_genre_education}, {1512, R.string.pear_genre_health},
            {1487, R.string.pear_genre_history}, {1301, R.string.pear_genre_arts},
            {1310, R.string.pear_genre_music}, {1533, R.string.pear_genre_science},
            {1545, R.string.pear_genre_sports}, {1305, R.string.pear_genre_kids},
            {1309, R.string.pear_genre_tv}, {1314, R.string.pear_genre_religion}};

    private static final String TAG = "ChartShelf";
    private static final int NUM_SHOWS = 25;
    private final ChartShelfBinding viewBinding;
    private final ShelfAdapter adapter = new ShelfAdapter();
    private final int genre;
    private Disposable disposable;

    public interface OnMoreClickListener {
        void onMoreClick(int genre, String title);
    }

    public ChartShelf(Context context, int genre, @StringRes int title, OnMoreClickListener listener) {
        super(context);
        this.genre = genre;
        setOrientation(VERTICAL);
        viewBinding = ChartShelfBinding.inflate(LayoutInflater.from(context), this);
        viewBinding.title.setText(title);
        viewBinding.header.setOnClickListener(v -> listener.onMoreClick(genre, context.getString(title)));
        viewBinding.shows.setLayoutManager(new LinearLayoutManager(context, RecyclerView.HORIZONTAL, false));
        viewBinding.shows.setHasFixedSize(true);
        viewBinding.shows.setItemAnimator(null);
        viewBinding.shows.setNestedScrollingEnabled(false);
        viewBinding.shows.setAdapter(adapter);
        viewBinding.retryButton.setOnClickListener(v -> load());
        adapter.update(Collections.nCopies(4, PodcastSearchResult.dummy()));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (adapter.isPlaceholder()) {
            load();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (disposable != null) {
            disposable.dispose();
        }
    }

    private void load() {
        if (disposable != null) {
            disposable.dispose();
        }
        viewBinding.errorContainer.setVisibility(GONE);
        viewBinding.shows.setVisibility(VISIBLE);
        final Context appContext = getContext().getApplicationContext();
        SharedPreferences prefs = appContext.getSharedPreferences(ItunesTopListLoader.PREFS, Context.MODE_PRIVATE);
        String country = prefs.getString(ItunesTopListLoader.PREF_KEY_COUNTRY_CODE,
                ItunesTopListLoader.COUNTRY_CODE_UNSET);
        disposable = Observable.fromCallable(() -> new ItunesTopListLoader(appContext)
                        .loadToplist(country, genre, NUM_SHOWS, DBReader.getFeedList()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(shows -> {
                    setVisibility(shows.isEmpty() ? GONE : VISIBLE);
                    adapter.update(shows);
                }, error -> {
                    Log.e(TAG, Log.getStackTraceString(error));
                    viewBinding.shows.setVisibility(GONE);
                    viewBinding.errorContainer.setVisibility(VISIBLE);
                });
    }

    private static class ShelfAdapter extends RecyclerView.Adapter<ShelfHolder> {
        private List<PodcastSearchResult> shows = new ArrayList<>();

        void update(List<PodcastSearchResult> newShows) {
            shows = newShows;
            notifyDataSetChanged();
        }

        boolean isPlaceholder() {
            return shows.isEmpty() || TextUtils.isEmpty(shows.get(0).feedUrl);
        }

        @NonNull
        @Override
        public ShelfHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ShelfHolder(ChartShelfItemBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ShelfHolder holder, int position) {
            holder.bind(shows.get(position));
        }

        @Override
        public int getItemCount() {
            return shows.size();
        }
    }

    private static class ShelfHolder extends RecyclerView.ViewHolder {
        private final ChartShelfItemBinding item;

        ShelfHolder(ChartShelfItemBinding item) {
            super(item.getRoot());
            this.item = item;
        }

        void bind(PodcastSearchResult show) {
            View view = item.getRoot();
            Context context = view.getContext();
            item.title.setText(show.title);
            item.author.setText(show.author);
            float radius = 10 * context.getResources().getDisplayMetrics().density;
            Glide.with(context)
                    .load(show.imageUrl)
                    .apply(new RequestOptions()
                            .placeholder(ImagePlaceholder.getDrawable(context, radius))
                            .transform(new FitCenter(), new RoundedCorners((int) radius))
                            .dontAnimate())
                    .into(item.cover);
            view.setOnClickListener(TextUtils.isEmpty(show.feedUrl) ? null : v -> context.startActivity(
                    new OnlineFeedviewActivityStarter(context, show.feedUrl).getIntent()));
        }
    }
}
