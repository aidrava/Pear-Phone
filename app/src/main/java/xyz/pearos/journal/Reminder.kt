package xyz.pearos.journal

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

class Reminder : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { schedule(c); return }
        if (!Prefs(c).reminder) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("daily", "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val prompt = c.resources.getStringArray(R.array.prompts).random()
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(1, Notification.Builder(c, "daily").setSmallIcon(R.drawable.ic_menu_book).setContentTitle("Time to journal")
            .setContentText(prompt).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        private fun pi(c: Context) = PendingIntent.getBroadcast(c, 1, Intent(c, Reminder::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun schedule(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java)
            val p = Prefs(c)
            if (!p.reminder) { am.cancel(pi(c)); return }
            val t = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, p.hour); set(Calendar.MINUTE, p.min); set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, t.timeInMillis, AlarmManager.INTERVAL_DAY, pi(c))
        }
    }
}
