package com.foobnix.ui2.store;

import android.content.Context;

import com.foobnix.android.utils.LOG;
import com.foobnix.android.utils.TxtUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class BookStoreCache {
    public static final long TTL_MS = 24L * 60L * 60L * 1000L;
    private static final Object LOCK = new Object();

    private BookStoreCache() {
    }

    private static File cacheFile(Context context, String key) {
        File dir = new File(context.getCacheDir(), "bookstore");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, hashKey(key) + ".cache");
    }

    private static String hashKey(String key) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(key.hashCode());
        }
    }

    public static String readFresh(Context context, String key) {
        if (context == null || TxtUtils.isEmpty(key)) {
            return null;
        }
        synchronized (LOCK) {
            File file = cacheFile(context, key);
            if (!file.isFile()) {
                return null;
            }
            long age = System.currentTimeMillis() - file.lastModified();
            if (age < 0 || age >= TTL_MS) {
                return null;
            }
            return readFile(file);
        }
    }

    public static String readStale(Context context, String key) {
        if (context == null || TxtUtils.isEmpty(key)) {
            return null;
        }
        synchronized (LOCK) {
            File file = cacheFile(context, key);
            if (!file.isFile()) {
                return null;
            }
            return readFile(file);
        }
    }

    public static void write(Context context, String key, String content) {
        if (context == null || TxtUtils.isEmpty(key) || TxtUtils.isEmpty(content)) {
            return;
        }
        synchronized (LOCK) {
            File file = cacheFile(context, key);
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Exception e) {
                LOG.e(e);
                tmp.delete();
                return;
            }
            if (file.exists()) {
                file.delete();
            }
            if (!tmp.renameTo(file)) {
                tmp.delete();
            }
        }
    }

    private static String readFile(File file) {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.e(e);
            return null;
        }
    }
}
