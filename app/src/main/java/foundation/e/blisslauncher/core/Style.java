package foundation.e.blisslauncher.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Process;
import android.text.TextUtils;
import foundation.e.blisslauncher.BlissLauncher;
import foundation.e.blisslauncher.control.Tiles;
import foundation.e.blisslauncher.core.utils.UserHandle;
import foundation.e.blisslauncher.core.utils.AdaptiveIconUtils;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** User's look: icon shape, own app names and icons, Control Centre tiles. Pear Settings edits it through HiddenApps.call(). */
public class Style {
    public static final int SQUIRCLE = 0, CIRCLE = 1, SQUARE = 2;
    private static final int PX = 192;

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("style", Context.MODE_PRIVATE);
    }

    /** Runs before the first icon is drawn and after every shape change. */
    static void load(Context c) {
        drawn.clear();
        int shape = prefs(c).getInt("shape", SQUIRCLE);
        float r = shape == CIRCLE ? 90 : shape == SQUARE ? 90 * Math.max(0, Math.min(1, prefs(c).getFloat("radius", .25f))) : -1;
        AdaptiveIconUtils.mask = r < 0 ? null : r < 1 ? "M0,0L180,0L180,180L0,180z" : String.format(Locale.US,
                "M%1$.2f,0L%2$.2f,0A%1$.2f,%1$.2f 0 0 1 180,%1$.2fL180,%2$.2fA%1$.2f,%1$.2f 0 0 1 %2$.2f,180L%1$.2f,180A%1$.2f,%1$.2f 0 0 1 0,%2$.2fL0,%1$.2fA%1$.2f,%1$.2f 0 0 1 %1$.2f,0z",
                r, 180 - r);
    }

    public static String name(Context c, String pkg) {
        return prefs(c).getString("name:" + pkg, null);
    }

    public static boolean bar(Context c, String what) {
        return prefs(c).getBoolean("bar:" + what, true);
    }

    static File icon(Context c, String pkg) {
        return new File(new File(c.getFilesDir(), "custom"), pkg + ".png");
    }

    public static List<String> tiles(Context c) {
        String s = prefs(c).getString("tiles", null);
        return s == null ? Tiles.INSTANCE.getDefaults() : new ArrayList<>(Arrays.asList(TextUtils.split(s, ",")));
    }

    /** Null: not one of our methods. "changed" in the answer: icons or names have to be drawn again. */
    static Bundle call(Context c, String method, String arg, Bundle x) throws Exception {
        Bundle b = new Bundle();
        switch (method) {
            case "style":
                break;
            case "shape":
                prefs(c).edit().putInt("shape", Integer.parseInt(arg)).commit();
                load(c);
                b.putBoolean("changed", true);
                break;
            case "radius":
                prefs(c).edit().putFloat("radius", Float.parseFloat(arg)).commit();
                load(c);
                b.putBoolean("changed", true);
                break;
            case "name":
                String n = x == null ? null : x.getString("name");
                if (n == null || n.trim().isEmpty()) prefs(c).edit().remove("name:" + arg).commit();
                else prefs(c).edit().putString("name:" + arg, n.trim()).commit();
                b.putBoolean("changed", true);
                break;
            case "icon":
                setIcon(c, check(arg), x);
                drawn.clear();
                b.putBoolean("changed", true);
                break;
            case "look":
                b.putParcelable("icon", draw(c, arg));
                b.putString("name", name(c, arg));
                b.putBoolean("custom", icon(c, check(arg)).isFile());
                return b;
            case "packs": // icon sets to choose from
                java.util.Map<String, String> sets = Packs.list(c);
                b.putStringArrayList("ids", new ArrayList<>(sets.keySet()));
                b.putStringArrayList("titles", new ArrayList<>(sets.values()));
                return b;
            case "packnames":
                b.putByteArray("names", Packs.names(c, arg));
                return b;
            case "packicon":
                b.putByteArray("png", Packs.icon(c, arg, x.getString("name")));
                return b;
            case "bar": // status bar: percent, network
                if (!"percent".equals(arg) && !"network".equals(arg)) throw new IllegalArgumentException(arg);
                prefs(c).edit().putBoolean("bar:" + arg, x == null || x.getBoolean("on", true)).commit();
                break;
            case "tiles":
                prefs(c).edit().putString("tiles", arg).commit();
                break;
            default:
                return null;
        }
        b.putInt("shape", prefs(c).getInt("shape", SQUIRCLE));
        b.putFloat("radius", prefs(c).getFloat("radius", .25f));
        b.putStringArrayList("tiles", new ArrayList<>(tiles(c)));
        b.putBoolean("percent", bar(c, "percent"));
        b.putBoolean("network", bar(c, "network"));
        b.putBundle("names", Tiles.INSTANCE.names(c));
        return b;
    }

    private static String check(String pkg) {
        if (pkg == null || !pkg.matches("[A-Za-z0-9_.]+")) throw new IllegalArgumentException("package");
        return pkg;
    }

    /** "png": picture bytes. "from": copy another app's icon. Neither: back to the original. */
    private static void setIcon(Context c, String pkg, Bundle x) throws Exception {
        File f = icon(c, pkg);
        byte[] png = x == null ? null : x.getByteArray("png");
        String from = x == null ? null : x.getString("from");
        Bitmap b = png != null ? BitmapFactory.decodeByteArray(png, 0, png.length) : from != null ? draw(c, from) : null;
        if (b == null) {
            if (png != null || from != null) throw new IllegalArgumentException("picture");
            f.delete();
            return;
        }
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private static final java.util.Map<String, Bitmap> drawn = new java.util.concurrent.ConcurrentHashMap<>();

    /** The app's home screen icon for lists; the widget's own picture when the app has none. */
    public static void setIcon(android.widget.ImageView v, String pkg, Drawable other) {
        Bitmap b = drawn.get(pkg);
        if (b == null && (b = draw(v.getContext(), pkg)) != null) drawn.put(pkg, b);
        if (b != null) v.setImageBitmap(b); else v.setImageDrawable(other);
    }

    public static CharSequence appName(Context c, String pkg) {
        String own = name(c, pkg);
        try {
            return own != null ? own : c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0));
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static Bitmap draw(Context c, String pkg) {
        List<LauncherActivityInfo> l = c.getSystemService(LauncherApps.class).getActivityList(pkg, Process.myUserHandle());
        if (l.isEmpty()) // "pkg" may be the activity's class: one of several apps in a package
            for (LauncherActivityInfo i : c.getSystemService(LauncherApps.class).getActivityList(null, Process.myUserHandle()))
                if (i.getComponentName().getClassName().equals(pkg)) l = java.util.Collections.singletonList(i);
        if (l.size() != 1) return null; // several apps in one package: which one is unknown
        Drawable d = BlissLauncher.getApplication(c).getIconsHandler().getDrawableIconForPackage(l.get(0), new UserHandle());
        Bitmap b = Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, PX, PX);
        d.draw(new Canvas(b));
        return b;
    }
}
