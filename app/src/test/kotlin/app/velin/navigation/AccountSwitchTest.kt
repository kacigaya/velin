package app.velin.navigation

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.AuthRepository
import app.velin.core.domain.ElementId
import app.velin.core.domain.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AccountSwitchTest {
    @get:Rule
    val compose = createComposeRule()

    private val alex = Account(AccountId(ElementId("u1")), Address("alex@tuta.com", "Alex Martin"))
    private val bea = Account(AccountId(ElementId("u2")), Address("bea@tuta.com"))
    private val resumed = mutableListOf<AccountId>()
    private val signedOut = mutableListOf<AccountId>()
    private val graph = object : AppGraph by FakeGraph {
        override val auth = object : AuthRepository by FakeGraph.auth {
            override val accounts: Flow<List<Account>> = flowOf(listOf(bea, alex))
            override suspend fun resume(account: AccountId) { resumed += account }
            override suspend fun signOut(account: AccountId): Outcome<Unit> { signedOut += account; return Outcome.Success(Unit) }
        }
    }

    private fun advance(millis: Long = 1_000) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(millis)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun openSheet() {
        compose.mainClock.autoAdvance = false
        compose.setContent { KitTheme(VelinBrand, ThemeMode.Light, dynamicColor = false) { VelinApp(graph) } }
        advance(500)
        compose.onNodeWithContentDescription("Open folders").performClick()
        advance()
        compose.onNodeWithText("Alex Martin").performClick()
        advance()
    }

    @Test
    fun anotherAccountOpensWithoutPassword() {
        openSheet()
        compose.onNodeWithText("bea@tuta.com").performClick()
        advance()
        compose.runOnIdle { assertEquals(listOf(bea.id), resumed) }
    }

    @Test
    fun signOutOfAnotherAccountAsksFirst() {
        openSheet()
        compose.onNodeWithContentDescription("Sign out of bea@tuta.com").performClick()
        advance()
        compose.onNodeWithText("Sign out").performClick()
        advance()
        compose.runOnIdle { assertEquals(listOf(bea.id), signedOut) }
    }

    @Test
    fun addingAnAccountCanReturnToTheOpenOne() {
        openSheet()
        compose.onNodeWithText("Add account").performClick()
        advance()
        compose.onNodeWithText("Email address").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        advance()
        compose.onNodeWithContentDescription("Open folders").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<AccountId>(), resumed) }
    }

    @Test
    fun addingAnAccountKeepsTheOpenScreen() {
        compose.mainClock.autoAdvance = false
        compose.setContent { KitTheme(VelinBrand, ThemeMode.Light, dynamicColor = false) { VelinApp(graph) } }
        advance(500)
        compose.onNodeWithContentDescription("Open folders").performClick()
        advance()
        compose.onNodeWithText("Settings").performClick()
        advance()
        compose.onNodeWithText("Switch, add, or sign out of accounts").performClick()
        advance()
        compose.onNodeWithText("Add account").performClick()
        advance()
        compose.onNodeWithText("Switch, add, or sign out of accounts").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        advance()
        compose.onNodeWithText("Switch, add, or sign out of accounts").assertIsDisplayed()
    }
}
