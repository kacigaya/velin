package app.velin.settings

import android.content.Context
import androidx.core.content.edit
import app.kit.update.UpdateController
import app.kit.update.UpdateSource
import app.velin.BuildConfig
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The in-app update check against the GitHub releases, and the user's choice to run it at launch. */
class UpdateStore(context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val auto = MutableStateFlow(prefs.getBoolean(AUTO_CHECK, true))
    val autoCheck: StateFlow<Boolean> = auto.asStateFlow()

    val controller = UpdateController(
        context = context,
        scope = MainScope(),
        source = UpdateSource("kacigaya", "velin", userAgent = "Velin/${BuildConfig.VERSION_NAME}", sumsName = "SHA256SUMS") {
            "velin-v$it.apk"
        },
        currentVersion = BuildConfig.VERSION_NAME,
    )

    fun setAutoCheck(enabled: Boolean) {
        auto.value = enabled
        prefs.edit { putBoolean(AUTO_CHECK, enabled) }
    }

    fun checkAtLaunch() {
        if (auto.value) controller.check()
    }

    private companion object {
        const val AUTO_CHECK = "auto_check"
    }
}
