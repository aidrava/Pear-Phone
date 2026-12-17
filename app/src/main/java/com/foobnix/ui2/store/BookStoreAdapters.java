package com.foobnix.ui2.store;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.foobnix.android.utils.Dips;
import com.foobnix.android.utils.TxtUtils;
import com.foobnix.pdf.info.R;

import java.util.ArrayList;
import java.util.List;

public final class BookStoreAdapters {

    public interface OnBookClick {
        void onBook(StoreBook book);
    }

    public interface OnShelfClick {
        void onShelf(StoreShelf shelf);
    }

    public interface OnOpdsFooterClick {
        void onOpenOpdsCatalogs();
    }

    public interface OnLoadMoreClick {
        void onLoadMore();
    }

    private BookStoreAdapters() {
    }

    public static class ShelvesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_SHELF = 0;
        private static final int TYPE_OPDS_FOOTER = 1;

        private final List<StoreShelf> shelves = new ArrayList<>();
        private final OnBookClick onBookClick;
        private final OnShelfClick onShelfClick;
        private final OnOpdsFooterClick onOpdsFooterClick;
        private final RecyclerView.RecycledViewPool sharedPool = new RecyclerView.RecycledViewPool();

        public ShelvesAdapter(OnBookClick onBookClick,
                              OnShelfClick onShelfClick,
                              OnOpdsFooterClick onOpdsFooterClick) {
            this.onBookClick = onBookClick;
            this.onShelfClick = onShelfClick;
            this.onOpdsFooterClick = onOpdsFooterClick;
        }

        public void setShelves(List<StoreShelf> items) {
            shelves.clear();
            if (items != null) {
                shelves.addAll(items);
            }
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return position < shelves.size() ? TYPE_SHELF : TYPE_OPDS_FOOTER;
        }

        @Override
        public int getItemCount() {
            return shelves.isEmpty() ? 0 : shelves.size() + 1;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_OPDS_FOOTER) {
                View v = inf.inflate(R.layout.item_store_book_row, parent, false);
                return new FooterVH(v);
            }
            View v = inf.inflate(R.layout.item_store_shelf, parent, false);
            return new ShelfVH(v, sharedPool);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof ShelfVH) {
                ((ShelfVH) holder).bind(shelves.get(position), onBookClick, onShelfClick);
            } else if (holder instanceof FooterVH) {
                ((FooterVH) holder).bind(onOpdsFooterClick);
            }
        }

        static class ShelfVH extends RecyclerView.ViewHolder {
            final View header;
            final TextView title;
            final TextView seeAll;
            final ImageView chevron;
            final RecyclerView booksRecycler;
            final ShelfBooksAdapter booksAdapter;

            ShelfVH(View itemView, RecyclerView.RecycledViewPool pool) {
                super(itemView);
                header = itemView.findViewById(R.id.shelfHeader);
                title = itemView.findViewById(R.id.shelfTitle);
                seeAll = itemView.findViewById(R.id.shelfSeeAll);
                chevron = itemView.findViewById(R.id.shelfChevron);
                booksRecycler = itemView.findViewById(R.id.shelfBooksRecycler);
                booksRecycler.setLayoutManager(new LinearLayoutManager(itemView.getContext(), LinearLayoutManager.HORIZONTAL, false));
                booksRecycler.setRecycledViewPool(pool);
                booksAdapter = new ShelfBooksAdapter();
                booksRecycler.setAdapter(booksAdapter);
                title.setTypeface(Typeface.DEFAULT_BOLD);
            }

            void bind(final StoreShelf shelf, final OnBookClick onBook, final OnShelfClick onShelf) {
                title.setText(shelf.title);
                title.setTextColor(BookStoreTheme.textPrimary());
                seeAll.setTextColor(BookStoreTheme.accent());
                BookStoreTheme.tint(chevron, BookStoreTheme.accent());

                boolean hasLink = TxtUtils.isNotEmpty(shelf.getFullOpdsUrl());
                seeAll.setVisibility(hasLink ? View.VISIBLE : View.GONE);
                chevron.setVisibility(hasLink ? View.VISIBLE : View.GONE);
                header.setOnClickListener(hasLink && onShelf != null ? v -> onShelf.onShelf(shelf) : null);

                booksAdapter.setBooks(shelf.books, onBook);
            }
        }

        static class FooterVH extends RecyclerView.ViewHolder {
            final View container;
            final ImageView cover;
            final TextView title;
            final TextView subtitle;
            final ImageView chevron;
            final View hairline;

            FooterVH(View itemView) {
                super(itemView);
                container = itemView.findViewById(R.id.rowContainer);
                cover = itemView.findViewById(R.id.rowCover);
                title = itemView.findViewById(R.id.rowTitle);
                subtitle = itemView.findViewById(R.id.rowSubtitle);
                chevron = itemView.findViewById(R.id.rowChevron);
                hairline = itemView.findViewById(R.id.rowHairline);
                title.setTypeface(Typeface.DEFAULT_BOLD);
            }

            void bind(final OnOpdsFooterClick onClick) {
                cover.setVisibility(View.GONE);
                hairline.setVisibility(View.GONE);
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) container.getLayoutParams();
                lp.topMargin = Dips.DP_10;
                container.setLayoutParams(lp);
                container.setPadding(Dips.dpToPx(16), Dips.dpToPx(14), Dips.dpToPx(16), Dips.dpToPx(14));
                container.setBackground(BookStoreTheme.roundedBox(
                        BookStoreTheme.bgCard(), 12, BookStoreTheme.isInk() ? BookStoreTheme.hairline() : 0));

                title.setText(R.string.store_opds_catalogs);
                title.setTextColor(BookStoreTheme.textPrimary());
                subtitle.setText(R.string.store_add_opds);
                subtitle.setTextColor(BookStoreTheme.accent());
                BookStoreTheme.tint(chevron, BookStoreTheme.textSecondary());
                itemView.setOnClickListener(onClick != null ? v -> onClick.onOpenOpdsCatalogs() : null);
            }
        }
    }

    public static class ShelfBooksAdapter extends RecyclerView.Adapter<ShelfBooksAdapter.BookCardVH> {
        private final List<StoreBook> books = new ArrayList<>();
        private OnBookClick onBookClick;

        public void setBooks(List<StoreBook> items, OnBookClick listener) {
            books.clear();
            if (items != null) {
                books.addAll(items);
            }
            onBookClick = listener;
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return books.size();
        }

        @NonNull
        @Override
        public BookCardVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_store_book_card, parent, false);
            return new BookCardVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull BookCardVH holder, int position) {
            holder.bind(books.get(position), onBookClick);
        }

        static class BookCardVH extends RecyclerView.ViewHolder {
            final ImageView cover;
            final TextView title;
            final TextView author;

            BookCardVH(View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.bookCover);
                title = itemView.findViewById(R.id.bookTitle);
                author = itemView.findViewById(R.id.bookAuthor);
                BookStoreTheme.roundCover(cover, 8);
            }

            void bind(final StoreBook book, final OnBookClick listener) {
                title.setText(book.title);
                title.setTextColor(BookStoreTheme.textPrimary());
                if (TxtUtils.isNotEmpty(book.author)) {
                    author.setText(book.author);
                    author.setVisibility(View.VISIBLE);
                    author.setTextColor(BookStoreTheme.textSecondary());
                } else {
                    author.setVisibility(View.GONE);
                }
                BookStoreTheme.loadCover(cover, book.getEffectiveCoverUrl(), 96, book.sourceTag);
                itemView.setOnClickListener(listener != null ? v -> listener.onBook(book) : null);
            }
        }
    }

    public static class RowItem {
        public final StoreBook book;
        public final StoreShelf folder;
        public final String badge;
        public final String customSub;
        public final Runnable customAction;
        public final Runnable customLongAction;

        public RowItem(StoreBook book) {
            this(book, null, null, null, null, null);
        }

        public RowItem(StoreShelf folder) {
            this(null, folder, null, null, null, null);
        }

        public RowItem(StoreBook book, StoreShelf folder, String badge, String customSub, Runnable customAction, Runnable customLongAction) {
            this.book = book;
            this.folder = folder;
            this.badge = badge;
            this.customSub = customSub;
            this.customAction = customAction;
            this.customLongAction = customLongAction;
        }
    }

    public static class RowsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_ROW = 0;
        private static final int TYPE_LOAD_MORE = 1;

        private final List<RowItem> rows = new ArrayList<>();
        private boolean hasMore;
        private final OnBookClick onBookClick;
        private final OnShelfClick onShelfClick;
        private final OnLoadMoreClick onLoadMoreClick;

        public RowsAdapter(OnBookClick onBookClick, OnShelfClick onShelfClick, OnLoadMoreClick onLoadMoreClick) {
            this.onBookClick = onBookClick;
            this.onShelfClick = onShelfClick;
            this.onLoadMoreClick = onLoadMoreClick;
        }

        public void setRows(List<RowItem> items, boolean hasMore) {
            rows.clear();
            if (items != null) {
                rows.addAll(items);
            }
            this.hasMore = hasMore;
            notifyDataSetChanged();
        }

        public void appendRows(List<RowItem> items, boolean hasMore) {
            if (items != null && !items.isEmpty()) {
                rows.addAll(items);
            }
            this.hasMore = hasMore;
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return position < rows.size() ? TYPE_ROW : TYPE_LOAD_MORE;
        }

        @Override
        public int getItemCount() {
            return rows.size() + (hasMore ? 1 : 0);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_store_book_row, parent, false);
            if (viewType == TYPE_LOAD_MORE) {
                return new LoadMoreVH(v);
            }
            return new RowVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof RowVH) {
                boolean isLast = position == rows.size() - 1;
                ((RowVH) holder).bind(rows.get(position), isLast, onBookClick, onShelfClick);
            } else if (holder instanceof LoadMoreVH) {
                ((LoadMoreVH) holder).bind(onLoadMoreClick);
            }
        }

        static class RowVH extends RecyclerView.ViewHolder {
            final ImageView cover;
            final TextView title;
            final TextView subtitle;
            final TextView badge;
            final ImageView chevron;
            final View hairline;

            RowVH(View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.rowCover);
                title = itemView.findViewById(R.id.rowTitle);
                subtitle = itemView.findViewById(R.id.rowSubtitle);
                badge = itemView.findViewById(R.id.rowBadge);
                chevron = itemView.findViewById(R.id.rowChevron);
                hairline = itemView.findViewById(R.id.rowHairline);
                BookStoreTheme.roundCover(cover, 6);
            }

            void bind(final RowItem item, boolean isLast, final OnBookClick onBook, final OnShelfClick onShelf) {
                hairline.setBackgroundColor(BookStoreTheme.hairline());
                hairline.setVisibility(isLast ? View.GONE : View.VISIBLE);
                BookStoreTheme.tint(chevron, BookStoreTheme.textSecondary());

                if (item.book != null) {
                    cover.setVisibility(View.VISIBLE);
                    ((ViewGroup.MarginLayoutParams) hairline.getLayoutParams()).leftMargin = Dips.dpToPx(62);
                    title.setText(item.book.title);
                    title.setTextColor(BookStoreTheme.textPrimary());
                    if (TxtUtils.isNotEmpty(item.book.author)) {
                        subtitle.setText(item.book.author);
                        subtitle.setVisibility(View.VISIBLE);
                        subtitle.setTextColor(BookStoreTheme.textSecondary());
                    } else {
                        subtitle.setVisibility(View.GONE);
                    }
                    if (TxtUtils.isNotEmpty(item.badge)) {
                        badge.setText(item.badge);
                        badge.setTextColor(BookStoreTheme.accent());
                        badge.setVisibility(View.VISIBLE);
                    } else {
                        badge.setVisibility(View.GONE);
                    }
                    BookStoreTheme.loadCover(cover, item.book.getEffectiveCoverUrl(), 48, item.book.sourceTag);
                    itemView.setOnClickListener(onBook != null ? v -> onBook.onBook(item.book) : null);
                    itemView.setOnLongClickListener(null);
                } else if (item.folder != null) {
                    cover.setVisibility(View.GONE);
                    ((ViewGroup.MarginLayoutParams) hairline.getLayoutParams()).leftMargin = 0;
                    title.setText(item.folder.title);
                    title.setTextColor(BookStoreTheme.textPrimary());
                    String sub = TxtUtils.isNotEmpty(item.customSub) ? item.customSub : item.folder.opdsPath;
                    if (TxtUtils.isNotEmpty(sub)) {
                        subtitle.setText(sub);
                        subtitle.setVisibility(View.VISIBLE);
                        subtitle.setTextColor(BookStoreTheme.textSecondary());
                    } else {
                        subtitle.setVisibility(View.GONE);
                    }
                    badge.setVisibility(View.GONE);
                    itemView.setOnClickListener(v -> {
                        if (item.customAction != null) {
                            item.customAction.run();
                        } else if (onShelf != null) {
                            onShelf.onShelf(item.folder);
                        }
                    });
                    itemView.setOnLongClickListener(item.customLongAction != null ? v -> {
                        item.customLongAction.run();
                        return true;
                    } : null);
                }
            }
        }

        static class LoadMoreVH extends RecyclerView.ViewHolder {
            final ImageView cover;
            final TextView title;
            final TextView subtitle;
            final ImageView chevron;
            final View hairline;

            LoadMoreVH(View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.rowCover);
                title = itemView.findViewById(R.id.rowTitle);
                subtitle = itemView.findViewById(R.id.rowSubtitle);
                chevron = itemView.findViewById(R.id.rowChevron);
                hairline = itemView.findViewById(R.id.rowHairline);
            }

            void bind(final OnLoadMoreClick listener) {
                cover.setVisibility(View.GONE);
                subtitle.setVisibility(View.GONE);
                chevron.setVisibility(View.GONE);
                hairline.setVisibility(View.GONE);
                title.setText(R.string.store_load_more);
                title.setTextColor(BookStoreTheme.accent());
                itemView.setOnClickListener(listener != null ? v -> listener.onLoadMore() : null);
            }
        }
    }
}
