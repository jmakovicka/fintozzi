package dev.jmakovicka.fintozzi.data.notification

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
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationDeepLink
import dev.jmakovicka.fintozzi.db.entities.Amount
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts confirmation notifications whenever a notification template automatically creates a
 * transaction. Tapping the notification opens the created transaction in the editor.
 */
@Singleton
class NotificationTransactionNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun notifyCreated(
        processed: ProcessedNotificationTransaction,
        senderTitle: String,
    ) {
        if (!canPostNotifications()) return
        ensureChannel()

        val tx = processed.transaction
        val isForeign = processed.originalCurrency != null
        val useToLeg = !isForeign &&
            tx.toAccountId != null &&
            tx.fromAmount == Amount.ZERO &&
            processed.toCurrency != null
        val displayAmount = when {
            isForeign -> tx.originalFromAmount
            useToLeg -> tx.toAmount
            else -> tx.fromAmount
        }
        val displayCurrency = when {
            isForeign -> processed.originalCurrency
            useToLeg -> processed.toCurrency
            else -> processed.fromCurrency
        }
        val formattedAmount = MoneyFormatter.formatAmount(
            amount = displayAmount,
            currency = displayCurrency,
            addPlus = displayAmount.isPositive,
        )

        val titleRes = processed.specialization?.createdNotificationTitleRes
            ?: R.string.notification_template_created_title
        val title = context.getString(
            titleRes,
            formattedAmount,
        )

        val detail = listOfNotNull(
            processed.payeeTitle?.takeIf(String::isNotBlank),
            processed.template?.description?.takeIf(String::isNotBlank),
            senderTitle.takeIf(String::isNotBlank),
        ).firstOrNull()

        val body = if (detail != null) {
            context.getString(
                R.string.notification_template_created_body_with_detail,
                processed.fromAccount.title,
                detail,
            )
        } else {
            processed.fromAccount.title
        }

        val intent = ScheduledNotificationDeepLink.createOpenPostedTransactionIntent(
            context = context,
            transactionId = tx.id,
        )
        val notificationId = NOTIFICATION_BASE_ID + (tx.id.value and 0x1FFF_FFFFL).toInt()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_scheduled)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        try {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: Exception) {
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

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_template_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_template_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "notification_template_transactions"
        private const val NOTIFICATION_BASE_ID = 200_000
    }
}
