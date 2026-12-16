package xyz.pearos.messages

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri

/** Thread currently on screen, or -1. */
object Vis { @Volatile var thread = -1L }

object Notif {
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun channel(c: Context) = nm(c).createNotificationChannel(NotificationChannel("messages", "Messages", NotificationManager.IMPORTANCE_HIGH))
    fun cancel(c: Context, thread: Long) = nm(c).cancel("t$thread", 1)

    private fun open(c: Context, thread: Long) = PendingIntent.getActivity(c, 0,
        Intent(Intent.ACTION_VIEW, Uri.parse("pear:$thread"), c, MainActivity::class.java).putExtra("thread", thread), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun base(c: Context, thread: Long) = Notification.Builder(c, "messages").setSmallIcon(R.drawable.i_chat_bubble).setColor(0xFF34C759.toInt())
        .setAutoCancel(true).setCategory(Notification.CATEGORY_MESSAGE).setContentIntent(open(c, thread))

    /** Standalone notice, used for anything that went wrong. */
    fun alert(c: Context, title: String, text: String, thread: Long = -1) =
        nm(c).notify("e${System.nanoTime()}", 2, base(c, thread).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).build())

    fun text(m: Msg) = when (m.state) {
        S.MMS_WAITING -> "Multimedia message: open to download"
        S.MMS_LOADING -> "Downloading multimedia message…"
        else -> m.body.ifEmpty { m.parts.firstOrNull()?.let { if (it.type.startsWith("image/")) "Photo" else "Attachment" } ?: "Multimedia message" }
    }

    fun update(c: Context, thread: Long, alert: Boolean, reply: String? = null) {
        if (Vis.thread == thread && reply == null) { Store.markRead(c, thread); return cancel(c, thread) }
        val l = Store.unread(c, thread); if (l.isEmpty() && reply == null) return cancel(c, thread)
        val addrs = Store.threadAddrs(c, thread); addrs.forEach { Store.contact(c, it) }
        fun person(a: String) = Store.contact(c, a).let { Person.Builder().setName(it.name).setKey(a).apply { it.photo?.let { p -> setIcon(Icon.createWithBitmap(round(p))) } }.build() }
        val st = Notification.MessagingStyle(Person.Builder().setName("You").build())
        if (addrs.size > 1) { st.isGroupConversation = true; st.conversationTitle = Store.title(addrs) }
        for (m in l) st.addMessage(text(m), m.date, person(m.from ?: addrs[0]))
        if (reply != null) st.addMessage(reply, System.currentTimeMillis(), null as Person?)
        val u = Uri.parse("pear:$thread")
        val b = base(c, thread).setStyle(st).setOnlyAlertOnce(!alert).setShowWhen(true).setWhen(l.lastOrNull()?.date ?: System.currentTimeMillis())
        if (addrs.size == 1 && canReply(addrs[0])) b.addAction(Notification.Action.Builder(null as Icon?, "Reply",
            statusPi(c, "REPLY", u) { putExtra("thread", thread); putExtra("sub", Store.pickSim(c, l.lastOrNull()?.sub)) })
            .addRemoteInput(RemoteInput.Builder("text").setLabel("Message").build()).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAllowGeneratedReplies(true).build())
        b.addAction(Notification.Action.Builder(null as Icon?, "Mark as Read", statusPi(c, "READ", u) { putExtra("thread", thread) }).setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build())
        nm(c).notify("t$thread", 1, b.build())
    }
}
