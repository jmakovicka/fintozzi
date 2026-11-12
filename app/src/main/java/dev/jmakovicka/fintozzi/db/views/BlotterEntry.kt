package dev.jmakovicka.fintozzi.db.views

import androidx.room3.Embedded
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity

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
    val transaction: TransactionEntity,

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

    val projectTitle: String?,
    val locationName: String?,
    val payeeTitle: String?,

    // Include the calculated running balance for the 'from' account.
    val fromAccountBalance: Long?,

    // This field from your view seems constant but is included for completeness.
    val toAccountBalance: Long?,
) {
    companion object {
        data class Account(
            val title: String,
            val currencyId: CurrencyId,
            val isIncludeIntoTotals: Boolean,
        )

        data class Category(
            val title: String,
            val parentId: CategoryId,
            val type: Int,
        )

        const val V_BLOTTER_ENTRY_COLUMNS = """
    transactions.*,

    a1.title as from_account_title,
    a1.currencyId as from_account_currencyId,
    a1.isIncludeIntoTotals as from_account_isIncludeIntoTotals,
    
    a2.title as to_account_title,
    a2.currencyId as to_account_currencyId,
    a2.isIncludeIntoTotals as to_account_isIncludeIntoTotals,
    
    cat.title as category_title,
    cat.parentId as category_parentId,
    cat.type as category_type,

    p.title as projectTitle,
    loc.name as locationName,
    pp.title as payeeTitle,

    frb.balance as fromAccountBalance,
    trb.balance as toAccountBalance
"""

        const val V_BLOTTER_ENTRY_COMMON_JOINS = """
    INNER JOIN account as a1 ON a1.id=transactions.fromAccountId
    LEFT OUTER JOIN category as cat ON cat.id=transactions.categoryId
    LEFT OUTER JOIN running_balance as frb ON frb.transactionId=(
        CASE
            WHEN transactions.parentId IS NULL
            THEN transactions.id
            ELSE transactions.parentId END
        ) AND frb.accountId=transactions.fromAccountId
    LEFT OUTER JOIN running_balance as trb ON trb.transactionId=transactions.id AND trb.accountId=transactions.toAccountId
    LEFT OUTER JOIN account as a2 ON a2.id=transactions.toAccountId
    LEFT OUTER JOIN location as loc ON loc.id=transactions.locationId
    LEFT OUTER JOIN project as p ON p.id=transactions.projectId
    LEFT OUTER JOIN payee as pp ON pp.id=transactions.payeeId
"""


    }
}