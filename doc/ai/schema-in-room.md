This file contains all CREATE statements for tables used by Financisto, followed by ALTERs adding more fields over time. Can you create Room data classes for all tables based on the final state?

(output of `cat financisto/app/src/main/assets/database/create/*.sql financisto/app/src/main/assets/database/alter/*.sql`)

This is a complex schema evolution. Based on the "Final State" of the SQL script (after applying all `CREATE` and `ALTER` commands), here are the Room Entity classes.

I have normalized the types:
*   `integer/long` → `Long` (for IDs and Money) or `Int` (for counts/enums)
*   `boolean` (0/1) → `Boolean`
*   `text` → `String`
*   `_id` → `id` (Standard Kotlin style, mapped via `@ColumnInfo`)

### 1. Account & Currency

```kotlin
@Entity(tableName = "account")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "creation_date") val creationDate: Long,
    @ColumnInfo(name = "currency_id") val currencyId: Long,
    @ColumnInfo(name = "total_amount") val totalAmount: Long = 0,

    // Added via ALTER
    @ColumnInfo(name = "type") val type: String = "CASH",
    @ColumnInfo(name = "issuer") val issuer: String? = null,
    @ColumnInfo(name = "number") val number: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "is_include_into_totals") val isIncludeIntoTotals: Boolean = true,
    @ColumnInfo(name = "last_category_id") val lastCategoryId: Long = 0,
    @ColumnInfo(name = "last_account_id") val lastAccountId: Long = 0,
    @ColumnInfo(name = "total_limit") val totalLimit: Long = 0,
    @ColumnInfo(name = "card_issuer") val cardIssuer: String? = null,
    @ColumnInfo(name = "closing_day") val closingDay: Int = 0,
    @ColumnInfo(name = "payment_day") val paymentDay: Int = 0,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "last_transaction_date") val lastTransactionDate: Long = 0,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null
)

@Entity(tableName = "currency")
data class CurrencyEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "symbol") val symbol: String,
    
    // Added via ALTER
    @ColumnInfo(name = "is_default") val isDefault: Boolean = false,
    @ColumnInfo(name = "decimals") val decimals: Int = 2,
    @ColumnInfo(name = "decimal_separator") val decimalSeparator: String? = null,
    @ColumnInfo(name = "group_separator") val groupSeparator: String? = null,
    @ColumnInfo(name = "symbol_format") val symbolFormat: String = "RS", // e.g., Rate/Symbol
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)

@Entity(
    tableName = "currency_exchange_rate",
    primaryKeys = ["from_currency_id", "to_currency_id", "rate_date"]
)
data class CurrencyExchangeRateEntity(
    @ColumnInfo(name = "from_currency_id") val fromCurrencyId: Long,
    @ColumnInfo(name = "to_currency_id") val toCurrencyId: Long,
    @ColumnInfo(name = "rate_date") val rateDate: Long,
    @ColumnInfo(name = "rate") val rate: Float,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null
)
```

### 2. Transactions & Details

```kotlin
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "from_account_id") val fromAccountId: Long,
    @ColumnInfo(name = "to_account_id") val toAccountId: Long = 0,
    @ColumnInfo(name = "category_id") val categoryId: Long = 0,
    @ColumnInfo(name = "project_id") val projectId: Long = 0,
    @ColumnInfo(name = "location_id") val locationId: Long = 0,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "from_amount") val fromAmount: Long = 0,
    @ColumnInfo(name = "to_amount") val toAmount: Long = 0,
    @ColumnInfo(name = "datetime") val datetime: Long,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float = 0f,
    @ColumnInfo(name = "latitude") val latitude: Double = 0.0,
    @ColumnInfo(name = "longitude") val longitude: Double = 0.0,
    
    // Added via ALTER
    @ColumnInfo(name = "payee") val payee: String? = null,
    @ColumnInfo(name = "is_template") val isTemplate: Int = 0, // 0=No, 1/2 used in logic
    @ColumnInfo(name = "template_name") val templateName: String? = null,
    @ColumnInfo(name = "recurrence") val recurrence: String? = null,
    @ColumnInfo(name = "notification_options") val notificationOptions: String? = null,
    @ColumnInfo(name = "status") val status: String = "UR", // Unreconciled
    @ColumnInfo(name = "attached_picture") val attachedPicture: String? = null,
    @ColumnInfo(name = "is_ccard_payment") val isCCardPayment: Boolean = false,
    @ColumnInfo(name = "last_recurrence") val lastRecurrence: Long = 0,
    @ColumnInfo(name = "payee_id") val payeeId: Long? = null,
    @ColumnInfo(name = "parent_id") val parentId: Long = 0, // For splits
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "original_currency_id") val originalCurrencyId: Long = 0,
    @ColumnInfo(name = "original_from_amount") val originalFromAmount: Long = 0,
    @ColumnInfo(name = "blob_key") val blobKey: String? = null
)

@Entity(tableName = "split")
data class SplitEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "amount") val amount: Long,
    @ColumnInfo(name = "note") val note: String? = null
)
```

### 3. Categories, Projects, Payees, Locations

```kotlin
@Entity(tableName = "category")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "left") val left: Int = 0, // Nested Set Model
    @ColumnInfo(name = "right") val right: Int = 0, // Nested Set Model
    
    // Added via ALTER
    @ColumnInfo(name = "last_location_id") val lastLocationId: Long = 0,
    @ColumnInfo(name = "last_project_id") val lastProjectId: Long = 0,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "type") val type: Int = 0, // Expense vs Income
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)

@Entity(tableName = "project")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String?,
    
    // Added via ALTER
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0
)

@Entity(tableName = "payee")
data class PayeeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "last_category_id") val lastCategoryId: Long = 0,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)

@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "datetime") val datetime: Long,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float? = null,
    @ColumnInfo(name = "latitude") val latitude: Double? = null,
    @ColumnInfo(name = "longitude") val longitude: Double? = null,
    @ColumnInfo(name = "is_payee") val isPayee: Boolean = false, // Integer 0/1 in DB
    @ColumnInfo(name = "resolved_address") val resolvedAddress: String? = null,
    
    // Added via ALTER
    @ColumnInfo(name = "count") val count: Int = 0,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "title") val title: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
```

### 4. Budgets

```kotlin
@Entity(tableName = "budget")
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "currency_id") val currencyId: Long,
    @ColumnInfo(name = "amount") val amount: Long,
    @ColumnInfo(name = "include_subcategories") val includeSubcategories: Boolean = true,
    @ColumnInfo(name = "start_date") val startDate: Long? = null,
    @ColumnInfo(name = "end_date") val endDate: Long? = null,
    @ColumnInfo(name = "repeat") val repeat: Int? = null,

    // Added via ALTER
    @ColumnInfo(name = "recur") val recur: String? = null,
    @ColumnInfo(name = "recur_num") val recurNum: Int = 0,
    @ColumnInfo(name = "is_current") val isCurrent: Boolean = true,
    @ColumnInfo(name = "parent_budget_id") val parentBudgetId: Long = 0,
    @ColumnInfo(name = "project_id") val projectId: String? = null, // NOTE: SQL defined this as TEXT
    @ColumnInfo(name = "expanded") val expanded: Boolean = false,
    @ColumnInfo(name = "include_credit") val includeCredit: Boolean = true,
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "budget_account_id") val budgetAccountId: Long? = null,
    @ColumnInfo(name = "budget_currency_id") val budgetCurrencyId: Long? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0
)
```

### 5. Attributes (Custom Fields)

Note: The script renamed `attributes_t` (with column `title`) back to `attributes`.

```kotlin
@Entity(tableName = "attributes")
data class AttributeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "type") val type: Int = 1,
    @ColumnInfo(name = "title") val title: String?, // Renamed from name in attributes_t transformation
    @ColumnInfo(name = "list_values") val listValues: String? = null,
    @ColumnInfo(name = "default_value") val defaultValue: String? = null,
    
    // Added via ALTER
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)

@Entity(tableName = "transaction_attribute", primaryKeys = ["transaction_id", "attribute_id"])
data class TransactionAttributeEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "attribute_id") val attributeId: Long,
    @ColumnInfo(name = "value") val value: String?
)

@Entity(tableName = "category_attribute", primaryKeys = ["category_id", "attribute_id"])
data class CategoryAttributeEntity(
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "attribute_id") val attributeId: Long
)
```

### 6. SMS Templates & System

```kotlin
@Entity(tableName = "sms_template")
data class SmsTemplateEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "template") val template: String,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "account_id") val accountId: Long? = null,
    
    // Added via ALTER
    @ColumnInfo(name = "updated_on") val updatedOn: Long = 0,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "is_income") val isIncome: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)

@Entity(tableName = "running_balance", primaryKeys = ["account_id", "transaction_id"])
data class RunningBalanceEntity(
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "datetime") val datetime: Long,
    @ColumnInfo(name = "balance") val balance: Long
)
```
