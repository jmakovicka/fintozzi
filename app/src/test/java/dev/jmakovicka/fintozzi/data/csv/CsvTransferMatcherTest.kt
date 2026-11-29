package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class CsvTransferMatcherTest {

    private val utc = TimeZone.UTC
    private val checkingId = AccountId(1L)
    private val savingsId = AccountId(2L)
    private val walletId = AccountId(3L)

    private fun instant(
        day: Int = 15,
        hour: Int = 10,
        minute: Int = 0,
        second: Int = 0,
        millis: Long = 0L,
    ): Instant = LocalDateTime(
        LocalDate(2026, 3, day),
        LocalTime(hour, minute, second),
    ).toInstant(utc) + millis.milliseconds

    private fun csvRow(
        rowNumber: Int = 2,
        datetime: Instant = instant(),
        fromAmount: Long = -500_00L,
        payeeTitle: String? = null,
        originalFromAmount: Long = 0L,
        originalCurrencyName: String? = null,
        note: String? = null,
        status: TransactionStatus = TransactionStatus.UNRECONCILED,
    ) = ParsedCsvTransaction(
        rowNumber = rowNumber,
        datetime = datetime,
        fromAmount = Amount(fromAmount),
        originalFromAmount = Amount(originalFromAmount),
        originalCurrencyName = originalCurrencyName,
        categoryPath = emptyList(),
        payeeTitle = payeeTitle,
        projectTitle = null,
        note = note,
        status = status,
    )

    private fun existingTx(
        id: Long = 10L,
        fromAccountId: AccountId = savingsId,
        toAccountId: AccountId? = null,
        fromAmount: Long = 500_00L,
        datetime: Instant = instant(),
        type: TransactionType = TransactionType.REGULAR,
        isSplitParent: Boolean = false,
        parentId: TransactionId? = null,
        payeeId: PayeeId? = null,
        categoryId: CategoryId? = null,
        projectId: ProjectId? = null,
        note: String? = null,
        status: TransactionStatus = TransactionStatus.UNRECONCILED,
        originalCurrencyId: CurrencyId? = null,
        originalFromAmount: Long = 0L,
    ) = Transaction(
        id = TransactionId(id),
        fromAccountId = fromAccountId,
        toAccountId = toAccountId,
        categoryId = categoryId,
        projectId = projectId,
        note = note,
        fromAmount = Amount(fromAmount),
        toAmount = if (toAccountId != null) Amount(-fromAmount) else Amount.ZERO,
        datetime = datetime,
        type = type,
        isSplitParent = isSplitParent,
        status = status,
        payeeId = payeeId,
        parentId = parentId,
        originalCurrencyId = originalCurrencyId,
        originalFromAmount = Amount(originalFromAmount),
    )

    @Test
    fun `matches unique opposite-amount same-second transaction even with different sub-second offsets`() {
        val row = csvRow(datetime = instant(millis = 5L), fromAmount = -250_00L)
        val candidate = existingTx(id = 42L, datetime = instant(millis = 87L), fromAmount = 250_00L)

        val matches = CsvTransferMatcher.findUnambiguousMatches(
            parsedRows = listOf(row),
            existingCandidates = listOf(candidate),
            eligibleCounterAccountIds = setOf(savingsId),
        )

        assertEquals(mapOf(0 to candidate), matches)
    }

    @Test
    fun `does not match when timestamps differ by one second`() {
        val row = csvRow(datetime = instant(), fromAmount = -250_00L)
        val candidate = existingTx(datetime = instant() + 1.seconds, fromAmount = 250_00L)

        val matches = CsvTransferMatcher.findUnambiguousMatches(
            parsedRows = listOf(row),
            existingCandidates = listOf(candidate),
            eligibleCounterAccountIds = setOf(savingsId),
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun `skips rows or candidates with payee, splits, existing transfer, foreign currency, zero amount, or non-regular type`() {
        val t1 = instant(day = 1)
        val t2 = instant(day = 2)
        val t3 = instant(day = 3)
        val t4 = instant(day = 4)
        val t5 = instant(day = 5)
        val t6 = instant(day = 6)
        val t7 = instant(day = 7)
        val t8 = instant(day = 8)
        val t9 = instant(day = 9)

        val rows = listOf(
            csvRow(rowNumber = 2, datetime = t1, fromAmount = -10_00L, payeeTitle = "Shop"),
            csvRow(rowNumber = 3, datetime = t2, fromAmount = -20_00L),
            csvRow(rowNumber = 4, datetime = t3, fromAmount = -30_00L),
            csvRow(rowNumber = 5, datetime = t4, fromAmount = -40_00L),
            csvRow(rowNumber = 6, datetime = t5, fromAmount = -50_00L),
            csvRow(rowNumber = 7, datetime = t6, fromAmount = -60_00L),
            csvRow(rowNumber = 8, datetime = t7, fromAmount = -70_00L, originalFromAmount = -75_00L, originalCurrencyName = "USD"),
            csvRow(rowNumber = 9, datetime = t8, fromAmount = -80_00L),
            csvRow(rowNumber = 10, datetime = t9, fromAmount = 0L),
        )
        val candidates = listOf(
            existingTx(id = 1, datetime = t1, fromAmount = 10_00L),
            existingTx(id = 2, datetime = t2, fromAmount = 20_00L, payeeId = PayeeId(1)),
            existingTx(id = 3, datetime = t3, fromAmount = 30_00L, isSplitParent = true),
            existingTx(id = 4, datetime = t4, fromAmount = 40_00L, parentId = TransactionId(99)),
            existingTx(id = 5, datetime = t5, fromAmount = 50_00L, toAccountId = walletId),
            existingTx(id = 6, datetime = t6, fromAmount = 60_00L, type = TransactionType.SCHEDULED),
            existingTx(id = 7, datetime = t7, fromAmount = 70_00L),
            existingTx(id = 8, datetime = t8, fromAmount = 80_00L, originalCurrencyId = CurrencyId(2), originalFromAmount = 85_00L),
            existingTx(id = 9, datetime = t9, fromAmount = 0L),
        )

        val matches = CsvTransferMatcher.findUnambiguousMatches(
            parsedRows = rows,
            existingCandidates = candidates,
            eligibleCounterAccountIds = setOf(savingsId),
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun `does not match when multiple existing candidates or multiple CSV rows are ambiguous`() {
        val tMultiExisting = instant(day = 10)
        val tMultiCsv = instant(day = 11)
        val tUnambiguous = instant(day = 12)

        val rows = listOf(
            csvRow(rowNumber = 2, datetime = tMultiExisting, fromAmount = -100_00L),
            csvRow(rowNumber = 3, datetime = tMultiCsv, fromAmount = -200_00L),
            csvRow(rowNumber = 4, datetime = tMultiCsv, fromAmount = -200_00L),
            csvRow(rowNumber = 5, datetime = tUnambiguous, fromAmount = -300_00L),
        )
        val uniqueCandidate = existingTx(id = 99, datetime = tUnambiguous, fromAmount = 300_00L)
        val candidates = listOf(
            existingTx(id = 1, fromAccountId = savingsId, datetime = tMultiExisting, fromAmount = 100_00L),
            existingTx(id = 2, fromAccountId = walletId, datetime = tMultiExisting, fromAmount = 100_00L),
            existingTx(id = 3, fromAccountId = savingsId, datetime = tMultiCsv, fromAmount = 200_00L),
            uniqueCandidate,
        )

        val matches = CsvTransferMatcher.findUnambiguousMatches(
            parsedRows = rows,
            existingCandidates = candidates,
            eligibleCounterAccountIds = setOf(savingsId, walletId),
        )

        assertEquals(mapOf(3 to uniqueCandidate), matches)
    }

    @Test
    fun `convertToTransfer sets direction and merges metadata for outgoing and incoming CSV rows`() {
        val now = instant(day = 20)

        // Case 1: Target account (checking) is outgoing (-150), counter (savings) is incoming (+150).
        val outgoingCsv = csvRow(
            fromAmount = -150_00L,
            note = "To savings",
            status = TransactionStatus.CLEARED,
        )
        val incomingCounter = existingTx(
            id = 11,
            fromAccountId = savingsId,
            fromAmount = 150_00L,
            note = "From checking",
            status = TransactionStatus.UNRECONCILED,
        )
        val convertedOutgoing = CsvTransferMatcher.convertToTransfer(
            existing = incomingCounter,
            targetAccountId = checkingId,
            csvRow = outgoingCsv,
            resolvedCsvCategoryId = CategoryId(5),
            resolvedCsvProjectId = ProjectId(7),
            now = now,
        )
        assertEquals(TransactionId(11), convertedOutgoing.id)
        assertEquals(checkingId, convertedOutgoing.fromAccountId)
        assertEquals(savingsId.value, convertedOutgoing.toAccountId?.value)
        assertEquals(Amount(-150_00L), convertedOutgoing.fromAmount)
        assertEquals(Amount(150_00L), convertedOutgoing.toAmount)
        assertEquals(5L, convertedOutgoing.categoryId?.value)
        assertEquals(7L, convertedOutgoing.projectId?.value)
        assertEquals("From checking\nTo savings", convertedOutgoing.note)
        assertEquals(TransactionStatus.CLEARED, convertedOutgoing.status)
        assertNull(convertedOutgoing.payeeId)

        // Case 2: Target account (checking) is incoming (+75), counter (savings) is outgoing (-75).
        val incomingCsv = csvRow(
            fromAmount = 75_00L,
            note = "Same note",
            status = TransactionStatus.PENDING,
        )
        val outgoingCounter = existingTx(
            id = 12,
            fromAccountId = savingsId,
            fromAmount = -75_00L,
            categoryId = CategoryId(3),
            projectId = ProjectId(4),
            note = "same note",
            status = TransactionStatus.RECONCILED,
        )
        val convertedIncoming = CsvTransferMatcher.convertToTransfer(
            existing = outgoingCounter,
            targetAccountId = checkingId,
            csvRow = incomingCsv,
            resolvedCsvCategoryId = CategoryId(9),
            resolvedCsvProjectId = ProjectId(10),
            now = now,
        )
        assertEquals(TransactionId(12), convertedIncoming.id)
        assertEquals(savingsId, convertedIncoming.fromAccountId)
        assertEquals(checkingId.value, convertedIncoming.toAccountId?.value)
        assertEquals(Amount(-75_00L), convertedIncoming.fromAmount)
        assertEquals(Amount(75_00L), convertedIncoming.toAmount)
        // Existing category, project, status, and case-insensitive identical note are preserved.
        assertEquals(3L, convertedIncoming.categoryId?.value)
        assertEquals(4L, convertedIncoming.projectId?.value)
        assertEquals("same note", convertedIncoming.note)
        assertEquals(TransactionStatus.RECONCILED, convertedIncoming.status)
    }
}
