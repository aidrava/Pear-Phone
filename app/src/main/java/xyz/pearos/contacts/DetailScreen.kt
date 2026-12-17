package xyz.pearos.contacts

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Locale

fun birthdayText(s: String): String {
    val m = Regex("""^(?:(\d{4})|-)-(\d{2})-(\d{2})""").find(s) ?: return s
    val (y, mo, d) = m.destructured
    return "${d.toInt()} ${java.text.DateFormatSymbols(Locale.getDefault()).months[mo.toInt() - 1]}" + if (y.isNotEmpty()) " $y" else ""
}

class DetailScreen(a: MainActivity, private val id: Long, private val profile: Boolean) : Screen(a) {
    private val act = a; private val th get() = a.th
    private lateinit var page: Page; private var d: Detail? = null

    override fun build(): View {
        page = Page(a, "", this, back = if (act.external && act.stack.size == 1) "Back" else "Contacts", large = false)
        page.right("Edit") { d?.let { a.push(EditScreen(act, it), true, true) } }
        d?.let { render(it) }; return page
    }
    override fun back(): Boolean { if (act.external && act.stack.size <= 2 && act.stack.first() !== this) { act.finish(); return true }; return false }
    override fun shown() { act.io.execute { val x = Store.detail(a, id, profile); a.runOnUiThread { if (x == null) { if (a.stack.last() === this) a.pop(this) } else { d = x; render(x) } } } }

    private fun render(d: Detail) = page.render {
        val b = page.body
        val head = a.col().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(12)) }
        head.addView(Avatar(a).apply { set(d.name, d.photo, 256) }, LinearLayout.LayoutParams(a.dp(110), a.dp(110)))
        head.addView(a.text(if (d.name.isBlank()) "No Name" else d.name, 28f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(10), 0, 0) })
        if (d.company.isNotBlank()) head.addView(a.text(d.company, 17f, th.sec).apply { gravity = Gravity.CENTER })
        val num = d.phones.firstOrNull()?.value; val mail = d.emails.firstOrNull()?.value
        val bt = a.line().apply { gravity = Gravity.CENTER; setPadding(0, a.dp(16), 0, 0) }
        fun tile(ic: Int, s: String, on: Boolean, fn: () -> Unit) = a.col().apply {
            gravity = Gravity.CENTER; alpha = if (on) 1f else 0.4f
            addView(a.circle(ic, th.card, 52, if (on) th.accent else th.sec)); addView(a.text(s, 12f, if (on) th.accent else th.sec).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(4), 0, 0) })
            if (on) tap(fn) }
        bt.addView(tile(R.drawable.i_chat, "message", num != null) { act.open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(num)}"))) }, LinearLayout.LayoutParams(a.dp(84), -2))
        bt.addView(tile(R.drawable.i_call, "call", num != null) { call(num!!) }, LinearLayout.LayoutParams(a.dp(84), -2))
        bt.addView(tile(R.drawable.i_mail, "mail", mail != null) { act.open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mail"))) }, LinearLayout.LayoutParams(a.dp(84), -2))
        head.addView(bt); b.addView(head)

        fun field(label: String, value: String, color: Int = th.label, side: (() -> Unit)? = null, click: (() -> Unit)? = null) = a.row(label, value, color = th.sec).also { r ->
            // title/sub swapped: small label above, value below
            val c = r.getChildAt(0) as LinearLayout; val t = c.getChildAt(0) as android.widget.TextView; val s = c.getChildAt(1) as android.widget.TextView
            t.textSize = 13f; s.textSize = 17f; s.setTextColor(color); s.maxLines = 6
            click?.let { cl -> a.pressable(r) { cl() } }
            side?.let { fn -> r.addView(a.icon(R.drawable.i_chat).apply { setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8)); tap(fn) }, LinearLayout.LayoutParams(a.dp(40), a.dp(40))) } }
        val rows = ArrayList<View>()
        for (p in d.phones.distinctBy { it.value }) rows += field(Store.phoneLabel(a, p.type, p.label), p.value, th.accent, { act.open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(p.value)}"))) }) { call(p.value) }
        if (rows.isNotEmpty()) b.addView(a.card(rows))
        val er = d.emails.distinctBy { it.value }.map { e -> field(Store.emailLabel(a, e.type, e.label), e.value, th.accent) { act.open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${e.value}"))) } }
        if (er.isNotEmpty()) b.addView(a.card(er))
        val xr = ArrayList<View>()
        for (x in d.addrs.distinctBy { it.value }) xr += field(Store.addrLabel(a, x.type, x.label), x.value) { act.open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(x.value)}"))) }
        for (x in d.birthdays.take(1)) xr += field("birthday", birthdayText(x.value))
        if (xr.isNotEmpty()) b.addView(a.card(xr))
        if (d.note.isNotBlank()) b.addView(a.card(listOf(field("notes", d.note))))
        val acts = ArrayList<View>()
        if (!d.profile) {
            acts += a.row(if (d.starred) "Remove from Favourites" else "Add to Favourites", color = th.accent) { act.io.execute { Store.setStar(a, d.id, !d.starred); a.runOnUiThread { shown() } } }
        }
        acts += a.row("Share Contact", color = th.accent) { share(d) }
        b.addView(a.card(acts))
        if (!d.profile) b.addView(a.card(listOf(a.row("Delete Contact", color = RED) {
            a.alert("Delete Contact", "${d.name.ifBlank { "This contact" }} will be removed from this phone and from synced accounts.", "Delete", red = true) { gone(d) } })))
    }

    private fun gone(d: Detail) = act.io.execute {
        val ok = a.safe { Store.delete(a, d) }
        a.runOnUiThread { if (ok != null) { if (act.external && act.stack.size <= 2) act.finish() else a.pop(this) } }
    }

    private fun call(n: String) { act.open(Intent(if (act.has(android.Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) }

    private fun share(d: Detail) {
        val u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, d.lookup)
        act.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
}
