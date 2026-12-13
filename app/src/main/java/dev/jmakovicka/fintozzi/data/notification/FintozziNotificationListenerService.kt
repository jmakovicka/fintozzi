package dev.jmakovicka.fintozzi.data.notification

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Listens for posted system notifications, caches active notifications for template authoring,
 * and evaluates active [dev.jmakovicka.fintozzi.db.entities.NotificationTemplate] rules to
 * automatically record transactions.
 */
@AndroidEntryPoint
class FintozziNotificationListenerService : NotificationListenerService() {

    @Inject
    lateinit var notificationCache: NotificationCache

    @Inject
    lateinit var transactionProcessor: NotificationTransactionProcessor

    @Inject
    lateinit var transactionNotifier: NotificationTransactionNotifier

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected.set(true)
        Log.d(TAG, "onListenerConnected")
        notificationCache.clear()
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        for (sbn in active) {
            handleStatusBarNotification(sbn, processTemplates = false)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected.set(false)
        Log.d(TAG, "onListenerDisconnected")
        notificationCache.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return
        handleStatusBarNotification(sbn, processTemplates = true)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        notificationCache.remove(sbn.key)
    }

    override fun onDestroy() {
        isConnected.set(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handleStatusBarNotification(
        sbn: StatusBarNotification,
        processTemplates: Boolean,
    ) {
        val ownPackage = applicationContext.packageName
        if (sbn.packageName == ownPackage) return

        val captured = extractNotification(sbn) ?: return
        val existing = notificationCache.put(captured)

        if (!processTemplates) return
        if (existing != null && existing.body == captured.body) return

        serviceScope.launch {
            try {
                val created = transactionProcessor.processNotification(captured)
                if (created != null) {
                    transactionNotifier.notifyCreated(
                        processed = created,
                        senderTitle = captured.title,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process notification from ${captured.packageName}", e)
            }
        }
    }

    companion object {
        private const val TAG = "FintozziNotifListener"

        private val isConnected = AtomicBoolean(false)

        /** Whether the user has granted Notification Access to Fintozzi in system settings. */
        fun isAccessGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)

        /** Opens the Android Notification Access system settings screen. */
        fun openAccessSettings(context: Context) {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
            }
        }

        /**
         * Requests Android to rebind the notification listener if access is already granted and
         * the listener is not currently connected. Toggling the component enabled state recovers
         * OEM builds (such as HyperOS) that leave the listener unbound after an APK update even
         * while access remains granted.
         */
        fun requestRebindIfGranted(context: Context) {
            if (!isAccessGranted(context) || isConnected.get()) return
            val componentName = ComponentName(context, FintozziNotificationListenerService::class.java)
            val pm = context.packageManager
            try {
                pm.setComponentEnabledSetting(
                    componentName,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
                pm.setComponentEnabledSetting(
                    componentName,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to toggle notification listener component", e)
                try {
                    pm.setComponentEnabledSetting(
                        componentName,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                } catch (_: Exception) {
                }
            }
            try {
                requestRebind(componentName)
            } catch (e: Exception) {
                Log.e(TAG, "requestRebind failed", e)
            }
        }

        fun extractNotification(sbn: StatusBarNotification): CapturedNotification? {
            val notification = sbn.notification ?: return null
            val extras = notification.extras ?: return null
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val (combinedText, body) = NotificationCache.buildTextAndBody(
                title = title,
                text = text,
                bigText = bigText,
            )
            val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            return CapturedNotification(
                key = sbn.key,
                packageName = sbn.packageName,
                title = title,
                text = combinedText,
                body = body,
                isGroupSummary = isGroupSummary,
                postTimeMillis = sbn.postTime,
            )
        }
    }
}
