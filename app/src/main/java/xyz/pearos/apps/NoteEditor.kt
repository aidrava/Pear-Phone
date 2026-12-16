package xyz.pearos.apps

import android.graphics.*
import android.text.*
import android.text.style.*
import android.util.TypedValue
import android.view.MotionEvent
import android.widget.EditText

/**
 * EditText whose text is the truth: list items are line prefixes drawn as glyphs, the first line is the title.
 * Bold/italic/underline/strike are kept as one mask per character, so keyboards that replace whole words cannot lose them.
 */
class NoteEditor(private val a: Base) : EditText(a) {
    companion object { const val B = 1; const val I = 2; const val U = 4; const val S = 8; val PRE = listOf("☐ ", "☑ ", "• ") }
    private class Run(val mask: Int) : MetricAffectingSpan() {
        override fun updateMeasureState(p: TextPaint) { if (mask and B != 0) p.isFakeBoldText = true; if (mask and I != 0) p.textSkewX = -0.22f }
        override fun updateDrawState(p: TextPaint) { updateMeasureState(p); if (mask and U != 0) p.isUnderlineText = true; if (mask and S != 0) p.isStrikeThruText = true }
    }
    private class Title : RelativeSizeSpan(1.6f) { override fun updateDrawState(p: TextPaint) { super.updateDrawState(p); p.isFakeBoldText = true } override fun updateMeasureState(p: TextPaint) { super.updateMeasureState(p); p.isFakeBoldText = true } }
    private class Dim(c: Int) : ForegroundColorSpan(c)
    private inner class Glyph(val ch: Char) : ReplacementSpan() {
        private val d = a.dp(1f); private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun getSize(x: Paint, t: CharSequence?, s: Int, e: Int, f: Paint.FontMetricsInt?) = (26 * d).toInt()
        override fun draw(c: Canvas, t: CharSequence?, s: Int, e: Int, x: Float, top: Int, y: Int, bottom: Int, tp: Paint) {
            val cx = x + 11 * d; val cy = y - 6 * d
            if (ch == '•') { p.style = Paint.Style.FILL; p.color = currentTextColor; c.drawCircle(cx, cy, 3 * d, p); return }
            if (ch == '☐') { p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = a.th.sec; c.drawCircle(cx, cy, 9.5f * d, p); return }
            p.style = Paint.Style.FILL; p.color = a.th.accent; c.drawCircle(cx, cy, 10.3f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.strokeCap = Paint.Cap.ROUND; p.color = if (a.th.night) Color.BLACK else Color.WHITE
            c.drawLine(cx - 4.5f * d, cy, cx - 1.2f * d, cy + 3.5f * d, p); c.drawLine(cx - 1.2f * d, cy + 3.5f * d, cx + 4.8f * d, cy - 3.8f * d, p)
        }
    }

    var onEdit: () -> Unit = {}; var onStyle: (Int) -> Unit = {}
    private var busy = false; private var pending: Int? = null
    private var oldText = ""; private var oldMask = IntArray(0); private var at = 0; private var ins = 0; private var before = 0

    init {
        background = null; setTextColor(a.th.label); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setLineSpacing(a.dp(4f), 1f); gravity = android.view.Gravity.TOP
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, st: Int, c: Int, n: Int) { if (busy) return; at = st; before = c; oldText = s.substring(st, st + c); oldMask = masks(st, st + c) }
            override fun onTextChanged(s: CharSequence, st: Int, b: Int, c: Int) { if (!busy) ins = c }
            override fun afterTextChanged(e: Editable) { if (!busy) { busy = true; try { changed(e) } finally { busy = false }; onEdit() } }
        })
    }

    fun load(body: String, styles: String) {
        busy = true; setText(body); val e = text
        for (r in styles.split(';')) { val x = r.split(',').mapNotNull { it.toIntOrNull() }; if (x.size == 3 && x[0] >= 0 && x[0] < x[1] && x[1] <= e.length) e.setSpan(Run(x[2]), x[0], x[1], 33) }
        paint(0, e.length); busy = false
    }
    fun styles(): String { val m = masks(0, text.length); val o = StringBuilder(); var i = 0
        while (i < m.size) { var j = i; while (j < m.size && m[j] == m[i]) j++; if (m[i] != 0) o.append(i).append(',').append(j).append(',').append(m[i]).append(';'); i = j }; return o.toString() }

    private fun masks(s: Int, e: Int): IntArray { val m = IntArray(e - s); if (e > s) for (r in text.getSpans(s, e, Run::class.java)) for (i in maxOf(s, text.getSpanStart(r)) until minOf(e, text.getSpanEnd(r))) m[i - s] = r.mask; return m }
    private fun write(s: Int, m: IntArray) { val t = text; val e = s + m.size; if (m.isEmpty()) return
        for (r in t.getSpans(s, e, Run::class.java)) { val x = t.getSpanStart(r); val y = t.getSpanEnd(r); t.removeSpan(r); if (x < s) t.setSpan(Run(r.mask), x, s, 33); if (y > e) t.setSpan(Run(r.mask), e, y, 33) }
        var i = 0; while (i < m.size) { var j = i; while (j < m.size && m[j] == m[i]) j++; if (m[i] != 0) t.setSpan(Run(m[i]), s + i, s + j, 33); i = j } }

    private fun lineStart(p: Int) = text.lastIndexOf('\n', p - 1) + 1
    private fun lineEnd(p: Int) = text.indexOf('\n', p).let { if (it < 0) text.length else it }
    private fun prefix(s: Int) = PRE.find { text.startsWith(it, s) }

    private fun changed(e: Editable) {
        val now = e.substring(at, at + ins); var pre = 0; while (pre < minOf(now.length, oldText.length) && now[pre] == oldText[pre]) pre++
        var suf = 0; while (suf < minOf(now.length, oldText.length) - pre && now[now.length - 1 - suf] == oldText[oldText.length - 1 - suf]) suf++
        val fresh = pending ?: if (pre > 0) oldMask[pre - 1] else if (at > 0 && e[at - 1] != '\n') masks(at - 1, at)[0] else 0
        val ls = lineStart(at); val le = lineEnd(at + ins); val m = masks(ls, le)
        for (i in 0 until ins) { val k = at - ls + i; if (k < m.size) m[k] = if (i < pre) oldMask[i] else if (i >= ins - suf) oldMask[oldMask.size - (ins - i)] else fresh }
        write(ls, m); if (now.length - pre - suf > 0) pending = null

        // Return continues a list; Return on an empty item ends it.
        if (now.length - pre - suf == 1 && now[pre] == '\n') { val nl = at + pre; val s = lineStart(nl); val p = prefix(s)
            if (p != null) { if (nl == s + p.length) e.delete(s, nl + 1) else if (prefix(nl + 1) == null) e.insert(nl + 1, if (p == "• ") p else "☐ ") } }
        // Backspace just after a glyph removes the whole prefix.
        else if (ins == 0 && before == 1 && oldText == " " && at > 0 && at - 1 == lineStart(at) && e[at - 1] in "☐☑•") e.delete(at - 1, at)
        paint(lineStart(minOf(at, e.length)), lineEnd(minOf(at + ins + 2, e.length)))
    }

    /** Re-derives title, glyphs and dimming for the lines in s..e. */
    private fun paint(s0: Int, e0: Int) { val t = text; val s = lineStart(s0); val e = lineEnd(e0)
        for (x in t.getSpans(s, e, Any::class.java)) if (x is Title || x is Glyph || x is Dim) t.removeSpan(x)
        var i = s
        while (i <= e) { val n = lineEnd(i); val p = prefix(i)
            if (p != null) { t.setSpan(Glyph(p[0]), i, i + 1, 33); if (p[0] == '☑' && n > i + 2) t.setSpan(Dim(a.th.sec), i + 2, n, 33) } else if (i == 0 && n > 0) t.setSpan(Title(), 0, n, 33)
            i = n + 1 } }

    fun current(): Int = if (selectionStart != selectionEnd) masks(selectionStart, selectionEnd).fold(15) { x, y -> x and y } else pending ?: if (selectionStart > 0 && text[selectionStart - 1] != '\n') masks(selectionStart - 1, selectionStart)[0] else 0
    fun toggle(bit: Int) {
        val on = current() and bit == 0
        if (selectionStart == selectionEnd) { pending = current() xor bit; onStyle(current()); return }
        val s = selectionStart; val m = masks(s, selectionEnd); for (i in m.indices) m[i] = if (on) m[i] or bit else m[i] and bit.inv(); write(s, m); onStyle(current()); onEdit()
    }
    /** Turns the selected lines into list items, or back to text. */
    fun list(p: String) { busy = true; try { var i = lineStart(selectionStart); val same = prefix(i).let { it == p || (p[0] == '☐' && it == "☑ ") }; var end = lineEnd(selectionEnd)
            while (i <= end) { prefix(i)?.let { text.delete(i, i + 2); end -= 2 }; if (!same) { text.insert(i, p); end += 2 }; i = lineEnd(i) + 1 }
            paint(0, text.length) } finally { busy = false }; onEdit() }

    override fun onSelectionChanged(s: Int, e: Int) { super.onSelectionChanged(s, e); if (!isLaidOut || busy) return
        // keyboards set the same position again before every key; only a real move drops the chosen style
        if (s == selS && e == selE) return; selS = s; selE = e; pending = null; onStyle(current()) }
    private var selS = -1; private var selE = -1
    override fun onTextContextMenuItem(id: Int) = super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)

    private var hit = -1
    private fun box(e: MotionEvent): Int { val l = layout ?: return -1; val y = (e.y - totalPaddingTop + scrollY).toInt(); if (y < 0 || y > l.height || e.x > totalPaddingLeft + a.dp(30)) return -1; val s = l.getLineStart(l.getLineForVertical(y)); return if (s == lineStart(s) && s < text.length && text[s] in "☐☑" && prefix(s) != null) s else -1 }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) hit = box(e)
        if (hit < 0) return super.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP) { if (box(e) == hit) { busy = true; val s = selectionStart; text.replace(hit, hit + 1, if (text[hit] == '☐') "☑" else "☐"); if (s >= 0) setSelection(s); paint(hit, hit); busy = false; performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); onEdit() }; hit = -1 }
        return true
    }
}
