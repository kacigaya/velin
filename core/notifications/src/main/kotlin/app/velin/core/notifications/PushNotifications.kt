package app.velin.core.notifications

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import androidx.core.content.edit
import app.velin.core.domain.*
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Implemented by the Application. Services and receivers find the process-wide [PushNotifications] here. */
interface PushHost {
    val push: PushNotifications
}

/**
 * Upstream PushNotificationService.kt, TutanotaNotificationsHandler.kt and NativePushServiceApp.ts register(). One
 * instance per process. The SSE connection lives as long as the process; [PushJobService] wakes the process
 * periodically and after boot. Nothing here logs; mail content stays in memory and in the system notification.
 */
class PushNotifications internal constructor(
    private val context: Context,
    private val repository: PushRepository,
    private val store: PushStore,
    private val server: PushServer,
    private val notifier: MailNotifier,
    private val scope: CoroutineScope,
    private val jobs: Jobs,
    private val hasNetwork: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context, repository: PushRepository) : this(
        context.applicationContext, repository,
        PushStore(File(context.applicationContext.noBackupFilesDir, "push.v1"), PushKey::get),
        OkHttpPushServer(), MailNotifier(context.applicationContext),
        CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
        PushJobs(context.applicationContext),
        { context.applicationContext.getSystemService(ConnectivityManager::class.java).activeNetwork != null },
    )

    /** Background wake-ups. [PushJobs] uses JobScheduler. */
    internal interface Jobs {
        fun schedule()
        fun runNow()
        fun cancel()
    }

    private val prefs = context.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val enabledState = MutableStateFlow(prefs.getBoolean(ENABLED, true))
    /** The Settings switch. On by default, as upstream. */
    val enabled: StateFlow<Boolean> = enabledState.asStateFlow()
    private val openState = MutableStateFlow<OpenMail?>(null)
    /** The last notification tap that the app has not handled yet. */
    val openRequests: StateFlow<OpenMail?> = openState.asStateFlow()
    /** True after the app asked for the notification permission once. */
    var permissionAsked: Boolean
        get() = prefs.getBoolean(ASKED, false)
        set(value) { prefs.edit { putBoolean(ASKED, value) } }
    /** True when Android does not show Velin's notifications. */
    val blocked: Boolean get() = notifier.blocked

    private val checks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val downloads = Channel<Unit>(Channel.CONFLATED)
    private val registering = Mutex()
    private val forgets = ConcurrentHashMap<String, Int>()
    @Volatile private var accounts: List<AccountId> = emptyList()
    private var started = false

    private val sse = SseClient(scope, server, ORIGIN, object : SseClient.Listener {
        /** TutanotaNotificationsHandler.kt:77-88. Velin has no alarms to reset, so an old cursor is only dropped. */
        override fun onConnecting(): Boolean {
            val now = clock()
            store.update { state ->
                when {
                    state.lastCheckMillis == 0L -> state.copy(lastCheckMillis = now)
                    now - state.lastCheckMillis > MISSED_TTL -> state.copy(lastProcessed = null, lastCheckMillis = now)
                    else -> state
                }
            }
            return enabledState.value
        }
        override fun onEstablished() { downloads.trySend(Unit) }
        override fun onLine(line: SseLine) {
            when (line) {
                is SseLine.Timeout -> store.update { it.copy(timeoutSeconds = line.seconds) }
                SseLine.Notification -> downloads.trySend(Unit)
                else -> {}
            }
        }
        override fun onUnauthorized(target: SseTarget) { target.users.firstOrNull()?.let(::forget) }
        override fun onStopped() { checks.tryEmit(Unit) }
    }, hasNetwork, { store.read().timeoutSeconds }, io = io)

    /** Idempotent. The activity, the job and the boot receiver call it. */
    fun start() {
        synchronized(this) {
            if (!started) {
                started = true
                notifier.createChannel()
                scope.launch { repository.accounts.collect { accounts = it; survive { register() } } }
                scope.launch { repository.removedAccounts.collect { survive { forget(it.value.value) } } }
                scope.launch { repository.changedMails.collect { (account, mail) -> survive { recheck(account, mail) } } }
                scope.launch { while (true) { downloads.receive(); survive { download() }; checks.tryEmit(Unit) } }
                scope.launch {
                    enabledState.collect { enabled ->
                        survive { if (enabled) register() else refresh() }
                    }
                }
                watchNetwork()
            }
        }
        scope.launch { register() }
    }

    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean(ENABLED, value) }
        enabledState.value = value
    }

    /** Reads a notification tap from an activity intent. */
    fun open(intent: Intent?) { MailNotifier.openedMail(intent)?.let { openState.value = it } }
    fun opened() { openState.value = null }

    /**
     * This device's identifier, for the session delete on sign-out. Upstream always sends it, so a sign-out during
     * registration still deletes the identifier on the server. Reads the encrypted store.
     */
    fun identifier(): String? = store.read().identifier

    /** PushJobService: connect if needed, check for missed mail once, then [finish]. */
    internal fun runJob(finish: () -> Unit) {
        start()
        scope.launch {
            try {
                register()
                val state = store.read()
                if (!enabledState.value || state.users.isEmpty()) return@launch
                withTimeoutOrNull(JOB_LIMIT) {
                    val checked = async(start = CoroutineStart.UNDISPATCHED) { checks.first() }
                    sse.networkAvailable()
                    downloads.trySend(Unit)
                    checked.await()
                }
            } finally { finish() }
        }
    }

    internal fun onBoot() { if (enabledState.value) jobs.runNow() }

    /** MailNotificationActionReceiver.kt. The notification goes away only when the action succeeded. */
    internal fun act(request: NoticeRequest, done: () -> Unit) {
        scope.launch {
            try {
                val result = withTimeoutOrNull(ACTION_LIMIT) {
                    repository.act(AccountId(ElementId(request.account)), request.mail, request.action)
                }
                if (result is Outcome.Success) notifier.cancel(request.account, request.mail)
            } finally { done() }
        }
    }

    /**
     * NativePushServiceApp.ts:48-60: each signed-in account registers once. A failure retries at the next start. A
     * sign-out or other [forget] of that account during the call drops its result, and the next call registers again.
     */
    private suspend fun register() = registering.withLock {
        for (account in accounts) {
            if (!enabledState.value || account.value.value in store.read().users) continue
            val forgot = forgets[account.value.value]
            val state = store.update { it.copy(identifier = it.identifier ?: newIdentifier()) }
            if (repository.register(account, state.identifier!!) is Outcome.Success && account in repository.accounts.first()) {
                store.update { if (forgets[account.value.value] != forgot) it else it.copy(users = it.users + account.value.value) }
            }
        }
        refresh()
    }

    private fun refresh() {
        val state = store.read()
        if (enabledState.value && state.identifier != null && state.users.isNotEmpty()) {
            jobs.schedule()
            sse.connect(SseTarget(state.identifier, state.users))
        } else {
            jobs.cancel()
            sse.disconnect()
        }
    }

    /** TutanotaNotificationsHandler.kt:358-368: a refused user, a sign-out or a removed account. */
    private fun forget(user: String) {
        forgets.merge(user, 1, Int::plus)
        store.update { it.copy(users = it.users - user) }
        notifier.cancelAccount(user)
        refresh()
    }

    /** TutanotaNotificationsHandler.kt:90-151: three tries; a suspension waits and does not count. */
    private suspend fun download() {
        val state = store.read()
        val identifier = state.identifier ?: return
        val user = state.users.firstOrNull() ?: return
        if (!enabledState.value) return
        var tries = 3
        var waits = 3
        while (tries > 0) {
            when (val result = withContext(io) {
                server.missed(SseProtocol.missedUrl(ORIGIN, identifier), user, state.lastProcessed)
            }) {
                is MissedResult.Found -> {
                    val missed = try { SseProtocol.parseMissed(result.json) } catch (_: Exception) { return }
                    show(missed)
                    store.update { it.copy(lastProcessed = missed.lastProcessed ?: it.lastProcessed, lastCheckMillis = clock()) }
                    return
                }
                MissedResult.None -> { store.update { it.copy(lastCheckMillis = clock()) }; return }
                MissedResult.Unauthorized -> { forget(user); return }
                is MissedResult.Suspended -> { if (--waits < 0) return; delay((result.seconds + 1) * 1000) }
                MissedResult.Failed -> tries--
                MissedResult.Rejected -> return
            }
        }
    }

    /**
     * TutanotaNotificationsHandler.kt:246-339 and LocalNotificationsFacade.sendEmailNotifications. Without metadata the
     * notification says only "New mail", as upstream. Velin skips mail that is already read, gone, or in Trash or
     * Archive. Only the new mails are checked here; [recheck] removes notifications of mail read since.
     */
    private suspend fun show(missed: MissedNotification) {
        val users = store.read().users
        for ((user, mails) in missed.mails.filter { it.user in users }.groupBy { it.user }) {
            val ids = mails.mapNotNull { it.mail }.distinct()
            when (val result = if (ids.isEmpty()) Outcome.Success(emptyList()) else repository.notices(AccountId(ElementId(user)), ids)) {
                is Outcome.Success -> {
                    val notices = result.value.associateBy { it.id }
                    val shown = notifier.shown(user)
                    mails.forEach { mail ->
                        val notice = mail.mail?.let { notices[it] }
                        when {
                            mail.mail == null -> notifier.show(user, mail.address, null, null)
                            notice?.wanted == true -> notifier.show(user, mail.address, mail.mail, notice)
                            mail.mail in shown -> notifier.cancel(user, mail.mail)
                        }
                    }
                }
                is Outcome.Failed -> mails.forEach { notifier.show(user, it.address, it.mail, null) }
            }
        }
    }

    /** A mail read, deleted, or moved to Trash or Archive in the open app loses its notification. */
    private suspend fun recheck(account: AccountId, mail: MailId) {
        if (mail !in notifier.shown(account.value.value)) return
        val result = repository.notices(account, listOf(mail))
        if (result is Outcome.Success && result.value.none { it.id == mail && it.wanted }) notifier.cancel(account.value.value, mail)
    }

    private val MailNotice.wanted get() = unread && !trashedOrArchived

    /** NetworkObserver.kt: a returning network restarts a stopped connection. */
    private fun watchNetwork() {
        context.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { sse.networkAvailable() }
        })
    }

    private suspend fun survive(block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    private fun newIdentifier(): String = Base64.getEncoder().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

    internal companion object {
        const val ORIGIN = "https://app.tuta.com"
        private const val ENABLED = "enabled"
        private const val ASKED = "permission_asked"
        private val MISSED_TTL = TimeUnit.DAYS.toMillis(30)
        private val JOB_LIMIT = TimeUnit.MINUTES.toMillis(2)
        private val ACTION_LIMIT = TimeUnit.SECONDS.toMillis(9)
    }
}
