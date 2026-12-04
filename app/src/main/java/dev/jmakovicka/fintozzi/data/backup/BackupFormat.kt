package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import java.util.Locale

enum class BackupFormat {
    FINANCISTO,
    FINTOZZI,
}

data class BackupHeader(
    val packageName: String? = null,
    val versionCode: Long? = null,
    val versionName: String? = null,
    val databaseVersion: Int? = null,
    val escapedNewlines: Boolean = true,
) {
    fun detectFormat(): BackupFormat {
        val pkg = packageName?.lowercase(Locale.ROOT).orEmpty()
        return if ("fintozzi" in pkg || "fintiozzi" in pkg) {
            BackupFormat.FINTOZZI
        } else {
            BackupFormat.FINANCISTO
        }
    }
}

data class BackupSnapshot(
    val currencies: List<Currency> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val categories: List<Category> = emptyList(),
    val payees: List<Payee> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val attributes: List<Attribute> = emptyList(),
    val categoryAttributes: List<CategoryAttribute> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val transactionTags: List<TransactionTag> = emptyList(),
    val transactionAttributes: List<TransactionAttribute> = emptyList(),
    val exchangeRates: List<CurrencyExchangeRate> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val budgetCategories: List<BudgetCategory> = emptyList(),
    val budgetTags: List<BudgetTag> = emptyList(),
    val notificationTemplates: List<NotificationTemplate> = emptyList(),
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
    const val HEADER_ESCAPED_NEWLINES = "ESCAPED_NEWLINES"
    const val MARKER_START = "#START"
    const val MARKER_END = "#END"
    const val ENTITY_PREFIX = "\$ENTITY:"
    const val ENTITY_END = "$$"

    // Native Fintozzi entity names (snake_case)
    const val ENTITY_CURRENCY = "currency"
    const val ENTITY_TAG = "tag"
    const val ENTITY_CATEGORY = "category"
    const val ENTITY_PAYEE = "payee"
    const val ENTITY_ACCOUNT = "account"
    const val ENTITY_ATTRIBUTE = "attribute"
    const val ENTITY_CATEGORY_ATTRIBUTE = "category_attribute"
    const val ENTITY_TRANSACTION = "transaction"
    const val ENTITY_TRANSACTION_TAG = "transaction_tag"
    const val ENTITY_TRANSACTION_ATTRIBUTE = "transaction_attribute"
    const val ENTITY_CURRENCY_EXCHANGE_RATE = "currency_exchange_rate"
    const val ENTITY_BUDGET = "budget"
    const val ENTITY_BUDGET_CATEGORY = "budget_category"
    const val ENTITY_BUDGET_TAG = "budget_tag"
    const val ENTITY_NOTIFICATION_TEMPLATE = "notification_template"

    // Legacy Financisto / pre-tag entity names converted on restore
    const val LEGACY_PROJECT = "project"
    const val LEGACY_BUDGET_PROJECT = "budget_project"
    const val LEGACY_ATTRIBUTES = "attributes"
    const val LEGACY_TRANSACTIONS = "transactions"
    const val LEGACY_TAGS = "tags"
    const val LEGACY_TRANSACTION_TAGS = "transaction_tags"
    const val LEGACY_BUDGET_TAGS = "budget_tags"
    const val LEGACY_SMS_TEMPLATE = "sms_template"

    val IGNORED_ENTITIES = setOf(
        "location",
        "locations",
        "split",
        "ccard_closing_date",
        "running_balance",
    )
}
