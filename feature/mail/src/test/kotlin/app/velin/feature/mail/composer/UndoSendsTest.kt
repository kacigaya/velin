package app.velin.feature.mail.composer

import app.velin.core.domain.Failure
import app.velin.core.domain.MailId
import app.velin.core.domain.Outcome
import app.velin.core.domain.SendReceipt
import app.velin.feature.mail.FakeMailRepo
import app.velin.feature.mail.eid
import app.velin.feature.mail.testAccount
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UndoSendsTest {
    private val repo = FakeMailRepo()
    private val sent = MailId(eid("drafts", "d1"))
    private val undo = UndoSend(SendReceipt(sent, eid("jobs", "j1")), "drafts/d1", Instant.EPOCH)

    private fun TestScope.undoSends() = UndoSends(backgroundScope) { Instant.ofEpochMilli(testScheduler.currentTime) }

    @Test
    fun marksOnceWhenTheWindowFromTheSendEnds() = runTest {
        val sends = undoSends()
        advanceTimeBy(4_000)
        assertEquals("a late start keeps the window from the send", Duration.ofSeconds(6), sends.start(testAccount.id, repo, undo))
        advanceTimeBy(5_999); runCurrent()
        assertEquals(emptyList<MailId>(), repo.markCalls)
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf(sent), repo.markCalls)
        assertNull("no undo after the window", sends.undo(testAccount.id, repo, undo))
        assertEquals(emptyList<Any>(), repo.cancelled)
    }

    @Test
    fun undoInTheWindowCancelsAndNeverMarks() = runTest {
        val sends = undoSends()
        sends.start(testAccount.id, repo, undo)
        advanceTimeBy(3_000)
        assertEquals(Outcome.Success(Unit), sends.undo(testAccount.id, repo, undo)!!.await())
        assertEquals(listOf(sent to undo.receipt.sendJob), repo.cancelled)
        advanceTimeBy(20_000); runCurrent()
        assertEquals(emptyList<MailId>(), repo.markCalls)
    }

    @Test
    fun failedCancelMarksAtOnceBecauseTheMailWasSent() = runTest {
        repo.cancelOutcome = Outcome.Failed(Failure.Offline)
        val sends = undoSends()
        sends.start(testAccount.id, repo, undo)
        assertEquals(Outcome.Failed(Failure.Offline), sends.undo(testAccount.id, repo, undo)!!.await())
        assertEquals(listOf(sent), repo.markCalls)
        advanceTimeBy(20_000); runCurrent()
        assertEquals(listOf(sent), repo.markCalls)
    }
}
