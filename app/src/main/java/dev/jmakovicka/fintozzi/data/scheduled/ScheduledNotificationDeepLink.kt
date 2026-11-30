package dev.jmakovicka.fintozzi.data.scheduled

import android.content.Context
import android.content.Intent
import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.MainActivity
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.blotter.api.MassOperationsNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey

/**
 * Intent contract for deep-linking from scheduled-transaction notifications into [MainActivity].
 */
object ScheduledNotificationDeepLink {

    const val ACTION_OPEN_POSTED_TRANSACTION =
        "dev.jmakovicka.fintozzi.action.OPEN_POSTED_SCHEDULED_TRANSACTION"
    const val ACTION_OPEN_RESTORED_TRANSACTIONS =
        "dev.jmakovicka.fintozzi.action.OPEN_RESTORED_SCHEDULED_TRANSACTIONS"

    const val EXTRA_TRANSACTION_ID = "dev.jmakovicka.fintozzi.extra.TRANSACTION_ID"

    fun createOpenPostedTransactionIntent(
        context: Context,
        transactionId: TransactionId,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_POSTED_TRANSACTION
        putExtra(EXTRA_TRANSACTION_ID, transactionId.value)
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    fun createOpenRestoredTransactionsIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_RESTORED_TRANSACTIONS
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

    fun resolveNavKey(intent: Intent?): NavKey? {
        val action = intent?.action ?: return null
        return when (action) {
            ACTION_OPEN_POSTED_TRANSACTION -> {
                val txId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                if (txId > 0L) TransactionEditNavKey(transactionId = txId) else null
            }
            ACTION_OPEN_RESTORED_TRANSACTIONS -> {
                MassOperationsNavKey.from(
                    criteria = BlotterFilterCriteria(statuses = setOf(TransactionStatus.RESTORED)),
                )
            }
            else -> null
        }
    }
}
