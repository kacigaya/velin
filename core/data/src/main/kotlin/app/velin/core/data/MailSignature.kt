package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.html.DraftHtml
import app.velin.core.html.MailHtmlSanitizer

/**
 * Signature.ts getDefaultSignature with the English text of defaultEmailSignature_msg and InfoLink.HomePageFreeSignup,
 * like the fixed English header words of a forward. The message's newlines only render as spaces, so they are left out.
 */
internal const val DEFAULT_SIGNATURE_HTML =
    "<br>--<br>Secured with Tuta Mail:<br><a href=\"https://tuta.com/free-email\">https://tuta.com/free-email</a>"

/** Signature.ts getEmailSignature as plain text. Stored HTML is sanitized first. Empty when there is no signature. */
internal fun signatureText(type: SignatureType, customHtml: String, sanitizer: MailHtmlSanitizer): String {
    val html = when (type) {
        SignatureType.Default -> DEFAULT_SIGNATURE_HTML
        SignatureType.Custom -> customHtml
        SignatureType.None -> ""
    }
    if (html.isEmpty()) return ""
    return DraftHtml.toPlainText(sanitizer.sanitize(html).html)
}

/** Signature.ts appendEmailSignature: the signature goes on the next line after the body. */
internal fun appendSignature(body: String, signature: String): String = if (signature.isEmpty()) body else body + "\n" + signature

/**
 * Signature.ts prependEmailSignature for a reply or forward: one line, the signature, three line breaks, then the
 * quote. [response] starts with the two empty lines responseDraft adds above the quote.
 */
internal fun prependSignature(response: String, signature: String): String =
    if (signature.isEmpty()) response else "\n" + signature + "\n\n\n" + response.removePrefix("\n\n")

/** Adds the user's signature to new mail and to replies and forwards, as upstream does. */
internal class SignedMailRepository(private val mail: MailRepository, private val signature: suspend (AccountId) -> String) :
    MailRepository by mail {
    override suspend fun newMailText(account: AccountId): String = appendSignature("", signature(account))
    override suspend fun prepareResponse(account: AccountId, previous: MailId, kind: ResponseKind): Outcome<Draft> =
        when (val prepared = mail.prepareResponse(account, previous, kind)) {
            is Outcome.Failed -> prepared
            is Outcome.Success -> Outcome.Success(prepared.value.copy(plainText = prependSignature(prepared.value.plainText, signature(account))))
        }
}
