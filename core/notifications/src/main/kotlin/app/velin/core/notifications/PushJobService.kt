package app.velin.core.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.util.concurrent.TimeUnit

/**
 * Upstream MainActivity.setupPushNotifications and PushNotificationService.kt: a persisted periodic job wakes the
 * process every 15 minutes with any network. No foreground service: between jobs the connection lasts only as long as
 * Android keeps the process.
 */
internal class PushJobs(private val context: Context) : PushNotifications.Jobs {
    private val scheduler get() = context.getSystemService(JobScheduler::class.java)
    private val component get() = ComponentName(context, PushJobService::class.java)

    /** Scheduling the same ID again would restart its period, so an existing job stays. */
    override fun schedule() {
        if (scheduler.getPendingJob(PERIODIC) != null) return
        scheduler.schedule(JobInfo.Builder(PERIODIC, component)
            .setPeriodic(TimeUnit.MINUTES.toMillis(15))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build())
    }

    override fun runNow() {
        schedule()
        scheduler.schedule(JobInfo.Builder(NOW, component).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
    }

    override fun cancel() {
        scheduler.cancel(PERIODIC)
        scheduler.cancel(NOW)
    }

    private companion object {
        const val PERIODIC = 0x7e1_0001
        const val NOW = 0x7e1_0002
    }
}

class PushJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val push = (application as? PushHost)?.push ?: return false
        push.runJob { jobFinished(params, false) }
        return true
    }

    /** The periodic job runs again in its next period. */
    override fun onStopJob(params: JobParameters): Boolean = false
}

/** BootBroadcastReceiver.kt: connect soon after boot instead of waiting for the next period. */
class PushBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        (context.applicationContext as? PushHost)?.push?.onBoot()
    }
}

/** MailNotificationActionReceiver.kt: mark read, archive or trash without opening the app. */
class NoticeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val request = MailNotifier.request(intent) ?: return
        val push = (context.applicationContext as? PushHost)?.push ?: return
        val pending = goAsync()
        push.act(request) { pending.finish() }
    }
}
