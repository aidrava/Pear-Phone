package de.danoeh.antennapod.ui.screen;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.ContextMenu;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.FitCenter;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.databinding.PearSearchFragmentBinding;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.net.discovery.CombinedSearcher;
import de.danoeh.antennapod.net.discovery.PodcastSearchResult;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.ui.MenuItemUtils;
import de.danoeh.antennapod.ui.appstartintent.OnlineFeedviewActivityStarter;
import de.danoeh.antennapod.ui.common.ImagePlaceholder;
import de.danoeh.antennapod.ui.common.Keyboard;
import de.danoeh.antennapod.ui.discovery.ChartShelf;
import de.danoeh.antennapod.ui.discovery.DiscoveryFragment;
import de.danoeh.antennapod.ui.episodeslist.EpisodeItemListAdapter;
import de.danoeh.antennapod.ui.episodeslist.FeedItemMenuHandler;
import de.danoeh.antennapod.ui.screen.feed.FeedItemlistFragment;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Search tab: categories to browse, and one field for all podcasts and for the library.
 */
public class PearSearchFragment extends Fragment {
    public static final String TAG = "PearSearchFragment";
    private static final int DEBOUNCE_MILLIS = 600;
    private static final int[] TILE_COLORS = {0xFFD70015, 0xFFC93400, 0xFF8944AB, 0xFF248A3D, 0xFF0040DD, 0xFF0071A4,
        0xFFB25000, 0xFFD30F45, 0xFF7F6545, 0xFF3634A3};

    private final Handler debouncer = new Handler(Looper.getMainLooper());
    private final ShowsAdapter shows = new ShowsAdapter();
    private EpisodeItemListAdapter episodes;
    private PearSearchFragmentBinding viewBinding;
    private Disposable disposable;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        viewBinding = PearSearchFragmentBinding.inflate(inflater, container, false);
        ((MainActivity) requireActivity()).setupToolbarToggle(viewBinding.toolbar, false);
        setupCategories();

        episodes = new EpisodeItemListAdapter(requireActivity()) {
            @Override
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                super.onCreateContextMenu(menu, v, menuInfo);
                MenuItemUtils.setOnClickListeners(menu, PearSearchFragment.this::onEpisodeMenuItemClick);
            }
        };
        viewBinding.results.setLayoutManager(new LinearLayoutManager(getContext()));
        viewBinding.results.setAdapter(new ConcatAdapter(shows, episodes));
        viewBinding.results.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    Keyboard.hide(getActivity());
                }
            }
        });

        viewBinding.segmentAll.setSelected(true);
        viewBinding.segmentAll.setOnClickListener(v -> selectSegment(false));
        viewBinding.segmentLibrary.setOnClickListener(v -> selectSegment(true));
        viewBinding.clear.setOnClickListener(v -> viewBinding.query.setText(""));
        viewBinding.query.setOnEditorActionListener((v, actionId, event) -> {
            Keyboard.hide(getActivity());
            search();
            return true;
        });
        viewBinding.query.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                debouncer.removeCallbacksAndMessages(null);
                if (text.length() == 0) {
                    search();
                } else {
                    viewBinding.clear.setVisibility(View.VISIBLE);
                    debouncer.postDelayed(PearSearchFragment.this::search, DEBOUNCE_MILLIS);
                }
            }
        });
        return viewBinding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        debouncer.removeCallbacksAndMessages(null);
        if (disposable != null) {
            disposable.dispose();
        }
        viewBinding = null;
    }

    private void setupCategories() {
        final float density = getResources().getDisplayMetrics().density;
        final int gap = (int) (12 * density);
        LinearLayout row = null;
        for (int i = 0; i < ChartShelf.GENRES.length; i++) {
            final int genre = ChartShelf.GENRES[i][0];
            final String name = getString(ChartShelf.GENRES[i][1]);
            if (i % 2 == 0) {
                row = new LinearLayout(getContext());
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, (int) (92 * density));
                rowParams.bottomMargin = gap;
                viewBinding.categories.addView(row, rowParams);
            }
            TextView tile = new TextView(getContext());
            tile.setText(name);
            TextViewCompat.setTextAppearance(tile, R.style.Pear_Headline);
            tile.setTextColor(Color.WHITE);
            tile.setGravity(Gravity.BOTTOM | Gravity.START);
            tile.setPadding(gap, gap, gap, gap);
            tile.setBackgroundResource(R.drawable.pear_card);
            tile.setBackgroundTintList(ColorStateList.valueOf(TILE_COLORS[i % TILE_COLORS.length]));
            tile.setOnClickListener(v -> ((MainActivity) requireActivity())
                    .loadChildFragment(DiscoveryFragment.newInstance(genre, name)));
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            params.setMarginStart(i % 2 == 0 ? 0 : gap);
            row.addView(tile, params);
        }
    }

    private void selectSegment(boolean library) {
        viewBinding.segmentAll.setSelected(!library);
        viewBinding.segmentLibrary.setSelected(library);
        search();
    }

    private boolean onEpisodeMenuItemClick(MenuItem item) {
        FeedItem episode = episodes.getLongPressedItem();
        return episode != null && FeedItemMenuHandler.onMenuItemClicked(this, item.getItemId(), episode);
    }

    private void search() {
        if (viewBinding == null) {
            return;
        }
        debouncer.removeCallbacksAndMessages(null);
        if (disposable != null) {
            disposable.dispose();
        }
        final String query = viewBinding.query.getText().toString().trim();
        final boolean isEmpty = TextUtils.isEmpty(query);
        viewBinding.clear.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        viewBinding.segments.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        viewBinding.browseScroll.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        viewBinding.results.setVisibility(View.GONE);
        viewBinding.message.setVisibility(View.GONE);
        viewBinding.progressBar.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        if (isEmpty) {
            return;
        }
        if (query.matches("https?://.+")) {
            viewBinding.progressBar.setVisibility(View.GONE);
            startActivity(new OnlineFeedviewActivityStarter(getContext(), query).withManualUrl().getIntent());
            return;
        }
        Single<Results> results = viewBinding.segmentLibrary.isSelected()
                ? Single.fromCallable(() -> searchLibrary(query)).subscribeOn(Schedulers.computation())
                : new CombinedSearcher().search(query).map(this::toResults);
        disposable = results.observeOn(AndroidSchedulers.mainThread()).subscribe(found -> {
            shows.update(found.shows);
            episodes.updateItems(found.episodes);
            showMessageIf(found.shows.isEmpty() && found.episodes.isEmpty(), query);
        }, error -> {
            Log.e(TAG, Log.getStackTraceString(error));
            showMessageIf(true, query);
        });
    }

    private void showMessageIf(boolean isEmpty, String query) {
        viewBinding.progressBar.setVisibility(View.GONE);
        viewBinding.results.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        viewBinding.results.scrollToPosition(0);
        viewBinding.message.setText(getString(R.string.no_results_for_query, query));
        viewBinding.message.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    private Results searchLibrary(String query) {
        List<ShowRow> rows = new ArrayList<>();
        for (Feed feed : DBReader.searchFeeds(query, FeedItemFilter.unfiltered())) {
            final long id = feed.getId();
            rows.add(new ShowRow(feed.getTitle(), feed.getAuthor(), feed.getImageUrl(), () ->
                    ((MainActivity) requireActivity()).loadChildFragment(FeedItemlistFragment.newInstance(id))));
        }
        return new Results(rows, DBReader.searchFeedItems(0, query, FeedItemFilter.unfiltered()));
    }

    private Results toResults(List<PodcastSearchResult> found) {
        List<ShowRow> rows = new ArrayList<>();
        for (PodcastSearchResult show : found) {
            if (!TextUtils.isEmpty(show.feedUrl)) {
                rows.add(new ShowRow(show.title, show.author, show.imageUrl, () -> startActivity(
                        new OnlineFeedviewActivityStarter(getContext(), show.feedUrl).getIntent())));
            }
        }
        return new Results(rows, Collections.emptyList());
    }

    private static class Results {
        final List<ShowRow> shows;
        final List<FeedItem> episodes;

        Results(List<ShowRow> shows, List<FeedItem> episodes) {
            this.shows = shows;
            this.episodes = episodes;
        }
    }

    private static class ShowRow {
        final String title;
        final String author;
        final String imageUrl;
        final Runnable open;

        ShowRow(String title, String author, String imageUrl, Runnable open) {
            this.title = title;
            this.author = author;
            this.imageUrl = imageUrl;
            this.open = open;
        }
    }

    private static class ShowsAdapter extends RecyclerView.Adapter<ShowHolder> {
        private List<ShowRow> rows = Collections.emptyList();

        void update(List<ShowRow> newRows) {
            rows = newRows;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ShowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ShowHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.online_search_listitem, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ShowHolder holder, int position) {
            holder.bind(rows.get(position));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static class ShowHolder extends RecyclerView.ViewHolder {
        private final ImageView cover;
        private final TextView title;
        private final TextView author;

        ShowHolder(View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.imgvCover);
            title = itemView.findViewById(R.id.txtvTitle);
            author = itemView.findViewById(R.id.txtvAuthor);
            itemView.setBackgroundResource(R.drawable.pear_press);
        }

        void bind(ShowRow row) {
            title.setText(row.title);
            author.setText(row.author);
            author.setVisibility(TextUtils.isEmpty(row.author) ? View.GONE : View.VISIBLE);
            float radius = 8 * itemView.getResources().getDisplayMetrics().density;
            Glide.with(itemView)
                    .load(row.imageUrl)
                    .apply(new RequestOptions()
                            .placeholder(ImagePlaceholder.getDrawable(itemView.getContext(), radius))
                            .transform(new FitCenter(), new RoundedCorners((int) radius))
                            .dontAnimate())
                    .into(cover);
            itemView.setOnClickListener(v -> row.open.run());
        }
    }
}
