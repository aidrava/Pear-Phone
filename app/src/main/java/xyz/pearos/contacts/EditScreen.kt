package xyz.pearos.contacts

import android.provider.ContactsContract.CommonDataKinds.*
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import java.util.Calendar

class EditScreen(a: MainActivity, private val d: Detail) : Screen(a) {
    private val act = a; private val th get() = a.th
    private lateinit var page: Page; private var bdayOpen = false; private var saving = false

    private fun dirty() = d.given != d.g0 || d.family != d.f0 || d.company != d.c0 || d.note != d.n0 || d.removed.isNotEmpty() ||
        (d.phones + d.emails + d.addrs + d.birthdays).any { it.changed || it.id == 0L && it.value.isNotBlank() }

    override fun build(): View {
        page = Page(a, if (d.id == 0L && !d.profile) "New Contact" else "Edit", this, large = false)
        page.left("Cancel") { cancel() }
        page.right("Done") { save() }
        draw(); return page
    }
    override fun back(): Boolean { cancel(); return true }

    private fun cancel() { if (!dirty()) close() else a.alert("Discard Changes?", "Your changes have not been saved.", "Discard", red = true) { close() } }
    private fun close() { if (act.external && act.stack.size <= 2) act.finish() else a.pop(this) }

    private fun save() {
        if (saving) return
        if (d.given.isBlank() && d.family.isBlank() && d.company.isBlank() && d.phones.none { it.value.isNotBlank() } && d.emails.none { it.value.isNotBlank() }) { a.alert("Nothing to Save", "Enter a name, a number or an email address.", cancel = false); return }
        saving = true; a.hideKeyboard()
        act.io.execute {
            val id = a.safe { Store.save(a, d) }
            a.runOnUiThread { saving = false
                if (id != null) {
                    if (act.external && act.stack.size <= 2) { if (id > 0) act.finishWith(android.provider.ContactsContract.Contacts.getLookupUri(a.contentResolver, android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, id)) ?: android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, id)) else act.finish() }
                    else a.pop(this) } }
        }
    }

    private fun input(hint: String, v: String, type: Int, multi: Boolean = false, fn: (String) -> Unit): EditText = a.field(hint, v, multi, fn).apply { if (type != 0) inputType = type or if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0 }

    private fun draw() = page.render {
        val b = page.body
        b.addView(a.card(listOf(input("First name", d.given, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS) { d.given = it }, input("Last name", d.family, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS) { d.family = it },
            input("Company", d.company, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS) { d.company = it })))
        group(d.phones, "add phone", "Phone", InputType.TYPE_CLASS_PHONE, Phone.TYPE_MOBILE, listOf(Phone.TYPE_MOBILE, Phone.TYPE_HOME, Phone.TYPE_WORK, Phone.TYPE_MAIN, Phone.TYPE_OTHER)) { t, l -> Store.phoneLabel(a, t, l) }
        group(d.emails, "add email", "Email", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, Email.TYPE_HOME, listOf(Email.TYPE_HOME, Email.TYPE_WORK, Email.TYPE_OTHER)) { t, l -> Store.emailLabel(a, t, l) }
        group(d.addrs, "add address", "Address", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, StructuredPostal.TYPE_HOME, listOf(StructuredPostal.TYPE_HOME, StructuredPostal.TYPE_WORK, StructuredPostal.TYPE_OTHER), true) { t, l -> Store.addrLabel(a, t, l) }
        birthday()
        b.addView(a.card(listOf(input("Notes", d.note, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, true) { d.note = it })))
        if (d.id != 0L && !d.profile) b.addView(a.card(listOf(a.row("Delete Contact", color = RED) {
            a.alert("Delete Contact", "${d.name.ifBlank { "This contact" }} will be removed from this phone and from synced accounts.", "Delete", red = true) {
                act.io.execute { val ok = a.safe { Store.delete(a, d) }; a.runOnUiThread { if (ok != null) { if (act.external) act.finish() else { a.popToRoot() } } } } } })))
    }

    private fun group(l: MutableList<Item>, add: String, hint: String, type: Int, def: Int, types: List<Int>, multi: Boolean = false, label: (Int, String?) -> String) {
        val rows = ArrayList<View>()
        for (x in l) rows += a.line().apply {
            setBackgroundColor(th.card); setPadding(a.dp(8), 0, 0, 0)
            addView(a.icon(R.drawable.i_close, RED).apply { setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); tap { if (x.id != 0L) d.removed += x.id; l.remove(x); draw() } }, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
            addView(a.text(label(x.type, x.label), 15f, th.accent, lines = 1).apply { maxWidth = a.dp(90); minWidth = a.dp(60); tap {
                a.sheet("Label", types.map { t -> Base.Act(label(t, null), on = t == x.type && x.label == null) { x.type = t; x.label = null; draw() } }) } })
            addView(input(hint, x.value, type, multi) { x.value = it }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = a.dp(8) })
        }
        rows += a.row(add, color = th.accent, lead = a.icon(R.drawable.i_add).apply { layoutParams = LinearLayout.LayoutParams(a.dp(24), a.dp(24)) }) { l += Item(0, def, null, ""); draw() }
        page.body.addView(a.card(rows))
    }

    private fun birthday() {
        val x = d.birthdays.firstOrNull()
        if (x == null) { page.body.addView(a.card(listOf(a.row("add birthday", color = th.accent, lead = a.icon(R.drawable.i_add).apply { layoutParams = LinearLayout.LayoutParams(a.dp(24), a.dp(24)) }) { d.birthdays += Item(0, Event.TYPE_BIRTHDAY, null, "--01-01"); bdayOpen = true; draw() }))); return }
        val m = Regex("""^(?:(\d{4})|-)-(\d{2})-(\d{2})""").find(x.value)
        var y = m?.groupValues?.get(1)?.toIntOrNull() ?: 0; var mo = m?.groupValues?.get(2)?.toIntOrNull() ?: 1; var dd = m?.groupValues?.get(3)?.toIntOrNull() ?: 1
        fun put() { x.value = (if (y == 0) "--" else "%04d-".format(y)) + "%02d-%02d".format(mo, dd) }
        val rows = ArrayList<View>()
        rows += a.line().apply { setBackgroundColor(th.card); setPadding(a.dp(8), 0, a.dp(16), 0); minimumHeight = a.dp(48)
            addView(a.icon(R.drawable.i_close, RED).apply { setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); tap { if (x.id != 0L) d.removed += x.id; d.birthdays.remove(x); bdayOpen = false; draw() } }, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
            addView(a.text("birthday", 15f, th.accent), LinearLayout.LayoutParams(a.dp(90), -2).apply { leftMargin = a.dp(0) })
            addView(a.text(birthdayText(x.value), 17f, th.label).apply { gravity = Gravity.END; tap { bdayOpen = !bdayOpen; draw() } }, LinearLayout.LayoutParams(0, -2, 1f)) }
        if (bdayOpen) {
            val now = Calendar.getInstance().get(Calendar.YEAR)
            val months = java.text.DateFormatSymbols(java.util.Locale.getDefault()).months.take(12)
            rows += LinearLayout(a).apply { gravity = Gravity.CENTER; setBackgroundColor(th.card)
                addView(a.wheel(0, 11, mo - 1, months) { mo = it + 1; put() }, LinearLayout.LayoutParams(a.dp(130), a.dp(170)))
                addView(a.wheel(1, 31, dd) { dd = it; put() }, LinearLayout.LayoutParams(a.dp(70), a.dp(170)))
                addView(a.wheel(0, now - 1899, if (y == 0) 0 else y - 1899, listOf("—") + (1900..now).map { "$it" }) { y = if (it == 0) 0 else it + 1899; put() }, LinearLayout.LayoutParams(a.dp(90), a.dp(170))) }
        }
        page.body.addView(a.card(rows))
    }
}
