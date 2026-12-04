package dev.jmakovicka.fintozzi.data.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class NotificationCacheTest {

    @Test
    fun `sorts notifications newest first and returns previous entry on update`() {
        val cache = NotificationCache()
        val older = CapturedNotification(
            key = "k1",
            packageName = "com.bank",
            title = "Bank",
            text = "Spent 10",
            body = "Bank Spent 10",
            isGroupSummary = false,
            postTimeMillis = 1_000L,
        )
        val newer = CapturedNotification(
            key = "k2",
            packageName = "com.bank",
            title = "Bank",
            text = "Spent 20",
            body = "Bank Spent 20",
            isGroupSummary = false,
            postTimeMillis = 2_000L,
        )

        assertNull(cache.put(older))
        assertNull(cache.put(newer))
        assertEquals(listOf("k2", "k1"), cache.notifications.value.map { it.key })

        val updatedOlder = older.copy(body = "Bank Spent 15", postTimeMillis = 3_000L)
        assertEquals(older, cache.put(updatedOlder))
        assertEquals(listOf("k1", "k2"), cache.notifications.value.map { it.key })

        cache.remove("k1")
        assertEquals(listOf("k2"), cache.notifications.value.map { it.key })

        cache.clear()
        assertEquals(emptyList<CapturedNotification>(), cache.notifications.value)
    }

    @Test
    fun `buildTextAndBody deduplicates identical text and bigText`() {
        assertEquals(
            "Paid 42.00" to "Bank Paid 42.00",
            NotificationCache.buildTextAndBody("Bank", "Paid 42.00", "Paid 42.00"),
        )
        assertEquals(
            "Paid 42.00 at Coffee Bar" to "Bank Paid 42.00 at Coffee Bar",
            NotificationCache.buildTextAndBody("Bank", "Paid 42.00", "at Coffee Bar"),
        )
        assertEquals(
            "Full big text" to "Bank Full big text",
            NotificationCache.buildTextAndBody("Bank", null, "Full big text"),
        )
    }
}
