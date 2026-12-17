package foundation.e.blisslauncher.control;

import android.os.IBinder;
import android.os.ResultReceiver;

/** Runs as root through app_process: "on" or "off" for the Wi-Fi hotspot (there is no public way to do it). */
public class Tether {
    public static void main(String[] a) throws Exception {
        IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "connectivity");
        Object s = Class.forName("android.net.IConnectivityManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
        if ("on".equals(a[0]))
            s.getClass().getMethod("startTethering", int.class, ResultReceiver.class, boolean.class, String.class)
                    .invoke(s, 0, new ResultReceiver(null), false, "com.android.shell");
        else s.getClass().getMethod("stopTethering", int.class, String.class).invoke(s, 0, "com.android.shell");
        System.exit(0);
    }
}
