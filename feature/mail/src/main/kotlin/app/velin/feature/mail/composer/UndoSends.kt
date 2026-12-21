package app.velin.feature.mail.composer

import app.velin.core.domain.AccountId
import app.velin.core.domain.MailId
import app.velin.core.domain.MailRepository
import app.velin.core.domain.Outcome
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** TutanotaConstants UNDO_SEND_TIMEOUT_SECONDS: the server holds an undoable mail this long after the send. */
val UNDO_SEND_WINDOW: Duration = Duration.ofSeconds(10)

/**
 * Undo windows of sent mail, timed from [UndoSend.sentAt]. When a window ends without undo, the previous mail of a
 * reply or forward is marked as answered, as upstream. [scope] must outlive the screen, so rotation or a closed
 * screen does not drop the mark.
 */
class UndoSends(private val scope: CoroutineScope, private val now: () -> Instant = Instant::now) {
    private val open = ConcurrentHashMap<MailId, Job>()

    /** Starts the window of [undo] and returns the time left to offer Undo. */
    fun start(account: AccountId, mail: MailRepository, undo: UndoSend): Duration {
        val sent = undo.receipt.mail
        val left = Duration.between(now(), undo.sentAt + UNDO_SEND_WINDOW)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(left.toMillis())
            if (open.remove(sent) != null) mail.markResponded(account, sent)
        }
        open[sent] = job
        job.start()
        return left
    }

    /**
     * Cancels the send of [undo] while its window is open; returns null after it. A failed cancel marks the previous
     * mail at once, because the mail was sent.
     */
    fun undo(account: AccountId, mail: MailRepository, undo: UndoSend): Deferred<Outcome<Unit>>? {
        val sent = undo.receipt.mail
        open.remove(sent)?.cancel() ?: return null
        return scope.async {
            mail.cancelSend(account, sent, undo.receipt.sendJob).also {
                if (it is Outcome.Failed) mail.markResponded(account, sent)
            }
        }
    }
}
