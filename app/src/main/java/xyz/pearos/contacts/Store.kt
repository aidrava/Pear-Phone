package xyz.pearos.contacts

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.*
import android.provider.ContactsContract.CommonDataKinds.*
import android.telephony.PhoneNumberUtils
import android.util.Base64
import java.text.Normalizer

class Person(val id: Long, val lookup: String, val name: String, val thumb: String?, var starred: Boolean) {
    var digits = ""
    val plain = Normalizer.normalize(name, Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }.lowercase()
    val section: String get() = plain.trim().take(1).uppercase().let { if (it.isNotEmpty() && it[0] in 'A'..'Z') it else "#" }
    val uri: Uri get() = Contacts.getLookupUri(id, lookup)
}

/** One data row. id 0 = not stored yet. */
class Item(var id: Long, var type: Int, var label: String?, var value: String) {
    val v0 = value; val t0 = type; val l0 = label
    val changed get() = value != v0 || type != t0 || label != l0
}

class Detail(val id: Long, val lookup: String, val profile: Boolean, var name: String, val starred: Boolean, val photo: String?) {
    var rawId = 0L; var nameId = 0L; var given = ""; var family = ""; var g0 = ""; var f0 = ""
    var orgId = 0L; var company = ""; var c0 = ""; var noteId = 0L; var note = ""; var n0 = ""
    val phones = ArrayList<Item>(); val emails = ArrayList<Item>(); val addrs = ArrayList<Item>(); val birthdays = ArrayList<Item>()
    val removed = ArrayList<Long>()
    val uri: Uri get() = if (profile) Profile.CONTENT_URI else Contacts.getLookupUri(id, lookup)
}

object Store {
    fun phoneLabel(c: Context, t: Int, l: String?) = Phone.getTypeLabel(c.resources, t, l).toString()
    fun emailLabel(c: Context, t: Int, l: String?) = Email.getTypeLabel(c.resources, t, l).toString()
    fun addrLabel(c: Context, t: Int, l: String?) = StructuredPostal.getTypeLabel(c.resources, t, l).toString()

    /** Blocking. Persons sorted by the provider's sort key, digits filled for search. */
    fun list(c: Context): List<Person> {
        val m = LinkedHashMap<Long, Person>()
        c.contentResolver.query(Contacts.CONTENT_URI, arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_THUMBNAIL_URI, Contacts.STARRED), null, null, Contacts.SORT_KEY_PRIMARY)?.use {
            while (it.moveToNext()) m[it.getLong(0)] = Person(it.getLong(0), it.getString(1) ?: "", it.getString(2)?.takeIf { s -> s.isNotBlank() } ?: "No Name", it.getString(3), it.getInt(4) == 1)
        }
        val b = HashMap<Long, StringBuilder>()
        c.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.NUMBER), null, null, null)?.use {
            while (it.moveToNext()) b.getOrPut(it.getLong(0)) { StringBuilder() }.append(PhoneNumberUtils.normalizeNumber(it.getString(1) ?: "")).append(' ')
        }
        for ((k, v) in b) m[k]?.digits = v.toString()
        return m.values.toList()
    }

    fun myCard(c: Context): Pair<Long, String>? = c.contentResolver.query(Profile.CONTENT_URI, arrayOf(Profile._ID, Profile.DISPLAY_NAME_PRIMARY), null, null, null)?.use {
        if (it.moveToFirst()) it.getLong(0) to (it.getString(1) ?: "") else null }

    fun detail(c: Context, id: Long, profile: Boolean = false): Detail? {
        val cr = c.contentResolver
        val base = if (profile) Profile.CONTENT_URI else ContentUris.withAppendedId(Contacts.CONTENT_URI, id)
        val d = cr.query(base, arrayOf(Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.STARRED, Contacts.PHOTO_URI), null, null, null)?.use {
            if (!it.moveToFirst()) null else Detail(id, it.getString(0) ?: "", profile, it.getString(1) ?: "", it.getInt(2) == 1, it.getString(3))
        } ?: return null
        val du = if (profile) Uri.withAppendedPath(Profile.CONTENT_URI, "data") else Data.CONTENT_URI
        cr.query(du, arrayOf(Data._ID, Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4), if (profile) null else "${Data.CONTACT_ID}=?", if (profile) null else arrayOf("$id"), null)?.use {
            while (it.moveToNext()) {
                val rid = it.getLong(1); if (d.rawId == 0L) d.rawId = rid
                val v = it.getString(3) ?: ""; val t = it.getInt(4); val l = it.getString(5)
                when (it.getString(2)) {
                    Phone.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) d.phones += Item(it.getLong(0), t, l, v)
                    Email.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) d.emails += Item(it.getLong(0), t, l, v)
                    StructuredPostal.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) d.addrs += Item(it.getLong(0), t, l, v)
                    Event.CONTENT_ITEM_TYPE -> if (t == Event.TYPE_BIRTHDAY && v.isNotBlank()) d.birthdays += Item(it.getLong(0), t, l, v)
                    Note.CONTENT_ITEM_TYPE -> if (d.noteId == 0L) { d.noteId = it.getLong(0); d.note = v; d.n0 = v }
                    Organization.CONTENT_ITEM_TYPE -> if (d.orgId == 0L) { d.orgId = it.getLong(0); d.company = v; d.c0 = v }
                    StructuredName.CONTENT_ITEM_TYPE -> if (d.nameId == 0L) {
                        d.nameId = it.getLong(0); d.given = it.getString(4) ?: ""; d.family = l ?: ""
                        if (d.given.isEmpty() && d.family.isEmpty() && v.isNotBlank()) { val i = v.trim().lastIndexOf(' '); if (i > 0) { d.given = v.trim().take(i); d.family = v.trim().drop(i + 1) } else d.given = v.trim() }
                        d.g0 = d.given; d.f0 = d.family }
                }
            }
        }
        if (d.rawId == 0L && !profile) cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), "${RawContacts.CONTACT_ID}=? AND ${RawContacts.DELETED}=0", arrayOf("$id"), null)?.use { if (it.moveToFirst()) d.rawId = it.getLong(0) }
        return d
    }

    /** Rows of one kind for PICK: data id to "label  value". */
    fun rows(c: Context, id: Long, mime: String): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        c.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.DATA1, Data.DATA2, Data.DATA3), "${Data.CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf("$id", mime), null)?.use {
            while (it.moveToNext()) { val v = it.getString(1) ?: continue
                val l = when (mime) { Phone.CONTENT_ITEM_TYPE -> phoneLabel(c, it.getInt(2), it.getString(3)); Email.CONTENT_ITEM_TYPE -> emailLabel(c, it.getInt(2), it.getString(3)); else -> addrLabel(c, it.getInt(2), it.getString(3)) }
                out += it.getLong(0) to "$l  $v" }
        }
        return out.distinctBy { it.second }
    }

    fun setStar(c: Context, id: Long, on: Boolean) { c.contentResolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, id), ContentValues().apply { put(Contacts.STARRED, if (on) 1 else 0) }, null, null) }
    fun delete(c: Context, d: Detail) { c.contentResolver.delete(d.uri, null, null) }

    private fun upd(ops: ArrayList<ContentProviderOperation>, id: Long, vararg kv: Pair<String, Any?>) {
        ops += ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, id)).apply { kv.forEach { withValue(it.first, it.second) } }.build()
    }
    private fun ins(ops: ArrayList<ContentProviderOperation>, d: Detail, mime: String, vararg kv: Pair<String, Any?>) {
        ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).apply {
            if (d.rawId == 0L) withValueBackReference(Data.RAW_CONTACT_ID, 0) else withValue(Data.RAW_CONTACT_ID, d.rawId)
            withValue(Data.MIMETYPE, mime); kv.forEach { withValue(it.first, it.second) } }.build()
    }
    private fun del(ops: ArrayList<ContentProviderOperation>, id: Long) { ops += ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, id)).build() }

    private fun list(ops: ArrayList<ContentProviderOperation>, d: Detail, l: List<Item>, mime: String, col: String, type: String, label: String) {
        for (x in l) {
            val blank = x.value.isBlank()
            if (x.id == 0L) { if (!blank) ins(ops, d, mime, col to x.value.trim(), type to x.type, label to x.label) }
            else if (blank) del(ops, x.id) else if (x.changed) upd(ops, x.id, col to x.value.trim(), type to x.type, label to x.label)
        }
    }

    /** Writes only what changed. Rows the editor does not show (nickname, IM, photo, other raw contacts) are never touched. Returns the contact id. */
    fun save(c: Context, d: Detail): Long {
        val ops = ArrayList<ContentProviderOperation>()
        if (d.rawId == 0L) ops += ContentProviderOperation.newInsert(if (d.profile) Profile.CONTENT_RAW_CONTACTS_URI else RawContacts.CONTENT_URI)
            .withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build()
        if (d.given != d.g0 || d.family != d.f0) {
            if (d.nameId != 0L) upd(ops, d.nameId, StructuredName.GIVEN_NAME to d.given.trim(), StructuredName.FAMILY_NAME to d.family.trim())
            else if (d.given.isNotBlank() || d.family.isNotBlank()) ins(ops, d, StructuredName.CONTENT_ITEM_TYPE, StructuredName.GIVEN_NAME to d.given.trim(), StructuredName.FAMILY_NAME to d.family.trim())
        }
        if (d.company != d.c0) {
            if (d.orgId != 0L) { if (d.company.isBlank()) del(ops, d.orgId) else upd(ops, d.orgId, Organization.COMPANY to d.company.trim()) }
            else if (d.company.isNotBlank()) ins(ops, d, Organization.CONTENT_ITEM_TYPE, Organization.COMPANY to d.company.trim())
        }
        if (d.note != d.n0) {
            if (d.noteId != 0L) { if (d.note.isBlank()) del(ops, d.noteId) else upd(ops, d.noteId, Note.NOTE to d.note) }
            else if (d.note.isNotBlank()) ins(ops, d, Note.CONTENT_ITEM_TYPE, Note.NOTE to d.note)
        }
        list(ops, d, d.phones, Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, Phone.TYPE, Phone.LABEL)
        list(ops, d, d.emails, Email.CONTENT_ITEM_TYPE, Email.ADDRESS, Email.TYPE, Email.LABEL)
        list(ops, d, d.addrs, StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.FORMATTED_ADDRESS, StructuredPostal.TYPE, StructuredPostal.LABEL)
        list(ops, d, d.birthdays, Event.CONTENT_ITEM_TYPE, Event.START_DATE, Event.TYPE, Event.LABEL)
        for (id in d.removed) del(ops, id)
        if (ops.isEmpty()) return d.id
        val r = c.contentResolver.applyBatch(AUTHORITY, ops)
        if (d.rawId == 0L && !d.profile) {
            val raw = ContentUris.parseId(r[0].uri!!)
            return c.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), "${RawContacts._ID}=?", arrayOf("$raw"), null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
        }
        return d.id
    }

    // ---- vCard import (own small parser: vCard 2.1/3.0/4.0 basics) ----
    class Card { var given = ""; var family = ""; var fn = ""; var org = ""; var note = ""; var bday = ""; var photo: ByteArray? = null
        val tel = ArrayList<Pair<Int, String>>(); val mail = ArrayList<Pair<Int, String>>(); val adr = ArrayList<Pair<Int, String>>() }

    private fun unesc(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
    private fun qp(s: String, cs: String): String {
        val o = java.io.ByteArrayOutputStream(); var i = 0
        while (i < s.length) { val ch = s[i]; if (ch == '=' && i + 2 < s.length) { val h = s.substring(i + 1, i + 3).toIntOrNull(16); if (h != null) { o.write(h); i += 3; continue } }; o.write(ch.toString().toByteArray()); i++ }
        return try { String(o.toByteArray(), charset(cs)) } catch (_: Exception) { String(o.toByteArray()) }
    }

    fun parse(text: String): List<Card> {
        val lines = ArrayList<String>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) lines[lines.lastIndex] = lines.last() + raw.drop(1)
            else if (lines.isNotEmpty() && lines.last().endsWith("=") && lines.last().contains("QUOTED-PRINTABLE", true)) lines[lines.lastIndex] = lines.last().dropLast(1) + raw
            else lines += raw
        }
        val out = ArrayList<Card>(); var cur: Card? = null
        for (ln in lines) {
            val u = ln.trim()
            if (u.equals("BEGIN:VCARD", true)) { cur = Card(); continue }
            if (u.equals("END:VCARD", true)) { cur?.let { out += it }; cur = null; continue }
            val c = cur ?: continue; val i = ln.indexOf(':'); if (i < 0) continue
            val head = ln.substring(0, i).split(';'); val name = head[0].substringAfterLast('.').uppercase(); val params = head.drop(1).map { it.uppercase() }
            var v = ln.substring(i + 1)
            if (params.any { it.contains("QUOTED-PRINTABLE") }) v = qp(v, params.firstOrNull { it.startsWith("CHARSET=") }?.substringAfter('=') ?: "UTF-8")
            val parts = v.split(Regex("(?<!\\\\);")).map { unesc(it) }
            val types = params.flatMap { it.removePrefix("TYPE=").split(',') }
            when (name) {
                "N" -> { c.family = parts.getOrElse(0) { "" }; c.given = parts.getOrElse(1) { "" } }
                "FN" -> c.fn = unesc(v)
                "ORG" -> c.org = parts.getOrElse(0) { "" }
                "NOTE" -> c.note = unesc(v)
                "BDAY" -> c.bday = v.trim().let { b -> if (Regex("\\d{8}").matches(b)) "${b.take(4)}-${b.substring(4, 6)}-${b.substring(6, 8)}" else b.take(10) }
                "TEL" -> c.tel += (if ("CELL" in types) Phone.TYPE_MOBILE else if ("HOME" in types) Phone.TYPE_HOME else if ("WORK" in types) Phone.TYPE_WORK else Phone.TYPE_OTHER) to v.trim()
                "EMAIL" -> c.mail += (if ("HOME" in types) Email.TYPE_HOME else if ("WORK" in types) Email.TYPE_WORK else Email.TYPE_OTHER) to v.trim()
                "ADR" -> c.adr += (if ("WORK" in types) StructuredPostal.TYPE_WORK else if ("HOME" in types) StructuredPostal.TYPE_HOME else StructuredPostal.TYPE_OTHER) to
                    listOf(2, 3, 4, 5, 6).map { parts.getOrElse(it) { "" } }.filter { it.isNotBlank() }.joinToString(", ")
                "PHOTO" -> if (params.any { it.contains("ENCODING=B") || it == "BASE64" || it == "B" }) c.photo = try { Base64.decode(v.trim(), Base64.DEFAULT) } catch (_: Exception) { null }
            }
        }
        return out
    }

    /** Adds the cards to the phone (no account). Returns how many were stored. */
    fun import(c: Context, cards: List<Card>): Int {
        var n = 0
        for (k in cards) {
            val given = k.given.ifBlank { if (k.family.isBlank()) k.fn else "" }
            if (given.isBlank() && k.family.isBlank() && k.tel.isEmpty() && k.mail.isEmpty() && k.org.isBlank()) continue
            val ops = ArrayList<ContentProviderOperation>()
            ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build()
            fun row(mime: String, vararg kv: Pair<String, Any?>) { ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0).withValue(Data.MIMETYPE, mime).apply { kv.forEach { withValue(it.first, it.second) } }.build() }
            if (given.isNotBlank() || k.family.isNotBlank()) row(StructuredName.CONTENT_ITEM_TYPE, StructuredName.GIVEN_NAME to given, StructuredName.FAMILY_NAME to k.family)
            if (k.org.isNotBlank()) row(Organization.CONTENT_ITEM_TYPE, Organization.COMPANY to k.org)
            for ((t, v) in k.tel) row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to v, Phone.TYPE to t)
            for ((t, v) in k.mail) row(Email.CONTENT_ITEM_TYPE, Email.ADDRESS to v, Email.TYPE to t)
            for ((t, v) in k.adr) if (v.isNotBlank()) row(StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.FORMATTED_ADDRESS to v, StructuredPostal.TYPE to t)
            if (k.bday.isNotBlank()) row(Event.CONTENT_ITEM_TYPE, Event.START_DATE to k.bday, Event.TYPE to Event.TYPE_BIRTHDAY)
            if (k.note.isNotBlank()) row(Note.CONTENT_ITEM_TYPE, Note.NOTE to k.note)
            k.photo?.let { row(Photo.CONTENT_ITEM_TYPE, Photo.PHOTO to it) }
            try { c.contentResolver.applyBatch(AUTHORITY, ops); n++ } catch (e: Exception) { android.util.Log.e("PearContacts", "import", e) }
        }
        return n
    }
}
