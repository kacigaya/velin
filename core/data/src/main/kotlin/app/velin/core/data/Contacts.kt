package app.velin.core.data

import app.velin.core.domain.Address
import app.velin.core.domain.Recipient
import app.velin.core.domain.RecipientType
import java.util.Locale

/** ContactUtils.ts:42 getContactDisplayName: the nickname, else first and last name; then the company, as getContactListName does. */
internal fun contactName(firstName: String, lastName: String, nickname: String, company: String): String =
    nickname.trim().ifEmpty { "$firstName $lastName".trim() }.ifEmpty { company.trim() }

/**
 * Contacts first, then addresses from saved mail. Every term must match the name or the address. A match at the
 * start of a word ranks before a match inside a word. The user's own addresses are left out.
 */
internal fun recipientSuggestions(contacts: List<Address>, seen: List<Address>, own: Set<String>, query: String,
    limit: Int = MAX_SUGGESTIONS): List<Recipient> {
    val terms = searchTerms(query)
    if (terms.isEmpty()) return emptyList()
    fun rank(address: Address): Int? {
        val name = searchKey(address.name)
        val mail = searchKey(address.address)
        if (!terms.all { name.contains(it) || mail.contains(it) }) return null
        val words = name.split(WORD_BREAK) + mail.split(WORD_BREAK)
        return if (terms.all { term -> words.any { it.startsWith(term) } }) 0 else 1
    }
    return (contacts.map { it to 0 } + seen.map { it to 2 }).mapNotNull { (address, source) ->
        val clean = Address(address.address.trim(), address.name.trim())
        val key = clean.address.lowercase(Locale.ROOT)
        if (key.isEmpty() || key in own) null else rank(clean)?.let { Triple(clean, source + it, key) }
    }.sortedWith(compareBy<Triple<Address, Int, String>> { it.second }.thenBy { searchKey(it.first.name.ifEmpty { it.first.address }) })
        .distinctBy { it.third }.take(limit).map { Recipient(it.first, RecipientType.Unknown) }
}
private val WORD_BREAK = Regex("[\\s@._+-]+")
private const val MAX_SUGGESTIONS = 10
