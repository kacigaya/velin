package app.velin.core.domain

import java.time.Instant

/**
 * What [MailRepository.search] covers. Search reads only mail saved on this device. Every saved folder is complete
 * from [completeSince] to now; null means every loaded folder is complete. [foldersNotLoaded] folders have no saved mail
 * yet, so their mail is missing until [MailRepository.loadOlderMail] loads them.
 */
data class SearchCoverage(val mails: Int, val completeSince: Instant?, val foldersNotLoaded: Int) {
    init { require(mails >= 0 && foldersNotLoaded >= 0) }
    val complete: Boolean get() = completeSince == null && foldersNotLoaded == 0
}
