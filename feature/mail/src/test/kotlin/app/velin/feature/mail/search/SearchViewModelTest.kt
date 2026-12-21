package app.velin.feature.mail.search

import androidx.lifecycle.SavedStateHandle
import app.velin.core.domain.Failure
import app.velin.core.domain.Outcome
import app.velin.core.domain.SearchCoverage
import app.velin.feature.mail.FakeMailRepo
import app.velin.feature.mail.model.toUi
import app.velin.feature.mail.summary
import app.velin.feature.mail.testAccount
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val repo = FakeMailRepo()

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(saved: SavedStateHandle = SavedStateHandle()) = SearchViewModel(testAccount, repo, saved).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    }

    @Test fun typingDebouncesAndShowsResults() = runTest {
        val hit = summary("hit")
        repo.searchResult = { if (it == "invoice") Outcome.Success(listOf(hit)) else Outcome.Success(emptyList()) }
        val vm = viewModel()
        vm.onEvent(SearchEvent.QueryChanged("inv"))
        vm.onEvent(SearchEvent.QueryChanged("invoice "))
        runCurrent()
        assertTrue(vm.state.value.toString(), vm.state.value.searching)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("invoice"), repo.searches)
        assertEquals(listOf(hit.toUi()), vm.state.value.results)
        assertFalse(vm.state.value.searching)
        assertEquals("invoice ", vm.state.value.query)
    }

    @Test fun queryOutlivesProcessDeath() = runTest {
        val saved = SavedStateHandle()
        SearchViewModel(testAccount, repo, saved).onEvent(SearchEvent.QueryChanged("invoice"))
        val restored = viewModel(SavedStateHandle(mapOf("query" to saved.get<String>("query"))))
        advanceTimeBy(300); runCurrent()
        assertEquals("invoice", restored.state.value.query)
        assertEquals(listOf("invoice"), repo.searches)
    }

    @Test fun blankQueryDoesNotSearchAndFailureShows() = runTest {
        repo.searchResult = { Outcome.Failed(Failure.Offline) }
        val vm = viewModel()
        vm.onEvent(SearchEvent.QueryChanged("   "))
        advanceTimeBy(300); runCurrent()
        assertTrue(repo.searches.isEmpty())
        assertFalse(vm.state.value.searching)
        vm.onEvent(SearchEvent.QueryChanged("x"))
        advanceTimeBy(300); runCurrent()
        assertTrue(vm.state.value.failed)
    }

    @Test fun openingAResultOpensItsConversation() = runTest {
        val vm = viewModel()
        val mail = summary("m1").toUi()
        vm.onEvent(SearchEvent.Open(mail))
        runCurrent()
        assertEquals(SearchEffect.OpenConversation(mail.conversationId), vm.effects.first())
        assertEquals(mail.id, vm.state.value.openMailId)
    }

    @Test fun coverageMapsAndLoadOlderReportsFailure() = runTest {
        repo.coverage.value = SearchCoverage(12, Instant.EPOCH, 1)
        repo.olderResult = Outcome.Failed(Failure.Offline)
        val vm = viewModel()
        runCurrent()
        assertEquals(SearchCoverageUi(12, Instant.EPOCH, 1), vm.state.value.coverage)
        vm.onEvent(SearchEvent.LoadOlder)
        vm.onEvent(SearchEvent.LoadOlder)
        runCurrent()
        assertEquals(1, repo.olderCalls)
        assertEquals(SearchEffect.LoadOlderFailed(Failure.Offline), vm.effects.first())
        assertFalse(vm.state.value.loadingOlder)
    }

    @Test fun closeAsksTheHost() = runTest {
        val vm = viewModel()
        vm.onEvent(SearchEvent.Close)
        assertEquals(SearchEffect.Close, vm.effects.first())
    }
}
