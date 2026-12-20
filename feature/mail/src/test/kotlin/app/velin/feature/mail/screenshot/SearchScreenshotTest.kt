package app.velin.feature.mail.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.feature.mail.search.SearchCoverageUi
import app.velin.feature.mail.search.SearchScreen
import app.velin.feature.mail.search.SearchUiState
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.temporal.ChronoUnit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Search in light and dark. Output: build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class SearchScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val partial = SearchCoverageUi(248, SampleMail.now.minus(30, ChronoUnit.DAYS), 0)

    private fun capture(name: String, content: @Composable () -> Unit) {
        var dark by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false, content = content) }
        for (theme in listOf("light", "dark")) {
            dark = theme == "dark"
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(1_000L)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$theme.png")
        }
    }

    @Test
    fun searchResults() = capture("search_results") {
        SearchScreen(SearchUiState(query = "trip", results = SampleMail.mails, coverage = partial), onEvent = {}, focusOnStart = false)
    }

    @Test
    fun searchStart() = capture("search_start") {
        SearchScreen(SearchUiState(coverage = SearchCoverageUi(120, null, 3)), onEvent = {}, focusOnStart = false)
    }

    @Test
    fun searchEmpty() = capture("search_empty") {
        SearchScreen(SearchUiState(query = "zebra", coverage = partial, loadingOlder = true), onEvent = {}, focusOnStart = false)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h800dp-xhdpi")
    fun searchResultsNarrow() = capture("search_results_narrow") {
        SearchScreen(SearchUiState(query = "trip", results = SampleMail.mails, coverage = SearchCoverageUi(812, null, 0)),
            onEvent = {}, focusOnStart = false)
    }
}
