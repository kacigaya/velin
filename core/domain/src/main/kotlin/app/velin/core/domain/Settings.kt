package app.velin.core.domain

import kotlinx.coroutines.flow.Flow

/** EmailSignatureType in tutanota/Utils.ts. */
enum class SignatureType { Default, Custom, None }

/** InboxRuleType in tutanota/Utils.ts, in wire order 0 to 5. */
enum class InboxRuleField { From, To, Cc, Bcc, SubjectContains, HeaderContains }

@JvmInline value class InboxRuleId(val value: String) {
    init { require(value.isNotEmpty()) }
}

data class InboxRule(val id: InboxRuleId, val field: InboxRuleField, val value: String, val target: FolderId,
    val excludeFromSpamFilter: Boolean)

/**
 * TutanotaProperties of the signed-in user. [customSignature] is plain text. [ownAddresses] are the enabled addresses
 * of the user's own mailbox: only their sender names and the default sender can change here.
 * [inboxRulesAvailable] is false for free accounts, as upstream UserController.isPaidAccount.
 */
data class MailSettings(val signatureType: SignatureType, val customSignature: String, val defaultSender: String?,
    val ownAddresses: List<String>, val inboxRules: List<InboxRule>, val inboxRulesAvailable: Boolean)

enum class InboxRuleProblem { EmptyValue, InvalidRegularExpression, InvalidAddress, AlreadyExists }

interface SettingsRepository {
    /** The last loaded settings, or null before the first load. */
    fun settings(account: AccountId): Flow<MailSettings?>
    suspend fun refresh(account: AccountId): Outcome<MailSettings>
    /** [customText] is plain text. An unchanged text keeps the stored HTML signature. */
    suspend fun setSignature(account: AccountId, type: SignatureType, customText: String): Outcome<Unit>
    suspend fun setDefaultSender(account: AccountId, address: String): Outcome<Unit>
    suspend fun setSenderName(account: AccountId, address: String, name: String): Outcome<Unit>
    /** Cleans [value] as upstream does. Check it with [inboxRuleProblem] first. */
    suspend fun addInboxRule(account: AccountId, field: InboxRuleField, value: String, target: FolderId,
        excludeFromSpamFilter: Boolean): Outcome<Unit>
    suspend fun removeInboxRule(account: AccountId, id: InboxRuleId): Outcome<Unit>
}

/** AddInboxRuleDialog.ts getCleanedValue: addresses are trimmed and lowercase, text is kept as typed. */
fun cleanInboxRuleValue(field: InboxRuleField, value: String): String =
    if (field.isText()) value else value.trim().lowercase(java.util.Locale.ROOT)

/** AddInboxRuleDialog.ts validateInboxRuleInput. Null when the rule can be saved. */
fun inboxRuleProblem(field: InboxRuleField, value: String, existing: List<InboxRule>): InboxRuleProblem? {
    val cleaned = cleanInboxRuleValue(field, value)
    return when {
        cleaned.isEmpty() -> InboxRuleProblem.EmptyValue
        isRegularExpression(cleaned) && compileRuleRegex(cleaned.substring(1, cleaned.length - 1), "") == null ->
            InboxRuleProblem.InvalidRegularExpression
        !field.isText() && !isRegularExpression(cleaned) && !isDomainName(cleaned) && !isMailAddress(cleaned) ->
            InboxRuleProblem.InvalidAddress
        existing.any { it.field == field && it.value == cleaned } -> InboxRuleProblem.AlreadyExists
        else -> null
    }
}

private fun InboxRuleField.isText() = this == InboxRuleField.SubjectContains || this == InboxRuleField.HeaderContains

/** The fields of a new mail that inbox rules read. [headers] is null when the mail has none. */
data class RuleMail(val sender: String, val envelopeSender: String?, val subject: String, val to: List<String>,
    val cc: List<String>, val bcc: List<String>, val headers: String?)

/** InboxRuleHandler.ts _findMatchingRule: the first rule that matches, in list order. */
fun matchingInboxRule(rules: List<InboxRule>, mail: RuleMail): InboxRule? = rules.firstOrNull { rule ->
    when (rule.field) {
        InboxRuleField.From -> matchesAddress(listOfNotNull(mail.sender, mail.envelopeSender), rule.value)
        InboxRuleField.To -> matchesAddress(mail.to, rule.value)
        InboxRuleField.Cc -> matchesAddress(mail.cc, rule.value)
        InboxRuleField.Bcc -> matchesAddress(mail.bcc, rule.value)
        InboxRuleField.SubjectContains -> containsRule(mail.subject, rule.value)
        InboxRuleField.HeaderContains -> mail.headers != null && containsRule(mail.headers, rule.value)
    }
}

private fun containsRule(value: String, rule: String) =
    (isRegularExpression(rule) && matchesRegularExpression(value, rule)) || value.contains(rule)

private fun matchesAddress(addresses: List<String>, rule: String) = addresses.any { address ->
    val clean = address.lowercase(java.util.Locale.ROOT).trim()
    when {
        isRegularExpression(rule) -> matchesRegularExpression(clean, rule)
        isDomainName(rule) -> clean.split("@").getOrNull(1) == rule
        else -> clean == rule
    }
}

private const val MAX_RULE_INPUT = 64 * 1024
private val REGEX_RULE = Regex("^/.*/$")
private val REGEX_RULE_WITH_FLAGS = Regex("^/.*/(?!.*(.)\\1)[gimsuy]+$")
private const val DOMAIN_PART = "[\\w\\-+_]+"
private val DOMAIN = Regex("^$DOMAIN_PART\\.$DOMAIN_PART(\\.$DOMAIN_PART)*\\s*$")
private val MAIL_ADDRESS = Regex("^[^\\s@]+@$DOMAIN_PART\\.$DOMAIN_PART(\\.$DOMAIN_PART)*\\s*$")

/** FormatUtils.ts isRegularExpression. */
fun isRegularExpression(value: String): Boolean = REGEX_RULE.containsMatchIn(value) || REGEX_RULE_WITH_FLAGS.containsMatchIn(value)

/** FormatUtils.ts isDomainName. */
fun isDomainName(value: String): Boolean = value == value.trim() && !value.startsWith("-") && DOMAIN.containsMatchIn(value)

/** FormatUtils.ts isMailAddress without the strict user name check. */
fun isMailAddress(value: String): Boolean = value == value.trim() && !value.startsWith("-") &&
    value.none { it in ",():;<>[]\\" } && value.length <= 254 && MAIL_ADDRESS.containsMatchIn(value)

/**
 * InboxRuleHandler.ts _matchesRegularExpression with JavaScript flags: i, m and s map to Java flags, g has no effect
 * on a single test, y anchors the match at the start. A pattern Java cannot compile matches nothing. Only the first
 * [MAX_RULE_INPUT] characters of [value] are read, because a sender controls the subject and headers.
 */
fun matchesRegularExpression(value: String, rule: String): Boolean {
    if (!isRegularExpression(rule)) return false
    val flags = Regex(".*/([gimsuy]*)$").find(rule)?.groupValues?.get(1).orEmpty()
    val pattern = Regex("^/(.*?)/" + Regex.escape(flags) + "$").find(rule)?.groupValues?.get(1) ?: return false
    val matcher = (compileRuleRegex(pattern, flags) ?: return false).matcher(value.take(MAX_RULE_INPUT))
    return if ('y' in flags) matcher.lookingAt() else matcher.find()
}

private fun compileRuleRegex(pattern: String, flags: String): java.util.regex.Pattern? {
    var bits = 0
    if ('i' in flags) bits = bits or java.util.regex.Pattern.CASE_INSENSITIVE or java.util.regex.Pattern.UNICODE_CASE
    if ('m' in flags) bits = bits or java.util.regex.Pattern.MULTILINE
    if ('s' in flags) bits = bits or java.util.regex.Pattern.DOTALL
    return try { java.util.regex.Pattern.compile(pattern, bits) } catch (_: java.util.regex.PatternSyntaxException) { null }
}
