package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.time.Instant

/**
 * Pure-Kotlin matcher for pairing imported CSV rows with opposite-side regular transactions in
 * user-selected same-currency counter accounts.
 */
object CsvTransferMatcher {

    private data class MatchKey(
        val epochSeconds: Long,
        val signedAmount: Amount,
    )

    /**
     * Finds strictly unambiguous 1-to-1 pairings between eligible [parsedRows] and eligible
     * [existingCandidates] belonging to [eligibleCounterAccountIds].
     *
     * A CSV row and an existing transaction are paired if and only if:
     * - Both have no payee (`payeeTitle == null` / `payeeId == null`)
     * - Neither uses foreign/original currency conversion
     * - Both have non-zero opposite signed amounts (`existing.fromAmount == -csvRow.fromAmount`)
     * - Both fall on the exact same second (`epochSeconds`)
     * - The existing transaction is a regular, non-transfer, non-split transaction in one of
     *   [eligibleCounterAccountIds]
     * - Exactly one eligible CSV row and exactly one eligible existing transaction share that
     *   `(epochSeconds, oppositeAmount)` pair (any ambiguity leaves both unpaired)
     *
     * @return map of `parsedRows` index -> matched existing [Transaction].
     */
    fun findUnambiguousMatches(
        parsedRows: List<ParsedCsvTransaction>,
        existingCandidates: List<Transaction>,
        eligibleCounterAccountIds: Set<AccountId>,
    ): Map<Int, Transaction> {
        if (eligibleCounterAccountIds.isEmpty() || parsedRows.isEmpty() || existingCandidates.isEmpty()) {
            return emptyMap()
        }

        val existingByKey = HashMap<MatchKey, MutableList<Transaction>>()
        for (tx in existingCandidates) {
            if (!isEligibleExistingCandidate(tx, eligibleCounterAccountIds)) continue
            val key = MatchKey(
                epochSeconds = tx.datetime.epochSeconds,
                signedAmount = tx.fromAmount,
            )
            existingByKey.getOrPut(key) { mutableListOf() }.add(tx)
        }
        if (existingByKey.isEmpty()) return emptyMap()

        val csvIndicesByExpectedExistingKey = HashMap<MatchKey, MutableList<Int>>()
        parsedRows.forEachIndexed { index, row ->
            if (!isEligibleCsvRow(row)) return@forEachIndexed
            val expectedKey = MatchKey(
                epochSeconds = row.datetime.epochSeconds,
                signedAmount = -row.fromAmount,
            )
            if (expectedKey in existingByKey) {
                csvIndicesByExpectedExistingKey.getOrPut(expectedKey) { mutableListOf() }.add(index)
            }
        }

        val matches = LinkedHashMap<Int, Transaction>()
        for ((key, rowIndices) in csvIndicesByExpectedExistingKey) {
            if (rowIndices.size != 1) continue
            val candidates = existingByKey[key] ?: continue
            if (candidates.size != 1) continue
            matches[rowIndices[0]] = candidates[0]
        }
        return matches
    }

    /**
     * Converts [existing] (currently a single-account regular transaction in a counter account)
     * into a same-currency transfer involving [targetAccountId] using Fintozzi's transfer sign
     * invariant (`fromAmount < 0`, `toAmount > 0`).
     */
    fun convertToTransfer(
        existing: Transaction,
        targetAccountId: AccountId,
        csvRow: ParsedCsvTransaction,
        resolvedCsvCategoryId: CategoryId?,
        resolvedCsvProjectId: ProjectId?,
        now: Instant,
    ): Transaction {
        require(existing.fromAccountId != targetAccountId) {
            "Cannot pair transfer within the same account ${targetAccountId.value}"
        }
        require(!csvRow.fromAmount.isZero && existing.fromAmount == -csvRow.fromAmount) {
            "Paired transfer amounts must be non-zero opposites"
        }

        val isTargetSource = csvRow.fromAmount.isNegative
        val fromAccountId = if (isTargetSource) targetAccountId else existing.fromAccountId
        val toAccountId = if (isTargetSource) existing.fromAccountId else targetAccountId
        val fromAmount = if (isTargetSource) csvRow.fromAmount else existing.fromAmount
        val toAmount = if (isTargetSource) existing.fromAmount else csvRow.fromAmount

        val mergedStatus = if (
            existing.status == TransactionStatus.UNRECONCILED &&
            csvRow.status != TransactionStatus.UNRECONCILED
        ) {
            csvRow.status
        } else {
            existing.status
        }

        return existing.copy(
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            fromAmount = fromAmount,
            toAmount = toAmount,
            categoryId = existing.categoryId ?: resolvedCsvCategoryId,
            projectId = existing.projectId ?: resolvedCsvProjectId,
            payeeId = null,
            note = mergeNotes(existing.note, csvRow.note),
            status = mergedStatus,
            originalCurrencyId = null,
            originalFromAmount = Amount.ZERO,
            updateDatetime = now,
        )
    }

    private fun isEligibleExistingCandidate(
        tx: Transaction,
        eligibleCounterAccountIds: Set<AccountId>,
    ): Boolean = tx.type == TransactionType.REGULAR &&
        tx.fromAccountId in eligibleCounterAccountIds &&
        tx.toAccountId == null &&
        !tx.isSplitParent &&
        tx.parentId == null &&
        tx.payeeId == null &&
        !tx.fromAmount.isZero &&
        tx.fromAmount.value != Long.MIN_VALUE &&
        tx.originalCurrencyId == null &&
        tx.originalFromAmount.isZero

    private fun isEligibleCsvRow(row: ParsedCsvTransaction): Boolean =
        row.payeeTitle == null &&
            !row.fromAmount.isZero &&
            row.fromAmount.value != Long.MIN_VALUE &&
            row.originalFromAmount.isZero &&
            row.originalCurrencyName == null

    private fun mergeNotes(existingNote: String?, csvNote: String?): String? {
        val first = existingNote?.trim()?.takeIf { it.isNotEmpty() }
        val second = csvNote?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            first == null -> second
            second == null -> first
            first.equals(second, ignoreCase = true) -> first
            else -> "$first\n$second"
        }
    }
}
