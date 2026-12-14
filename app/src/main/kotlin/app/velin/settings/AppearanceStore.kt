package app.velin.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

data class Appearance(val theme: ThemeMode = ThemeMode.System, val wallpaperColors: Boolean = true)

/** Theme choices, saved on the device. They hold no account data. */
class AppearanceStore(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(
        Appearance(
            theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString(THEME, null) } ?: ThemeMode.System,
            wallpaperColors = prefs.getBoolean(WALLPAPER_COLORS, true),
        ),
    )
    val appearance: StateFlow<Appearance> = current.asStateFlow()

    fun update(appearance: Appearance) {
        current.value = appearance
        prefs.edit {
            putString(THEME, appearance.theme.name)
            putBoolean(WALLPAPER_COLORS, appearance.wallpaperColors)
        }
    }

    private companion object {
        const val THEME = "theme"
        const val WALLPAPER_COLORS = "wallpaper_colors"
    }
}
