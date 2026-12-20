package app.velin.settings

import android.content.Context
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

    @Test
    fun choiceSavedByEarlierVersionsIsKept() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
            .putString("theme", "Light").putBoolean("wallpaper_colors", false).commit()
        assertEquals(Appearance(ThemeMode.Light, wallpaperColors = false), AppearanceStore(context).appearance.value)
    }
}
