package dev.jmakovicka.fintozzi.db.views

import androidx.room3.Embedded
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.parseTagIdsCsv

/**
 * Represents a single row in the financial blotter (v_blotter_for_account_with_splits).
 *
 * This class combines a transaction with its related entities (accounts, category, etc.)
 * into a flattened structure that can be directly queried from room. The `@Embedded`
 * annotation is used to avoid redefining fields that already exist in the base entities.
 */

data class BlotterEntry(
    // Embed the core transaction fields.
    @Embedded
    val transaction: Transaction,

    // Embed the "from" account details, using a prefix to avoid column name conflicts.
    @Embedded(prefix = "from_account_")
    val fromAccount: Account,

    // Embed the "to" account details (can be nullable).
    // The prefix must match the aliases used in the SQL query (e.g., "a2.title as to_account_title").
    @Embedded(prefix = "to_account_")
    val toAccount: Account?,

    // Embed category details.
    @Embedded(prefix = "category_")
    val category: Category?,

    val tagIdsCsv: String? = null,
    val payeeTitle: String?,

    // Include the calculated running balance for the 'from' account.
    val fromAccountBalance: Amount?,

    // This field from your view seems constant but is included for completeness.
    val toAccountBalance: Amount?,
) {
    val tagIds: List<TagId>
        get() = parseTagIdsCsv(tagIdsCsv)

    companion object {
        data class Account(
            val title: String,
            val currencyId: CurrencyId,
            val isIncludeIntoTotals: Boolean,
            val isIncludeIntoReports: Boolean = true,
        )

        data class Category(
            val title: String,
            val parentId: CategoryId?,
            val type: CategoryType,
        )

        const val V_BLOTTER_ENTRY_BASE_COLUMNS = """
    `Transaction`.*,

    a1.title as from_account_title,
    a1.currencyId as from_account_currencyId,
    a1.isIncludeIntoTotals as from_account_isIncludeIntoTotals,
    a1.isIncludeIntoReports as from_account_isIncludeIntoReports,

    a2.title as to_account_title,
    a2.currencyId as to_account_currencyId,
    a2.isIncludeIntoTotals as to_account_isIncludeIntoTotals,
    a2.isIncludeIntoReports as to_account_isIncludeIntoReports,

    cat.title as category_title,
    cat.parentId as category_parentId,
    cat.type as category_type,

    (SELECT GROUP_CONCAT(DISTINCT tt.tagId) FROM TransactionTag AS tt WHERE tt.transactionId = `Transaction`.id) as tagIdsCsv,
    pp.title as payeeTitle
"""

        const val V_BLOTTER_ENTRY_COLUMNS = """
    $V_BLOTTER_ENTRY_BASE_COLUMNS,

    frb.balance as fromAccountBalance,
    trb.balance as toAccountBalance
"""

        const val V_BLOTTER_ENTRY_BASE_JOINS = """
    INNER JOIN Account as a1 ON a1.id=`Transaction`.fromAccountId
    LEFT OUTER JOIN `Transaction` as parent_tx ON parent_tx.id=`Transaction`.parentId
    LEFT OUTER JOIN Category as cat ON cat.id=`Transaction`.categoryId
    LEFT OUTER JOIN Account as a2 ON a2.id=`Transaction`.toAccountId
    LEFT OUTER JOIN Payee as pp ON pp.id=`Transaction`.payeeId
"""

        const val V_BLOTTER_ENTRY_COMMON_JOINS = """
    $V_BLOTTER_ENTRY_BASE_JOINS
    LEFT OUTER JOIN RunningBalance as frb ON frb.transactionId=(
        CASE
            WHEN `Transaction`.parentId IS NOT NULL
                AND `Transaction`.fromAccountId = parent_tx.fromAccountId
            THEN `Transaction`.parentId
            ELSE `Transaction`.id END
        ) AND frb.accountId=`Transaction`.fromAccountId
    LEFT OUTER JOIN RunningBalance as trb ON trb.transactionId=(
        CASE
            WHEN `Transaction`.parentId IS NOT NULL
                AND `Transaction`.toAccountId = parent_tx.fromAccountId
                AND `Transaction`.fromAccountId != parent_tx.fromAccountId
            THEN `Transaction`.parentId
            ELSE `Transaction`.id END
        ) AND trb.accountId=`Transaction`.toAccountId
"""
    }
}
