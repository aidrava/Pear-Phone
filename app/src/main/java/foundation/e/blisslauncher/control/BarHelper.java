package foundation.e.blisslauncher.control;

import android.os.Binder;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;

/**
 * Runs as root through app_process. Hides the system's status icons (not the clock) while it lives
 * and answers every input line with "flags fullscreen" so the drawn icons can match the app below.
 */
public class BarHelper {
    private static final int SYSTEM_INFO = 0x00100000, NOTIFICATION_ICONS = 0x00020000;

    public static void main(String[] args) throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder bar = (IBinder) sm.getMethod("getService", String.class).invoke(null, "statusbar");
        IBinder window = (IBinder) sm.getMethod("getService", String.class).invoke(null, "window");
        Object service = Class.forName("com.android.internal.statusbar.IStatusBarService$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, bar);
        Binder token = new Binder();
        service.getClass().getMethod("disable", int.class, IBinder.class, String.class)
                .invoke(service, SYSTEM_INFO | NOTIFICATION_ICONS, token, "com.android.shell");
        System.out.println("held");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        while (in.readLine() != null) {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            window.dumpAsync(pipe[1].getFileDescriptor(), new String[] {"displays"});
            pipe[1].close();
            String flags = "0";
            boolean full = false;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(pipe[0].getFileDescriptor())))) {
                for (String l; (l = r.readLine()) != null; ) {
                    int i = l.indexOf("mLastSystemUiFlags=0x");
                    if (i >= 0) flags = l.substring(i + 21).split(" ")[0];
                    if (l.contains("mTopIsFullscreen=true")) full = true;
                }
            }
            pipe[0].close();
            System.out.println(flags + " " + full);
        }
        token.pingBinder();
        System.exit(0);
    }
}
