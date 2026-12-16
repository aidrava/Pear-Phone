package xyz.pearos.apps

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/** Calculator state machine (no Android code; tested by CalcTest). Decimal arithmetic with operator precedence. */
class Calc {
    private val mc = MathContext(34, RoundingMode.HALF_UP)
    private class Frame { val nums = ArrayList<BigDecimal>(); val ops = ArrayList<String>() }
    private var frames = arrayListOf(Frame())
    private var entry: String? = "0"
    private var value = BigDecimal.ZERO
    private var opPending = false
    private var lastOp: String? = null; private var lastArg = BigDecimal.ZERO
    private var done: String? = null
    private var closed = false // value came from ")" or "="
    var mem: BigDecimal = BigDecimal.ZERO; private set
    var rad = false
    var error = false; private set

    val canClearEntry get() = !error && entry != null && entry != "0" 
    val active: String? get() = if (opPending) frames.last().ops.lastOrNull() else null

    private inline fun guard(fn: () -> Unit) { if (error) reset(); try { fn() } catch (e: ArithmeticException) { reset(); error = true } catch (e: NumberFormatException) { reset(); error = true } }
    private fun reset() { frames = arrayListOf(Frame()); entry = "0"; value = BigDecimal.ZERO; opPending = false; lastOp = null; done = null; error = false; closed = false }
    private fun start() { if (done != null) { done = null; frames = arrayListOf(Frame()) }; closed = false; opPending = false }

    fun clear() { if (canClearEntry) { val op = frames.any { it.ops.isNotEmpty() }; entry = "0"; value = BigDecimal.ZERO; if (!op) done = null } else reset() }

    fun digit(d: String) = guard {
        val e = entry
        if (e == null) { start(); entry = d } else { start(); entry = when { e == "0" -> d; e == "-0" -> "-$d"; e.count(Char::isDigit) >= 16 -> e; else -> e + d } }
        value = BigDecimal(entry)
    }
    fun dot() = guard { val e = entry; start(); entry = if (e == null) "0." else if ('.' in e) e else "$e."; value = BigDecimal(entry) }
    fun back() { val e = entry ?: return; if (error) { reset(); return }; val s = e.dropLast(1); entry = if (s.isEmpty() || s == "-") "0" else s; value = BigDecimal(entry) }
    fun neg() = guard {
        if (opPending) { start(); entry = "-0"; value = BigDecimal.ZERO; return }
        entry?.let { e -> entry = if (e.startsWith("-")) e.drop(1) else "-$e"; value = BigDecimal(entry) } ?: set(value.negate())
    }
    /** Puts a computed number in the current operand. */
    private fun set(v: BigDecimal) { val c = check(v); start(); value = c; entry = null }
    fun use(v: BigDecimal) = guard { set(v) }

    private fun check(v: BigDecimal): BigDecimal { val r = v.round(mc); if (r.signum() != 0 && kotlin.math.abs(r.precision().toLong() - r.scale()) > 5000) throw ArithmeticException(); return r }
    private fun prec(o: String) = when (o) { "+", "−" -> 1; "×", "÷" -> 2; else -> 3 }
    private fun apply(x: BigDecimal, o: String, y: BigDecimal): BigDecimal = check(when (o) {
        "+" -> x.add(y, mc); "−" -> x.subtract(y, mc); "×" -> x.multiply(y, mc); "÷" -> x.divide(y, mc)
        "^" -> pow(x, y); "√" -> root(x, y); "E" -> x.multiply(pow(BigDecimal.TEN, y), mc); else -> throw ArithmeticException() })
    private fun reduce(f: Frame, min: Int) { while (f.ops.isNotEmpty() && prec(f.ops.last()) >= min) { val y = f.nums.removeAt(f.nums.lastIndex); val x = f.nums.removeAt(f.nums.lastIndex); f.nums += apply(x, f.ops.removeAt(f.ops.lastIndex), y) } }

    fun op(o: String) = guard {
        if (done != null) { done = null; frames = arrayListOf(Frame()) }
        val f = frames.last()
        if (opPending) f.ops.removeAt(f.ops.lastIndex) else f.nums += value
        reduce(f, if (prec(o) == 3) 4 else prec(o)) // powers are right-associative
        f.ops += o; value = f.nums.last(); entry = null; opPending = true; closed = false
    }
    fun open() = guard { if (done != null) reset(); frames += Frame(); entry = "0"; value = BigDecimal.ZERO; opPending = false }
    fun close() = guard { if (frames.size > 1) { val f = frames.removeAt(frames.lastIndex); if (opPending) f.ops.removeAt(f.ops.lastIndex) else f.nums += value; reduce(f, 0); value = f.nums.last(); entry = null; opPending = false; closed = true } }
    fun percent() = guard {
        val f = frames.last(); val o = f.ops.lastOrNull()
        // 200 + 10 % means 10 % of 200
        val v = if (done == null && (o == "+" || o == "−")) f.nums.last().multiply(value, mc).divide(BigDecimal(100), mc) else value.divide(BigDecimal(100), mc)
        val d = done; set(v); if (d != null) done = null
    }
    /** Returns (expression, result) for the history, or null if there was nothing to compute. */
    fun equals(): Pair<String, BigDecimal>? {
        var out: Pair<String, BigDecimal>? = null
        guard {
            if (done == null) while (frames.size > 1) close()
            val f = frames.last()
            if (done == null && f.ops.isNotEmpty()) {
                val ex = expr() + if (opPending) " " + show(value) else ""
                lastOp = f.ops.last(); lastArg = value; f.nums += value; reduce(f, 0); value = f.nums.last(); done = ex
            } else lastOp?.let { o -> val ex = "${show(value)} ${sym(o)} ${show(lastArg)}"; value = apply(value, o, lastArg); done = ex } ?: return@guard
            frames = arrayListOf(Frame()); entry = null; opPending = false; out = done!! to value
        }
        return out
    }

    fun expr(): String {
        done?.let { return it }
        if (frames.size == 1 && frames[0].ops.isEmpty()) return ""
        val s = StringBuilder()
        frames.forEachIndexed { i, f -> if (i > 0) s.append("("); f.ops.forEachIndexed { k, o -> s.append(show(f.nums[k])).append(' ').append(sym(o)).append(' ') } }
        return if (opPending) s.toString().trim() else s.toString() + display(12)
    }
    private fun sym(o: String) = when (o) { "E" -> "EE"; "√" -> "ʸ√"; else -> o }
    private fun show(v: BigDecimal) = fmt(v, 12)

    fun display(max: Int): String {
        if (error) return "Error"
        val e = entry ?: return fmt(value, max)
        val neg = e.startsWith("-"); val b = e.removePrefix("-"); val i = b.substringBefore('.')
        return (if (neg) "-" else "") + group(i) + if ('.' in b) "." + b.substringAfter('.') else ""
    }

    fun memAdd(sub: Boolean) = guard { mem = check(if (sub) mem.subtract(value, mc) else mem.add(value, mc)); entry = null }
    fun memClear() { mem = BigDecimal.ZERO }
    fun memRecall() = guard { set(mem) }

    fun fn(name: String) = guard {
        val x = value; val d = x.toDouble()
        set(when (name) {
            "x²" -> x.multiply(x, mc); "x³" -> x.pow(3, mc); "1/x" -> BigDecimal.ONE.divide(x, mc)
            "²√x" -> root(x, BigDecimal(2)); "³√x" -> root(x, BigDecimal(3))
            "eˣ" -> dbl(Math.exp(d)); "10ˣ" -> pow(BigDecimal.TEN, x); "2ˣ" -> pow(BigDecimal(2), x)
            "ln" -> dbl(Math.log(d)); "log₁₀" -> dbl(Math.log10(d)); "log₂" -> dbl(Math.log(d) / Math.log(2.0))
            "x!" -> fact(x); "π" -> PI; "e" -> E; "Rand" -> BigDecimal(Math.random()).round(MathContext(15))
            "sin" -> trig(Math.sin(ang(x))); "cos" -> trig(Math.cos(ang(x)))
            "tan" -> { val c = trig(Math.cos(ang(x))); if (c.signum() == 0) throw ArithmeticException(); trig(Math.tan(ang(x))) }
            "sin⁻¹" -> unang(Math.asin(d)); "cos⁻¹" -> unang(Math.acos(d)); "tan⁻¹" -> unang(Math.atan(d))
            "sinh" -> dbl(Math.sinh(d)); "cosh" -> dbl(Math.cosh(d)); "tanh" -> dbl(Math.tanh(d))
            "sinh⁻¹" -> dbl(if (d < 0) -Math.log(-d + Math.sqrt(d * d + 1)) else Math.log(d + Math.sqrt(d * d + 1)))
            "cosh⁻¹" -> dbl(Math.log(d + Math.sqrt(d * d - 1))); "tanh⁻¹" -> dbl(0.5 * Math.log((1 + d) / (1 - d)))
            else -> throw ArithmeticException() }) }

    private fun dbl(d: Double): BigDecimal { if (d.isNaN() || d.isInfinite()) throw ArithmeticException(); return BigDecimal(d).round(MathContext(15)) }
    private fun trig(d: Double) = dbl(d).setScale(15, RoundingMode.HALF_UP).strip()
    private fun ang(x: BigDecimal) = if (rad) x.toDouble() else Math.toRadians(x.remainder(BigDecimal(360)).toDouble())
    private fun unang(r: Double) = dbl(if (rad) r else Math.toDegrees(r))
    private fun BigDecimal.strip(): BigDecimal = if (signum() == 0) BigDecimal.ZERO else stripTrailingZeros()
    private fun intOrNull(x: BigDecimal): Int? = x.strip().let { if (it.scale() <= 0 && it.precision() - it.scale() <= 9) it.toInt() else null }
    private fun pow(x: BigDecimal, y: BigDecimal): BigDecimal {
        val n = intOrNull(y)
        if (n != null && kotlin.math.abs(n) <= 99999) { if (n < 0 && x.signum() == 0) throw ArithmeticException(); return if (n < 0) BigDecimal.ONE.divide(check(x.pow(-n, mc)), mc) else x.pow(n, mc) }
        return dbl(Math.pow(x.toDouble(), y.toDouble()))
    }
    private fun root(x: BigDecimal, y: BigDecimal): BigDecimal {
        val n = intOrNull(y); if (x.signum() == 0 && y.signum() > 0) return BigDecimal.ZERO
        if (x.signum() < 0 && (n == null || n % 2 == 0)) throw ArithmeticException()
        val g = dbl(Math.pow(x.abs().toDouble(), 1 / y.toDouble())); if (n == null || n !in 2..50 || g.signum() == 0) return if (x.signum() < 0) g.negate() else g
        var r = g; val k = BigDecimal(n) // Newton steps take the double to full precision
        repeat(3) { r = r.multiply(BigDecimal(n - 1)).add(x.abs().divide(r.pow(n - 1, mc), mc)).divide(k, mc) }
        return if (x.signum() < 0) r.negate() else r
    }
    private fun fact(x: BigDecimal): BigDecimal { val n = intOrNull(x); if (n == null || n !in 0..1000) throw ArithmeticException(); var r = BigInteger.ONE; for (i in 2..n) r = r.multiply(BigInteger.valueOf(i.toLong())); return BigDecimal(r) }

    companion object {
        val PI = BigDecimal("3.141592653589793238462643383279503"); val E = BigDecimal("2.718281828459045235360287471352662")
        private fun group(i: String) = i.reversed().chunked(3).joinToString(",").reversed()
        fun fmt(v: BigDecimal, max: Int): String {
            val r = v.round(MathContext(max, RoundingMode.HALF_UP)); if (r.signum() == 0) return "0"
            val s = r.stripTrailingZeros(); val exp = s.precision() - s.scale() - 1
            if (exp >= max || exp < -8) { val m = s.unscaledValue().abs().toString(); return (if (s.signum() < 0) "-" else "") + m[0] + (if (m.length > 1) "." + m.drop(1).take(max - 4) else "") + "e" + exp }
            val p = s.abs().toPlainString(); val i = p.substringBefore('.')
            return (if (s.signum() < 0) "-" else "") + group(i) + if ('.' in p) "." + p.substringAfter('.') else ""
        }
    }
}
