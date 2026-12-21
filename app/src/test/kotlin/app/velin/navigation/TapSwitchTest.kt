package app.velin.navigation

import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.ElementId
import app.velin.core.notifications.OpenMail
import org.junit.Assert.assertEquals
import org.junit.Test

class TapSwitchTest {
    private val alex = Account(AccountId(ElementId("u1")), Address("alex@tuta.com"))
    private val bea = Account(AccountId(ElementId("u2")), Address("bea@tuta.com"))
    private val saved = listOf(alex, bea)
    private val tap = OpenMail("u2", "conversation")
    private val taps = TapSwitch()

    @Test
    fun aTapForAnotherSavedAccountSwitchesToIt() {
        assertEquals(TapSwitch.Step.Open(bea.id), taps.next(tap, alex.id, saved, composing = false))
        assertEquals(TapSwitch.Step.Wait, taps.next(tap, bea.id, saved, composing = false))
    }

    @Test
    fun aTapForTheOpenAccountIsLeftToTheMailbox() {
        assertEquals(TapSwitch.Step.Wait, taps.next(OpenMail("u1", null), alex.id, saved, composing = false))
    }

    @Test
    fun aTapForARemovedAccountIsDropped() {
        assertEquals(TapSwitch.Step.Drop, taps.next(tap, alex.id, listOf(alex), composing = false))
    }

    @Test
    fun aFailedSwitchDropsTheTapAndTheSameTapTriesAgain() {
        assertEquals(TapSwitch.Step.Open(bea.id), taps.next(tap, alex.id, saved, composing = false))
        assertEquals(TapSwitch.Step.Drop, taps.next(tap, alex.id, saved, composing = false))
        assertEquals(TapSwitch.Step.Open(bea.id), taps.next(tap.copy(), alex.id, saved, composing = false))
    }

    @Test
    fun aTapWaitsWhileTheComposerIsOpen() {
        assertEquals(TapSwitch.Step.Wait, taps.next(tap, alex.id, saved, composing = true))
        assertEquals(TapSwitch.Step.Open(bea.id), taps.next(tap, alex.id, saved, composing = false))
    }
}
