package dev.whsp.ui.signup

import kotlin.math.ln

/** The fewest characters a new password may have: NIST SP 800-63B's eight, the only rule. */
const val PASSWORD_MIN = 8

/** How guessable a new password looks, from too short to strong. */
enum class StrengthLevel { TooShort, Weak, Fair, Good, Strong }

/** Why the [level] is what it is: what [PasswordStrength] says would help. */
enum class StrengthHint { TooShort, HasEmail, Common, Longer, AnotherWord, NearlyStrong }

/** A rating for the meter: [score] from 0 to 4, and [hint] null when nothing would help (a strong password). */
data class PasswordStrength(val level: StrengthLevel, val score: Int, val hint: StrengthHint?)

private val COMMON = listOf(
    "password", "passw0rd", "letmein", "qwerty", "azerty", "abc123", "iloveyou", "admin", "welcome", "monkey", "dragon", "football",
    "baseball", "sunshine", "princess", "trustno1", "whsp",
)
private val RUNS = listOf("abcdefghijklmnopqrstuvwxyz", "01234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm", "azertyuiop")

private const val COMMON_SLACK = 6
private const val LOCAL_MIN = 3
private const val REPEAT_WEIGHT = 0.25
private const val WEAK_BELOW = 40
private const val FAIR_BELOW = 60
private const val GOOD_BELOW = 80
private const val LETTERS = 26
private const val DIGITS = 10
private const val SYMBOLS = 33
private const val OTHER = 100
private const val LAST_ASCII = 0x7e
private const val FIRST_PRINTABLE = 0x20

/**
 * A hint about how guessable a new password is, as the web rates it (web/src/lib/app/password.ts): the characters' variety, less
 * for repeats, runs, keyboard rows, the most common passwords and the person's own [email]. Advice, never a rule beyond
 * [PASSWORD_MIN]. Characters are counted by code point; the web counts graphemes, which differ only for combined emoji.
 */
fun passwordStrength(password: String, email: String = ""): PasswordStrength {
    val chars = codePoints(password)
    if (chars.size < PASSWORD_MIN) return PasswordStrength(StrengthLevel.TooShort, 0, StrengthHint.TooShort)
    val lower = password.lowercase()
    val local = email.trim().lowercase().substringBefore('@')
    if (local.length >= LOCAL_MIN && lower.contains(local)) return PasswordStrength(StrengthLevel.Weak, 1, StrengthHint.HasEmail)
    val common = COMMON.firstOrNull { lower.contains(it) }
    if (common != null && chars.size - common.length < COMMON_SLACK) return PasswordStrength(StrengthLevel.Weak, 1, StrengthHint.Common)

    val bits = effectiveLength(chars) * ln(alphabet(chars).toDouble()) / ln(2.0)
    return when {
        bits < WEAK_BELOW -> PasswordStrength(StrengthLevel.Weak, 1, StrengthHint.Longer)
        bits < FAIR_BELOW -> PasswordStrength(StrengthLevel.Fair, 2, StrengthHint.AnotherWord)
        bits < GOOD_BELOW -> PasswordStrength(StrengthLevel.Good, 3, StrengthHint.NearlyStrong)
        else -> PasswordStrength(StrengthLevel.Strong, 4, hint = null)
    }
}

/** Whether [password] is long enough to be accepted at all. */
fun isLongEnough(password: String): Boolean = codePoints(password).size >= PASSWORD_MIN

private fun codePoints(text: String): List<String> {
    val out = mutableListOf<String>()
    var i = 0
    while (i < text.length) {
        val end = if (text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) i + 2 else i + 1
        out += text.substring(i, end)
        i = end
    }
    return out
}

/** The size of the alphabet [chars] seem drawn from. */
private fun alphabet(chars: List<String>): Int {
    var size = 0
    if (chars.any { it.single() in 'a'..'z' }) size += LETTERS
    if (chars.any { it.single() in 'A'..'Z' }) size += LETTERS
    if (chars.any { it.single() in '0'..'9' }) size += DIGITS
    if (chars.any { it.length == 1 && it[0].code in FIRST_PRINTABLE..LAST_ASCII && !it[0].isLetterOrDigitAscii() }) size += SYMBOLS
    if (chars.any { it.length > 1 || it[0].code > LAST_ASCII }) size += OTHER
    return maxOf(size, 2)
}

private fun String.single(): Char = if (length == 1) this[0] else Char.MIN_VALUE

private fun Char.isLetterOrDigitAscii(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

/** The length, less a repeated character (`aaaa`) or a run along the alphabet or a keyboard row (`abcd`, `4321`, `qwer`). */
private fun effectiveLength(chars: List<String>): Double {
    var length = if (chars.isNotEmpty()) 1.0 else 0.0
    for (i in 1 until chars.size) {
        val a = chars[i - 1].lowercase()
        val b = chars[i].lowercase()
        val run = RUNS.any { row -> row.contains(a + b) || row.contains(b + a) }
        length += if (a == b || run) REPEAT_WEIGHT else 1.0
    }
    return length
}
