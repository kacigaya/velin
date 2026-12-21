package app.velin.feature.mail.composer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cases from PasswordUtilsTest.ts in tutanota-release-366.261105.0. */
class PasswordStrengthTest {
    private val badSequences = listOf(
        "^1234567890ß´", "°!\"§\$%&/()=?`", "qwertzuiopü+", "asdfghjklöä#", "<yxcvbnm,.-", "`1234567890-=",
        "~!@#\$%^&*()_+", "qwertyuiop[]", "asdfghjkl'\\", "\\zxcvbnm,./", "abcdefghijklmnopqrstuvwxyz",
    )

    @Test
    fun strengthStaysInUpstreamRanges() {
        listOf(
            Triple("", 0, 0), Triple("a", 0, 20), Triple("aX", 0, 30), Triple("aX%", 10, 35), Triple("aX%7", 20, 45),
            Triple("aX%7#", 30, 60), Triple("aX%7#+", 40, 70), Triple("aX%7#+t", 50, 80), Triple("aX%7#+tO", 80, 100),
            Triple("dasisteinpasswort", 50, 70), Triple("das-ist-ein-passwort", 80, 100), Triple("helloWorld!", 80, 90),
            Triple("testtesttesttest", 0, 20), Triple("!*\$%/()=", 30, 50), Triple("abcdefgh", 10, 30),
            Triple("mjudleugdh", 50, 70), Triple("12345678", 10, 30), Triple("abcde1gh", 30, 50), Triple("ab!de1gh", 60, 79),
            Triple("987654321", 10, 30), Triple("11111111111111111111", 0, 20), Triple("Aihlod\$1", 60, 79),
            Triple("ai\$hl1oD", 70, 79), Triple("Ai\$h1oDl", 80, 90), Triple("!i\$hL1D", 70, 79), Triple("Ahagitubitbl", 70, 79),
            Triple("Ahagitubitblz", 80, 90),
        ).forEach { (password, min, max) ->
            val strength = passwordStrength(password, emptyList())
            assertTrue("$password: $strength", strength in min..max)
        }
    }

    @Test
    fun reservedStringsIgnoreCase() {
        assertEquals(54, passwordStrength("7jeGABvliT", listOf("7jegabvlit")))
        assertEquals(37, passwordStrength("7jegabvlit", listOf("7jegabvlit")))
        assertEquals(77, passwordStrength("7jegabvlit", emptyList()))
        assertEquals(passwordStrength("7jegabvlit", emptyList()), passwordStrength("7jegabvlit", listOf("7390535")))
        assertEquals(passwordStrength("7jegabvlit", listOf("7jegabvlit")), passwordStrength("7JEGABVLIT", listOf("7jegabvlit")))
        assertEquals(passwordStrength("7jegabvlit", listOf("7jegabvlit")), passwordStrength("7jegabvlit", listOf("7jeGABvliT")))
    }

    @Test
    fun countsSequenceCharacters() {
        mapOf(
            "qwertz" to 6, "qwerty" to 6, "4567890" to 7, "m,.-" to 4, "3kfh5678awf" to 4, "3kfhkjhgfawf" to 5,
            "a2345ngb890d" to 4, "a2345890d" to 4, "r56b" to 0, "tzuio54" to 5, "54tzuio" to 5,
        ).forEach { (password, count) -> assertEquals(password, count, sequenceChars(password, badSequences, reverseToo = true)) }
        assertEquals(0, sequenceChars("3kfhkjhgfawf", badSequences, reverseToo = false))
    }

    @Test
    fun secureFromSixtyFour() {
        assertEquals(64, PASSWORD_MIN_SECURE_VALUE)
        assertEquals(80, PASSWORD_MAX_VALUE)
    }
}
