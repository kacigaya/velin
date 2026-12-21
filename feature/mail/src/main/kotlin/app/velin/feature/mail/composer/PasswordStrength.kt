package app.velin.feature.mail.composer

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** PasswordUtils.ts PASSWORD_MAX_VALUE: the strength of a full bar. */
internal const val PASSWORD_MAX_VALUE = 80

/** PasswordUtils.ts PASSWORD_MIN_SECURE_VALUE: weaker passwords for external mail need a confirmation. */
internal const val PASSWORD_MIN_SECURE_VALUE = 64

private val BAD_SEQUENCES = listOf(
    "^1234567890ß´",
    "°!\"§\$%&/()=?`",
    "qwertzuiopü+",
    "asdfghjklöä#",
    "<yxcvbnm,.-",
    "`1234567890-=",
    "~!@#\$%^&*()_+",
    "qwertyuiop[]",
    "asdfghjkl'\\",
    "\\zxcvbnm,./",
    "abcdefghijklmnopqrstuvwxyz",
)
private val BAD_STRINGS = listOf("passwort", "password", "tutanota", "free", "test", "keemail", "tutamail")

/**
 * PasswordUtils.ts getPasswordStrength: a strength from 0 to [PASSWORD_MAX_VALUE]. Uneven character classes, runs of
 * one class or one character, repeated characters, keyboard or alphabet sequences and [badStrings] lower it.
 */
internal fun passwordStrength(password: String, badStrings: List<String>): Int {
    if (password.isEmpty()) return 0
    val lower = password.count { it in 'a'..'z' || it == ' ' }
    val upper = password.count { it in 'A'..'Z' }
    val digits = password.count { it in '0'..'9' }
    val other = password.length - digits - lower - upper
    fun isOther(c: Char) = !(c in 'a'..'z' || c == ' ' || c in 'A'..'Z' || c in '0'..'9')
    val consecutiveLower = max(0, longestRun(password) { it in 'a'..'z' || it == ' ' } - 2)
    val consecutiveUpper = max(0, longestRun(password) { it in 'A'..'Z' } - 2)
    val consecutiveDigits = max(0, longestRun(password) { it in '0'..'9' } - 2)
    val consecutiveOther = max(0, longestRun(password, ::isOther) - 2)
    val consecutiveSame = max(0, longestSameRun(password) - 2)
    val perType = password.length / 4.0
    val sameChars = password.length - password.codePoints().distinct().count().toInt()
    val lowered = password.lowercase()
    val sequenceChars = sequenceChars(lowered, BAD_SEQUENCES, reverseToo = true)
    val badStringChars = sequenceChars(lowered, badStrings.map { it.lowercase() } + BAD_STRINGS, reverseToo = false)
    var strength = password.length * 11.0
    strength -= max(0.0, perType - lower) * 3
    strength -= max(0.0, perType - upper) * 3
    strength -= max(0.0, perType - digits) * 3
    strength -= max(0.0, perType - other) * 3
    strength -= (consecutiveLower + consecutiveUpper + consecutiveDigits + consecutiveOther + consecutiveSame) * 2
    strength -= sameChars * 5
    strength -= sequenceChars * 4
    strength -= badStringChars * 4
    return min(PASSWORD_MAX_VALUE, max(0, floor(strength + 0.5).toInt()))
}

/** PasswordUtils.ts _getNbrOfSequenceChars: characters in parts of 4 or more characters of [sequences]. */
internal fun sequenceChars(password: String, sequences: List<String>, reverseToo: Boolean): Int {
    val all = if (reverseToo) sequences + sequences.map { it.reversed() } else sequences
    var count = 0
    var i = 0
    while (i <= password.length - MIN_SEQUENCE_LENGTH) {
        var found = 0
        var length = MIN_SEQUENCE_LENGTH
        while (i + length <= password.length) {
            val part = password.substring(i, i + length)
            if (all.any { part in it }) found = length
            length++
        }
        if (found > 0) {
            count += found
            i += found
        } else {
            i++
        }
    }
    return count
}

private const val MIN_SEQUENCE_LENGTH = 4

private fun longestRun(text: String, matches: (Char) -> Boolean): Int {
    var longest = 0
    var run = 0
    for (c in text) {
        run = if (matches(c)) run + 1 else 0
        longest = max(longest, run)
    }
    return longest
}

/** The regex `(.)\1+`: `.` matches no line terminator. */
private fun longestSameRun(text: String): Int {
    var longest = 0
    var run = 0
    text.forEachIndexed { i, c ->
        run = when {
            c in "\n\r\u2028\u2029" -> 0
            i > 0 && text[i - 1] == c -> run + 1
            else -> 1
        }
        longest = max(longest, run)
    }
    return longest
}
