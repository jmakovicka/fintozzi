package dev.jmakovicka.fintozzi.data.scheduled

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.repository.PostedScheduledTransaction
import dev.jmakovicka.fintozzi.data.repository.ScheduledExecutionReport
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts Android notifications for automatically executed scheduled transactions and caught-up
 * missed transactions, honoring runtime notification permissions on API 33+.
 */
@Singleton
class ScheduledTransactionNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun notifyExecutionReport(report: ScheduledExecutionReport) {
        val normalItems = report.normalNotifiable
        val restoredCount = report.restoredNotifiableCount
        if (normalItems.isEmpty() && restoredCount <= 0) return
        if (!canPostNotifications()) return

        ensureChannels()

        for (item in normalItems) {
            postSingleTransactionNotification(item)
        }
        if (restoredCount > 0) {
            postRestoredSummaryNotification(restoredCount)
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val transactionsChannel = NotificationChannel(
            CHANNEL_TRANSACTIONS,
            context.getString(R.string.scheduled_notification_channel_transactions_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.scheduled_notification_channel_transactions_description)
        }
        val restoredChannel = NotificationChannel(
            CHANNEL_RESTORED,
            context.getString(R.string.scheduled_notification_channel_restored_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.scheduled_notification_channel_restored_description)
        }
        manager.createNotificationChannel(transactionsChannel)
        manager.createNotificationChannel(restoredChannel)
    }

    private fun postSingleTransactionNotification(item: PostedScheduledTransaction) {
        val summary = item.summary
        val isTransfer = summary?.isTransfer == true
        val title = context.getString(
            if (isTransfer) {
                R.string.scheduled_notification_posted_transfer_title
            } else {
                R.string.scheduled_notification_posted_title
            },
        )
        val body = if (summary != null) {
            val detail = when {
                summary.isTransfer -> BlotterFormatting.formatTransferTitle(
                    summary.fromAccountTitle,
                    summary.toAccountTitle.orEmpty(),
                )
                summary.isSplit -> BlotterFormatting.formatSplitTitle(
                    payeeTitle = summary.payeeTitle,
                    note = summary.note,
                )
                else -> listOfNotNull(
                    summary.categoryTitle,
                    summary.payeeTitle,
                    summary.note,
                ).firstOrNull()
            }
            if (!detail.isNullOrBlank()) {
                if (summary.isTransfer) {
                    context.getString(
                        R.string.scheduled_notification_posted_body_simple,
                        detail,
                        summary.formattedAmount,
                    )
                } else {
                    context.getString(
                        R.string.scheduled_notification_posted_body_with_detail,
                        summary.fromAccountTitle,
                        detail,
                        summary.formattedAmount,
                    )
                }
            } else {
                context.getString(
                    R.string.scheduled_notification_posted_body_simple,
                    summary.fromAccountTitle,
                    summary.formattedAmount,
                )
            }
        } else {
            title
        }

        val intent = ScheduledNotificationDeepLink.createOpenPostedTransactionIntent(
            context = context,
            transactionId = item.createdTransactionId,
        )
        val notificationId = TRANSACTION_NOTIFICATION_BASE_ID +
            (item.createdTransactionId.value and 0x3FFF_FFFFL).toInt()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSACTIONS)
            .setSmallIcon(R.drawable.ic_notification_scheduled)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        try {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    private fun postRestoredSummaryNotification(restoredCount: Int) {
        val title = context.getString(R.string.scheduled_notification_restored_title)
        val body = context.resources.getQuantityString(
            R.plurals.scheduled_notification_restored_body,
            restoredCount,
            restoredCount,
        )
        val intent = ScheduledNotificationDeepLink.createOpenRestoredTransactionsIntent(context)
        val pendingIntent = PendingIntent.getActivity(
            context,
            RESTORED_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_RESTORED)
            .setSmallIcon(R.drawable.ic_notification_scheduled)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        try {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(RESTORED_NOTIFICATION_ID, notification)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val CHANNEL_TRANSACTIONS = "scheduled_transactions"
        const val CHANNEL_RESTORED = "restored_scheduled_transactions"
        private const val RESTORED_NOTIFICATION_ID = 99_999
        private const val TRANSACTION_NOTIFICATION_BASE_ID = 100_000
    }
}
