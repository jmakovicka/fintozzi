package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Currency::class,
            parentColumns = ["id"],
            childColumns = ["currencyId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Budget::class,
            parentColumns = ["id"],
            childColumns = ["parentBudgetId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Currency::class,
            parentColumns = ["id"],
            childColumns = ["budgetCurrencyId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["budgetAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["currencyId"]),
        Index(value = ["parentBudgetId"]),
        Index(value = ["budgetCurrencyId"]),
        Index(value = ["budgetAccountId"]),
    ]
)
data class Budget(
    @PrimaryKey(autoGenerate = true)
    val id: BudgetId = BudgetId(0),
    val title: String?,
    val currencyId: CurrencyId? = null,
    val amount: Long,
    val includeSubcategories: Boolean = true,
    val startDate: Instant? = null,
    val endDate: Instant? = null,
    val repeat: Int? = null,
    val recur: String? = null,
    val recurNum: Int = 0,
    val isCurrent: Boolean = true,
    val parentBudgetId: BudgetId? = null,
    val expanded: Boolean = false,
    val includeCredit: Boolean = true,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val budgetAccountId: AccountId? = null,
    val budgetCurrencyId: CurrencyId? = null,
    val sortOrder: Int = 0
)
