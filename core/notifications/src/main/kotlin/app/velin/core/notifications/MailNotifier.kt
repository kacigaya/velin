package app.velin.core.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.velin.core.domain.*

/** A notification tap: open [conversation] ("list/element") of [account], or only the app when it is null. */
data class OpenMail(val account: String, val conversation: String?)
internal data class NoticeRequest(val account: String, val mail: MailId, val action: NoticeAction)

/**
 * Upstream LocalNotificationsFacade.kt:71-185. One notification per mail, tagged with the mail ID so it can be
 * removed when the mail is read elsewhere, and one summary per account. The lock screen shows only "New mail".
 */
internal class MailNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannel() = manager.createNotificationChannel(
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.push_channel_name))
            .setDescription(context.getString(R.string.push_channel_description))
            .build())

    val blocked: Boolean get() = !manager.areNotificationsEnabled() ||
        Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Mails with a notification now. */
    fun shown(account: String): List<MailId> = active(account).mapNotNull { mailOf(account, it) }

    fun show(account: String, recipient: String, mail: MailId?, notice: MailNotice?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val tag = tag(account, mail)
        val generic = context.getString(R.string.push_new_mail)
        val title = notice?.sender?.let { it.name.ifBlank { it.address } } ?: generic
        val text = notice?.subject?.ifBlank { context.getString(R.string.push_no_subject) }
        val public = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.push_mail)
            .setContentTitle(generic)
            .build()
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.push_mail)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(recipient.ifEmpty { null })
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .setGroup(GROUP + account)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(openIntent(tag, account, notice?.conversation))
        text?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
        if (mail != null) {
            builder.addAction(R.drawable.push_mark_email_read, context.getString(R.string.push_action_read), actionIntent(tag, account, mail, NoticeAction.MarkRead))
            builder.addAction(R.drawable.push_archive, context.getString(R.string.push_action_archive), actionIntent(tag, account, mail, NoticeAction.Archive))
            builder.addAction(R.drawable.push_delete, context.getString(R.string.push_action_trash), actionIntent(tag, account, mail, NoticeAction.Trash))
        }
        manager.notify(tag, ID, builder.build())
        manager.notify(SUMMARY + account, ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.push_mail)
            .setContentTitle(generic)
            .setSubText(recipient.ifEmpty { null })
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .setGroup(GROUP + account)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(openIntent(SUMMARY + account, account, null))
            .build())
    }

    fun cancel(account: String, mail: MailId) {
        val tag = tag(account, mail)
        manager.cancel(tag, ID)
        // LocalNotificationsFacade.kt dismissNotifications: the list may still hold the cancelled notification.
        if (active(account).none { it.startsWith(PREFIX) && it != tag }) manager.cancel(SUMMARY + account, ID)
    }

    fun cancelAccount(account: String) = active(account).forEach { manager.cancel(it, ID) }

    private fun active(account: String): List<String> = context.getSystemService(NotificationManager::class.java)
        .activeNotifications.mapNotNull { it.tag }
        .filter { it.startsWith("$PREFIX$account:") || it == SUMMARY + account }

    private fun mailOf(account: String, tag: String): MailId? {
        val parts = tag.removePrefix("$PREFIX$account:").split('/')
        return if (parts.size == 2) mailId(parts[0], parts[1]) else null
    }

    private fun openIntent(tag: String, account: String, conversation: ConversationId?): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.action = ACTION_OPEN
        intent.data = Uri.fromParts(SCHEME, tag, null)
        intent.putExtra(EXTRA_ACCOUNT, account)
        conversation?.let { intent.putExtra(EXTRA_CONVERSATION, "${it.value.list.value}/${it.value.element.value}") }
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun actionIntent(tag: String, account: String, mail: MailId, action: NoticeAction): PendingIntent {
        val intent = Intent(context, NoticeActionReceiver::class.java)
            .setAction(ACTION_PREFIX + action.name)
            .setData(Uri.fromParts(SCHEME, tag, null))
            .putExtra(EXTRA_ACCOUNT, account)
            .putExtra(EXTRA_LIST, mail.value.list.value)
            .putExtra(EXTRA_ELEMENT, mail.value.element.value)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val CHANNEL = "mail"
        private const val ID = 1
        private const val PREFIX = "mail:"
        private const val SUMMARY = "summary:"
        private const val GROUP = "app.velin.mail."
        private const val SCHEME = "velin-push"
        private const val ACTION_OPEN = "app.velin.action.OPEN_MAIL"
        private const val ACTION_PREFIX = "app.velin.action.MAIL_"
        private const val EXTRA_ACCOUNT = "app.velin.extra.ACCOUNT"
        private const val EXTRA_CONVERSATION = "app.velin.extra.CONVERSATION"
        private const val EXTRA_LIST = "app.velin.extra.LIST"
        private const val EXTRA_ELEMENT = "app.velin.extra.ELEMENT"
        private val generatedId = Regex("[A-Za-z0-9_-]{1,64}")

        fun tag(account: String, mail: MailId?): String =
            PREFIX + account + ":" + (mail?.let { "${it.value.list.value}/${it.value.element.value}" } ?: "new")

        /** MainActivity is exported, so any app can send this intent. Only well-formed IDs pass. */
        fun openedMail(intent: Intent?): OpenMail? {
            if (intent?.action != ACTION_OPEN) return null
            val account = intent.getStringExtra(EXTRA_ACCOUNT)?.takeIf { it.matches(generatedId) } ?: return null
            val conversation = intent.getStringExtra(EXTRA_CONVERSATION)
                ?.takeIf { it.split('/').let { parts -> parts.size == 2 && parts.all { part -> part.matches(generatedId) } } }
            return OpenMail(account, conversation)
        }

        fun request(intent: Intent): NoticeRequest? {
            val action = NoticeAction.entries.firstOrNull { intent.action == ACTION_PREFIX + it.name } ?: return null
            val account = intent.getStringExtra(EXTRA_ACCOUNT)?.takeIf { it.matches(generatedId) } ?: return null
            val mail = mailId(intent.getStringExtra(EXTRA_LIST), intent.getStringExtra(EXTRA_ELEMENT)) ?: return null
            return NoticeRequest(account, mail, action)
        }

        private fun mailId(list: String?, element: String?): MailId? =
            if (list?.matches(generatedId) == true && element?.matches(generatedId) == true)
                MailId(EntityId(ListId(list), ElementId(element))) else null
    }
}
