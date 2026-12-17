package xyz.pearos.phone

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.*

open class Page(val a: MainActivity) {
    val t = a.th
    val view = FrameLayout(a).apply { setBackgroundColor(t.plain); isClickable = true }
    open fun insets(top: Int, bottom: Int) {}
    open fun data() {}
    open fun shown() {}
    open fun hidden() {}
    open fun destroy() {}
    open fun toTop() {}
    /** true = handled */
    open fun back() = false
}

/** Large title that collapses into a bar, over a list. */
abstract class ListPage(a: MainActivity, title: String, back: String? = null, grouped: Boolean = false) : Page(a) {
    private val bg = if (grouped) t.bg else t.plain
    val lv = ListView(a).apply { divider = null; selector = android.graphics.drawable.ColorDrawable(0); clipToPadding = false; isVerticalScrollBarEnabled = false; setHeaderDividersEnabled(false) }
    val head = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val bar = FrameLayout(a); private val barBg = FrameLayout(a).apply { setBackgroundColor(bg); alpha = 0f; addView(View(a).apply { setBackgroundColor(t.sep) }, FrameLayout.LayoutParams(-1, 1, Gravity.BOTTOM)) }
    val left = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }; val right = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
    val small = a.label(title, 17f, t.label, true).oneLine().apply { gravity = Gravity.CENTER; alpha = 0f }
    val big = a.label(title, 34f, t.label).apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD); setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(8)) }
    open val pinned = 0
    init {
        view.setBackgroundColor(bg); head.addView(big); lv.addHeaderView(head, null, false)
        view.addView(lv, FrameLayout.LayoutParams(-1, -1))
        bar.addView(barBg, FrameLayout.LayoutParams(-1, -1))
        bar.addView(small, FrameLayout.LayoutParams(-1, a.dp(44), Gravity.BOTTOM).apply { leftMargin = a.dp(96); rightMargin = a.dp(96) })
        bar.addView(left, FrameLayout.LayoutParams(-2, a.dp(44), Gravity.BOTTOM or Gravity.START).apply { leftMargin = a.dp(8) })
        bar.addView(right, FrameLayout.LayoutParams(-2, a.dp(44), Gravity.BOTTOM or Gravity.END).apply { rightMargin = a.dp(8) })
        view.addView(bar, FrameLayout.LayoutParams(-1, a.dp(44)))
        if (back != null) left.addView(LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; contentDescription = "Back"; springy(this); setOnClickListener { a.pop() }
            addView(ImageView(a).apply { setImageResource(R.drawable.ic_arrow_back_ios); setColorFilter(t.accent) }, LinearLayout.LayoutParams(a.dp(22), a.dp(22))); addView(a.label(back, 17f, t.accent)) }, LinearLayout.LayoutParams(-2, -1))
        lv.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, s: Int) { if (s == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) a.hideIme() }
            override fun onScroll(v: AbsListView?, f: Int, n: Int, c: Int) { val y = if (f > 0) 9999 else lv.paddingTop - (lv.getChildAt(0)?.top ?: lv.paddingTop); val p = ((y - a.dp(24)) / a.dp(22).toFloat()).coerceIn(0f, 1f); barBg.alpha = p; small.alpha = p }
        })
    }
    override fun insets(top: Int, bottom: Int) {
        bar.layoutParams.let { if (it.height != top + a.dp(44)) { it.height = top + a.dp(44); bar.layoutParams = it } }
        if (lv.paddingTop != top + a.dp(44) + pinned || lv.paddingBottom != bottom) { val atTop = lv.firstVisiblePosition == 0; lv.setPadding(0, top + a.dp(44) + pinned, 0, bottom); if (atTop) lv.setSelection(0) }
    }
    override fun toTop() { lv.smoothScrollToPosition(0) }

    fun section(s: String) = a.label(s.uppercase(), 13f, t.sec).apply { setPadding(a.dp(32), a.dp(20), a.dp(32), a.dp(6)) }
    fun card(vararg v: View) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; background = round(t.card, a.dp(10).toFloat()); clipToOutline = true; outlineProvider = ViewOutlineProvider.BACKGROUND
        v.forEachIndexed { i, x -> if (i > 0) addView(View(a).apply { setBackgroundColor(t.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = a.dp(16) }); addView(x) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(a.dp(16), a.dp(14), a.dp(16), 0) }
    }
    fun cell(title: String, value: String? = null, color: Int = t.accent, f: (() -> Unit)?) = LinearLayout(a).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(48); setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8))
        addView(a.label(title, 17f, color).oneLine(), LinearLayout.LayoutParams(0, -2, 1f)); if (value != null) addView(a.label(value, 17f, t.sec))
        if (f != null) { pressable(this, t); setOnClickListener { f() } }
    }
    /** Empty or error text under the title; taps ask for access when a permission is missing. */
    fun emptyView(err: String?, empty: String, what: String) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(30), a.dp(130), a.dp(30), 0)
        addView(a.label(if (err == "perm") "No Access to $what" else err ?: empty, 20f, t.label, true).apply { gravity = Gravity.CENTER })
        if (err == "perm") addView(a.textBtn("Allow Access") { a.askPerms() }.apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(12)) })
    }
}

fun call(a: MainActivity, p: Person) {
    val d = p.phones.singleOrNull() ?: p.phones.firstOrNull { it.primary }
    when { p.phones.isEmpty() -> a.push(CardPage(a, p, null, null)); d != null -> a.callNumber(d.number); else -> a.sheet("Call ${p.name}", p.phones.map { Opt("${it.label}  ${a.fmt(it.number)}") { a.callNumber(it.number) } }) }
}
fun message(a: MainActivity, l: List<Phone>) { if (l.size == 1) a.message(l[0].number) else a.sheet("Message", l.map { Opt("${it.label}  ${a.fmt(it.number)}") { a.message(it.number) } }) }
fun setStar(a: MainActivity, p: Person, on: Boolean) {
    if (!a.has(Manifest.permission.WRITE_CONTACTS)) { a.toast("Allow contacts access, then try again"); return a.askPerms() }
    val app = a.applicationContext
    io.execute { val e = try { if (app.contentResolver.update(ContactsContract.Contacts.CONTENT_URI, ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (on) 1 else 0) }, "_id=${p.id}", null) < 1) "contact not found" else null } catch (t: Throwable) { t.message ?: "error" }
        if (e != null) Calls.h.post { app.toast("Favourite not saved: $e") } }
}

class FavouritesPage(a: MainActivity) : ListPage(a, "Favourites") {
    private var rows = listOf<Person>()
    private val ad = object : BaseAdapter() {
        override fun getCount() = rows.size.coerceAtLeast(1); override fun getItem(p: Int) = null; override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 2; override fun getItemViewType(p: Int) = if (rows.isEmpty()) 1 else 0
        override fun getView(i: Int, v: View?, g: ViewGroup?): View {
            if (rows.isEmpty()) return if (People.loaded || a.peopleErr != null) emptyView(a.peopleErr, "No Favourites", "Contacts") else View(a)
            val p = rows[i]; val r = v as? PersonRow ?: PersonRow(a, t, true)
            r.reset(); r.title.text = p.name; r.sub.text = (p.phones.singleOrNull() ?: p.phones.firstOrNull { it.primary } ?: p.phones.firstOrNull())?.label ?: "no number"; r.av.set(p.name, p.thumb)
            r.front.setOnClickListener { call(a, p) }; r.info.setOnClickListener { a.push(CardPage(a, p, null, null)) }
            r.onDelete = { setStar(a, p, false); rows = rows - p; notifyDataSetChanged() }
            return r
        }
    }
    init { lv.adapter = ad; right.addView(a.iconBtn(R.drawable.ic_add, "Add favourite") { a.push(ContactsPage(a) { setStar(a, it, true); a.pop() }) }, LinearLayout.LayoutParams(a.dp(46), a.dp(44))) }
    override fun data() { rows = People.all.filter { it.starred }; ad.notifyDataSetChanged() }
}

class RecentsPage(a: MainActivity) : ListPage(a, "Recents") {
    private var rows = listOf<Rec>(); private var missed = false
    private val segs: List<TextView> = listOf("All", "Missed").mapIndexed { i, s -> a.label(s, 14f, t.label, true).apply { gravity = Gravity.CENTER; setOnClickListener { missed = i == 1; seg(); data(); lv.setSelection(0) } } }
    private val ad = object : BaseAdapter() {
        override fun getCount() = rows.size.coerceAtLeast(1); override fun getItem(p: Int) = null; override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 2; override fun getItemViewType(p: Int) = if (rows.isEmpty()) 1 else 0
        override fun getView(i: Int, v: View?, g: ViewGroup?): View {
            if (rows.isEmpty()) return emptyView(a.historyErr, if (missed) "No Missed Calls" else "No Recents", "Recents")
            val c = rows[i]; val r = v as? PersonRow ?: PersonRow(a, t, true); val hit = People.find(c.number); val name = hit?.first?.name ?: c.cached?.takeIf { it.isNotEmpty() }
            r.reset(); r.title.text = (name ?: if (c.number.isEmpty()) "No Caller ID" else a.fmt(c.number)) + if (c.items.size > 1) " (${c.items.size})" else ""
            val risk = if (hit == null && c.number.isNotEmpty()) Spam.kind(a, c.number, c.cached) else null
            r.title.setTextColor(if (c.missed) t.red else t.label); r.av.set(name, hit?.first?.thumb)
            r.subIcon.visibility = if (c.items[0].type == CallLog.Calls.OUTGOING_TYPE) View.VISIBLE else View.GONE; r.subIcon.setImageResource(R.drawable.ic_call_made)
            r.sub.text = hit?.second?.label ?: when (c.items[0].type) { CallLog.Calls.REJECTED_TYPE -> "declined"; CallLog.Calls.BLOCKED_TYPE -> "blocked"; else -> null } ?: if (c.number.isEmpty()) "hidden number" else risk?.text ?: Spam.placeNow(c.number).ifEmpty { "phone" }
            r.sub.setTextColor(if (risk == Kind.SPAM) t.red else t.sec)
            r.right.text = a.whenText(c.items[0].date)
            r.front.setOnClickListener { if (c.number.isEmpty()) a.toast("This caller hid their number") else a.callNumber(c.number) }
            r.info.setOnClickListener { a.push(CardPage(a, hit?.first, c.number, c)) }
            r.onDelete = { delete(c) }
            return r
        }
    }
    private fun seg(): Unit = segs.forEachIndexed { i, s -> s.isSelected = (i == 1) == missed; s.background = if (s.isSelected) round(if (t.night) 0xFF636366.toInt() else Color.WHITE, a.dp(7).toFloat()) else null }
    init {
        lv.adapter = ad; seg()
        bar.addView(LinearLayout(a).apply { background = round(t.field, a.dp(9).toFloat()); setPadding(a.dp(2), a.dp(2), a.dp(2), a.dp(2)); segs.forEach { addView(it, LinearLayout.LayoutParams(a.dp(84), -1)) } }, FrameLayout.LayoutParams(-2, a.dp(32), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = a.dp(6) })
        small.visibility = View.GONE
        right.addView(a.iconBtn(R.drawable.ic_shield, "Caller ID and spam") { a.push(SpamPage(a)) }, LinearLayout.LayoutParams(a.dp(46), a.dp(44)))
    }
    override fun data() { rows = if (missed) a.history.filter { it.missed } else a.history; ad.notifyDataSetChanged() }
    override fun shown() { if (a.isDialer()) try { a.telecom.cancelMissedCallsNotification() } catch (_: Throwable) {} }
    private fun delete(c: Rec) {
        if (!a.has(Manifest.permission.WRITE_CALL_LOG)) { data(); a.toast("Allow call log access, then try again"); return a.askPerms() }
        rows = rows - c; ad.notifyDataSetChanged(); val app = a.applicationContext
        io.execute { val e = try { if (app.contentResolver.delete(CallLog.Calls.CONTENT_URI, "_id IN (${c.items.joinToString(",") { it.id.toString() }})", null) < 1) "not found" else null } catch (x: Throwable) { x.message ?: "error" }
            if (e != null) Calls.h.post { app.toast("Not deleted: $e"); data() } }
    }
}

/** All contacts with search and A-Z index; with [pick] it is the "add favourite" chooser. */
class ContactsPage(a: MainActivity, private val pick: ((Person) -> Unit)? = null) : ListPage(a, if (pick == null) "Contacts" else "Add Favourite", if (pick == null) null else "Cancel") {
    override val pinned get() = a.dp(48)
    private var rows = listOf<Any>()
    private val field = EditText(a).apply { hint = "Search"; setHintTextColor(t.sec); setTextColor(t.label); textSize = 17f; background = null; setSingleLine(); setPadding(0, 0, 0, 0); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) { data(); lv.setSelection(0) }; override fun beforeTextChanged(s: CharSequence?, x: Int, c: Int, f: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, b: Int, c: Int) {} }) }
    private val clear = a.iconBtn(R.drawable.ic_close, "Clear search", t.sec, 9) { field.setText("") }
    private val box = FrameLayout(a).apply { setBackgroundColor(t.plain); addView(LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; background = round(t.field, a.dp(10).toFloat()); setPadding(a.dp(12), 0, 0, 0)
        addView(ImageView(a).apply { setImageResource(R.drawable.ic_search); setColorFilter(t.sec) }, LinearLayout.LayoutParams(a.dp(20), a.dp(20)).apply { marginEnd = a.dp(6) }); addView(field, LinearLayout.LayoutParams(0, -1, 1f)); addView(clear, LinearLayout.LayoutParams(a.dp(36), a.dp(36))) },
        FrameLayout.LayoutParams(-1, a.dp(38), Gravity.CENTER).apply { setMargins(a.dp(16), 0, a.dp(16), 0) }) }
    private val index = IndexBar(a, t) { l -> val i = rows.indexOfFirst { it == l }; if (i >= 0) lv.setSelection(i + 1) }
    private val ad = object : BaseAdapter() {
        override fun getCount() = rows.size.coerceAtLeast(1); override fun getItem(p: Int) = null; override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 3; override fun getItemViewType(p: Int) = if (rows.isEmpty()) 2 else if (rows[p] is String) 1 else 0
        override fun getView(i: Int, v: View?, g: ViewGroup?): View {
            if (rows.isEmpty()) return if (People.loaded || a.peopleErr != null) emptyView(a.peopleErr, if (field.text.isEmpty()) "No Contacts" else "No Results", "Contacts") else View(a)
            val x = rows[i]
            if (x is String) return (v as? TextView ?: a.label("", 15f, t.sec, true).apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(4)) }).apply { text = x }
            val p = x as Person; val r = v as? PersonRow ?: PersonRow(a, t, false)
            r.title.text = p.name; r.av.set(p.name, p.thumb)
            val q = field.text.filter { it.isDigit() }; val n = if (q.length > 1) p.phones.firstOrNull { it.digits.contains(q) } else null
            r.sub.text = n?.let { a.fmt(it.number) } ?: ""; r.sub.visibility = if (n == null) View.GONE else View.VISIBLE
            r.front.setOnClickListener { if (pick != null) pick.invoke(p) else a.push(CardPage(a, p, null, null)) }
            return r
        }
    }
    init {
        lv.adapter = ad; view.addView(box, FrameLayout.LayoutParams(-1, a.dp(48))); view.addView(index, FrameLayout.LayoutParams(a.dp(22), -1, Gravity.END))
        if (pick == null) right.addView(a.iconBtn(R.drawable.ic_add, "New contact") { a.open(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI), "No contacts app found to add a contact") }, LinearLayout.LayoutParams(a.dp(46), a.dp(44)))
    }
    override fun insets(top: Int, bottom: Int) {
        super.insets(top, bottom); val y = top + a.dp(44)
        (box.layoutParams as FrameLayout.LayoutParams).let { if (it.topMargin != y) { it.topMargin = y; box.layoutParams = it } }
        (index.layoutParams as FrameLayout.LayoutParams).let { if (it.topMargin != y + pinned || it.bottomMargin != bottom) { it.topMargin = y + pinned; it.bottomMargin = bottom; index.layoutParams = it } }
    }
    override fun data() {
        val q = java.text.Normalizer.normalize(field.text.toString(), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }.lowercase().trim(); val d = q.filter { it.isDigit() }
        clear.visibility = if (field.text.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (field.text.isBlank()) { val out = ArrayList<Any>(); People.all.groupBy { it.section }.toSortedMap(compareBy<String> { it == "#" }.thenBy(java.text.Collator.getInstance()) { it }.thenBy { it }).forEach { (s, l) -> out.add(s); out.addAll(l) }; rows = out }
        else { val w = q.split(' ').filter { it.isNotEmpty() }
            rows = People.all.filter { p -> (w.isNotEmpty() && w.all { x -> p.plain.startsWith(x) || p.plain.contains(" $x") }) || (d.length > 1 && q.all { it.isDigit() || it == ' ' } && p.phones.any { it.digits.contains(d) }) } }
        val l = rows.filterIsInstance<String>(); index.letters = if (l.size > 1) l else emptyList(); index.visibility = if (l.size > 1) View.VISIBLE else View.GONE
        ad.notifyDataSetChanged()
    }
    override fun back(): Boolean { if (field.text.isEmpty()) return false; field.setText(""); return true }
}

/** Contact card, or a card for an unknown number. */
class CardPage(a: MainActivity, person: Person?, private val number: String?, private val rec: Rec?) : ListPage(a, "", "Back", true) {
    private val pid = person?.id; private val first = person
    private var emails: List<String>? = null; private var blocked: Boolean? = null
    private val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private val edit = a.textBtn("Edit") {}
    init { head.removeAllViews(); head.addView(body); lv.adapter = ArrayAdapter<String>(a, 0); right.addView(edit, LinearLayout.LayoutParams(-2, -1)) }

    private fun action(icon: Int, s: String, on: Boolean, f: () -> Unit) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(t.card, a.dp(10).toFloat()); alpha = if (on) 1f else 0.4f; contentDescription = s
        addView(ImageView(a).apply { setImageResource(icon); setColorFilter(t.accent) }, LinearLayout.LayoutParams(a.dp(24), a.dp(24))); addView(a.label(s, 12f, t.accent).apply { gravity = Gravity.CENTER })
        if (on) { springy(this); setOnClickListener { f() } }
    }
    override fun data() {
        val p = (if (pid != null) People.byId(pid) else null) ?: number?.let { People.find(it)?.first } ?: first.takeIf { !People.loaded }
        val nums = p?.phones?.toList() ?: if (number.isNullOrEmpty()) emptyList() else listOf(Phone(number, "phone", false))
        val name = p?.name ?: rec?.cached?.takeIf { it.isNotEmpty() } ?: if (number.isNullOrEmpty()) "No Caller ID" else a.fmt(number)
        small.text = name; body.removeAllViews()
        edit.visibility = if (p != null) View.VISIBLE else View.GONE
        edit.setOnClickListener { a.open(Intent(Intent.ACTION_EDIT).setDataAndType(p!!.uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE).putExtra("finishActivityOnSaveCompleted", true), "No contacts app found to edit this contact") }
        body.gravity = Gravity.CENTER_HORIZONTAL
        body.addView(Avatar(a).apply { set(p?.name, p?.photo ?: p?.thumb, 400) }, LinearLayout.LayoutParams(a.dp(110), a.dp(110)).apply { topMargin = a.dp(4) })
        body.addView(a.label(name, 28f, t.label, true).apply { gravity = Gravity.CENTER; setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(14)) })
        val mail = emails?.firstOrNull()
        body.addView(LinearLayout(a).apply { setPadding(a.dp(12), 0, a.dp(12), 0)
            fun add(v: View) = addView(v, LinearLayout.LayoutParams(0, a.dp(60), 1f).apply { setMargins(a.dp(4), 0, a.dp(4), 0) })
            add(action(R.drawable.ic_chat_bubble, "message", nums.isNotEmpty()) { message(a, nums) })
            add(action(R.drawable.ic_call, "call", nums.isNotEmpty()) { if (rec != null && !number.isNullOrEmpty()) a.callNumber(number) else if (p != null) call(a, p) else a.callNumber(nums[0].number) })
            add(action(R.drawable.ic_email, "mail", mail != null) { a.open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", mail, null)), "No mail app found") })
        }, LinearLayout.LayoutParams(-1, -2))
        if (rec != null) body.addView(card(*(listOf(a.label(DateUtils.formatDateTime(a, rec.items[0].date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR), 15f, t.label, true).apply { setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(6)) }) +
            rec.items.take(30).map { i -> cell("${if (DateUtils.isToday(i.date) || i.date / 86_400_000 == rec.items[0].date / 86_400_000) android.text.format.DateFormat.getTimeFormat(a).format(java.util.Date(i.date)) else a.whenText(i.date)}  ${History.kind(i.type)}", if (i.dur > 0) mmss(i.dur) else null, t.label, null) }).toTypedArray()))
        if (nums.isNotEmpty() || !emails.isNullOrEmpty()) body.addView(card(*(nums.map { n -> two(n.label, a.fmt(n.number), number != null && rec != null && nums.size > 1 && PhoneNumberUtils.compare(a, n.number, number)) { a.callNumber(n.number) } } +
            emails.orEmpty().map { m -> two("email", m, false) { a.open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", m, null)), "No mail app found") } }).toTypedArray()))
        val more = ArrayList<View>()
        if (p != null) { more += cell(if (p.starred) "Remove from Favourites" else "Add to Favourites") { setStar(a, p, !p.starred) }
            more += cell("Share Contact") { a.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE).putExtra(Intent.EXTRA_STREAM, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, p.lookup)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null), "Cannot share") } }
        else if (!number.isNullOrEmpty()) { more += cell("Create New Contact") { a.newContact(number) }; more += cell("Add to Existing Contact") { a.addToContact(number) } }
        for (n in nums) more += cell("Copy ${a.fmt(n.number)}") { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("number", n.number)) }
        if (more.isNotEmpty()) body.addView(card(*more.toTypedArray()))
        if (p == null && !number.isNullOrEmpty()) {
            val k = Spam.kind(a, number, rec?.cached)
            body.addView(card(cell(if (k == Kind.SPAM || k == Kind.SALES) "Not Spam" else "Report Spam", k?.text, t.red) { Spam.report(a, number, k != Kind.SPAM && k != Kind.SALES); data(); a.toast(if (k == Kind.SPAM || k == Kind.SALES) "Marked as not spam" else "Marked as spam on this phone") }))
        }
        if (nums.isNotEmpty() && blocked != null) body.addView(card(cell(if (blocked == true) "Unblock Caller" else "Block Caller", null, t.red) { block(nums, blocked != true) }))
        if (emails == null || blocked == null) extra(p, nums)
    }
    private fun two(k: String, v: String, recent: Boolean, f: () -> Unit) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); pressable(this, t); setOnClickListener { f() }
        addView(a.label(if (recent) "$k  ·  recent" else k, 14f, t.label)); addView(a.label(v, 17f, t.accent).oneLine()) }
    private var loading = false
    private fun extra(p: Person?, nums: List<Phone>) {
        if (loading) return; loading = true; val app = a.applicationContext
        io.execute {
            val e = ArrayList<String>()
            if (p != null) try { app.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS), "contact_id=${p.id}", null, null)?.use { while (it.moveToNext()) it.getString(0)?.let { m -> if (m !in e) e.add(m) } } } catch (_: Throwable) {}
            // Only the default phone app may read or change the block list.
            val b = try { if (app.isDialer() && BlockedNumberContract.canCurrentUserBlockNumbers(app)) nums.isNotEmpty() && nums.all { BlockedNumberContract.isBlocked(app, it.number) } else null } catch (_: Throwable) { null }
            Calls.h.post { val ch = e.isNotEmpty() || b != null; emails = e; blocked = b; if (ch) data() }
        }
    }
    private fun block(nums: List<Phone>, on: Boolean) {
        fun go() { val app = a.applicationContext
            io.execute { val e = try { for (n in nums) if (on) app.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n.number) }) else BlockedNumberContract.unblock(app, n.number); null } catch (x: Throwable) { x.message ?: "error" }
                Calls.h.post { if (e != null) app.toast("Not changed: $e") else { blocked = on; data() } } } }
        if (on) a.sheet("You will not receive calls or messages from blocked callers.", listOf(Opt("Block", true) { go() })) else go()
    }
}

fun MainActivity.newContact(n: String) = open(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.PHONE, n), "No contacts app found to add a contact")
fun MainActivity.addToContact(n: String) = open(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE).putExtra(ContactsContract.Intents.Insert.PHONE, n), "No contacts app found to edit a contact")

class KeypadPage(a: MainActivity) : Page(a) {
    private var num = ""; private var dialed: String? = null
    private val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private val dial = a.label("", 36f, t.label).apply { gravity = Gravity.CENTER; setSingleLine(); ellipsize = TextUtils.TruncateAt.START; contentDescription = "Number"; setAutoSizeTextTypeUniformWithConfiguration(20, 36, 2, android.util.TypedValue.COMPLEX_UNIT_SP)
        setOnLongClickListener { edit(); true } }
    private val match = a.label("", 15f, t.accent).oneLine().apply { gravity = Gravity.CENTER }
    private val del = a.iconBtn(R.drawable.ic_backspace, "Delete", t.sec, 15) { set(num.dropLast(1)) }.apply { setOnLongClickListener { set(""); true } }
    init {
        view.addView(col, FrameLayout.LayoutParams(-1, -1))
        col.addView(dial, LinearLayout.LayoutParams(-1, a.dp(56)).apply { leftMargin = a.dp(20); rightMargin = a.dp(20) })
        col.addView(match, LinearLayout.LayoutParams(-1, a.dp(34)).apply { leftMargin = a.dp(20); rightMargin = a.dp(20) })
        col.addView(a.phonePad(t, { k -> set(num + k); Tone.start(a, k) }, { Tone.stop() }) { Tone.stop(); if (num.endsWith('0')) set(num.dropLast(1) + "+") }, LinearLayout.LayoutParams(a.dp(310), 0, 5f))
        col.addView(FrameLayout(a).apply { setPadding(0, a.dp(6), 0, a.dp(6))
            addView(RoundButton(a, R.drawable.ic_call, t.green, t = t, maxSize = a.dp(78)).apply { contentDescription = "Call"; setOnClickListener { go() } }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            addView(del, FrameLayout.LayoutParams(a.dp(56), a.dp(56), Gravity.CENTER).apply { leftMargin = a.dp(103) }) }, LinearLayout.LayoutParams(a.dp(310), 0, 1.25f))
        set("")
    }
    override fun insets(top: Int, bottom: Int) { if (col.paddingTop != top + a.dp(14) || col.paddingBottom != bottom) col.setPadding(0, top + a.dp(14), 0, bottom) }
    override fun data() = set(num)
    /** Cleared once the call really started, so a cancelled SIM choice keeps the number. */
    override fun hidden() { if (dialed == num && Calls.list.isNotEmpty()) set(""); if (Calls.list.isNotEmpty()) dialed = null }
    fun set(s: String) {
        num = s; dial.text = a.fmt(s); del.visibility = if (s.isEmpty()) View.INVISIBLE else View.VISIBLE
        val m = People.match(s)
        if (m.isEmpty()) { match.text = if (s.length < 3) "" else "Add Number"; match.setOnClickListener { if (num.length >= 3) a.sheet(a.fmt(num), listOf(Opt("Create New Contact") { a.newContact(num) }, Opt("Add to Existing Contact") { a.addToContact(num) })) } }
        else { val (p, n) = m[0]; match.text = "${p.name}  ${if (n.digits == PhoneNumberUtils.normalizeNumber(s)) n.label else a.fmt(n.number)}" + if (m.size > 1) "  +${m.size - 1}" else ""
            match.setOnClickListener { if (m.size == 1) set(n.number) else a.sheet("Matching contacts", m.map { (x, y) -> Opt("${x.name}  ${a.fmt(y.number)}") { set(y.number) } }) } }
        // Codes the system runs without a call, as in any Android dialer.
        if (s.length > 8 && s.startsWith("*#*#") && s.endsWith("#*#*")) { set(""); try { a.getSystemService(android.telephony.TelephonyManager::class.java).sendDialerSpecialCode(s.substring(4, s.length - 4)) } catch (_: Throwable) { a.toast("Set Phone as the default phone app to use codes") } }
        else if (s == "*#06#") { set(""); a.open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), "Open Settings to see the IMEI") }
    }
    private fun go() {
        if (num.isEmpty()) { val l = a.history.firstOrNull { it.items[0].type == CallLog.Calls.OUTGOING_TYPE && it.number.isNotEmpty() }; if (l != null) set(l.number); return }
        dialed = num; a.callNumber(num)
    }
    private fun edit() {
        val cb = a.getSystemService(ClipboardManager::class.java)
        val clip = try { cb.primaryClip?.getItemAt(0)?.coerceToText(a)?.toString() } catch (_: Throwable) { null }.orEmpty().removePrefix("tel:")
        val p = PhoneNumberUtils.convertKeypadLettersToDigits(clip).filter { it in "0123456789*#+,;" }
        val o = ArrayList<Opt>()
        if (p.isNotEmpty() && clip.length < 60) o += Opt("Paste ${a.fmt(p)}") { set(num + p) }
        if (num.isNotEmpty()) { o += Opt("Copy") { cb.setPrimaryClip(ClipData.newPlainText("number", num)) }; o += Opt("Add Pause") { set("$num,") }; o += Opt("Add Wait") { set("$num;") } }
        if (o.isEmpty()) a.toast("No number to paste") else a.sheet(null, o)
    }
}
