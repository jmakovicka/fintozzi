package dev.jmakovicka.fintozzi.db.views

import androidx.room3.ColumnInfo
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
            @ColumnInfo(name = "title") val title: String,
            @ColumnInfo(name = "currency_id") val currencyId: CurrencyId,
            @ColumnInfo(name = "is_include_into_totals") val isIncludeIntoTotals: Boolean,
        )

        data class Category(
            @ColumnInfo(name = "title") val title: String,
            @ColumnInfo(name = "parent_id") val parentId: CategoryId,
            @ColumnInfo(name = "type") val type: Int,
        )

        const val V_BLOTTER_ENTRY_COLUMNS = """
    transactions.*,

    a1.title as from_account_title,
    a1.currency_id as from_account_currency_id,
    a1.is_include_into_totals as from_account_is_include_into_totals,
    
    a2.title as to_account_title,
    a2.currency_id as to_account_currency_id,
    a2.is_include_into_totals as to_account_is_include_into_totals,
    
    cat.title as category_title,
    cat.parent_id as category_parent_id,
    cat.type as category_type,

    p.title as projectTitle,
    loc.name as locationName,
    pp.title as payeeTitle,

    frb.balance as fromAccountBalance,
    trb.balance as toAccountBalance
"""

        const val V_BLOTTER_ENTRY_COMMON_JOINS = """
    INNER JOIN account as a1 ON a1._id=transactions.from_account_id
    LEFT OUTER JOIN category as cat ON cat._id=transactions.category_id
    LEFT OUTER JOIN running_balance as frb ON frb.transaction_id=(
        CASE
            WHEN transactions.parent_id IS NULL
            THEN transactions._id
            ELSE transactions.parent_id END
        ) AND frb.account_id=transactions.from_account_id
    LEFT OUTER JOIN running_balance as trb ON trb.transaction_id=transactions._id AND trb.account_id=transactions.to_account_id
    LEFT OUTER JOIN account as a2 ON a2._id=transactions.to_account_id
    LEFT OUTER JOIN location as loc ON loc._id=transactions.location_id
    LEFT OUTER JOIN project as p ON p._id=transactions.project_id
    LEFT OUTER JOIN payee as pp ON pp._id=transactions.payee_id
"""


    }
}