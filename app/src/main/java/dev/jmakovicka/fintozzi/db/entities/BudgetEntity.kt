package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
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
            parentColumns = ["_id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["_id"],
            childColumns = ["currency_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BudgetEntity::class,
            parentColumns = ["_id"],
            childColumns = ["parent_budget_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["_id"],
            childColumns = ["budget_currency_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["_id"],
            childColumns = ["budget_account_id"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["category_id"]),
        Index(value = ["currency_id"]),
        Index(value = ["parent_budget_id"]),
        Index(value = ["budget_currency_id"]),
        Index(value = ["budget_account_id"]),
    ]
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: BudgetId = BudgetId(0),
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "category_id") val categoryId: CategoryId,
    @ColumnInfo(name = "currency_id") val currencyId: CurrencyId,
    @ColumnInfo(name = "amount") val amount: Long,
    @ColumnInfo(name = "include_subcategories") val includeSubcategories: Boolean = true,
    @ColumnInfo(name = "start_date") val startDate: Instant? = null,
    @ColumnInfo(name = "end_date") val endDate: Instant? = null,
    @ColumnInfo(name = "repeat") val repeat: Int? = null,
    @ColumnInfo(name = "recur") val recur: String? = null,
    @ColumnInfo(name = "recur_num") val recurNum: Int = 0,
    @ColumnInfo(name = "is_current") val isCurrent: Boolean = true,
    @ColumnInfo(name = "parent_budget_id") val parentBudgetId: BudgetId? = null,
    @ColumnInfo(name = "project_id") val projectId: ProjectId? = null, // NOTE: SQL defined this as TEXT
    @ColumnInfo(name = "expanded") val expanded: Boolean = false,
    @ColumnInfo(name = "include_credit") val includeCredit: Boolean = true,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "budget_account_id") val budgetAccountId: AccountId? = null,
    @ColumnInfo(name = "budget_currency_id") val budgetCurrencyId: CurrencyId? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0
)
