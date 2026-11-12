package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    tableName = "budget",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["id"],
            childColumns = ["currencyId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BudgetEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentBudgetId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["id"],
            childColumns = ["budgetCurrencyId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["budgetAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["currencyId"]),
        Index(value = ["parentBudgetId"]),
        Index(value = ["budgetCurrencyId"]),
        Index(value = ["budgetAccountId"]),
    ]
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: BudgetId = BudgetId(0),
    val title: String?,
    val categoryId: CategoryId,
    val currencyId: CurrencyId,
    val amount: Long,
    val includeSubcategories: Boolean = true,
    val startDate: Instant? = null,
    val endDate: Instant? = null,
    val repeat: Int? = null,
    val recur: String? = null,
    val recurNum: Int = 0,
    val isCurrent: Boolean = true,
    val parentBudgetId: BudgetId? = null,
    val projectId: ProjectId? = null, // NOTE: SQL defined this as TEXT
    val expanded: Boolean = false,
    val includeCredit: Boolean = true,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val budgetAccountId: AccountId? = null,
    val budgetCurrencyId: CurrencyId? = null,
    val sortOrder: Int = 0
)
