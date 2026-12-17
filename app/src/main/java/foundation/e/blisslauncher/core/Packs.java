package foundation.e.blisslauncher.core;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.NodeList;

/** Icon sets to choose from: zips in files/packs (icons.py pushes them) and installed icon packs (Nova/ADW). Id = "zip:NAME" or "app:PACKAGE". */
final class Packs {
    private static final int MAX = 1 << 20;
    private static final Map<String, ZipFile> open = new LinkedHashMap<>();

    /** Ids, and their names in the same order. */
    static Map<String, String> list(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        File[] f = c.getExternalFilesDir("packs") == null ? null : c.getExternalFilesDir("packs").listFiles();
        if (f != null) {
            java.util.Arrays.sort(f);
            for (File z : f) if (z.getName().endsWith(".zip")) m.put("zip:" + z.getName(), z.getName().replace(".zip", ""));
        }
        PackageManager pm = c.getPackageManager();
        for (String a : new String[]{"com.novalauncher.THEME", "org.adw.launcher.THEMES"})
            for (ResolveInfo i : pm.queryIntentActivities(new Intent(a), 0))
                m.put("app:" + i.activityInfo.packageName, i.activityInfo.applicationInfo.loadLabel(pm).toString());
        return m;
    }

    private static synchronized ZipFile zip(Context c, String id) throws IOException {
        if (!list(c).containsKey(id)) throw new IOException("no such set"); // also keeps paths inside files/packs
        File f = new File(c.getExternalFilesDir("packs"), id.substring(4));
        String key = f.getName() + f.lastModified();
        ZipFile z = open.get(key);
        if (z == null) open.put(key, z = new ZipFile(f));
        return z;
    }

    /** Icon names, one per line; bytes because thousands of strings do not fit in one answer. */
    static byte[] names(Context c, String id) throws Exception {
        Collection<String> n = new ArrayList<>();
        if (id.startsWith("zip:")) {
            Enumeration<? extends ZipEntry> e = zip(c, id).entries();
            while (e.hasMoreElements()) n.add(e.nextElement().getName());
        } else if (list(c).containsKey(id)) {
            n = new TreeSet<>();
            try (InputStream in = c.createPackageContext(id.substring(4), 0).getAssets().open("appfilter.xml")) {
                NodeList l = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in).getElementsByTagName("item");
                for (int i = 0; i < l.getLength(); i++) {
                    org.w3c.dom.Node d = l.item(i).getAttributes().getNamedItem("drawable");
                    if (d != null) n.add(d.getTextContent());
                }
            }
        }
        return android.text.TextUtils.join("\n", n).getBytes("UTF-8");
    }

    static byte[] icon(Context c, String id, String name) throws Exception {
        if (id.startsWith("zip:")) {
            ZipFile z = zip(c, id);
            ZipEntry e = z.getEntry(name);
            if (e == null || e.getSize() > MAX / 2) return null;
            try (InputStream in = z.getInputStream(e)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > MAX / 2) return null; }
                return o.toByteArray();
            }
        }
        if (!list(c).containsKey(id)) return null;
        Resources r = c.getPackageManager().getResourcesForApplication(id.substring(4));
        int res = r.getIdentifier(name, "drawable", id.substring(4));
        if (res == 0) return null;
        Drawable d = r.getDrawable(res, null);
        Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 192, 192);
        d.draw(new Canvas(b));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }
}
