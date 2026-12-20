package app.velin.settings

import app.kit.theme.ThemeMode
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppearanceStoreTest {
    @Test
    fun savedChoiceSurvivesANewStore() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(Appearance(), AppearanceStore(context).appearance.value)
        val chosen = Appearance(ThemeMode.Dark, wallpaperColors = false)
        AppearanceStore(context).update(chosen)
        assertEquals(chosen, AppearanceStore(context).appearance.value)
    }
}
