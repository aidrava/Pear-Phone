package com.foobnix.ui2.store;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.foobnix.android.utils.JsonDB;
import com.foobnix.android.utils.LOG;
import com.foobnix.android.utils.TxtUtils;
import com.foobnix.dao2.FileMeta;
import com.foobnix.model.AppProfile;
import com.foobnix.model.AppSP;
import com.foobnix.model.AppState;
import com.foobnix.opds.Link;
import com.foobnix.opds.OPDS;
import com.foobnix.pdf.info.Android6;
import com.foobnix.pdf.info.AppsConfig;
import com.foobnix.pdf.info.ExtUtils;
import com.foobnix.pdf.info.model.BookCSS;
import com.foobnix.pdf.search.activity.msg.UpdateAllFragments;
import com.foobnix.sys.TempHolder;
import com.foobnix.ui2.AppDB;
import com.foobnix.ui2.FileMetaCore;

import org.greenrobot.eventbus.EventBus;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import okhttp3.CacheControl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class BookStoreDownloader {

    public interface Callback {
        void onProgress(long bytesRead, long totalBytes);
        void onSuccess(FileMeta meta);
        void onError(boolean offline, String message);
    }

    private BookStoreDownloader() {
    }

    public static File findExistingFile(Context context, StoreBook book) {
        if (context == null || book == null) {
            return null;
        }
        Link link = buildLink(book);
        String displayName = link.getDownloadName();
        if (TxtUtils.isEmpty(displayName) || ExtUtils.isExteralSD(BookCSS.get().downlodsPath)) {
            return null;
        }
        File primaryDir = resolveDir(new File(BookCSS.get().downlodsPath), link, displayName);
        File primary = existingInDir(primaryDir, displayName);
        if (primary != null) {
            return primary;
        }
        File fallbackRoot = AppSP.get().getTempDownloadBooks(context);
        if (fallbackRoot != null) {
            File fallbackDir = resolveDir(fallbackRoot, link, displayName);
            return existingInDir(fallbackDir, displayName);
        }
        return null;
    }

    private static File existingInDir(File dir, String displayName) {
        if (dir == null || !dir.isDirectory()) {
            return null;
        }
        File direct = new File(dir, displayName);
        if (direct.isFile() && direct.length() > 0) {
            return direct;
        }
        String ext = ExtUtils.getFileExtension(displayName);
        File shortFile = new File(dir, TxtUtils.substringSmart(displayName, 50) + "." + ext);
        if (shortFile.isFile() && shortFile.length() > 0) {
            return shortFile;
        }
        File hashFile = new File(dir, displayName.hashCode() + "." + ext);
        if (hashFile.isFile() && hashFile.length() > 0) {
            return hashFile;
        }
        return null;
    }

    public static void downloadAndOpen(Activity activity, StoreBook book, boolean allowCustomHttp, Callback callback) {
        if (activity == null || book == null) {
            return;
        }
        final Context app = activity.getApplicationContext();
        final Link link = buildLink(book);
        final String primaryUrl = BookStoreRepo.ensureHttps(link.href, allowCustomHttp);
        if (primaryUrl == null) {
            if (callback != null) {
                callback.onError(false, "HTTPS required");
            }
            return;
        }

        File existing = findExistingFile(app, book);
        if (existing != null) {
            AppsConfig.executorService.execute(() -> {
                final FileMeta meta = registerInLibrary(app, existing.getPath(), book, false);
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && callback != null) {
                        callback.onSuccess(meta);
                    }
                });
            });
            return;
        }

        if (!BookStoreRepo.isOnline(app)) {
            if (callback != null) {
                callback.onError(true, null);
            }
            return;
        }

        AppsConfig.executorService.execute(() -> {
            String bookPath = null;
            OutputStream outStream = null;
            boolean usedTempLibrary = false;
            try {
                String displayName = link.getDownloadName();
                if (TxtUtils.isEmpty(displayName)) {
                    displayName = ExtUtils.safeFileName(book.title, "book") + ".epub";
                }

                if (ExtUtils.isExteralSD(BookCSS.get().downlodsPath)) {
                    String mimeType = ExtUtils.getMimeType(displayName);
                    Uri uri = Uri.parse(BookCSS.get().downlodsPath);
                    Uri childrenUri = ExtUtils.getChildUri(app, uri);
                    Uri createDocument = DocumentsContract.createDocument(app.getContentResolver(), childrenUri, mimeType, displayName);
                    if (createDocument == null) {
                        throw new IOException("Cannot create document in Downloads folder");
                    }
                    bookPath = createDocument.toString();
                    outStream = app.getContentResolver().openOutputStream(createDocument);
                } else {
                    File baseRoot = new File(BookCSS.get().downlodsPath);
                    File targetDir = resolveDir(baseRoot, link, displayName);
                    File[] opened = new File[1];
                    try {
                        if (!targetDir.exists()) {
                            targetDir.mkdirs();
                        }
                        outStream = openStreamInDir(targetDir, displayName, opened);
                    } catch (Exception permOrIo) {
                        File tempRoot = AppSP.get().getTempDownloadBooks(app);
                        File tempDir = resolveDir(tempRoot, link, displayName);
                        if (!tempDir.exists()) {
                            tempDir.mkdirs();
                        }
                        outStream = openStreamInDir(tempDir, displayName, opened);
                        usedTempLibrary = true;
                    }
                    bookPath = opened[0].getPath();
                }

                if (outStream == null) {
                    throw new IOException("Cannot open output stream");
                }

                List<String> urls = new ArrayList<>();
                urls.add(primaryUrl);
                if (book.gutenbergId > 0) {
                    String[] fallbacks = {
                            "https://www.gutenberg.org/ebooks/" + book.gutenbergId + ".epub3.images",
                            "https://www.gutenberg.org/ebooks/" + book.gutenbergId + ".epub.images",
                            "https://www.gutenberg.org/ebooks/" + book.gutenbergId + ".epub.noimages"
                    };
                    for (String fb : fallbacks) {
                        if (!urls.contains(fb)) {
                            urls.add(fb);
                        }
                    }
                }

                Response response = executeFirstSuccess(urls, allowCustomHttp);
                if (response == null) {
                    throw new IOException("Download failed");
                }

                try {
                    ResponseBody body = response.body();
                    if (body == null) {
                        throw new IOException("Empty response body");
                    }
                    final long totalBytes = body.contentLength();
                    long totalRead = 0L;
                    long lastNotifyMs = 0L;
                    byte[] buf = new byte[8192];
                    try (InputStream in = body.byteStream()) {
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            outStream.write(buf, 0, n);
                            totalRead += n;
                            long now = System.currentTimeMillis();
                            if (now - lastNotifyMs >= 80L) {
                                lastNotifyMs = now;
                                final long readSnap = totalRead;
                                activity.runOnUiThread(() -> {
                                    if (!activity.isFinishing() && callback != null) {
                                        callback.onProgress(readSnap, totalBytes);
                                    }
                                });
                            }
                        }
                    }
                    if (totalRead == 0L) {
                        throw new IOException("Downloaded file is empty");
                    }
                    final long finalRead = totalRead;
                    final long finalTotal = totalBytes > 0 ? totalBytes : totalRead;
                    activity.runOnUiThread(() -> {
                        if (!activity.isFinishing() && callback != null) {
                            callback.onProgress(finalRead, finalTotal);
                        }
                    });
                    outStream.flush();
                } finally {
                    response.close();
                }

                outStream.close();
                outStream = null;

                if (usedTempLibrary) {
                    ensureSearchPath(app, AppSP.get().getTempDownloadBooks(app).getPath());
                }

                final FileMeta meta = registerInLibrary(app, bookPath, book, true);
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && callback != null) {
                        callback.onSuccess(meta);
                    }
                });
            } catch (Exception e) {
                LOG.e(e);
                closeQuietly(outStream);
                deletePartial(app, bookPath);
                final boolean offlineNow = !BookStoreRepo.isOnline(app);
                final String msg = e.getMessage();
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && callback != null) {
                        callback.onError(offlineNow, msg);
                    }
                });
            }
        });
    }

    private static Response executeFirstSuccess(List<String> urls, boolean allowCustomHttp) throws IOException {
        IOException lastEx = null;
        for (String u : urls) {
            String safe = BookStoreRepo.ensureHttps(u, allowCustomHttp);
            if (safe == null) {
                continue;
            }
            Request request = new Request.Builder()
                    .header("User-Agent", OPDS.USER_AGENT)
                    .header("Accept-Language", AppState.get().getAppLang())
                    .cacheControl(new CacheControl.Builder().noCache().build())
                    .url(safe)
                    .build();
            Response response = OPDS.client.newCall(request).execute();
            if (!allowCustomHttp && !response.request().url().isHttps()) {
                response.close();
                lastEx = new IOException("Non-HTTPS redirect");
                continue;
            }
            if (response.isSuccessful()) {
                String ctype = response.header("Content-Type", "");
                if (ctype != null && ctype.toLowerCase(Locale.US).contains("text/html")) {
                    response.close();
                    lastEx = new IOException("Server returned HTML instead of book file");
                    continue;
                }
                return response;
            }
            int code = response.code();
            response.close();
            lastEx = new IOException("HTTP " + code);
            if (code != 404) {
                break;
            }
        }
        if (lastEx != null) {
            throw lastEx;
        }
        return null;
    }

    private static File resolveDir(File root, Link link, String displayName) {
        if (AppState.get().createBookNameFolder) {
            return new File(root, displayName);
        }
        if (TxtUtils.isNotEmpty(link.author)) {
            return new File(root, ExtUtils.safeFileName(link.author, "."));
        }
        return root;
    }

    private static OutputStream openStreamInDir(File dir, String displayName, File[] outFile) throws FileNotFoundException {
        File file = new File(dir, displayName);
        try {
            if (file.exists()) {
                file.delete();
            }
            outFile[0] = file;
            return new FileOutputStream(file);
        } catch (FileNotFoundException e1) {
            String ext = ExtUtils.getFileExtension(displayName);
            File shortFile = new File(dir, TxtUtils.substringSmart(displayName, 50) + "." + ext);
            try {
                if (shortFile.exists()) {
                    shortFile.delete();
                }
                outFile[0] = shortFile;
                return new FileOutputStream(shortFile);
            } catch (FileNotFoundException e2) {
                File hashFile = new File(dir, displayName.hashCode() + "." + ext);
                if (hashFile.exists()) {
                    hashFile.delete();
                }
                outFile[0] = hashFile;
                return new FileOutputStream(hashFile);
            }
        }
    }

    private static Link buildLink(StoreBook book) {
        Link link;
        if (book.downloadLink != null && TxtUtils.isNotEmpty(book.downloadLink.href)) {
            link = new Link(book.downloadLink.href, book.downloadLink.type, book.downloadLink.title);
        } else {
            link = new Link(book.getEffectiveEpubUrl(), "application/epub+zip");
        }
        link.parentTitle = book.title;
        link.author = book.author;
        return link;
    }

    private static FileMeta registerInLibrary(Context context, String bookPath, StoreBook book, boolean notify) {
        FileMeta meta = FileMetaCore.createMetaIfNeed(bookPath, true);
        if (meta == null) {
            meta = AppDB.get().getOrCreate(bookPath);
        }
        meta.setIsSearchBook(true);
        if (TxtUtils.isEmpty(meta.getTitle()) && TxtUtils.isNotEmpty(book.title)) {
            meta.setTitle(book.title);
        }
        if (TxtUtils.isEmpty(meta.getAuthor()) && TxtUtils.isNotEmpty(book.author)) {
            meta.setAuthor(book.author);
        }
        if (TxtUtils.isEmpty(meta.getExt())) {
            String ext = ExtUtils.getFileExtension(bookPath);
            meta.setExt(TxtUtils.isNotEmpty(ext) ? ext : "epub");
        }
        AppDB.get().save(meta);
        if (notify) {
            TempHolder.listHash++;
            EventBus.getDefault().post(new UpdateAllFragments());
        }
        return meta;
    }

    private static void ensureSearchPath(Context context, String path) {
        if (TxtUtils.isEmpty(path)) {
            return;
        }
        List<String> paths = JsonDB.get(BookCSS.get().searchPathsJson);
        if (!paths.contains(path)) {
            List<String> updated = new ArrayList<>(paths);
            updated.add(path);
            BookCSS.get().searchPathsJson = JsonDB.set(updated);
            AppProfile.save(context);
        }
    }

    private static void closeQuietly(OutputStream out) {
        if (out != null) {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void deletePartial(Context context, String bookPath) {
        if (TxtUtils.isEmpty(bookPath)) {
            return;
        }
        try {
            if (ExtUtils.isExteralSD(bookPath)) {
                DocumentsContract.deleteDocument(context.getContentResolver(), Uri.parse(bookPath));
            } else {
                new File(bookPath).delete();
            }
        } catch (Exception ignored) {
        }
    }
}
