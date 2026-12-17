package com.foobnix.ui2.fragment;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.util.Pair;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.foobnix.android.utils.Apps;
import com.foobnix.android.utils.Dips;
import com.foobnix.android.utils.Keyboards;
import com.foobnix.android.utils.LOG;
import com.foobnix.android.utils.TxtUtils;
import com.foobnix.dao2.FileMeta;
import com.foobnix.model.AppState;
import com.foobnix.opds.Entry;
import com.foobnix.opds.OPDS;
import com.foobnix.opds.SamlibOPDS;
import com.foobnix.pdf.SlidingTabLayout;
import com.foobnix.pdf.info.AppsConfig;
import com.foobnix.pdf.info.ExtUtils;
import com.foobnix.pdf.info.R;
import com.foobnix.pdf.info.view.AlertDialogs;
import com.foobnix.pdf.info.widget.AddCatalogDialog;
import com.foobnix.pdf.info.wrapper.DocumentController;
import com.foobnix.ui2.store.BookStoreAdapters;
import com.foobnix.ui2.store.BookStoreAdapters.RowItem;
import com.foobnix.ui2.store.BookStoreAdapters.RowsAdapter;
import com.foobnix.ui2.store.BookStoreAdapters.ShelvesAdapter;
import com.foobnix.ui2.store.BookStoreDownloader;
import com.foobnix.ui2.store.BookStoreRepo;
import com.foobnix.ui2.store.BookStoreRepo.DetailResult;
import com.foobnix.ui2.store.BookStoreRepo.OpdsFeedResult;
import com.foobnix.ui2.store.BookStoreRepo.SearchResult;
import com.foobnix.ui2.store.BookStoreRepo.ShelvesResult;
import com.foobnix.ui2.store.BookStoreTheme;
import com.foobnix.ui2.store.StoreBook;
import com.foobnix.ui2.store.StoreShelf;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

public class BookStoreFragment2 extends UIFragment<StoreShelf> {

    public static final Pair<Integer, Integer> PAIR = new Pair<Integer, Integer>(R.string.book_store, R.drawable.f7_bag);

    private static final int MODE_SHELVES = 0;
    private static final int MODE_SHELF_LIST = 1;
    private static final int MODE_SEARCH = 2;
    private static final int MODE_OPDS_CATALOGS = 3;

    private static class NavState {
        final int mode;
        final String title;
        final String url;
        final String query;
        final boolean gutenbergHttpsOnly;
        String nextUrl;
        String searchTemplate;

        NavState(int mode, String title, String url, String query, boolean gutenbergHttpsOnly) {
            this.mode = mode;
            this.title = title;
            this.url = url;
            this.query = query;
            this.gutenbergHttpsOnly = gutenbergHttpsOnly;
        }
    }

    private View storeRoot;
    private View storeMainView;
    private View storeHeader;
    private View storeBackBtn;
    private ImageView storeBackIcon;
    private TextView storeBackText;
    private TextView storeTitle;
    private ImageView storeRefreshBtn;
    private ImageView storeOpdsBtn;
    private View storeSearchBox;
    private ImageView storeSearchIcon;
    private EditText storeSearchInput;
    private ImageView storeSearchClear;
    private View storeBanner;
    private ImageView storeBannerIcon;
    private TextView storeBannerText;
    private TextView storeBannerAction;
    private ProgressBar storeLoadingBar;
    private View storeStateView;
    private ProgressBar storeStateProgress;
    private ImageView storeStateIcon;
    private TextView storeStateTitle;
    private TextView storeStateMsg;
    private TextView storeStateRetry;

    private View storeDetailView;
    private View detailTopBar;
    private View detailBackBtn;
    private ImageView detailBackIcon;
    private TextView detailBackText;
    private ScrollView detailScroll;
    private ImageView detailCover;
    private TextView detailTitle;
    private TextView detailAuthor;
    private TextView detailBadge;
    private View detailReadBtn;
    private ProgressBar detailReadProgress;
    private TextView detailReadText;
    private View detailDownloadBox;
    private ProgressBar detailDownloadBar;
    private TextView detailDownloadStatus;
    private View detailDivider;
    private TextView detailAboutHeader;
    private ProgressBar detailDescProgress;
    private TextView detailDescription;
    private TextView detailSubjectsHeader;
    private TextView detailSubjects;

    private ShelvesAdapter shelvesAdapter;
    private RowsAdapter rowsAdapter;

    private final List<StoreShelf> cachedShelves = new ArrayList<>();
    private final Stack<NavState> navStack = new Stack<>();
    private NavState currentNav;
    private StoreBook currentDetailBook;
    private boolean currentDetailCustomOpds = false;
    private boolean downloadingBook = false;
    private int requestSeq = 0;
    private int detailSeq = 0;
    private int baseHeaderTopPad;
    private int baseDetailTopPad;
    private boolean suppressSearchTextWatcher = false;

    @Override
    public Pair<Integer, Integer> getNameAndIconRes() {
        return PAIR;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_book_store, container, false);

        storeRoot = view.findViewById(R.id.storeRoot);
        storeMainView = view.findViewById(R.id.storeMainView);
        storeHeader = view.findViewById(R.id.storeHeader);
        storeBackBtn = view.findViewById(R.id.storeBackBtn);
        storeBackIcon = view.findViewById(R.id.storeBackIcon);
        storeBackText = view.findViewById(R.id.storeBackText);
        storeTitle = view.findViewById(R.id.storeTitle);
        storeRefreshBtn = view.findViewById(R.id.storeRefreshBtn);
        storeOpdsBtn = view.findViewById(R.id.storeOpdsBtn);
        storeSearchBox = view.findViewById(R.id.storeSearchBox);
        storeSearchIcon = view.findViewById(R.id.storeSearchIcon);
        storeSearchInput = view.findViewById(R.id.storeSearchInput);
        storeSearchClear = view.findViewById(R.id.storeSearchClear);
        storeBanner = view.findViewById(R.id.storeBanner);
        storeBannerIcon = view.findViewById(R.id.storeBannerIcon);
        storeBannerText = view.findViewById(R.id.storeBannerText);
        storeBannerAction = view.findViewById(R.id.storeBannerAction);
        storeLoadingBar = view.findViewById(R.id.storeLoadingBar);
        recyclerView = view.findViewById(R.id.storeRecycler);
        storeStateView = view.findViewById(R.id.storeStateView);
        storeStateProgress = view.findViewById(R.id.storeStateProgress);
        storeStateIcon = view.findViewById(R.id.storeStateIcon);
        storeStateTitle = view.findViewById(R.id.storeStateTitle);
        storeStateMsg = view.findViewById(R.id.storeStateMsg);
        storeStateRetry = view.findViewById(R.id.storeStateRetry);

        storeDetailView = view.findViewById(R.id.storeDetailView);
        detailTopBar = view.findViewById(R.id.detailTopBar);
        detailBackBtn = view.findViewById(R.id.detailBackBtn);
        detailBackIcon = view.findViewById(R.id.detailBackIcon);
        detailBackText = view.findViewById(R.id.detailBackText);
        detailScroll = view.findViewById(R.id.detailScroll);
        detailCover = view.findViewById(R.id.detailCover);
        detailTitle = view.findViewById(R.id.detailTitle);
        detailAuthor = view.findViewById(R.id.detailAuthor);
        detailBadge = view.findViewById(R.id.detailBadge);
        detailReadBtn = view.findViewById(R.id.detailReadBtn);
        detailReadProgress = view.findViewById(R.id.detailReadProgress);
        detailReadText = view.findViewById(R.id.detailReadText);
        detailDownloadBox = view.findViewById(R.id.detailDownloadBox);
        detailDownloadBar = view.findViewById(R.id.detailDownloadBar);
        detailDownloadStatus = view.findViewById(R.id.detailDownloadStatus);
        detailDivider = view.findViewById(R.id.detailDivider);
        detailAboutHeader = view.findViewById(R.id.detailAboutHeader);
        detailDescProgress = view.findViewById(R.id.detailDescProgress);
        detailDescription = view.findViewById(R.id.detailDescription);
        detailSubjectsHeader = view.findViewById(R.id.detailSubjectsHeader);
        detailSubjects = view.findViewById(R.id.detailSubjects);

        baseHeaderTopPad = storeHeader.getPaddingTop();
        baseDetailTopPad = detailTopBar.getPaddingTop();

        storeTitle.setTypeface(Typeface.DEFAULT_BOLD);
        storeStateTitle.setTypeface(Typeface.DEFAULT_BOLD);
        detailTitle.setTypeface(Typeface.DEFAULT_BOLD);
        detailAboutHeader.setTypeface(Typeface.DEFAULT_BOLD);
        detailSubjectsHeader.setTypeface(Typeface.DEFAULT_BOLD);
        BookStoreTheme.roundCover(detailCover, 10);

        recyclerView.setLayoutManager(new LinearLayoutManager(getActivity()));
        shelvesAdapter = new ShelvesAdapter(
                book -> openDetail(book, false),
                shelf -> openShelfList(shelf, true),
                this::openOpdsCatalogs
        );
        rowsAdapter = new RowsAdapter(
                book -> openDetail(book, currentNav != null && !currentNav.gutenbergHttpsOnly),
                shelf -> openShelfList(shelf, currentNav == null || currentNav.gutenbergHttpsOnly),
                this::loadNextPage
        );

        bindActions();
        setupInsets();

        OPDS.buildProxy();
        currentNav = new NavState(MODE_SHELVES, getString(R.string.book_store), null, null, true);
        applyTheme();
        loadHomeShelves(false);

        return view;
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        applyTheme();
    }

    private void bindActions() {
        storeBackBtn.setOnClickListener(v -> goBack());
        detailBackBtn.setOnClickListener(v -> closeDetail());

        storeRefreshBtn.setOnClickListener(v -> refreshCurrent());
        storeOpdsBtn.setOnClickListener(v -> {
            if (currentNav != null && currentNav.mode == MODE_OPDS_CATALOGS) {
                showAddOpdsDialog();
            } else {
                openOpdsCatalogs();
            }
        });

        storeBannerAction.setOnClickListener(v -> refreshCurrent());
        storeStateRetry.setOnClickListener(v -> refreshCurrent());

        storeSearchInput.setOnEditorActionListener((TextView v, int actionId, KeyEvent event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                submitSearch();
                return true;
            }
            return false;
        });

        storeSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean hasText = s != null && s.length() > 0;
                storeSearchClear.setVisibility(hasText ? View.VISIBLE : View.GONE);
                if (!suppressSearchTextWatcher && !hasText && currentNav != null && currentNav.mode == MODE_SEARCH) {
                    goBack();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        storeSearchClear.setOnClickListener(v -> {
            storeSearchInput.setText("");
            Keyboards.close(storeSearchInput);
            if (currentNav != null && currentNav.mode == MODE_SEARCH) {
                goBack();
            }
        });

        detailReadBtn.setOnClickListener(v -> onReadClicked());
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(storeRoot, (v, insets) -> {
            applyInsets(insets);
            return insets;
        });
        storeRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                storeRoot.post(() -> {
                    if (isAdded() && storeRoot != null) {
                        applyInsets(ViewCompat.getRootWindowInsets(storeRoot));
                    }
                }));
    }

    private void applyInsets(WindowInsetsCompat insets) {
        Activity a = getActivity();
        if (a == null) {
            return;
        }
        DocumentController.keptClearOf(a, insets);
        int sysTop = DocumentController.keptClearOf(a, insets).top;
        int sysBottom = DocumentController.keptClearOf(a, insets).bottom;

        int topClear = sysTop;
        if (!SlidingTabLayout.isFloating()) {
            View strip = a.findViewById(R.id.imageParent1);
            topClear = strip != null ? strip.getHeight() : sysTop;
        }
        int bottomClear = (SlidingTabLayout.isFloating() ? SlidingTabLayout.floatingSpace() : 0) + sysBottom;

        if (storeHeader.getPaddingTop() != baseHeaderTopPad + topClear) {
            storeHeader.setPadding(storeHeader.getPaddingLeft(), baseHeaderTopPad + topClear,
                    storeHeader.getPaddingRight(), storeHeader.getPaddingBottom());
        }
        if (detailTopBar.getPaddingTop() != baseDetailTopPad + topClear) {
            detailTopBar.setPadding(detailTopBar.getPaddingLeft(), baseDetailTopPad + topClear,
                    detailTopBar.getPaddingRight(), detailTopBar.getPaddingBottom());
        }
        if (recyclerView.getPaddingBottom() != bottomClear) {
            recyclerView.setPadding(recyclerView.getPaddingLeft(), recyclerView.getPaddingTop(),
                    recyclerView.getPaddingRight(), bottomClear);
        }
        if (detailScroll.getPaddingBottom() != bottomClear) {
            detailScroll.setPadding(detailScroll.getPaddingLeft(), detailScroll.getPaddingTop(),
                    detailScroll.getPaddingRight(), bottomClear);
        }
    }

    private void applyTheme() {
        if (storeRoot == null) {
            return;
        }
        int bg = BookStoreTheme.bgGrouped();
        int card = BookStoreTheme.bgCard();
        int second = BookStoreTheme.bgSecondCard();
        int primary = BookStoreTheme.textPrimary();
        int secondary = BookStoreTheme.textSecondary();
        int accent = BookStoreTheme.accent();

        storeRoot.setBackgroundColor(bg);
        storeMainView.setBackgroundColor(bg);
        storeDetailView.setBackgroundColor(bg);
        storeHeader.setBackgroundColor(bg);
        detailTopBar.setBackgroundColor(bg);

        storeTitle.setTextColor(primary);
        storeBackText.setTextColor(accent);
        BookStoreTheme.tint(storeBackIcon, accent);
        detailBackText.setTextColor(accent);
        BookStoreTheme.tint(detailBackIcon, accent);

        int stroke = BookStoreTheme.isInk() ? BookStoreTheme.hairline() : 0;
        storeRefreshBtn.setBackground(BookStoreTheme.roundedBox(second, 18, stroke));
        BookStoreTheme.tint(storeRefreshBtn, accent);
        storeOpdsBtn.setBackground(BookStoreTheme.roundedBox(second, 18, stroke));
        BookStoreTheme.tint(storeOpdsBtn, accent);

        storeSearchBox.setBackground(BookStoreTheme.roundedBox(BookStoreTheme.isDark() ? card : second, 10, stroke));
        BookStoreTheme.tint(storeSearchIcon, secondary);
        storeSearchInput.setTextColor(primary);
        storeSearchInput.setHintTextColor(secondary);
        BookStoreTheme.tint(storeSearchClear, secondary);

        storeBanner.setBackground(BookStoreTheme.roundedBox(card, 10, stroke));
        storeBannerText.setTextColor(primary);
        storeBannerAction.setTextColor(accent);

        storeStateTitle.setTextColor(primary);
        storeStateMsg.setTextColor(secondary);
        storeStateRetry.setBackground(BookStoreTheme.roundedBox(accent, 20, 0));

        detailTitle.setTextColor(primary);
        detailAuthor.setTextColor(accent);
        detailReadBtn.setBackground(BookStoreTheme.roundedBox(accent, 22, 0));
        detailDownloadStatus.setTextColor(secondary);
        if (detailDownloadBar.getProgressDrawable() != null) {
            com.foobnix.pdf.info.TintUtil.setDrawableTint(detailDownloadBar.getProgressDrawable(), accent);
        }
        if (detailDownloadBar.getIndeterminateDrawable() != null) {
            com.foobnix.pdf.info.TintUtil.setDrawableTint(detailDownloadBar.getIndeterminateDrawable(), accent);
        }
        detailDivider.setBackgroundColor(BookStoreTheme.hairline());
        detailAboutHeader.setTextColor(primary);
        detailDescription.setTextColor(primary);
        detailSubjectsHeader.setTextColor(primary);
        detailSubjects.setTextColor(secondary);

        if (shelvesAdapter != null) {
            shelvesAdapter.notifyDataSetChanged();
        }
        if (rowsAdapter != null) {
            rowsAdapter.notifyDataSetChanged();
        }
        if (currentDetailBook != null && storeDetailView.getVisibility() == View.VISIBLE) {
            updateDetailDownloadedBadge();
        }
    }

    private void updateHeaderForNav() {
        if (currentNav == null) {
            return;
        }
        boolean isRoot = currentNav.mode == MODE_SHELVES && navStack.isEmpty();
        storeBackBtn.setVisibility(isRoot ? View.GONE : View.VISIBLE);
        storeTitle.setText(currentNav.title);
        storeTitle.setTextSize(isRoot ? 34f : 22f);
        storeSearchBox.setVisibility(currentNav.mode == MODE_OPDS_CATALOGS ? View.GONE : View.VISIBLE);
        storeRefreshBtn.setVisibility(currentNav.mode == MODE_OPDS_CATALOGS ? View.GONE : View.VISIBLE);
    }

    private void refreshCurrent() {
        if (currentNav == null) {
            return;
        }
        hideBanner();
        if (currentNav.mode == MODE_SHELVES) {
            loadHomeShelves(true);
        } else if (currentNav.mode == MODE_SHELF_LIST) {
            loadShelfList(currentNav, true, false);
        } else if (currentNav.mode == MODE_SEARCH) {
            runSearch(currentNav, false);
        } else if (currentNav.mode == MODE_OPDS_CATALOGS) {
            showOpdsCatalogsList();
        }
    }

    private void loadHomeShelves(final boolean forceRefresh) {
        final int seq = ++requestSeq;
        final Context app = getContext() != null ? getContext().getApplicationContext() : null;
        if (app == null) {
            return;
        }

        currentNav = new NavState(MODE_SHELVES, getString(R.string.book_store), null, null, true);
        updateHeaderForNav();
        recyclerView.setAdapter(shelvesAdapter);

        if (cachedShelves.isEmpty()) {
            List<StoreShelf> seed = BookStoreRepo.loadSeedShelves(app);
            if (!seed.isEmpty()) {
                cachedShelves.addAll(seed);
                shelvesAdapter.setShelves(cachedShelves);
            }
        } else {
            shelvesAdapter.setShelves(cachedShelves);
        }

        if (cachedShelves.isEmpty()) {
            showFullLoading();
        } else {
            hideStateView();
            storeLoadingBar.setVisibility(View.VISIBLE);
        }

        AppsConfig.executorService.execute(() -> {
            final ShelvesResult res = BookStoreRepo.loadShelves(app, forceRefresh);
            runOnUiIfAlive(seq, () -> {
                storeLoadingBar.setVisibility(View.GONE);
                if (res.shelves != null && !res.shelves.isEmpty()) {
                    cachedShelves.clear();
                    cachedShelves.addAll(res.shelves);
                    shelvesAdapter.setShelves(cachedShelves);
                    hideStateView();
                }
                if (cachedShelves.isEmpty()) {
                    if (res.offline) {
                        showFullOffline();
                    } else {
                        showFullError(res.errorMessage);
                    }
                } else if (res.offline) {
                    showBanner(R.drawable.f7_wifi_slash, BookStoreTheme.textSecondary(), getString(R.string.store_offline_banner), true);
                } else if (res.error) {
                    showBanner(R.drawable.f7_exclamationmark_circle, BookStoreTheme.red(), getString(R.string.store_error_msg), true);
                } else {
                    hideBanner();
                }
            });
        });
    }

    private void openShelfList(StoreShelf shelf, boolean gutenbergHttpsOnly) {
        String url = shelf.getFullOpdsUrl();
        if (TxtUtils.isEmpty(url)) {
            return;
        }
        Keyboards.close(storeSearchInput);
        navStack.push(currentNav);
        currentNav = new NavState(MODE_SHELF_LIST, shelf.title, url, null, gutenbergHttpsOnly);
        loadShelfList(currentNav, false, false);
    }

    private void loadShelfList(final NavState state, final boolean forceRefresh, final boolean append) {
        final int seq = ++requestSeq;
        final Context app = getContext() != null ? getContext().getApplicationContext() : null;
        if (app == null) {
            return;
        }
        final String targetUrl = append && TxtUtils.isNotEmpty(state.nextUrl) ? state.nextUrl : state.url;

        updateHeaderForNav();
        recyclerView.setAdapter(rowsAdapter);
        hideBanner();

        if (!append) {
            rowsAdapter.setRows(new ArrayList<>(), false);
            showFullLoading();
        } else {
            storeLoadingBar.setVisibility(View.VISIBLE);
        }

        AppsConfig.executorService.execute(() -> {
            final OpdsFeedResult res = BookStoreRepo.loadOpdsFeed(app, targetUrl, forceRefresh, state.gutenbergHttpsOnly);
            runOnUiIfAlive(seq, () -> {
                storeLoadingBar.setVisibility(View.GONE);
                if (res.needLogin && getActivity() != null) {
                    hideStateView();
                    AddCatalogDialog.showDialogLogin(getActivity(), targetUrl, () -> loadShelfList(state, true, false));
                    return;
                }
                List<RowItem> items = new ArrayList<>();
                for (StoreShelf sub : res.subFeeds) {
                    items.add(new RowItem(sub));
                }
                for (StoreBook b : res.books) {
                    items.add(new RowItem(b));
                }
                state.nextUrl = res.nextUrl;
                state.searchTemplate = res.searchTemplate;

                if (items.isEmpty() && !append) {
                    if (res.offline) {
                        showFullOffline();
                    } else if (TxtUtils.isNotEmpty(res.error)) {
                        showFullError(res.error);
                    } else {
                        showFullEmpty(getString(R.string.store_no_results));
                    }
                    return;
                }

                hideStateView();
                if (append) {
                    rowsAdapter.appendRows(items, TxtUtils.isNotEmpty(res.nextUrl));
                } else {
                    rowsAdapter.setRows(items, TxtUtils.isNotEmpty(res.nextUrl));
                }
                if (res.offline) {
                    showBanner(R.drawable.f7_wifi_slash, BookStoreTheme.textSecondary(), getString(R.string.store_offline_banner), true);
                } else if (TxtUtils.isNotEmpty(res.error)) {
                    showBanner(R.drawable.f7_exclamationmark_circle, BookStoreTheme.red(), res.error, true);
                }
            });
        });
    }

    private void submitSearch() {
        String query = storeSearchInput.getText() != null ? storeSearchInput.getText().toString().trim() : "";
        if (TxtUtils.isEmpty(query)) {
            return;
        }
        Keyboards.close(storeSearchInput);

        if (currentNav != null && currentNav.mode == MODE_SHELF_LIST && TxtUtils.isNotEmpty(currentNav.searchTemplate)) {
            String encoded = com.foobnix.pdf.info.Urls.encode(query).replace("+", "%20").replace(" ", "%20");
            String searchUrl = currentNav.searchTemplate.replace("{searchterms}", encoded).replace("{searchTerms}", encoded);
            navStack.push(currentNav);
            currentNav = new NavState(MODE_SHELF_LIST, query, searchUrl, query, currentNav.gutenbergHttpsOnly);
            loadShelfList(currentNav, false, false);
            return;
        }

        if (currentNav == null || currentNav.mode != MODE_SEARCH) {
            navStack.push(currentNav);
        }
        currentNav = new NavState(MODE_SEARCH, query, null, query, true);
        runSearch(currentNav, false);
    }

    private void runSearch(final NavState state, final boolean append) {
        final int seq = ++requestSeq;
        final Context app = getContext() != null ? getContext().getApplicationContext() : null;
        if (app == null) {
            return;
        }
        final String pageUrl = append ? state.nextUrl : null;

        updateHeaderForNav();
        recyclerView.setAdapter(rowsAdapter);
        hideBanner();

        if (!append) {
            rowsAdapter.setRows(new ArrayList<>(), false);
            showFullLoading();
        } else {
            storeLoadingBar.setVisibility(View.VISIBLE);
        }

        AppsConfig.executorService.execute(() -> {
            final SearchResult res = BookStoreRepo.search(app, state.query, pageUrl);
            runOnUiIfAlive(seq, () -> {
                storeLoadingBar.setVisibility(View.GONE);
                List<RowItem> items = new ArrayList<>();
                for (StoreBook b : res.books) {
                    items.add(new RowItem(b));
                }
                state.nextUrl = res.nextUrl;

                if (items.isEmpty() && !append) {
                    if (res.offline) {
                        showFullOffline();
                    } else if (TxtUtils.isNotEmpty(res.error)) {
                        showFullError(res.error);
                    } else {
                        showFullEmpty(getString(R.string.store_no_results));
                    }
                    return;
                }

                hideStateView();
                if (append) {
                    rowsAdapter.appendRows(items, TxtUtils.isNotEmpty(res.nextUrl));
                } else {
                    rowsAdapter.setRows(items, TxtUtils.isNotEmpty(res.nextUrl));
                }
                if (res.offline) {
                    showBanner(R.drawable.f7_wifi_slash, BookStoreTheme.textSecondary(), getString(R.string.store_offline_banner), true);
                }
            });
        });
    }

    private void loadNextPage() {
        if (currentNav == null || TxtUtils.isEmpty(currentNav.nextUrl)) {
            return;
        }
        if (currentNav.mode == MODE_SHELF_LIST) {
            loadShelfList(currentNav, false, true);
        } else if (currentNav.mode == MODE_SEARCH) {
            runSearch(currentNav, true);
        }
    }

    private void openOpdsCatalogs() {
        Keyboards.close(storeSearchInput);
        if (currentNav == null || currentNav.mode != MODE_OPDS_CATALOGS) {
            navStack.push(currentNav);
        }
        currentNav = new NavState(MODE_OPDS_CATALOGS, getString(R.string.store_opds_catalogs), null, null, false);
        showOpdsCatalogsList();
    }

    private void showOpdsCatalogsList() {
        updateHeaderForNav();
        hideBanner();
        hideStateView();
        recyclerView.setAdapter(rowsAdapter);

        AppState.get().allOPDSLinks = AppState.opdsMigrated(AppState.get().allOPDSLinks);
        String[] lines = AppState.get().allOPDSLinks.split(";");
        List<RowItem> rows = new ArrayList<>();
        for (String line : lines) {
            if (TxtUtils.isEmpty(line) || line.contains("star_1.png") || line.startsWith(SamlibOPDS.ROOT_FAVORITES)) {
                continue;
            }
            String[] it = line.split(",");
            if (it.length < 2) {
                continue;
            }
            final String url = it[0];
            final String title = it[1];
            final String sub = it.length > 2 ? it[2] : url;
            final String logo = it.length > 3 ? it[3] : "assets://opds/opds.png";
            final Entry entry = new Entry(url, title, sub, logo, true);
            entry.appState = line + ";";

            StoreShelf catShelf = new StoreShelf(title, url, new ArrayList<>());
            boolean isGutenberg = url.startsWith("https://www.gutenberg.org/");
            rows.add(new RowItem(null, catShelf, null, sub,
                    () -> openShelfList(catShelf, isGutenberg),
                    () -> {
                        if (getActivity() != null) {
                            AlertDialogs.showDialog(getActivity(),
                                    getString(R.string.do_you_want_to_delete_) + " " + title,
                                    getString(R.string.delete),
                                    () -> {
                                        AppState.get().allOPDSLinks = AppState.get().allOPDSLinks.replace(entry.appState, "");
                                        showOpdsCatalogsList();
                                    });
                        }
                    }));
        }

        StoreShelf addRow = new StoreShelf(getString(R.string.store_add_opds), "", new ArrayList<>());
        rows.add(new RowItem(null, addRow, null, getString(R.string.add_catalog), this::showAddOpdsDialog, null));
        rowsAdapter.setRows(rows, false);
    }

    private void showAddOpdsDialog() {
        if (getActivity() == null) {
            return;
        }
        AddCatalogDialog.showDialog(getActivity(), () -> {
            if (isAdded() && currentNav != null && currentNav.mode == MODE_OPDS_CATALOGS) {
                showOpdsCatalogsList();
            }
        }, null, true);
    }

    private void openDetail(final StoreBook book, final boolean allowCustomHttp) {
        if (book == null) {
            return;
        }
        Keyboards.close(storeSearchInput);
        currentDetailBook = book;
        currentDetailCustomOpds = allowCustomHttp;
        downloadingBook = false;

        detailTitle.setText(book.title);
        if (TxtUtils.isNotEmpty(book.author)) {
            detailAuthor.setText(book.author);
            detailAuthor.setVisibility(View.VISIBLE);
        } else {
            detailAuthor.setVisibility(View.GONE);
        }
        BookStoreTheme.loadCover(detailCover, book.getEffectiveCoverUrl(), 120, book.sourceTag);

        detailReadProgress.setVisibility(View.GONE);
        detailReadText.setText(R.string.store_read);
        detailDownloadBox.setVisibility(View.GONE);
        detailReadBtn.setEnabled(true);
        detailReadBtn.setAlpha(1f);
        updateDetailDownloadedBadge();

        bindDetailDescription(book, false);

        storeMainView.setVisibility(View.GONE);
        storeDetailView.setVisibility(View.VISIBLE);
        detailScroll.scrollTo(0, 0);

        if (book.gutenbergId > 0 && TxtUtils.isEmpty(book.description)) {
            final int dSeq = ++detailSeq;
            final Context app = getContext() != null ? getContext().getApplicationContext() : null;
            if (app != null) {
                detailDescProgress.setVisibility(View.VISIBLE);
                AppsConfig.executorService.execute(() -> {
                    final DetailResult res = BookStoreRepo.loadBookDetails(app, book);
                    runOnUiIfAlive(() -> {
                        if (dSeq != detailSeq || currentDetailBook != book) {
                            return;
                        }
                        detailDescProgress.setVisibility(View.GONE);
                        bindDetailDescription(res.book, res.offline);
                    });
                });
            }
        }
    }

    private void bindDetailDescription(StoreBook book, boolean offline) {
        detailDescProgress.setVisibility(View.GONE);
        if (TxtUtils.isNotEmpty(book.description)) {
            detailDescription.setText(book.description);
            detailDescription.setTextColor(BookStoreTheme.textPrimary());
        } else if (offline) {
            detailDescription.setText(R.string.store_offline_msg);
            detailDescription.setTextColor(BookStoreTheme.textSecondary());
        } else {
            detailDescription.setText(R.string.store_no_description);
            detailDescription.setTextColor(BookStoreTheme.textSecondary());
        }

        List<String> subs = book.getSubjects();
        if (!subs.isEmpty()) {
            detailSubjectsHeader.setVisibility(View.VISIBLE);
            detailSubjects.setVisibility(View.VISIBLE);
            detailSubjects.setText(android.text.TextUtils.join(" · ", subs));
        } else {
            detailSubjectsHeader.setVisibility(View.GONE);
            detailSubjects.setVisibility(View.GONE);
        }
    }

    private void updateDetailDownloadedBadge() {
        if (currentDetailBook == null || getContext() == null) {
            return;
        }
        File existing = BookStoreDownloader.findExistingFile(getContext(), currentDetailBook);
        if (existing != null) {
            detailBadge.setText(R.string.store_saved_in_library);
            detailBadge.setTextColor(BookStoreTheme.green());
        } else {
            String tag = TxtUtils.isNotEmpty(currentDetailBook.sourceTag) ? currentDetailBook.sourceTag : "EPUB";
            detailBadge.setText(tag);
            detailBadge.setTextColor(BookStoreTheme.textSecondary());
        }
    }

    private void onReadClicked() {
        final Activity activity = getActivity();
        if (activity == null || currentDetailBook == null || downloadingBook) {
            return;
        }
        downloadingBook = true;
        detailReadBtn.setEnabled(false);
        detailReadBtn.setAlpha(0.75f);
        detailReadProgress.setVisibility(View.VISIBLE);
        detailReadText.setText(R.string.store_downloading);
        detailDownloadBox.setVisibility(View.VISIBLE);
        detailDownloadBar.setIndeterminate(true);
        detailDownloadStatus.setText(R.string.store_downloading);

        final StoreBook targetBook = currentDetailBook;
        BookStoreDownloader.downloadAndOpen(activity, targetBook, currentDetailCustomOpds, new BookStoreDownloader.Callback() {
            @Override
            public void onProgress(long bytesRead, long totalBytes) {
                if (!isAdded() || currentDetailBook != targetBook) {
                    return;
                }
                detailDownloadBox.setVisibility(View.VISIBLE);
                if (totalBytes > 0) {
                    int pct = (int) Math.min(100L, Math.max(0L, (bytesRead * 100L) / totalBytes));
                    detailDownloadBar.setIndeterminate(false);
                    detailDownloadBar.setProgress(pct);
                    detailReadText.setText(pct + "%");
                    detailDownloadStatus.setText(formatKb(bytesRead) + " / " + formatKb(totalBytes) + " (" + pct + "%)");
                } else {
                    detailDownloadBar.setIndeterminate(true);
                    detailReadText.setText(R.string.store_downloading);
                    detailDownloadStatus.setText(formatKb(bytesRead));
                }
            }

            @Override
            public void onSuccess(FileMeta meta) {
                downloadingBook = false;
                if (!isAdded()) {
                    return;
                }
                detailReadProgress.setVisibility(View.GONE);
                detailDownloadBox.setVisibility(View.GONE);
                detailReadText.setText(R.string.store_read);
                detailReadBtn.setEnabled(true);
                detailReadBtn.setAlpha(1f);
                updateDetailDownloadedBadge();
                if (getActivity() != null && meta != null) {
                    ExtUtils.openFile(getActivity(), meta);
                }
            }

            @Override
            public void onError(boolean offline, String message) {
                downloadingBook = false;
                if (!isAdded()) {
                    return;
                }
                detailReadProgress.setVisibility(View.GONE);
                detailDownloadBox.setVisibility(View.GONE);
                detailReadText.setText(R.string.store_read);
                detailReadBtn.setEnabled(true);
                detailReadBtn.setAlpha(1f);
                if (getContext() != null) {
                    String err = offline ? getString(R.string.store_offline_title)
                            : (TxtUtils.isNotEmpty(message) ? getString(R.string.loading_error) + ": " + message : getString(R.string.loading_error));
                    Toast.makeText(getContext(), err, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private static String formatKb(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        return Math.max(1L, bytes / 1024L) + " KB";
    }

    private void closeDetail() {
        detailSeq++;
        storeDetailView.setVisibility(View.GONE);
        storeMainView.setVisibility(View.VISIBLE);
    }

    private void goBack() {
        if (navStack.isEmpty()) {
            return;
        }
        NavState prev = navStack.pop();
        currentNav = prev;
        if (prev.mode == MODE_SHELVES) {
            suppressSearchTextWatcher = true;
            storeSearchInput.setText("");
            suppressSearchTextWatcher = false;
            updateHeaderForNav();
            hideBanner();
            hideStateView();
            recyclerView.setAdapter(shelvesAdapter);
            if (!cachedShelves.isEmpty()) {
                shelvesAdapter.setShelves(cachedShelves);
            } else {
                loadHomeShelves(false);
            }
        } else if (prev.mode == MODE_SHELF_LIST) {
            loadShelfList(prev, false, false);
        } else if (prev.mode == MODE_SEARCH) {
            suppressSearchTextWatcher = true;
            storeSearchInput.setText(TxtUtils.nullToEmpty(prev.query));
            suppressSearchTextWatcher = false;
            runSearch(prev, false);
        } else if (prev.mode == MODE_OPDS_CATALOGS) {
            showOpdsCatalogsList();
        }
    }

    private void showBanner(int iconRes, int iconTint, String text, boolean showAction) {
        storeBanner.setVisibility(View.VISIBLE);
        storeBannerIcon.setImageResource(iconRes);
        BookStoreTheme.tint(storeBannerIcon, iconTint);
        storeBannerText.setText(text);
        storeBannerAction.setVisibility(showAction ? View.VISIBLE : View.GONE);
    }

    private void hideBanner() {
        storeBanner.setVisibility(View.GONE);
    }

    private void showFullLoading() {
        storeLoadingBar.setVisibility(View.GONE);
        storeStateView.setVisibility(View.VISIBLE);
        storeStateProgress.setVisibility(View.VISIBLE);
        storeStateIcon.setVisibility(View.GONE);
        storeStateTitle.setText(R.string.store_loading);
        storeStateMsg.setVisibility(View.GONE);
        storeStateRetry.setVisibility(View.GONE);
    }

    private void showFullOffline() {
        storeLoadingBar.setVisibility(View.GONE);
        storeStateView.setVisibility(View.VISIBLE);
        storeStateProgress.setVisibility(View.GONE);
        storeStateIcon.setVisibility(View.VISIBLE);
        storeStateIcon.setImageResource(R.drawable.f7_wifi_slash);
        BookStoreTheme.tint(storeStateIcon, BookStoreTheme.textSecondary());
        storeStateTitle.setText(R.string.store_offline_title);
        storeStateMsg.setVisibility(View.VISIBLE);
        storeStateMsg.setText(R.string.store_offline_msg);
        storeStateRetry.setVisibility(View.VISIBLE);
    }

    private void showFullError(String detail) {
        storeLoadingBar.setVisibility(View.GONE);
        storeStateView.setVisibility(View.VISIBLE);
        storeStateProgress.setVisibility(View.GONE);
        storeStateIcon.setVisibility(View.VISIBLE);
        storeStateIcon.setImageResource(R.drawable.f7_exclamationmark_circle);
        BookStoreTheme.tint(storeStateIcon, BookStoreTheme.red());
        storeStateTitle.setText(R.string.store_error_title);
        storeStateMsg.setVisibility(View.VISIBLE);
        storeStateMsg.setText(TxtUtils.isNotEmpty(detail) ? detail : getString(R.string.store_error_msg));
        storeStateRetry.setVisibility(View.VISIBLE);
    }

    private void showFullEmpty(String msg) {
        storeLoadingBar.setVisibility(View.GONE);
        storeStateView.setVisibility(View.VISIBLE);
        storeStateProgress.setVisibility(View.GONE);
        storeStateIcon.setVisibility(View.VISIBLE);
        storeStateIcon.setImageResource(R.drawable.f7_bag);
        BookStoreTheme.tint(storeStateIcon, BookStoreTheme.textSecondary());
        storeStateTitle.setText(msg);
        storeStateMsg.setVisibility(View.GONE);
        storeStateRetry.setVisibility(View.GONE);
    }

    private void hideStateView() {
        storeStateView.setVisibility(View.GONE);
    }

    private void runOnUiIfAlive(final int seq, final Runnable action) {
        Activity a = getActivity();
        if (a == null || Apps.isDestroyedActivity(a)) {
            return;
        }
        a.runOnUiThread(() -> {
            if (!isAdded() || Apps.isDestroyedActivity(getActivity()) || seq != requestSeq) {
                return;
            }
            action.run();
        });
    }

    private void runOnUiIfAlive(final Runnable action) {
        Activity a = getActivity();
        if (a == null || Apps.isDestroyedActivity(a)) {
            return;
        }
        a.runOnUiThread(() -> {
            if (!isAdded() || Apps.isDestroyedActivity(getActivity())) {
                return;
            }
            action.run();
        });
    }

    @Override
    public void onTintChanged() {
        applyTheme();
    }

    @Override
    public void onResume() {
        super.onResume();
        applyTheme();
    }

    @Override
    public boolean isBackPressed() {
        if (storeDetailView != null && storeDetailView.getVisibility() == View.VISIBLE) {
            closeDetail();
            return true;
        }
        if (!navStack.isEmpty()) {
            goBack();
            return true;
        }
        return false;
    }

    @Override
    public void notifyFragment() {
        applyTheme();
    }

    @Override
    public void resetFragment() {
        applyTheme();
        if (cachedShelves.isEmpty()) {
            loadHomeShelves(false);
        }
    }
}
