package xyz.pearos.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.*
import android.provider.ContactsContract.Contacts
import java.util.concurrent.Executors

/** What a PICK / GET_CONTENT caller wants back: the contact (mime null) or one data row. */
class Pick(val mime: String?)

open class MainActivity : Base() {
    val io = Executors.newSingleThreadExecutor()
    var external = false
    private var asked = 0
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()

    fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun ask() {
        if (asked++ > 0) { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))); return }
        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.CALL_PHONE), 1)
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { (stack.firstOrNull() as? ListScreen)?.reload() }

    override fun home(): Screen {
        val i = intent
        val pick = when (i.action) {
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> when (i.type) {
                Phone.CONTENT_TYPE -> Pick(Phone.CONTENT_ITEM_TYPE); Email.CONTENT_TYPE -> Pick(Email.CONTENT_ITEM_TYPE)
                StructuredPostal.CONTENT_TYPE -> Pick(StructuredPostal.CONTENT_ITEM_TYPE); else -> Pick(null) }
            else -> null }
        if (pick != null) external = true
        val merge = if (i.action == Intent.ACTION_INSERT_OR_EDIT) { external = true; i.extras ?: Bundle() } else null
        return ListScreen(this, pick, merge)
    }

    override fun onCreate(s: Bundle?) {
        if (!has(Manifest.permission.READ_CONTACTS) || !has(Manifest.permission.WRITE_CONTACTS)) ask()
        super.onCreate(s); if (s == null) route(intent)
    }

    fun contactId(u: Uri): Long? {
        if (u.authority != ContactsContract.AUTHORITY) return null
        val seg = u.pathSegments
        return try {
            when {
                "lookup" in seg -> Contacts.lookupContact(contentResolver, u)?.let { ContentUris.parseId(it) }
                seg.firstOrNull() == "contacts" -> ContentUris.parseId(u)
                seg.firstOrNull() == "raw_contacts" -> contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts.CONTACT_ID), "_id=?", arrayOf("${ContentUris.parseId(u)}"), null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
                else -> contentResolver.query(u, arrayOf(ContactsContract.Data.CONTACT_ID), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
            }
        } catch (_: Exception) { null }
    }

    private fun route(i: Intent) {
        val u = i.data
        when (i.action) {
            Intent.ACTION_VIEW -> if (u != null) {
                if (i.type?.contains("vcard", true) == true || u.scheme == "file" || u.scheme == "content" && u.authority != ContactsContract.AUTHORITY) { import(u); return }
                val id = contactId(u); if (id != null) { external = true; push(DetailScreen(this, id, u.pathSegments.firstOrNull() == "profile"), false) }
            }
            Intent.ACTION_EDIT -> if (u != null) contactId(u)?.let { id -> external = true; io.execute { val d = Store.detail(this, id); runOnUiThread { if (d != null) push(EditScreen(this, d), false) } } }
            Intent.ACTION_INSERT -> { external = true; push(EditScreen(this, prefill(Detail(0, "", false, "", false, null), i.extras)), false) }
        }
    }

    fun prefill(d: Detail, x: Bundle?): Detail {
        if (x == null) return d
        x.getString(ContactsContract.Intents.Insert.NAME)?.trim()?.takeIf { it.isNotEmpty() && d.nameId == 0L }?.let { n -> val k = n.lastIndexOf(' '); if (k > 0) { d.given = n.take(k); d.family = n.drop(k + 1) } else d.given = n }
        x.getString(ContactsContract.Intents.Insert.COMPANY)?.takeIf { it.isNotBlank() && d.company.isBlank() }?.let { d.company = it }
        x.getString(ContactsContract.Intents.Insert.NOTES)?.takeIf { it.isNotBlank() && d.note.isBlank() }?.let { d.note = it }
        x.getString(ContactsContract.Intents.Insert.PHONE)?.takeIf { n -> n.isNotBlank() && d.phones.none { it.value == n } }?.let { d.phones += Item(0, x.getInt(ContactsContract.Intents.Insert.PHONE_TYPE, Phone.TYPE_MOBILE), null, it) }
        x.getString(ContactsContract.Intents.Insert.EMAIL)?.takeIf { n -> n.isNotBlank() && d.emails.none { it.value == n } }?.let { d.emails += Item(0, x.getInt(ContactsContract.Intents.Insert.EMAIL_TYPE, Email.TYPE_HOME), null, it) }
        x.getString(ContactsContract.Intents.Insert.POSTAL)?.takeIf { it.isNotBlank() }?.let { d.addrs += Item(0, StructuredPostal.TYPE_HOME, null, it) }
        return d
    }

    fun import(u: Uri) = io.execute {
        val n = try { Store.import(this, Store.parse(contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) })) } catch (e: Exception) { -1 }
        runOnUiThread {
            if (n < 0) err("The file could not be read.") else alert(if (n == 0) "No Contacts Found" else "Imported $n Contact${if (n == 1) "" else "s"}", cancel = false) { if (external && stack.size == 1) finish() }
            (stack.firstOrNull() as? ListScreen)?.reload() }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) { if (req == 7 && res == RESULT_OK) data?.data?.let { import(it) } }

    fun finishWith(u: Uri) { setResult(RESULT_OK, Intent().setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); finish() }
    fun open(i: Intent) { try { startActivity(i) } catch (_: Exception) { err("No app can handle this.") } }
}

/** Entry point for other apps: VIEW, EDIT, INSERT, INSERT_OR_EDIT, PICK. Stays in the caller's task. */
class ApiActivity : MainActivity()
