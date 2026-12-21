package app.velin.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cases from upstream test/tests/mail/InboxRuleHandlerTest.ts at the pinned release, plus the other rule types. */
class InboxRulesTest {
    private fun folder(name: String) = FolderId(EntityId(ListId("folders"), ElementId(name)))
    private fun rule(value: String, field: InboxRuleField = InboxRuleField.SubjectContains, target: String = "empty",
        exclude: Boolean = false, id: String = value.ifEmpty { "id" }) = InboxRule(InboxRuleId(id), field, value, folder(target), exclude)
    private val mail = RuleMail(sender = "sender@tuta.com", envelopeSender = "differentenvelopsender@something.com", subject = "",
        to = listOf("To@Example.com "), cc = listOf("cc@example.com"), bcc = emptyList(), headers = "X-Spam: yes\nList-Id: news")

    @Test
    fun invalidRegularExpressionsNeverMatch() {
        assertFalse(matchesRegularExpression("", ""))
        assertFalse(matchesRegularExpression("1", "1"))
        assertFalse(matchesRegularExpression("$", "$"))
    }

    @Test
    fun regularExpressions() {
        assertTrue(matchesRegularExpression("", "//"))
        assertTrue(matchesRegularExpression(" ", "//"))
        assertTrue(matchesRegularExpression("123", "/123/"))
        assertTrue(matchesRegularExpression("01234", "/123/"))
        assertFalse(matchesRegularExpression("0124", "/123/"))
        assertTrue(matchesRegularExpression("1", "/[1]+/"))
        assertTrue(matchesRegularExpression("1111111", "/[1]+/"))
        assertTrue(matchesRegularExpression("1211111", "/[1]+/"))
        assertFalse(matchesRegularExpression("22", "/[1]+/"))
        assertTrue(matchesRegularExpression("[1]", "/\\[1\\]/"))
        assertFalse(matchesRegularExpression("[1", "/\\[1\\]/"))
    }

    @Test
    fun regularExpressionsReadOnlyTheFirst64KiB() {
        assertTrue(matchesRegularExpression("x".repeat(64 * 1024 - 3) + "hey", "/hey/"))
        assertFalse(matchesRegularExpression("x".repeat(64 * 1024) + "hey", "/hey/"))
    }

    @Test
    fun caseAndFlags() {
        assertTrue(matchesRegularExpression("hey", "/hey/"))
        assertFalse(matchesRegularExpression("HEY", "/hey/"))
        assertFalse(matchesRegularExpression("hey", "/HEY/"))
        assertTrue(matchesRegularExpression("HEY", "/HEY/"))
        for (value in listOf("hey", "HEY", "hEy")) assertTrue(matchesRegularExpression(value, "/hey/i"))
        assertTrue(matchesRegularExpression("hey", "/HEY/i"))
        assertTrue(matchesRegularExpression("Ärger", "/ärger/i"))
        assertTrue(matchesRegularExpression("a\nb", "/a.b/s"))
        assertFalse(matchesRegularExpression("a\nb", "/a.b/"))
        assertFalse(matchesRegularExpression("xhey", "/hey/y"))
        assertFalse(matchesRegularExpression("hey", "/(/"))
        assertFalse(isRegularExpression("/hey/ii"))
    }

    @Test
    fun fromMatchesSenderAndEnvelopeSender() {
        assertEquals(folder("ruleTarget"), matchingInboxRule(listOf(rule("sender@tuta.com", InboxRuleField.From, "ruleTarget")), mail)?.target)
        assertEquals(folder("ruleTarget"),
            matchingInboxRule(listOf(rule("differentenvelopsender@something.com", InboxRuleField.From, "ruleTarget")), mail)?.target)
    }

    @Test
    fun firstMatchingRuleWinsWhateverItsSpamSetting() {
        val subject = mail.copy(subject = "Excluded Rule")
        val rules = listOf(rule("Excluded Rule", target = "ruleTarget", exclude = true, id = "a"),
            rule("Excluded Rule", target = "invalidTarget", id = "b"))
        assertEquals(folder("ruleTarget"), matchingInboxRule(rules, subject)?.target)
    }

    @Test
    fun addressesAreTrimmedLowercaseAndMatchDomains() {
        assertEquals("to", matchingInboxRule(listOf(rule("to@example.com", InboxRuleField.To, id = "to")), mail)?.id?.value)
        assertEquals("cc", matchingInboxRule(listOf(rule("example.com", InboxRuleField.Cc, id = "cc")), mail)?.id?.value)
        assertNull(matchingInboxRule(listOf(rule("ample.com", InboxRuleField.Cc)), mail))
        assertNull(matchingInboxRule(listOf(rule("cc@example.com", InboxRuleField.Bcc)), mail))
        assertEquals("re", matchingInboxRule(listOf(rule("/^cc@/", InboxRuleField.Cc, id = "re")), mail)?.id?.value)
    }

    @Test
    fun containsRulesAreCaseSensitiveAndNeedHeaders() {
        assertEquals("h", matchingInboxRule(listOf(rule("List-Id: news", InboxRuleField.HeaderContains, id = "h")), mail)?.id?.value)
        assertNull(matchingInboxRule(listOf(rule("list-id", InboxRuleField.HeaderContains)), mail))
        assertNull(matchingInboxRule(listOf(rule("//", InboxRuleField.HeaderContains)), mail.copy(headers = null)))
        assertEquals("s", matchingInboxRule(listOf(rule("/^inv/i", id = "s")), mail.copy(subject = "Invoice 42"))?.id?.value)
    }

    @Test
    fun ruleInputIsCleanedAndChecked() {
        assertEquals("news@example.com", cleanInboxRuleValue(InboxRuleField.From, "  News@Example.com "))
        assertEquals(" Mixed ", cleanInboxRuleValue(InboxRuleField.SubjectContains, " Mixed "))
        assertEquals(InboxRuleProblem.EmptyValue, inboxRuleProblem(InboxRuleField.From, "  ", emptyList()))
        assertEquals(InboxRuleProblem.InvalidRegularExpression, inboxRuleProblem(InboxRuleField.SubjectContains, "/(/", emptyList()))
        assertEquals(InboxRuleProblem.InvalidAddress, inboxRuleProblem(InboxRuleField.From, "not an address", emptyList()))
        assertNull(inboxRuleProblem(InboxRuleField.From, "Example.com", emptyList()))
        assertNull(inboxRuleProblem(InboxRuleField.To, "/.*@example\\.com/", emptyList()))
        assertNull(inboxRuleProblem(InboxRuleField.SubjectContains, "anything at all", emptyList()))
        assertEquals(InboxRuleProblem.AlreadyExists,
            inboxRuleProblem(InboxRuleField.From, "A@example.com", listOf(rule("a@example.com", InboxRuleField.From))))
        assertNull(inboxRuleProblem(InboxRuleField.To, "a@example.com", listOf(rule("a@example.com", InboxRuleField.From))))
    }
}
