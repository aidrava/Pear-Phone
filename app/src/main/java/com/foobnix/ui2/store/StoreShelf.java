package com.foobnix.ui2.store;

import com.foobnix.android.utils.TxtUtils;

import java.util.ArrayList;
import java.util.List;

public class StoreShelf {
    public final String title;
    public final String opdsPath;
    public final List<StoreBook> books;
    public final String nextUrl;

    public StoreShelf(String title, String opdsPath, List<StoreBook> books) {
        this(title, opdsPath, books, null);
    }

    public StoreShelf(String title, String opdsPath, List<StoreBook> books, String nextUrl) {
        this.title = TxtUtils.nullToEmpty(title).trim();
        this.opdsPath = opdsPath;
        this.books = books != null ? new ArrayList<>(books) : new ArrayList<>();
        this.nextUrl = nextUrl;
    }

    public String getFullOpdsUrl() {
        if (TxtUtils.isEmpty(opdsPath)) {
            return null;
        }
        if (opdsPath.startsWith("https://") || opdsPath.startsWith("http://")) {
            return opdsPath;
        }
        return BookStoreRepo.GUTENBERG_BASE + opdsPath;
    }
}
