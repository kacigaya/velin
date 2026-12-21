package app.velin

import android.app.Application
import app.velin.core.data.VelinBackend
import app.velin.core.domain.AuthRepository
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailboxRepository
import app.velin.core.notifications.PushHost
import app.velin.core.notifications.PushNotifications
import app.velin.core.domain.SettingsRepository
import app.velin.navigation.AppGraph
import app.velin.settings.AppearanceStore
import app.velin.settings.UpdateStore
import kotlinx.coroutines.MainScope

/** Owns the single backend instance for the process. */
class VelinApplication : Application(), AppGraph, PushHost {
    private val backend: VelinBackend by lazy { VelinBackend(this, pushIdentifier = { push.identifier(it) }) }
    override val push: PushNotifications by lazy { PushNotifications(this, backend.push) }
    override val auth: AuthRepository get() = backend.auth
    override val mailbox: MailboxRepository get() = backend.mailbox
    override val mail: MailRepository get() = backend.mail
    override val settings: SettingsRepository get() = backend.settings
    override val scope = MainScope()
    val appearance by lazy { AppearanceStore(this) }
    val updates by lazy { UpdateStore(this) }
}
