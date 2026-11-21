package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetProject
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute

enum class BackupFormat {
    FINANCISTO,
    FINTOZZI,
}

data class BackupHeader(
    val packageName: String? = null,
    val versionCode: Long? = null,
    val versionName: String? = null,
    val databaseVersion: Int? = null,
) {
    fun detectFormat(): BackupFormat {
        val pkg = packageName?.lowercase().orEmpty()
        return if ("fintozzi" in pkg || "fintiozzi" in pkg) {
            BackupFormat.FINTOZZI
        } else {
            BackupFormat.FINANCISTO
        }
    }
}

data class BackupSnapshot(
    val currencies: List<Currency> = emptyList(),
    val locations: List<Location> = emptyList(),
    val projects: List<Project> = emptyList(),
    val categories: List<Category> = emptyList(),
    val payees: List<Payee> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val attributes: List<Attribute> = emptyList(),
    val categoryAttributes: List<CategoryAttribute> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val transactionAttributes: List<TransactionAttribute> = emptyList(),
    val exchangeRates: List<CurrencyExchangeRate> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val budgetCategories: List<BudgetCategory> = emptyList(),
    val budgetProjects: List<BudgetProject> = emptyList(),
)

data class BackupRestoreSummary(
    val format: BackupFormat,
    val currenciesCount: Int,
    val accountsCount: Int,
    val categoriesCount: Int,
    val transactionsCount: Int,
    val budgetsCount: Int,
)

class BackupFormatException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

internal object BackupProtocol {
    const val HEADER_PACKAGE = "PACKAGE"
    const val HEADER_VERSION_CODE = "VERSION_CODE"
    const val HEADER_VERSION_NAME = "VERSION_NAME"
    const val HEADER_DATABASE_VERSION = "DATABASE_VERSION"
    const val MARKER_START = "#START"
    const val MARKER_END = "#END"
    const val ENTITY_PREFIX = "\$ENTITY:"
    const val ENTITY_END = "$$"

    // Native Fintozzi entity names (snake_case)
    const val ENTITY_CURRENCY = "currency"
    const val ENTITY_LOCATION = "location"
    const val ENTITY_PROJECT = "project"
    const val ENTITY_CATEGORY = "category"
    const val ENTITY_PAYEE = "payee"
    const val ENTITY_ACCOUNT = "account"
    const val ENTITY_ATTRIBUTE = "attribute"
    const val ENTITY_CATEGORY_ATTRIBUTE = "category_attribute"
    const val ENTITY_TRANSACTION = "transaction"
    const val ENTITY_TRANSACTION_ATTRIBUTE = "transaction_attribute"
    const val ENTITY_CURRENCY_EXCHANGE_RATE = "currency_exchange_rate"
    const val ENTITY_BUDGET = "budget"
    const val ENTITY_BUDGET_CATEGORY = "budget_category"
    const val ENTITY_BUDGET_PROJECT = "budget_project"

    // Legacy Financisto plural table names
    const val LEGACY_LOCATIONS = "locations"
    const val LEGACY_ATTRIBUTES = "attributes"
    const val LEGACY_TRANSACTIONS = "transactions"

    val IGNORED_ENTITIES = setOf(
        "sms_template",
        "split",
        "ccard_closing_date",
        "running_balance",
    )
}
