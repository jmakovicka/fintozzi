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
import java.io.IOException
import java.io.OutputStream
import kotlin.time.Instant

class BackupSerializer {

    @Throws(IOException::class)
    fun write(
        outputStream: OutputStream,
        snapshot: BackupSnapshot,
        header: BackupHeader,
        useGzip: Boolean = true,
    ) {
        val records = sequence {
            snapshot.currencies.forEach { yield(serializeCurrency(it)) }
            snapshot.tags.forEach { yield(serializeTag(it)) }
            snapshot.categories.forEach { yield(serializeCategory(it)) }
            snapshot.payees.forEach { yield(serializePayee(it)) }
            snapshot.accounts.forEach { yield(serializeAccount(it)) }
            snapshot.attributes.forEach { yield(serializeAttribute(it)) }
            snapshot.categoryAttributes.forEach { yield(serializeCategoryAttribute(it)) }
            snapshot.transactions.forEach { yield(serializeTransaction(it)) }
            snapshot.transactionTags.forEach { yield(serializeTransactionTag(it)) }
            snapshot.transactionAttributes.forEach { yield(serializeTransactionAttribute(it)) }
            snapshot.exchangeRates.forEach { yield(serializeExchangeRate(it)) }
            snapshot.budgets.forEach { yield(serializeBudget(it)) }
            snapshot.budgetCategories.forEach { yield(serializeBudgetCategory(it)) }
            snapshot.budgetTags.forEach { yield(serializeBudgetTag(it)) }
            snapshot.notificationTemplates.forEach { yield(serializeNotificationTemplate(it)) }
        }
        BackupStreamCodec.write(
            outputStream = outputStream,
            header = header,
            records = records,
            useGzip = useGzip,
        )
    }

    private fun serializeCurrency(c: Currency): RawBackupRecord = record(BackupProtocol.ENTITY_CURRENCY) {
        put("id", c.id.value)
        put("name", c.name)
        put("title", c.title)
        put("symbol", c.symbol)
        putBool("is_default", c.isDefault)
        put("decimals", c.decimals)
        putOptional("decimal_separator", c.decimalSeparator)
        putOptional("group_separator", c.groupSeparator)
        put("symbol_format", c.symbolFormat.code)
        putInstant("update_datetime", c.updateDatetime)
    }

    private fun serializeTag(t: Tag): RawBackupRecord = record(BackupProtocol.ENTITY_TAG) {
        put("id", t.id.value)
        putOptional("title", t.title)
        putOptional("color", t.color)
        putBool("is_active", t.isActive)
        putInstant("update_datetime", t.updateDatetime)
    }

    private fun serializeCategory(c: Category): RawBackupRecord = record(BackupProtocol.ENTITY_CATEGORY) {
        put("id", c.id.value)
        put("title", c.title)
        putOptional("parent_id", c.parentId?.value)
        put("sort_order", c.sortOrder)
        put("type", c.type.code)
        putInstant("update_datetime", c.updateDatetime)
    }

    private fun serializePayee(p: Payee): RawBackupRecord = record(BackupProtocol.ENTITY_PAYEE) {
        put("id", p.id.value)
        putOptional("title", p.title)
        putOptional("aliases", p.aliases)
        putInstant("update_datetime", p.updateDatetime)
        putBool("is_active", p.isActive)
    }

    private fun serializeAccount(a: Account): RawBackupRecord = record(BackupProtocol.ENTITY_ACCOUNT) {
        put("id", a.id.value)
        put("title", a.title)
        put("creation_datetime", a.creationDatetime.toEpochMilliseconds())
        put("currency_id", a.currencyId.value)
        put("total_amount", a.totalAmount.value)
        put("type", a.type.name)
        putOptional("issuer", a.issuer)
        putOptional("number", a.number)
        put("sort_order", a.sortOrder)
        putBool("is_active", a.isActive)
        putBool("is_include_into_totals", a.isIncludeIntoTotals)
        putBool("is_include_into_reports", a.isIncludeIntoReports)
        put("total_limit", a.totalLimit.value)
        putOptional("note", a.note)
        putInstant("last_transaction_datetime", a.lastTransactionDatetime)
        putInstant("update_datetime", a.updateDatetime)
    }

    private fun serializeAttribute(a: Attribute): RawBackupRecord = record(BackupProtocol.ENTITY_ATTRIBUTE) {
        put("id", a.id.value)
        put("type", a.type.code)
        putOptional("title", a.title)
        putOptional("list_values", a.listValues)
        putOptional("default_value", a.defaultValue)
        putInstant("update_datetime", a.updateDatetime)
    }

    private fun serializeCategoryAttribute(ca: CategoryAttribute): RawBackupRecord =
        record(BackupProtocol.ENTITY_CATEGORY_ATTRIBUTE) {
            put("category_id", ca.categoryId.value)
            put("attribute_id", ca.attributeId.value)
        }

    private fun serializeTransaction(t: Transaction): RawBackupRecord =
        record(BackupProtocol.ENTITY_TRANSACTION) {
            put("id", t.id.value)
            put("from_account_id", t.fromAccountId.value)
            putOptional("to_account_id", t.toAccountId?.value)
            putOptional("category_id", t.categoryId?.value)
            putOptional("note", t.note)
            put("from_amount", t.fromAmount.value)
            put("to_amount", t.toAmount.value)
            put("datetime", t.datetime.toEpochMilliseconds())
            put("type", t.type.code)
            putBool("is_split_parent", t.isSplitParent)
            putOptional("template_name", t.templateName)
            putOptional("recurrence", t.recurrence)
            putOptional("notification_options", t.notificationOptions)
            putBool("delete_after_expired", t.deleteAfterExpired)
            put("status", t.status.code)
            putOptional("last_recurrence", t.lastRecurrence)
            putOptional("payee_id", t.payeeId?.value)
            putOptional("parent_id", t.parentId?.value)
            putInstant("update_datetime", t.updateDatetime)
            putOptional("original_currency_id", t.originalCurrencyId?.value)
            put("original_from_amount", t.originalFromAmount.value)
        }

    private fun serializeTransactionTag(tt: TransactionTag): RawBackupRecord =
        record(BackupProtocol.ENTITY_TRANSACTION_TAG) {
            put("transaction_id", tt.transactionId.value)
            put("tag_id", tt.tagId.value)
        }

    private fun serializeTransactionAttribute(ta: TransactionAttribute): RawBackupRecord =
        record(BackupProtocol.ENTITY_TRANSACTION_ATTRIBUTE) {
            put("transaction_id", ta.transactionId.value)
            put("attribute_id", ta.attributeId.value)
            putOptional("value", ta.value)
        }

    private fun serializeExchangeRate(r: CurrencyExchangeRate): RawBackupRecord =
        record(BackupProtocol.ENTITY_CURRENCY_EXCHANGE_RATE) {
            put("from_currency_id", r.fromCurrencyId.value)
            put("to_currency_id", r.toCurrencyId.value)
            put("rate_date", r.rateDate.toString())
            put("rate", r.rate)
            putInstant("update_datetime", r.updateDatetime)
        }

    private fun serializeBudget(b: Budget): RawBackupRecord = record(BackupProtocol.ENTITY_BUDGET) {
        put("id", b.id.value)
        putOptional("title", b.title)
        putOptional("currency_id", b.currencyId?.value)
        put("amount", b.amount.value)
        putBool("include_subcategories", b.includeSubcategories)
        putInstant("start_date", b.startDate)
        putInstant("end_date", b.endDate)
        putOptional("recur", b.recur)
        put("recur_num", b.recurNum)
        putOptional("parent_budget_id", b.parentBudgetId?.value)
        putBool("expanded", b.expanded)
        putBool("include_credit", b.includeCredit)
        putInstant("update_datetime", b.updateDatetime)
        putOptional("budget_account_id", b.budgetAccountId?.value)
        putOptional("budget_currency_id", b.budgetCurrencyId?.value)
    }

    private fun serializeBudgetCategory(bc: BudgetCategory): RawBackupRecord =
        record(BackupProtocol.ENTITY_BUDGET_CATEGORY) {
            put("budget_id", bc.budgetId.value)
            put("category_id", bc.categoryId.value)
        }

    private fun serializeBudgetTag(bt: BudgetTag): RawBackupRecord =
        record(BackupProtocol.ENTITY_BUDGET_TAG) {
            put("budget_id", bt.budgetId.value)
            put("tag_id", bt.tagId.value)
        }

    private fun serializeNotificationTemplate(t: NotificationTemplate): RawBackupRecord =
        record(BackupProtocol.ENTITY_NOTIFICATION_TEMPLATE) {
            put("id", t.id.value)
            put("title", t.title)
            putOptional("description", t.description.takeIf(String::isNotEmpty))
            put("template", t.template)
            putOptional("note", t.note)
            putOptional("category_id", t.categoryId?.value)
            putOptional("payee_id", t.payeeId?.value)
            putOptional("tag_id", t.tagId?.value)
            putOptional("account_id", t.accountId?.value)
            putOptional("to_account_id", t.toAccountId?.value)
            putBool("is_income", t.isIncome)
            putBool("match_group_summary", t.matchGroupSummary)
            putBool("is_active", t.isActive)
            put("sort_order", t.sortOrder)
            putInstant("update_datetime", t.updateDatetime)
        }

    private inline fun record(
        entity: String,
        build: MutableMap<String, String>.() -> Unit,
    ): RawBackupRecord {
        val values = LinkedHashMap<String, String>()
        values.build()
        return RawBackupRecord(entity, values)
    }

    private fun MutableMap<String, String>.put(key: String, value: Any) {
        this[key] = value.toString()
    }

    private fun MutableMap<String, String>.putOptional(key: String, value: Any?) {
        if (value != null) {
            this[key] = value.toString()
        }
    }

    private fun MutableMap<String, String>.putBool(key: String, value: Boolean) {
        this[key] = if (value) "1" else "0"
    }

    private fun MutableMap<String, String>.putInstant(key: String, value: Instant?) {
        if (value != null) {
            this[key] = value.toEpochMilliseconds().toString()
        }
    }
}
