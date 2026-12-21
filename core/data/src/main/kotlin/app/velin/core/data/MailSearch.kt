package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.html.DraftHtml
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import java.util.WeakHashMap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Lower case without accents, so "Élan" matches "elan". */
internal fun searchKey(text: String): String =
    COMBINING_MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)
internal fun searchTerms(query: String): List<String> = searchKey(query).split(WHITESPACE).filter { it.isNotEmpty() }.distinct()
private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WHITESPACE = Regex("\\s+")

/** One saved mail. [message] and [rawBody] are set when the mail was opened and its body saved. */
internal class SearchDocument(val summary: MailSummary, val message: MailMessage?, val rawBody: String?)

/**
 * Body text for search, kept in memory only. Entries go when their raw body leaves the read cache. The map holds
 * the same string instance the cache holds, so a lookup never hashes a body twice.
 */
internal class SearchBodyText {
    private val texts = WeakHashMap<String, String>()
    fun of(raw: String): String = synchronized(texts) { texts[raw] } ?: searchKey(DraftHtml.toPlainText(raw)).also {
        synchronized(texts) { texts[raw] = it }
    }
}

/** Upstream SearchFacade.ts matches every term in subject, addresses and body. Velin adds no ranking: newest first. */
internal suspend fun searchMails(documents: List<SearchDocument>, terms: List<String>, body: (String) -> String): List<MailSummary> {
    if (terms.isEmpty()) return emptyList()
    val context = currentCoroutineContext()
    return documents.filter { document ->
        context.ensureActive()
        val message = document.message
        val fields = buildList {
            add(document.summary.subject)
            document.summary.heading.forEach { add(it.name); add(it.address) }
            if (message != null) {
                add(message.subject)
                (listOf(message.from) + message.to + message.cc + message.bcc + message.replyTo).forEach { add(it.name); add(it.address) }
            }
        }.joinToString("\n") { searchKey(it) }
        val remaining = terms.filterNot { fields.contains(it) }
        remaining.isEmpty() || document.rawBody != null && body(document.rawBody).let { text -> remaining.all { text.contains(it) } }
    }.map { it.summary }.sortedWith(compareByDescending<MailSummary> { it.receivedAt }.thenByDescending { it.id.value.element.value })
}

/**
 * A folder is complete when its saved page has no next page. A page restored at exactly [savedPageLimit] mails may have
 * lost its cursor when it was cut, so it counts as incomplete back to its oldest mail.
 */
internal fun searchCoverage(folders: List<Folder>, pages: Map<FolderId, MailPage>, mails: Int, savedPageLimit: Int): SearchCoverage {
    var since: Instant? = null
    var missing = 0
    for (folder in folders) {
        val page = pages[folder.id]
        if (page == null) { missing++; continue }
        if (page.next == null && page.mails.size != savedPageLimit) continue
        val oldest = page.mails.minOfOrNull { it.receivedAt }
        if (oldest == null) missing++ else if (since == null || oldest > since) since = oldest
    }
    return SearchCoverage(mails, since, missing)
}
