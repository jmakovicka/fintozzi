package dev.jmakovicka.fintozzi.data.notification.specialization

import dev.jmakovicka.fintozzi.data.notification.CapturedNotification
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class NotificationSpecializationRegistryTest {

    private class FakeSpecialization(
        override val id: String,
        override val sortOrder: Int,
        override val supportedPackages: Set<String>,
    ) : NotificationSpecialization {
        override val titleRes: Int = 0
        override val summaryRes: Int = 0
        override fun parse(notification: CapturedNotification): SpecializedParsedTransaction =
            SpecializedParsedTransaction(amount = BigDecimal.ONE)
    }

    @Test
    fun `orders specializations by sortOrder then id and filters by package`() {
        val alpha = FakeSpecialization("alpha", sortOrder = 20, supportedPackages = setOf("com.shared"))
        val beta = FakeSpecialization("beta", sortOrder = 10, supportedPackages = setOf("com.shared"))
        val gamma = FakeSpecialization("gamma", sortOrder = 10, supportedPackages = setOf("com.other"))

        val registry = NotificationSpecializationRegistry(setOf(alpha, gamma, beta))

        assertEquals(listOf("beta", "gamma", "alpha"), registry.all.map { it.id })
        assertEquals(listOf("beta", "alpha"), registry.matchingPackage("com.shared").map { it.id })
        assertEquals(listOf("gamma"), registry.matchingPackage("com.other").map { it.id })
        assertTrue(registry.matchingPackage("com.unknown").isEmpty())
        assertEquals(beta, registry.byId("beta"))
        assertNull(registry.byId("missing"))
    }

    @Test
    fun `google wallet specialization matches Wallet and Google Pay packages`() {
        val walletSpec = GoogleWalletSpecialization()
        val registry = NotificationSpecializationRegistry(setOf(walletSpec))

        assertEquals(
            listOf(GoogleWalletSpecialization.ID),
            registry.matchingPackage("com.google.android.apps.walletnfcrel").map { it.id },
        )
        assertEquals(
            listOf(GoogleWalletSpecialization.ID),
            registry.matchingPackage("com.google.android.apps.nbu.paisa.user").map { it.id },
        )
        assertTrue(registry.matchingPackage("com.example.other").isEmpty())

        val parsed = walletSpec.parse(
            CapturedNotification(
                key = "k1",
                packageName = "com.google.android.apps.walletnfcrel",
                title = "SILPO",
                text = "UAH198.00 with Visa PrivatBank ••6810",
                body = "SILPO UAH198.00 with Visa PrivatBank ••6810",
                isGroupSummary = false,
                postTimeMillis = 1_000L,
            ),
        )
        assertEquals(BigDecimal("198.00"), parsed?.amount)
        assertEquals("UAH", parsed?.currencyCode)
        assertEquals("6810", parsed?.accountHint?.cardLast4)
        assertEquals("Visa PrivatBank ••6810", parsed?.accountHint?.accountLabel)
        assertEquals("SILPO", parsed?.payeeName)
        assertNull(parsed?.note)
    }
}
