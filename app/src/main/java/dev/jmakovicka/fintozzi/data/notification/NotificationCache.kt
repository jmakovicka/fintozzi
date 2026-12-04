package dev.jmakovicka.fintozzi.data.notification

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class CapturedNotification(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val body: String,
    val isGroupSummary: Boolean,
    val postTimeMillis: Long,
)

/**
 * In-memory cache of currently active status-bar notifications observed by
 * [FintozziNotificationListenerService]. Used both for deduplicating identical updates
 * and for the Active Notifications inspector screen.
 */
@Singleton
class NotificationCache @Inject constructor() {

    private val entries = ConcurrentHashMap<String, CapturedNotification>()
    private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
    val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

    /**
     * Stores [notification] keyed by [CapturedNotification.key] and returns any previous
     * entry for the same key.
     */
    fun put(notification: CapturedNotification): CapturedNotification? {
        val previous = entries.put(notification.key, notification)
        publishSnapshot()
        return previous
    }

    fun remove(key: String) {
        if (entries.remove(key) != null) {
            publishSnapshot()
        }
    }

    fun clear() {
        if (entries.isNotEmpty()) {
            entries.clear()
            publishSnapshot()
        }
    }

    private fun publishSnapshot() {
        _notifications.value = entries.values.sortedWith(
            compareByDescending<CapturedNotification> { it.postTimeMillis }
                .thenBy { it.key },
        )
    }

    companion object {
        /**
         * Combines Android notification extras into `(text, body)` matching financisto-holo:
         * appends `bigText` after `text` if distinct, and prefixes `title` onto `body`.
         */
        fun buildTextAndBody(
            title: String,
            text: String?,
            bigText: String?,
        ): Pair<String, String> {
            val cleanText = text.orEmpty()
            val cleanBigText = bigText.orEmpty()
            val combinedText = when {
                cleanBigText.isEmpty() || cleanBigText == cleanText -> cleanText
                cleanText.isEmpty() -> cleanBigText
                else -> "$cleanText $cleanBigText"
            }
            val body = "$title $combinedText"
            return combinedText to body
        }
    }
}
