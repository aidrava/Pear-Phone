package com.foobnix.ui2.store;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.text.Html;

import com.foobnix.android.utils.LOG;
import com.foobnix.android.utils.TxtUtils;
import com.foobnix.model.AppState;
import com.foobnix.opds.Entry;
import com.foobnix.opds.Feed;
import com.foobnix.opds.Hrefs;
import com.foobnix.opds.Link;
import com.foobnix.opds.OPDS;
import com.foobnix.pdf.info.Urls;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.CacheControl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class BookStoreRepo {
    public static final String GUTENDEX_POPULAR = "https://gutendex.com/books";
    public static final String GUTENBERG_OPDS_ROOT = "https://www.gutenberg.org/ebooks.opds/";
    public static final String GUTENBERG_BASE = "https://www.gutenberg.org/ebooks/";
    private static final Pattern GUTENBERG_ID_PATTERN = Pattern.compile("/ebooks/(\\d+)(?:\\.opds)?");
    private static final Pattern DOWNLOAD_COUNT_PATTERN = Pattern.compile("^\\d+\\s+downloads$", Pattern.CASE_INSENSITIVE);

    private BookStoreRepo() {
    }

    public static class ShelvesResult {
        public final List<StoreShelf> shelves;
        public final boolean offline;
        public final boolean error;
        public final String errorMessage;

        public ShelvesResult(List<StoreShelf> shelves, boolean offline, boolean error, String errorMessage) {
            this.shelves = shelves;
            this.offline = offline;
            this.error = error;
            this.errorMessage = errorMessage;
        }
    }

    public static class OpdsFeedResult {
        public final String title;
        public final List<StoreShelf> subFeeds;
        public final List<StoreBook> books;
        public final String nextUrl;
        public final String searchTemplate;
        public final boolean needLogin;
        public final boolean offline;
        public final String error;

        public OpdsFeedResult(String title,
                              List<StoreShelf> subFeeds,
                              List<StoreBook> books,
                              String nextUrl,
                              String searchTemplate,
                              boolean needLogin,
                              boolean offline,
                              String error) {
            this.title = title;
            this.subFeeds = subFeeds;
            this.books = books;
            this.nextUrl = nextUrl;
            this.searchTemplate = searchTemplate;
            this.needLogin = needLogin;
            this.offline = offline;
            this.error = error;
        }
    }

    public static class SearchResult {
        public final List<StoreBook> books;
        public final String nextUrl;
        public final boolean offline;
        public final String error;

        public SearchResult(List<StoreBook> books, String nextUrl, boolean offline, String error) {
            this.books = books;
            this.nextUrl = nextUrl;
            this.offline = offline;
            this.error = error;
        }
    }

    public static class DetailResult {
        public final StoreBook book;
        public final boolean offline;
        public final String error;

        public DetailResult(StoreBook book, boolean offline, String error) {
            this.book = book;
            this.offline = offline;
            this.error = error;
        }
    }

    public static boolean isOnline(Context context) {
        if (context == null) {
            return true;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return true;
            }
            Network net = cm.getActiveNetwork();
            if (net == null) {
                return false;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    public static String ensureHttps(String url, boolean allowCustomHttp) {
        if (TxtUtils.isEmpty(url)) {
            return null;
        }
        String u = url.trim();
        if (u.startsWith("//")) {
            u = "https:" + u;
        }
        String lower = u.toLowerCase(Locale.US);
        if (lower.startsWith("http://")) {
            if (lower.startsWith("http://www.gutenberg.org/")
                    || lower.startsWith("http://gutenberg.org/")
                    || lower.startsWith("http://gutendex.com/")
                    || !allowCustomHttp) {
                if (lower.startsWith("http://www.gutenberg.org/")
                        || lower.startsWith("http://gutenberg.org/")
                        || lower.startsWith("http://gutendex.com/")) {
                    u = "https://" + u.substring("http://".length());
                } else {
                    return null;
                }
            }
        }
        if (!allowCustomHttp && !u.toLowerCase(Locale.US).startsWith("https://")) {
            return null;
        }
        return u;
    }

    public static String fetchHttpsText(String url) throws IOException {
        String safeUrl = ensureHttps(url, false);
        if (safeUrl == null) {
            throw new IOException("HTTPS required");
        }
        Request request = new Request.Builder()
                .header("User-Agent", OPDS.USER_AGENT)
                .header("Accept-Language", AppState.get().getAppLang())
                .cacheControl(CacheControl.FORCE_NETWORK)
                .url(safeUrl)
                .build();
        Response response = OPDS.client.newCall(request).execute();
        try {
            if (!response.request().url().isHttps()) {
                throw new IOException("Non-HTTPS redirect");
            }
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Empty response");
            }
            return body.string().replace("\u0001M\u0001J", "");
        } finally {
            response.close();
        }
    }

    public static List<StoreShelf> loadSeedShelves(Context context) {
        List<StoreShelf> shelves = new ArrayList<>();
        if (context == null) {
            return shelves;
        }
        try (InputStream is = context.getAssets().open("store/seed.json");
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            JSONArray arr = new JSONArray(sb.toString());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject shelfObj = arr.optJSONObject(i);
                if (shelfObj == null) {
                    continue;
                }
                String name = shelfObj.optString("name", "");
                String path = shelfObj.optString("path", "");
                JSONArray booksArr = shelfObj.optJSONArray("books");
                List<StoreBook> books = new ArrayList<>();
                if (booksArr != null) {
                    for (int j = 0; j < booksArr.length(); j++) {
                        JSONArray tuple = booksArr.optJSONArray(j);
                        if (tuple == null || tuple.length() < 2) {
                            continue;
                        }
                        int id = tuple.optInt(0, 0);
                        String title = tuple.optString(1, "");
                        String author = tuple.length() > 2 ? tuple.optString(2, "") : "";
                        if (DOWNLOAD_COUNT_PATTERN.matcher(author.trim()).matches()) {
                            author = "";
                        }
                        if (id > 0 && TxtUtils.isNotEmpty(title)) {
                            books.add(new StoreBook(id, title, author, null, null, "", null, null, "EPUB"));
                        }
                    }
                }
                if (TxtUtils.isNotEmpty(name) && !books.isEmpty()) {
                    shelves.add(new StoreShelf(name, path, books));
                }
            }
        } catch (Exception e) {
            LOG.e(e);
        }
        return shelves;
    }

    public static ShelvesResult loadShelves(Context context, boolean forceRefresh) {
        List<StoreShelf> shelves = loadSeedShelves(context);
        String popularKey = "gutendex:" + GUTENDEX_POPULAR;
        String opdsRootKey = "opds:" + GUTENBERG_OPDS_ROOT;

        String popularJson = forceRefresh ? null : BookStoreCache.readFresh(context, popularKey);
        String opdsRootXml = forceRefresh ? null : BookStoreCache.readFresh(context, opdsRootKey);

        if (popularJson != null && opdsRootXml != null) {
            applyPopularJson(shelves, popularJson);
            return new ShelvesResult(shelves, false, false, null);
        }

        if (!isOnline(context)) {
            String staleJson = BookStoreCache.readStale(context, popularKey);
            if (staleJson != null) {
                applyPopularJson(shelves, staleJson);
            }
            return new ShelvesResult(shelves, true, false, null);
        }

        boolean anySuccess = false;
        String lastError = null;

        if (popularJson == null) {
            try {
                popularJson = fetchHttpsText(GUTENDEX_POPULAR);
                List<StoreBook> parsed = parseGutendexBooks(popularJson);
                if (!parsed.isEmpty()) {
                    BookStoreCache.write(context, popularKey, popularJson);
                    applyPopularBooks(shelves, parsed);
                    anySuccess = true;
                }
            } catch (Exception e) {
                LOG.e(e);
                lastError = e.getMessage();
                String staleJson = BookStoreCache.readStale(context, popularKey);
                if (staleJson != null) {
                    applyPopularJson(shelves, staleJson);
                }
            }
        } else {
            applyPopularJson(shelves, popularJson);
            anySuccess = true;
        }

        if (opdsRootXml == null) {
            try {
                opdsRootXml = fetchHttpsText(GUTENBERG_OPDS_ROOT);
                Feed rootFeed = OPDS.getFeedByXml(GUTENBERG_OPDS_ROOT, opdsRootXml);
                if (rootFeed != null && !rootFeed.entries.isEmpty()) {
                    BookStoreCache.write(context, opdsRootKey, opdsRootXml);
                    anySuccess = true;
                }
            } catch (Exception e) {
                LOG.e(e);
                if (lastError == null) {
                    lastError = e.getMessage();
                }
            }
        } else {
            anySuccess = true;
        }

        return new ShelvesResult(shelves, false, !anySuccess, lastError);
    }

    private static void applyPopularJson(List<StoreShelf> shelves, String json) {
        try {
            List<StoreBook> popular = parseGutendexBooks(json);
            if (!popular.isEmpty()) {
                applyPopularBooks(shelves, popular);
            }
        } catch (Exception e) {
            LOG.e(e);
        }
    }

    private static void applyPopularBooks(List<StoreShelf> shelves, List<StoreBook> popular) {
        if (popular.isEmpty()) {
            return;
        }
        if (!shelves.isEmpty()) {
            StoreShelf first = shelves.get(0);
            shelves.set(0, new StoreShelf(first.title, first.opdsPath, popular));
        } else {
            shelves.add(new StoreShelf("Popular Now", "search.opds/?sort_order=downloads", popular));
        }
    }

    public static OpdsFeedResult loadOpdsFeed(Context context, String rawUrl, boolean forceRefresh, boolean gutenbergHttpsOnly) {
        String target = ensureHttps(rawUrl, !gutenbergHttpsOnly);
        if (target == null) {
            return new OpdsFeedResult("", new ArrayList<>(), new ArrayList<>(), null, null, false, false, "HTTPS required");
        }
        String cacheKey = "opds:" + target;
        String cachedXml = forceRefresh ? null : BookStoreCache.readFresh(context, cacheKey);
        if (cachedXml != null) {
            try {
                Feed feed = OPDS.getFeedByXml(target, cachedXml);
                if (feed != null) {
                    OPDS.resolveOpenSearch(feed, target, context);
                    return convertFeed(target, feed, gutenbergHttpsOnly, false);
                }
            } catch (Exception e) {
                LOG.e(e);
            }
        }

        if (!isOnline(context)) {
            String staleXml = BookStoreCache.readStale(context, cacheKey);
            if (staleXml != null) {
                try {
                    Feed feed = OPDS.getFeedByXml(target, staleXml);
                    if (feed != null) {
                        OPDS.resolveOpenSearch(feed, target, context);
                        return convertFeed(target, feed, gutenbergHttpsOnly, true);
                    }
                } catch (Exception e) {
                    LOG.e(e);
                }
            }
            return new OpdsFeedResult("", new ArrayList<>(), new ArrayList<>(), null, null, false, true, null);
        }

        try {
            Feed feed;
            if (gutenbergHttpsOnly) {
                String xml = fetchHttpsText(target);
                feed = OPDS.getFeedByXml(target, xml);
                if (feed != null && !feed.entries.isEmpty()) {
                    BookStoreCache.write(context, cacheKey, xml);
                }
            } else {
                feed = OPDS.getFeed(target, context);
                if (feed != null && feed.isNeedLoginPassword) {
                    return new OpdsFeedResult("", new ArrayList<>(), new ArrayList<>(), null, null, true, false, null);
                }
            }
            if (feed == null) {
                return new OpdsFeedResult("", new ArrayList<>(), new ArrayList<>(), null, null, false, false, "Failed to load catalog");
            }
            OPDS.resolveOpenSearch(feed, target, context);
            return convertFeed(target, feed, gutenbergHttpsOnly, false);
        } catch (Exception e) {
            LOG.e(e);
            return new OpdsFeedResult("", new ArrayList<>(), new ArrayList<>(), null, null, false, false, e.getMessage());
        }
    }

    private static OpdsFeedResult convertFeed(String feedUrl, Feed feed, boolean gutenbergHttpsOnly, boolean offline) {
        List<StoreShelf> subFeeds = new ArrayList<>();
        List<StoreBook> books = new ArrayList<>();
        String nextUrl = null;
        String searchTemplate = null;

        for (Link link : feed.links) {
            if (link.href == null) {
                continue;
            }
            String fixed = Hrefs.fixHref(link.href, feedUrl);
            String safe = ensureHttps(fixed, !gutenbergHttpsOnly);
            if ("next".equals(link.rel) && safe != null && nextUrl == null) {
                nextUrl = safe;
            } else if (link.isSearchLink() && safe != null && searchTemplate == null) {
                searchTemplate = safe;
            }
        }

        for (Entry entry : feed.entries) {
            String cover = null;
            Link bestDownload = null;
            Link epubDownload = null;
            Link opdsNav = null;

            for (Link link : entry.links) {
                if (link.href == null) {
                    continue;
                }
                String fixed = Hrefs.fixHref(link.href, feedUrl);
                String safe = ensureHttps(fixed, !gutenbergHttpsOnly);
                if (safe == null) {
                    continue;
                }
                link.href = safe;
                if (link.isThumbnail() || (link.isImageLink() && cover == null)) {
                    cover = safe;
                } else if (link.isOpdsLink()) {
                    if (opdsNav == null && !"next".equals(link.rel) && !link.isSearchLink()) {
                        opdsNav = link;
                    }
                } else if (!link.isWebLink() && !link.isDisabled() && !Link.TYPE_LOGO.equals(link.type)) {
                    String fmt = link.getDownloadDisplayFormat();
                    if ("epub".equalsIgnoreCase(fmt)) {
                        epubDownload = link;
                    } else if (bestDownload == null && fmt != null) {
                        bestDownload = link;
                    }
                }
            }

            Link chosen = epubDownload != null ? epubDownload : bestDownload;
            int gutenbergId = extractGutenbergId(entry.id);
            if (chosen != null || gutenbergId > 0) {
                String rawDesc = TxtUtils.nullToEmpty(entry.content) + " " + TxtUtils.nullToEmpty(entry.summary);
                String cleanDesc = cleanHtmlText(rawDesc);
                String author = TxtUtils.nullToEmpty(entry.author).trim();
                String title = TxtUtils.nullToEmpty(entry.title).replaceAll("\\s+", " ").trim();
                String epubUrl = chosen != null ? chosen.href : null;
                String tag = chosen != null && chosen.getDownloadDisplayFormat() != null
                        ? chosen.getDownloadDisplayFormat().toUpperCase(Locale.US)
                        : "EPUB";
                books.add(new StoreBook(gutenbergId, title, author, cover, epubUrl, cleanDesc, null, chosen, tag));
            } else if (opdsNav != null && TxtUtils.isNotEmpty(entry.title)) {
                String title = entry.title.replaceAll("\\s+", " ").trim();
                subFeeds.add(new StoreShelf(title, opdsNav.href, new ArrayList<>()));
            }
        }

        String feedTitle = TxtUtils.nullToEmpty(feed.title).replaceAll("\\s+", " ").trim();
        return new OpdsFeedResult(feedTitle, subFeeds, books, nextUrl, searchTemplate, false, offline, null);
    }

    public static SearchResult search(Context context, String query, String pageUrl) {
        String url;
        if (TxtUtils.isNotEmpty(pageUrl)) {
            url = ensureHttps(pageUrl, false);
        } else {
            String encoded = Urls.encode(query.trim()).replace("+", "%20");
            url = GUTENDEX_POPULAR + "?search=" + encoded;
        }
        if (url == null) {
            return new SearchResult(new ArrayList<>(), null, false, "HTTPS required");
        }

        String cacheKey = "gutendex:search:" + url;
        String cached = BookStoreCache.readFresh(context, cacheKey);
        if (cached != null) {
            try {
                return new SearchResult(parseGutendexBooks(cached), parseGutendexNext(cached), false, null);
            } catch (Exception e) {
                LOG.e(e);
            }
        }

        if (!isOnline(context)) {
            String stale = BookStoreCache.readStale(context, cacheKey);
            if (stale != null) {
                try {
                    return new SearchResult(parseGutendexBooks(stale), parseGutendexNext(stale), true, null);
                } catch (Exception e) {
                    LOG.e(e);
                }
            }
            return new SearchResult(new ArrayList<>(), null, true, null);
        }

        try {
            String json = fetchHttpsText(url);
            List<StoreBook> books = parseGutendexBooks(json);
            String next = parseGutendexNext(json);
            BookStoreCache.write(context, cacheKey, json);
            return new SearchResult(books, next, false, null);
        } catch (Exception e) {
            LOG.e(e);
            if (TxtUtils.isEmpty(pageUrl)) {
                String opdsSearchUrl = GUTENBERG_BASE + "search.opds/?query=" + Urls.encode(query.trim()).replace("+", "%20");
                OpdsFeedResult fallback = loadOpdsFeed(context, opdsSearchUrl, false, true);
                if (fallback.error == null && !fallback.offline) {
                    return new SearchResult(fallback.books, null, false, null);
                }
            }
            return new SearchResult(new ArrayList<>(), null, false, e.getMessage());
        }
    }

    public static DetailResult loadBookDetails(Context context, StoreBook book) {
        if (book == null || book.gutenbergId <= 0) {
            return new DetailResult(book, false, null);
        }
        String url = GUTENDEX_POPULAR + "/" + book.gutenbergId;
        String cacheKey = "gutendex:book:" + book.gutenbergId;
        String cached = BookStoreCache.readFresh(context, cacheKey);
        if (cached != null) {
            try {
                StoreBook enriched = parseSingleGutendexBook(cached, book);
                return new DetailResult(enriched, false, null);
            } catch (Exception e) {
                LOG.e(e);
            }
        }

        if (!isOnline(context)) {
            String stale = BookStoreCache.readStale(context, cacheKey);
            if (stale != null) {
                try {
                    return new DetailResult(parseSingleGutendexBook(stale, book), true, null);
                } catch (Exception e) {
                    LOG.e(e);
                }
            }
            return new DetailResult(book, true, null);
        }

        try {
            String json = fetchHttpsText(url);
            StoreBook enriched = parseSingleGutendexBook(json, book);
            BookStoreCache.write(context, cacheKey, json);
            return new DetailResult(enriched, false, null);
        } catch (Exception e) {
            LOG.e(e);
            try {
                String opdsUrl = GUTENBERG_BASE + book.gutenbergId + ".opds";
                OpdsFeedResult opds = loadOpdsFeed(context, opdsUrl, false, true);
                if (!opds.books.isEmpty()) {
                    StoreBook fromOpds = opds.books.get(0);
                    if (TxtUtils.isNotEmpty(fromOpds.description)) {
                        book.description = fromOpds.description;
                    }
                    if (TxtUtils.isNotEmpty(fromOpds.epubUrl)) {
                        book.epubUrl = fromOpds.epubUrl;
                    }
                    if (TxtUtils.isNotEmpty(fromOpds.coverUrl)) {
                        book.coverUrl = fromOpds.coverUrl;
                    }
                    return new DetailResult(book, false, null);
                }
            } catch (Exception ignored) {
            }
            return new DetailResult(book, false, e.getMessage());
        }
    }

    public static List<StoreBook> parseGutendexBooks(String json) throws Exception {
        List<StoreBook> list = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONArray results = root.optJSONArray("results");
        if (results == null) {
            return list;
        }
        for (int i = 0; i < results.length(); i++) {
            JSONObject obj = results.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            StoreBook book = parseGutendexBookObject(obj);
            if (book != null) {
                list.add(book);
            }
        }
        return list;
    }

    private static String parseGutendexNext(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (root.isNull("next")) {
                return null;
            }
            return ensureHttps(root.optString("next", ""), false);
        } catch (Exception e) {
            return null;
        }
    }

    private static StoreBook parseSingleGutendexBook(String json, StoreBook base) throws Exception {
        JSONObject obj = new JSONObject(json);
        StoreBook parsed = parseGutendexBookObject(obj);
        if (parsed == null) {
            return base;
        }
        if (TxtUtils.isNotEmpty(parsed.description)) {
            base.description = parsed.description;
        }
        if (TxtUtils.isNotEmpty(parsed.epubUrl)) {
            base.epubUrl = parsed.epubUrl;
        }
        if (TxtUtils.isNotEmpty(parsed.coverUrl)) {
            base.coverUrl = parsed.coverUrl;
        }
        if (base.subjects.isEmpty() && !parsed.subjects.isEmpty()) {
            base.subjects.addAll(parsed.subjects);
        }
        return base;
    }

    private static StoreBook parseGutendexBookObject(JSONObject obj) {
        int id = obj.optInt("id", 0);
        String title = obj.optString("title", "").trim();
        if (TxtUtils.isEmpty(title)) {
            return null;
        }

        StringBuilder authorsSb = new StringBuilder();
        JSONArray authorsArr = obj.optJSONArray("authors");
        if (authorsArr != null) {
            for (int i = 0; i < authorsArr.length(); i++) {
                JSONObject a = authorsArr.optJSONObject(i);
                if (a == null) {
                    continue;
                }
                String name = formatAuthor(a.optString("name", ""));
                if (TxtUtils.isNotEmpty(name)) {
                    if (authorsSb.length() > 0) {
                        authorsSb.append(", ");
                    }
                    authorsSb.append(name);
                }
            }
        }

        StringBuilder summarySb = new StringBuilder();
        JSONArray summaries = obj.optJSONArray("summaries");
        if (summaries != null) {
            for (int i = 0; i < summaries.length(); i++) {
                String s = summaries.optString(i, "").trim();
                if (TxtUtils.isNotEmpty(s)) {
                    if (summarySb.length() > 0) {
                        summarySb.append("\n\n");
                    }
                    summarySb.append(s);
                }
            }
        }

        List<String> subjects = new ArrayList<>();
        JSONArray subjectsArr = obj.optJSONArray("subjects");
        if (subjectsArr != null) {
            for (int i = 0; i < subjectsArr.length() && subjects.size() < 6; i++) {
                String sub = subjectsArr.optString(i, "").trim();
                if (TxtUtils.isNotEmpty(sub)) {
                    subjects.add(sub);
                }
            }
        }

        String coverUrl = null;
        String epubUrl = null;
        JSONObject formats = obj.optJSONObject("formats");
        if (formats != null) {
            coverUrl = ensureHttps(formats.optString("image/jpeg", ""), false);
            epubUrl = ensureHttps(formats.optString("application/epub+zip", ""), false);
        }

        return new StoreBook(id, title, authorsSb.toString(), coverUrl, epubUrl, summarySb.toString(), subjects, null, "EPUB");
    }

    private static String formatAuthor(String raw) {
        if (TxtUtils.isEmpty(raw)) {
            return "";
        }
        String trimmed = raw.trim();
        int comma = trimmed.indexOf(',');
        if (comma > 0 && trimmed.indexOf(',', comma + 1) < 0) {
            String last = trimmed.substring(0, comma).trim();
            String first = trimmed.substring(comma + 1).trim();
            if (!first.isEmpty() && !first.contains("(")) {
                return first + " " + last;
            }
        }
        return trimmed;
    }

    private static int extractGutenbergId(String id) {
        if (TxtUtils.isEmpty(id)) {
            return 0;
        }
        Matcher m = GUTENBERG_ID_PATTERN.matcher(id);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    private static String cleanHtmlText(String html) {
        if (TxtUtils.isEmpty(html)) {
            return "";
        }
        String text = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString();
        return text.replaceAll("\\n{3,}", "\n\n").trim();
    }
}
