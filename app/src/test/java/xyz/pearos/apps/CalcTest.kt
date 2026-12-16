package xyz.pearos.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class CalcTest {
    /** Space separated keys; names like x² go to fn(). */
    private fun run(keys: String, c: Calc = Calc()): String {
        for (k in keys.split(' ')) when {
            k == "=" -> c.equals(); k == "%" -> c.percent(); k == "±" -> c.neg(); k == "C" -> c.clear(); k == "<" -> c.back(); k == "(" -> c.open(); k == ")" -> c.close()
            k in listOf("+", "−", "×", "÷", "^", "√", "E") -> c.op(k)
            k[0].isDigit() && k.all { it.isDigit() || it == '.' } -> k.forEach { if (it == '.') c.dot() else c.digit("$it") }
            else -> c.fn(k) }
        return c.display(15)
    }
    private fun t(want: String, keys: String) = assertEquals(keys, want, run(keys))

    @Test fun arithmetic() {
        t("0.3", "0.1 + 0.2 ="); t("14", "2 + 3 × 4 ="); t("20", "( 2 + 3 ) × 4 ="); t("1", "1 ÷ 3 × 3 ="); t("512", "2 ^ 3 ^ 2 =")
        t("11", "5 + 3 = ="); t("10", "5 + ="); t("13", "2 + 3 = 10 ="); t("6", "2 + 3 = + 1 ="); t("7", "8 + − 1 =")
        t("220", "200 + 10 % ="); t("0.1", "10 %"); t("20", "200 × 10 % ="); t("Error", "1 ÷ 0 ="); t("5", "1 ÷ 0 = 5")
        t("-5", "5 ±"); t("-3", "2 + 5 ± ="); t("1,234", "12345 <"); t("0", "5 <"); t("7", "5 + 9 C 2 ="); t("0", "5 + 9 C C"); t("12,345,678.9", "12345678.9"); t("0.05", "0.05")
        t("3", "9 − ( 2 × 3 ="); t("-4", "3 × ± 4 = + 8 =".replace("=", "=")); t("7", "0007")
    }
    @Test fun functions() {
        t("0.5", "30 sin"); t("0", "180 sin"); t("Error", "90 tan"); t("1", "45 tan"); t("3", "9 ²√x"); t("Error", "9 ± ²√x"); t("-2", "8 ± ³√x"); t("3", "27 √ 3 =")
        t("120", "5 x!"); t("2", "2 ²√x x²"); t("1,500", "1.5 E 3 ="); t("0.125", "2 ^ 3 ± ="); t("3", "1000 log₁₀"); t("Error", "0 ln"); t("30", "0.5 sin⁻¹")
        t("1e100", "10 ^ 100 ="); t("Error", "10 ^ 99999 ="); t("6.28318530717959", "2 × π =")
    }
}
