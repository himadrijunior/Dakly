package cfd.invokeil.mail.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import cfd.invokeil.mail.MainActivity
import cfd.invokeil.mail.R
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.domain.NotificationAction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local notifications emitted by the sync engine (v1: no FCM — golden rule 8).
 * Per-account channels; actions Mark read / Trash run through the SAME
 * pending-action queue as UI actions (work offline).
 */
@Singleton
class Notifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: GeneralSettingsRepository,
    private val emailRepository: dagger.Lazy<EmailRepository>,
) {
    companion object {
        const val CHANNEL_NEW_MAIL_PREFIX = "new_mail_"
        const val CHANNEL_SEND_STATUS = "send_status"
        const val EXTRA_NOTIFICATION_ACTION = "dakly.notification_action"
        const val EXTRA_ACCOUNT_ID = "dakly.account_id"
        const val EXTRA_EMAIL_ID = "dakly.email_id"
        const val EXTRA_MAILBOX_ID = "dakly.mailbox_id"
    }

    fun ensureChannels(accountId: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_NEW_MAIL_PREFIX + accountId,
                context.getString(R.string.notif_channel_new_mail),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notif_channel_new_mail_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SEND_STATUS,
                context.getString(R.string.notif_channel_send_status),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notif_channel_send_status_desc) }
        )
    }

    private fun canPost(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Emits notifications for new unread inbox mail found during a sync round. */
    suspend fun notifyNewUnread(account: AccountEntity, emails: List<EmailEntity>) {
        val settings = settingsRepository.settings.value
        if (!settings.notifyEnabled || settings.notifyFor == cfd.invokeil.mail.core.datastore.NotifyScope.NONE) return
        if (!canPost()) return
        if (emails.isEmpty()) return
        ensureChannels(account.accountId)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val cap = 8
        emails.take(cap).forEach { email ->
            val preview = when (settings.notifyPreview) {
                cfd.invokeil.mail.core.datastore.NotifyPreview.SENDER_SUBJECT -> email.subject
                cfd.invokeil.mail.core.datastore.NotifyPreview.SENDER_ONLY -> "New mail"
                cfd.invokeil.mail.core.datastore.NotifyPreview.NONE -> "New mail"
            }
            val title = when (settings.notifyPreview) {
                cfd.invokeil.mail.core.datastore.NotifyPreview.NONE -> "New mail"
                else -> email.fromName ?: email.fromEmail ?: account.email
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_EMAIL_ID, email.id)
                putExtra(EXTRA_ACCOUNT_ID, account.accountId)
            }
            val open = PendingIntent.getActivity(
                context, email.id.hashCode(), openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val readIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_NOTIFICATION_ACTION, NotificationAction.MARK_READ.name)
                putExtra(EXTRA_EMAIL_ID, email.id)
                putExtra(EXTRA_ACCOUNT_ID, account.accountId)
            }
            val trashIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_NOTIFICATION_ACTION, NotificationAction.TRASH.name)
                putExtra(EXTRA_EMAIL_ID, email.id)
                putExtra(EXTRA_ACCOUNT_ID, account.accountId)
                putExtra(EXTRA_MAILBOX_ID, runBlocking { emailRepository.get().currentMailboxOf(email.id) })
            }
            val markRead = PendingIntent.getActivity(
                context, ("read" + email.id).hashCode(), readIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val trash = PendingIntent.getActivity(
                context, ("trash" + email.id).hashCode(), trashIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_NEW_MAIL_PREFIX + account.accountId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(preview ?: "New mail")
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.notif_action_mark_read), markRead)
                .addAction(0, context.getString(R.string.notif_action_trash), trash)
                .build()
            nm.notify(email.id.hashCode(), notif)
        }
    }

    /** Outbox failure notice (flow 4). */
    fun notifySendFailed(account: AccountEntity, subject: String, error: String) {
        if (!canPost()) return
        ensureChannels(account.accountId)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = PendingIntent.getActivity(
            context, 10, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_SEND_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Couldn't send \"$subject\"")
            .setContentText(error)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(("sendfail" + subject).hashCode(), notif)
    }
}
