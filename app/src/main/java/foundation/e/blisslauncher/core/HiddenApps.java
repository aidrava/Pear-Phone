package foundation.e.blisslauncher.core;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import foundation.e.blisslauncher.core.events.EventRelay;
import foundation.e.blisslauncher.core.events.ForceReloadEvent;
import foundation.e.blisslauncher.features.launcher.AppProvider;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Packages the user hid from the home screen. Pear Settings reads and writes the list through call() (caller is checked there). */
public class HiddenApps extends ContentProvider {
    private static final String KEY = "packages";
    private static volatile Set<String> cache;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("hidden_apps", Context.MODE_PRIVATE);
    }

    public static Set<String> get(Context c) {
        Set<String> s = cache;
        if (s == null) cache = s = new HashSet<>(prefs(c).getStringSet(KEY, new HashSet<>()));
        return s;
    }

    public static boolean has(Context c, String pkg) {
        return get(c).contains(pkg);
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        int uid = android.os.Binder.getCallingUid();
        // Pear Settings has another signing key, so a signature permission can't be used. Root and shell: scripts.
        if (uid != 0 && uid != 2000 && uid != android.os.Process.myUid() && !"xyz.pearos.settings".equals(getCallingPackage()))
            throw new SecurityException("Only Pear Settings may change hidden apps");
        if (("hide".equals(method) || "show".equals(method)) && arg != null) {
            synchronized (HiddenApps.class) {
                Set<String> s = new HashSet<>(get(c));
                if ("hide".equals(method)) s.add(arg); else s.remove(arg);
                cache = s;
                prefs(c).edit().putStringSet(KEY, s).commit();
            }
            Context app = c.getApplicationContext();
            UI.removeCallbacksAndMessages(null);
            UI.postDelayed(() -> {
                AppProvider.getInstance(app).reload(true);
                // A home screen that is already drawn ignores list updates until it gets this.
                EventRelay.getInstance().push(new ForceReloadEvent());
            }, 600);
        }
        Bundle b = new Bundle();
        b.putStringArrayList(KEY, new ArrayList<>(get(c)));
        return b;
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
