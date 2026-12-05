package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.data.currency.CurrencyAmountRescaler
import dev.jmakovicka.fintozzi.data.currency.CurrencyScaleChange
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.normalizePayeeAliases
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.LocalDate
import java.util.Locale
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.IOException
import java.io.InputStream
import kotlin.time.Instant

data class ParsedBackup(
    val header: BackupHeader,
    val format: BackupFormat,
    val snapshot: BackupSnapshot,
)

class BackupParser(
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {

    @Throws(IOException::class)
    fun parse(
        inputStream: InputStream,
        unescapeNewlines: Boolean = false,
    ): ParsedBackup {
        val raw = BackupStreamCodec.read(
            inputStream = inputStream,
            forceUnescapeNewlines = unescapeNewlines,
        )
        val format = raw.header.detectFormat()
        val snapshot = convertRecords(raw.records, format)
        return ParsedBackup(header = raw.header, format = format, snapshot = snapshot)
    }

    private fun convertRecords(
        records: List<RawBackupRecord>,
        format: BackupFormat,
    ): BackupSnapshot {
        val grouped = HashMap<String, MutableList<Map<String, String>>>()
        for (record in records) {
            val normalizedEntity = normalizeEntityName(record.entity) ?: continue
            grouped.getOrPut(normalizedEntity) { mutableListOf() }.add(record.values)
        }

        val isLegacy = format == BackupFormat.FINANCISTO

        // 1. Currencies
        val parsedCurrencies = grouped[BackupProtocol.ENTITY_CURRENCY].orEmpty()
            .mapNotNull { parseCurrency(it, isLegacy) }
            .distinctBy { it.currency.id }
        val currencies = parsedCurrencies.map { it.currency }
        val currencyIds = currencies.mapTo(HashSet()) { it.id }

        // 2. Tags (including legacy `project` records converted to Tags)
        val (tags, projectIdToTagId) = parseTagsAndLegacyProjects(
            tagRows = grouped[BackupProtocol.ENTITY_TAG].orEmpty(),
            projectRows = grouped[BackupProtocol.LEGACY_PROJECT].orEmpty(),
            isLegacy = isLegacy,
        )
        val tagIds = tags.mapTo(HashSet()) { it.id }

        // 3. Categories (nested set -> adjacency list for legacy; topological sort for native)
        val categories = parseCategories(
            rows = grouped[BackupProtocol.ENTITY_CATEGORY].orEmpty(),
            isLegacy = isLegacy,
        )
        val categoryIds = categories.mapTo(HashSet()) { it.id }

        // 4. Payees
        val payees = grouped[BackupProtocol.ENTITY_PAYEE].orEmpty()
            .mapNotNull { parsePayee(it, isLegacy) }
            .distinctBy { it.id }
        val payeeIds = payees.mapTo(HashSet()) { it.id }

        // 5. Accounts
        val accounts = grouped[BackupProtocol.ENTITY_ACCOUNT].orEmpty()
            .mapNotNull { parseAccount(it, currencyIds, isLegacy) }
            .distinctBy { it.id }
        val accountIds = accounts.mapTo(HashSet()) { it.id }

        // 6. Attributes
        val attributes = grouped[BackupProtocol.ENTITY_ATTRIBUTE].orEmpty()
            .mapNotNull { parseAttribute(it, isLegacy) }
            .distinctBy { it.id }
        val attributeIds = attributes.mapTo(HashSet()) { it.id }

        // 7. CategoryAttributes
        val categoryAttributes = grouped[BackupProtocol.ENTITY_CATEGORY_ATTRIBUTE].orEmpty()
            .mapNotNull { row ->
                val categoryId = row.positiveLong("category_id")?.let(::CategoryId)
                    ?.takeIf { it in categoryIds } ?: return@mapNotNull null
                val attributeId = row.positiveLong("attribute_id")?.let(::AttributeId)
                    ?.takeIf { it in attributeIds } ?: return@mapNotNull null
                CategoryAttribute(categoryId = categoryId, attributeId = attributeId)
            }
            .distinct()

        // 8. Transactions (parents first, then split children with template type propagation)
        val rawTransactions = grouped[BackupProtocol.ENTITY_TRANSACTION].orEmpty()
        val rawTransactionAttributes = grouped[BackupProtocol.ENTITY_TRANSACTION_ATTRIBUTE].orEmpty()
        val legacyDeleteAfterExpiredIds = rawTransactionAttributes
            .mapNotNull { row ->
                if (row["attribute_id"]?.toLongOrNull() != LEGACY_DELETE_AFTER_EXPIRED_ATTRIBUTE_ID) {
                    return@mapNotNull null
                }
                if (!row.booleanValue("value", false)) return@mapNotNull null
                row.positiveLong("transaction_id")?.let(::TransactionId)
            }
            .toSet()
        val transactions = parseTransactions(
            rows = rawTransactions,
            accountIds = accountIds,
            categoryIds = categoryIds,
            payeeIds = payeeIds,
            currencyIds = currencyIds,
            legacyDeleteAfterExpiredIds = legacyDeleteAfterExpiredIds,
            isLegacy = isLegacy,
        )
        val transactionIds = transactions.mapTo(HashSet()) { it.id }

        // 8b. TransactionTags (native + legacy project_id / inline tag_ids)
        val transactionTags = buildList {
            for (row in grouped[BackupProtocol.ENTITY_TRANSACTION_TAG].orEmpty()) {
                val txId = row.positiveLong("transaction_id")?.let(::TransactionId)
                    ?.takeIf { it in transactionIds } ?: continue
                val tagId = row.positiveLong("tag_id")?.let(::TagId)
                    ?.takeIf { it in tagIds } ?: continue
                add(TransactionTag(transactionId = txId, tagId = tagId))
            }
            for (row in rawTransactions) {
                val txId = row.entityId()?.let(::TransactionId)
                    ?.takeIf { it in transactionIds } ?: continue
                row.positiveLong("project_id")?.let { rawProjId ->
                    projectIdToTagId[rawProjId]?.takeIf { it in tagIds }?.let { mappedTagId ->
                        add(TransactionTag(transactionId = txId, tagId = mappedTagId))
                    }
                }
                for (rawTagId in parseCommaSeparatedIds(row["tag_ids"] ?: row["tag_id"])) {
                    val tagId = TagId(rawTagId)
                    if (tagId in tagIds) {
                        add(TransactionTag(transactionId = txId, tagId = tagId))
                    }
                }
            }
        }.distinct()

        // 9. TransactionAttributes (skips system attributes like attribute_id = -1, mapped above onto Transaction.deleteAfterExpired)
        val transactionAttributes = rawTransactionAttributes
            .mapNotNull { row ->
                val transactionId = row.positiveLong("transaction_id")?.let(::TransactionId)
                    ?.takeIf { it in transactionIds } ?: return@mapNotNull null
                val attributeId = row.positiveLong("attribute_id")?.let(::AttributeId)
                    ?.takeIf { it in attributeIds } ?: return@mapNotNull null
                TransactionAttribute(
                    transactionId = transactionId,
                    attributeId = attributeId,
                    value = row["value"],
                )
            }
            .associateBy { it.transactionId to it.attributeId }
            .values
            .toList()

        // 10. Exchange rates
        val exchangeRates = grouped[BackupProtocol.ENTITY_CURRENCY_EXCHANGE_RATE].orEmpty()
            .mapNotNull { parseExchangeRate(it, currencyIds, isLegacy) }
            .associateBy { Triple(it.fromCurrencyId, it.toCurrencyId, it.rateDate) }
            .values
            .toList()

        // 11. Budgets + BudgetCategory + BudgetTag (converting legacy project links)
        val rawBudgets = grouped[BackupProtocol.ENTITY_BUDGET].orEmpty()
        val parsedBudgets = parseBudgets(
            rows = rawBudgets,
            currencyIds = currencyIds,
            accountIds = accountIds,
            isLegacy = isLegacy,
        )
        val budgetIds = parsedBudgets.mapTo(HashSet()) { it.id }

        val budgetCategories = buildList {
            for (row in rawBudgets) {
                val budgetId = row.entityId()?.let(::BudgetId)?.takeIf { it in budgetIds } ?: continue
                for (catId in parseCommaSeparatedIds(row["category_id"])) {
                    val categoryId = CategoryId(catId)
                    if (categoryId in categoryIds) {
                        add(BudgetCategory(budgetId = budgetId, categoryId = categoryId))
                    }
                }
            }
            for (row in grouped[BackupProtocol.ENTITY_BUDGET_CATEGORY].orEmpty()) {
                val budgetId = row.positiveLong("budget_id")?.let(::BudgetId)
                    ?.takeIf { it in budgetIds } ?: continue
                val categoryId = row.positiveLong("category_id")?.let(::CategoryId)
                    ?.takeIf { it in categoryIds } ?: continue
                add(BudgetCategory(budgetId = budgetId, categoryId = categoryId))
            }
        }.distinct()

        val budgetTags = buildList {
            for (row in rawBudgets) {
                val budgetId = row.entityId()?.let(::BudgetId)?.takeIf { it in budgetIds } ?: continue
                for (projId in parseCommaSeparatedIds(row["project_id"])) {
                    val tagId = projectIdToTagId[projId] ?: continue
                    if (tagId in tagIds) {
                        add(BudgetTag(budgetId = budgetId, tagId = tagId))
                    }
                }
                for (rawTagId in parseCommaSeparatedIds(row["tag_id"] ?: row["tag_ids"])) {
                    val tagId = TagId(rawTagId)
                    if (tagId in tagIds) {
                        add(BudgetTag(budgetId = budgetId, tagId = tagId))
                    }
                }
            }
            for (row in grouped[BackupProtocol.LEGACY_BUDGET_PROJECT].orEmpty()) {
                val budgetId = row.positiveLong("budget_id")?.let(::BudgetId)
                    ?.takeIf { it in budgetIds } ?: continue
                val rawProjId = row.positiveLong("project_id") ?: continue
                val tagId = projectIdToTagId[rawProjId]?.takeIf { it in tagIds } ?: continue
                add(BudgetTag(budgetId = budgetId, tagId = tagId))
            }
            for (row in grouped[BackupProtocol.ENTITY_BUDGET_TAG].orEmpty()) {
                val budgetId = row.positiveLong("budget_id")?.let(::BudgetId)
                    ?.takeIf { it in budgetIds } ?: continue
                val tagId = row.positiveLong("tag_id")?.let(::TagId)
                    ?.takeIf { it in tagIds } ?: continue
                add(BudgetTag(budgetId = budgetId, tagId = tagId))
            }
        }.distinct()

        val (finalAccounts, finalTransactions, finalBudgets) = if (isLegacy) {
            val legacyScaleChanges = buildMap {
                for (parsed in parsedCurrencies) {
                    val sourceScale = maxOf(Currency.DEFAULT_DECIMALS, parsed.rawDecimals)
                    val targetScale = parsed.currency.storageDecimals
                    if (sourceScale != targetScale) {
                        put(
                            parsed.currency.id,
                            CurrencyScaleChange(
                                fromDecimals = sourceScale,
                                toDecimals = targetScale,
                            ),
                        )
                    }
                }
            }
            val rescaled = CurrencyAmountRescaler.rescaleDataset(
                scaleChanges = legacyScaleChanges,
                accounts = accounts,
                transactions = transactions,
                budgets = parsedBudgets,
            ) ?: throw BackupFormatException(
                "Monetary amount overflow while rescaling legacy backup",
            )
            Triple(rescaled.accounts, rescaled.transactions, rescaled.budgets)
        } else {
            Triple(accounts, transactions, parsedBudgets)
        }

        val notificationTemplates = grouped[BackupProtocol.ENTITY_NOTIFICATION_TEMPLATE].orEmpty()
            .mapNotNull { row ->
                parseNotificationTemplate(
                    row = row,
                    accountIds = accountIds,
                    categoryIds = categoryIds,
                    payeeIds = payeeIds,
                    tagIds = tagIds,
                    projectIdToTagId = projectIdToTagId,
                    isLegacy = isLegacy,
                )
            }
            .distinctBy { it.id }

        return BackupSnapshot(
            currencies = currencies,
            tags = tags,
            categories = categories,
            payees = payees,
            accounts = finalAccounts,
            attributes = attributes,
            categoryAttributes = categoryAttributes,
            transactions = finalTransactions,
            transactionTags = transactionTags,
            transactionAttributes = transactionAttributes,
            exchangeRates = exchangeRates,
            budgets = finalBudgets,
            budgetCategories = budgetCategories,
            budgetTags = budgetTags,
            notificationTemplates = notificationTemplates,
        )
    }

    private data class ParsedCurrency(
        val currency: Currency,
        val rawDecimals: Int,
    )

    private fun normalizeEntityName(entity: String): String? {
        val lower = entity.lowercase(Locale.ROOT)
        if (lower in BackupProtocol.IGNORED_ENTITIES) return null
        return when (lower) {
            BackupProtocol.LEGACY_ATTRIBUTES -> BackupProtocol.ENTITY_ATTRIBUTE
            BackupProtocol.LEGACY_TRANSACTIONS -> BackupProtocol.ENTITY_TRANSACTION
            BackupProtocol.LEGACY_TAGS -> BackupProtocol.ENTITY_TAG
            BackupProtocol.LEGACY_TRANSACTION_TAGS -> BackupProtocol.ENTITY_TRANSACTION_TAG
            BackupProtocol.LEGACY_BUDGET_TAGS -> BackupProtocol.ENTITY_BUDGET_TAG
            BackupProtocol.LEGACY_SMS_TEMPLATE -> BackupProtocol.ENTITY_NOTIFICATION_TEMPLATE
            else -> lower
        }
    }

    private fun parseCurrency(row: Map<String, String>, isLegacy: Boolean): ParsedCurrency? {
        val id = row.entityId() ?: return null
        val name = row["name"].orEmpty()
        val title = row["title"] ?: name
        val rawDecimals = row.intValue("decimals", Currency.DEFAULT_DECIMALS)
        return ParsedCurrency(
            currency = Currency(
                id = CurrencyId(id),
                name = name,
                title = title,
                symbol = row["symbol"].orEmpty(),
                isDefault = row.booleanValue("is_default", false),
                decimals = Currency.clampDecimals(rawDecimals),
                decimalSeparator = row["decimal_separator"],
                groupSeparator = row["group_separator"],
                symbolFormat = parseSymbolFormat(row["symbol_format"]),
                updateDatetime = row.optionalInstant(
                    keys = listOf("update_datetime", "updated_on"),
                    treatZeroAsNull = isLegacy,
                ),
            ),
            rawDecimals = rawDecimals,
        )
    }

    private fun parseTag(row: Map<String, String>, isLegacy: Boolean): Tag? {
        val id = row.entityId() ?: return null
        return Tag(
            id = TagId(id),
            title = row["title"],
            color = row["color"]?.toIntOrNull(),
            isActive = row.booleanValue("is_active", true),
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
        )
    }

    private fun parseTagsAndLegacyProjects(
        tagRows: List<Map<String, String>>,
        projectRows: List<Map<String, String>>,
        isLegacy: Boolean,
    ): Pair<List<Tag>, Map<Long, TagId>> {
        val tags = ArrayList<Tag>()
        val usedIds = HashSet<Long>()
        val tagIdByNormalizedTitle = HashMap<String, TagId>()

        for (row in tagRows) {
            val tag = parseTag(row, isLegacy) ?: continue
            if (!usedIds.add(tag.id.value)) continue
            tags.add(tag)
            val normTitle = tag.title?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            if (normTitle != null && normTitle !in tagIdByNormalizedTitle) {
                tagIdByNormalizedTitle[normTitle] = tag.id
            }
        }

        var nextId = (usedIds.maxOrNull() ?: 0L) + 1L
        val projectIdToTagId = HashMap<Long, TagId>()
        val seenProjectIds = HashSet<Long>()

        for (row in projectRows) {
            val rawProjectId = row.entityId() ?: continue
            if (!seenProjectIds.add(rawProjectId)) continue
            val title = row["title"]
            val normTitle = title?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            val existingByTitle = normTitle?.let { tagIdByNormalizedTitle[it] }
            if (existingByTitle != null) {
                projectIdToTagId[rawProjectId] = existingByTitle
                continue
            }

            val assignedId = if (usedIds.add(rawProjectId)) {
                if (rawProjectId >= nextId) nextId = rawProjectId + 1L
                TagId(rawProjectId)
            } else {
                while (!usedIds.add(nextId)) {
                    nextId++
                }
                TagId(nextId++)
            }
            val tag = Tag(
                id = assignedId,
                title = title,
                color = null,
                isActive = row.booleanValue("is_active", true),
                updateDatetime = row.optionalInstant(
                    keys = listOf("update_datetime", "updated_on"),
                    treatZeroAsNull = isLegacy,
                ),
            )
            tags.add(tag)
            projectIdToTagId[rawProjectId] = assignedId
            if (normTitle != null && normTitle !in tagIdByNormalizedTitle) {
                tagIdByNormalizedTitle[normTitle] = assignedId
            }
        }

        return tags to projectIdToTagId
    }

    private fun parseCategories(
        rows: List<Map<String, String>>,
        isLegacy: Boolean,
    ): List<Category> {
        val validRows = rows.mapNotNull { row ->
            val id = row.entityId() ?: return@mapNotNull null
            id to row
        }.distinctBy { it.first }

        if (validRows.isEmpty()) return emptyList()

        val hasNestedSet = validRows.any { (_, row) ->
            row.containsKey("left") && row.containsKey("right") && !row.containsKey("parent_id")
        }

        return if (hasNestedSet) {
            parseLegacyNestedSetCategories(validRows, isLegacy)
        } else {
            parseAdjacencyListCategories(validRows, isLegacy)
        }
    }

    private fun parseLegacyNestedSetCategories(
        rows: List<Pair<Long, Map<String, String>>>,
        isLegacy: Boolean,
    ): List<Category> {
        data class NestedCategory(
            val id: CategoryId,
            val left: Int,
            val right: Int,
            val row: Map<String, String>,
        )

        val sorted = rows
            .map { (id, row) ->
                NestedCategory(
                    id = CategoryId(id),
                    left = row.intValue("left", 0),
                    right = row.intValue("right", 0),
                    row = row,
                )
            }
            .sortedWith(compareBy<NestedCategory> { it.left }.thenByDescending { it.right })

        val stack = ArrayDeque<NestedCategory>()
        val siblingCounter = HashMap<CategoryId?, Int>()
        val result = ArrayList<Category>(sorted.size)

        for (item in sorted) {
            while (stack.isNotEmpty() && stack.last().right < item.left) {
                stack.removeLast()
            }
            val parentId = stack.lastOrNull()?.id
            val siblingOrder = siblingCounter.getOrDefault(parentId, 0)
            siblingCounter[parentId] = siblingOrder + 1

            val row = item.row
            result.add(
                Category(
                    id = item.id,
                    title = row["title"].orEmpty(),
                    parentId = parentId,
                    sortOrder = row["sort_order"]?.toIntOrNull() ?: siblingOrder,
                    type = parseCategoryType(row["type"]),
                    updateDatetime = row.optionalInstant(
                        keys = listOf("update_datetime", "updated_on"),
                        treatZeroAsNull = isLegacy,
                    ),
                )
            )
            stack.addLast(item)
        }

        return result
    }

    private fun parseAdjacencyListCategories(
        rows: List<Pair<Long, Map<String, String>>>,
        isLegacy: Boolean,
    ): List<Category> {
        val allIds = rows.mapTo(HashSet()) { CategoryId(it.first) }
        val parsed = rows.map { (id, row) ->
            val categoryId = CategoryId(id)
            val parentId = row.positiveLong("parent_id")
                ?.let(::CategoryId)
                ?.takeIf { it != categoryId && it in allIds }
            Category(
                id = categoryId,
                title = row["title"].orEmpty(),
                parentId = parentId,
                sortOrder = row.intValue("sort_order", 0),
                type = parseCategoryType(row["type"]),
                updateDatetime = row.optionalInstant(
                    keys = listOf("update_datetime", "updated_on"),
                    treatZeroAsNull = isLegacy,
                ),
            )
        }

        return topologicalSort(
            items = parsed,
            idOf = { it.id },
            parentIdOf = { it.parentId },
            clearParent = { it.copy(parentId = null) },
        )
    }

    private fun parsePayee(
        row: Map<String, String>,
        isLegacy: Boolean,
    ): Payee? {
        val id = row.entityId() ?: return null
        return Payee(
            id = PayeeId(id),
            title = row["title"],
            aliases = normalizePayeeAliases(row["aliases"]),
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
            isActive = row.booleanValue("is_active", true),
        )
    }

    private fun parseNotificationTemplate(
        row: Map<String, String>,
        accountIds: Set<AccountId>,
        categoryIds: Set<CategoryId>,
        payeeIds: Set<PayeeId>,
        tagIds: Set<TagId>,
        projectIdToTagId: Map<Long, TagId>,
        isLegacy: Boolean,
    ): NotificationTemplate? {
        val id = row.entityId() ?: return null
        val title = row["title"]?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val pattern = row["template"]?.trim()?.takeIf(String::isNotEmpty) ?: return null

        val rawTagId = row.positiveLong("tag_id")?.let(::TagId)
            ?: row.positiveLong("project_id")?.let { projectIdToTagId[it] }

        return NotificationTemplate(
            id = NotificationTemplateId(id),
            title = title,
            description = row["description"]?.trim().orEmpty(),
            template = pattern,
            note = row["note"]?.trim()?.takeIf(String::isNotEmpty),
            categoryId = row.positiveLong("category_id")?.let(::CategoryId)?.takeIf { it in categoryIds },
            payeeId = row.positiveLong("payee_id")?.let(::PayeeId)?.takeIf { it in payeeIds },
            tagId = rawTagId?.takeIf { it in tagIds },
            accountId = row.positiveLong("account_id")?.let(::AccountId)?.takeIf { it in accountIds },
            toAccountId = row.positiveLong("to_account_id")?.let(::AccountId)?.takeIf { it in accountIds },
            isIncome = row.booleanValue("is_income", false),
            matchGroupSummary = row.booleanValue("match_group_summary", false),
            isActive = row.booleanValue("is_active", true),
            sortOrder = row.intValue("sort_order", 0),
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
        )
    }

    private fun parseAccount(
        row: Map<String, String>,
        currencyIds: Set<CurrencyId>,
        isLegacy: Boolean,
    ): Account? {
        val id = row.entityId() ?: return null
        val currencyId = row.positiveLong("currency_id")?.let(::CurrencyId)
            ?.takeIf { it in currencyIds }
            ?: throw BackupFormatException(
                "Account $id references missing currency_id=${row["currency_id"]}"
            )

        val accountType = normalizeAccountType(row["type"])
        val creationMillis = row.firstLong(listOf("creation_datetime", "creation_date")) ?: 0L

        return Account(
            id = AccountId(id),
            title = row["title"].orEmpty(),
            creationDatetime = Instant.fromEpochMilliseconds(creationMillis),
            currencyId = currencyId,
            totalAmount = Amount(row.longValue("total_amount", 0L)),
            type = accountType,
            issuer = row["issuer"],
            number = row["number"],
            sortOrder = row.intValue("sort_order", 0),
            isActive = row.booleanValue("is_active", true),
            isIncludeIntoTotals = row.booleanValue("is_include_into_totals", true),
            isIncludeIntoReports = row.booleanValue("is_include_into_reports", true),
            totalLimit = Amount(row.longValue("total_limit", 0L)),
            note = row["note"],
            lastTransactionDatetime = row.optionalInstant(
                keys = listOf("last_transaction_datetime", "last_transaction_date"),
                treatZeroAsNull = isLegacy,
            ),
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
        )
    }

    private fun parseAttribute(row: Map<String, String>, isLegacy: Boolean): Attribute? {
        val id = row.entityId() ?: return null
        return Attribute(
            id = AttributeId(id),
            type = parseAttributeType(row["type"]),
            title = row["title"] ?: row["name"],
            listValues = row["list_values"],
            defaultValue = row["default_value"],
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
        )
    }

    private fun parseTransactions(
        rows: List<Map<String, String>>,
        accountIds: Set<AccountId>,
        categoryIds: Set<CategoryId>,
        payeeIds: Set<PayeeId>,
        currencyIds: Set<CurrencyId>,
        legacyDeleteAfterExpiredIds: Set<TransactionId>,
        isLegacy: Boolean,
    ): List<Transaction> {
        val parsed = rows.mapNotNull { row ->
            val id = row.entityId() ?: return@mapNotNull null
            val txId = TransactionId(id)
            val fromAccountId = row.positiveLong("from_account_id")?.let(::AccountId)
                ?.takeIf { it in accountIds }
                ?: return@mapNotNull null
            val toAccountId = row.positiveLong("to_account_id")?.let(::AccountId)
                ?.takeIf { it in accountIds }

            val rawCategoryId = row["category_id"]?.toLongOrNull()
            val isLegacySplitParent = rawCategoryId == -1L
            val categoryId = if (isLegacySplitParent) {
                null
            } else {
                rawCategoryId?.takeIf { it > 0L }?.let(::CategoryId)?.takeIf { it in categoryIds }
            }
            val isSplitParent = isLegacySplitParent || row.booleanValue("is_split_parent", false)

            val rawType = row["type"] ?: row["is_template"]
            val transactionType = parseTransactionType(rawType)

            val rawParentId = row.positiveLong("parent_id")?.let(::TransactionId)
                ?.takeIf { it.value != id }

            val deleteAfterExpired = transactionType == TransactionType.SCHEDULED &&
                rawParentId == null &&
                (row.booleanValue("delete_after_expired", false) || txId in legacyDeleteAfterExpiredIds)

            Transaction(
                id = txId,
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                note = row["note"],
                fromAmount = Amount(row.longValue("from_amount", 0L)),
                toAmount = Amount(row.longValue("to_amount", 0L)),
                datetime = Instant.fromEpochMilliseconds(row.longValue("datetime", 0L)),
                type = transactionType,
                isSplitParent = isSplitParent,
                templateName = row["template_name"],
                recurrence = row["recurrence"],
                notificationOptions = row["notification_options"],
                deleteAfterExpired = deleteAfterExpired,
                status = parseTransactionStatus(row["status"]),
                lastRecurrence = row["last_recurrence"]?.toLongOrNull()
                    ?.takeUnless { isLegacy && it == 0L },
                payeeId = row.positiveLong("payee_id")?.let(::PayeeId)?.takeIf { it in payeeIds },
                parentId = rawParentId,
                updateDatetime = row.optionalInstant(
                    keys = listOf("update_datetime", "updated_on"),
                    treatZeroAsNull = isLegacy,
                ),
                originalCurrencyId = row.positiveLong("original_currency_id")?.let(::CurrencyId)
                    ?.takeIf { it in currencyIds },
                originalFromAmount = Amount(row.longValue("original_from_amount", 0L)),
            )
        }.distinctBy { it.id }

        val parents = parsed.filter { it.parentId == null }
        val parentById = parents.associateBy { it.id }
        val validChildren = parsed.mapNotNull { tx ->
            val parentId = tx.parentId ?: return@mapNotNull null
            val parent = parentById[parentId] ?: return@mapNotNull null
            if (!SplitTransactionRules.isValidSplitAccounts(tx, parent.fromAccountId)) {
                return@mapNotNull null
            }
            // Legacy 20110903_0129_alter_template_splits.sql fix: inherit parent's TEMPLATE/SCHEDULED type
            val normalizedType = if (parent.type != TransactionType.REGULAR) parent.type else tx.type
            if (tx.type != normalizedType || tx.isSplitParent) {
                tx.copy(type = normalizedType, isSplitParent = false)
            } else {
                tx
            }
        }

        val parentIdsWithChildren = validChildren.mapNotNullTo(HashSet()) { it.parentId }
        val normalizedParents = parents.map { parent ->
            val hasChildren = parent.id in parentIdsWithChildren
            if (parent.isSplitParent != hasChildren) {
                parent.copy(isSplitParent = hasChildren)
            } else {
                parent
            }
        }

        return normalizedParents + validChildren
    }

    private fun parseExchangeRate(
        row: Map<String, String>,
        currencyIds: Set<CurrencyId>,
        isLegacy: Boolean,
    ): CurrencyExchangeRate? {
        val fromCurrencyId = row.positiveLong("from_currency_id")?.let(::CurrencyId)
            ?.takeIf { it in currencyIds } ?: return null
        val toCurrencyId = row.positiveLong("to_currency_id")?.let(::CurrencyId)
            ?.takeIf { it in currencyIds } ?: return null
        val rateDate = parseLocalDate(row["rate_date"]) ?: return null
        val rate = row["rate"]?.toDoubleOrNull() ?: return null
        return CurrencyExchangeRate(
            fromCurrencyId = fromCurrencyId,
            toCurrencyId = toCurrencyId,
            rateDate = rateDate,
            rate = rate,
            updateDatetime = row.optionalInstant(
                keys = listOf("update_datetime", "updated_on"),
                treatZeroAsNull = isLegacy,
            ),
        )
    }

    private fun parseBudgets(
        rows: List<Map<String, String>>,
        currencyIds: Set<CurrencyId>,
        accountIds: Set<AccountId>,
        isLegacy: Boolean,
    ): List<Budget> {
        val validRows = rows.mapNotNull { row ->
            val id = row.entityId() ?: return@mapNotNull null
            id to row
        }.distinctBy { it.first }

        val allBudgetIds = validRows.mapTo(HashSet()) { BudgetId(it.first) }

        val budgets = validRows.map { (id, row) ->
            val budgetId = BudgetId(id)
            Budget(
                id = budgetId,
                title = row["title"],
                currencyId = row.positiveLong("currency_id")?.let(::CurrencyId)
                    ?.takeIf { it in currencyIds },
                amount = Amount(row.longValue("amount", 0L)),
                includeSubcategories = row.booleanValue("include_subcategories", true),
                startDate = row.optionalInstant(listOf("start_date"), treatZeroAsNull = isLegacy),
                endDate = row.optionalInstant(listOf("end_date"), treatZeroAsNull = isLegacy),
                recur = row["recur"],
                recurNum = row.intValue("recur_num", 0),
                parentBudgetId = row.positiveLong("parent_budget_id")?.let(::BudgetId)
                    ?.takeIf { it != budgetId && it in allBudgetIds },
                expanded = row.booleanValue("expanded", false),
                includeCredit = row.booleanValue("include_credit", true),
                updateDatetime = row.optionalInstant(
                    keys = listOf("update_datetime", "updated_on"),
                    treatZeroAsNull = isLegacy,
                ),
                budgetAccountId = row.positiveLong("budget_account_id")?.let(::AccountId)
                    ?.takeIf { it in accountIds },
                budgetCurrencyId = row.positiveLong("budget_currency_id")?.let(::CurrencyId)
                    ?.takeIf { it in currencyIds },
            )
        }

        return topologicalSort(
            items = budgets,
            idOf = { it.id },
            parentIdOf = { it.parentBudgetId },
            clearParent = { it.copy(parentBudgetId = null) },
        )
    }

    private fun parseLocalDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if ('-' in trimmed) {
            return runCatching { LocalDate.parse(trimmed) }.getOrNull()
        }
        val numeric = trimmed.toLongOrNull() ?: return null
        if (numeric in 10_000_000L..99_999_999L) {
            val v = numeric.toInt()
            val y = v / 10000
            val m = (v / 100) % 100
            val d = v % 100
            runCatching { LocalDate(y, m, d) }.getOrNull()?.let { return it }
        }
        return Instant.fromEpochMilliseconds(numeric).toLocalDateTime(timeZone).date
    }

    private fun normalizeAccountType(rawType: String?): AccountType {
        val upper = rawType?.trim()?.uppercase(Locale.ROOT)
        if (upper in LEGACY_CARD_TYPES) {
            return AccountType.DEBIT_CARD
        }
        if (upper == "PAYPAL") {
            return AccountType.ELECTRONIC
        }
        return upper?.let { name -> AccountType.entries.find { it.name == name } }
            ?: AccountType.CASH
    }

    private fun parseAttributeType(raw: String?): AttributeType {
        if (raw.isNullOrBlank()) return AttributeType.TEXT
        raw.toIntOrNull()?.let { code ->
            return runCatching { AttributeType.fromCode(code) }.getOrDefault(AttributeType.TEXT)
        }
        return AttributeType.entries.find { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: AttributeType.TEXT
    }

    private fun parseCategoryType(raw: String?): CategoryType {
        if (raw.isNullOrBlank()) return CategoryType.EXPENSE
        raw.toIntOrNull()?.let { code ->
            return runCatching { CategoryType.fromCode(code) }.getOrDefault(CategoryType.EXPENSE)
        }
        return CategoryType.entries.find { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: CategoryType.EXPENSE
    }

    private fun parseSymbolFormat(raw: String?): SymbolFormat {
        if (raw.isNullOrBlank()) return SymbolFormat.RIGHT_SPACE
        val trimmed = raw.trim()
        return runCatching { SymbolFormat.fromCode(trimmed) }.getOrNull()
            ?: SymbolFormat.entries.find { it.name.equals(trimmed, ignoreCase = true) }
            ?: SymbolFormat.RIGHT_SPACE
    }

    private fun parseTransactionStatus(raw: String?): TransactionStatus {
        if (raw.isNullOrBlank()) return TransactionStatus.UNRECONCILED
        val trimmed = raw.trim()
        return runCatching { TransactionStatus.fromCode(trimmed) }.getOrNull()
            ?: TransactionStatus.entries.find { it.name.equals(trimmed, ignoreCase = true) }
            ?: TransactionStatus.UNRECONCILED
    }

    private fun parseTransactionType(raw: String?): TransactionType {
        if (raw.isNullOrBlank()) return TransactionType.REGULAR
        raw.toIntOrNull()?.let { code ->
            return runCatching { TransactionType.fromCode(code) }
                .getOrDefault(TransactionType.REGULAR)
        }
        return TransactionType.entries.find { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: TransactionType.REGULAR
    }

    private fun parseCommaSeparatedIds(raw: String?): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
    }

    private fun <T, ID> topologicalSort(
        items: List<T>,
        idOf: (T) -> ID,
        parentIdOf: (T) -> ID?,
        clearParent: (T) -> T,
    ): List<T> {
        val remaining = LinkedHashMap<ID, T>(items.size)
        for (item in items) {
            remaining[idOf(item)] = item
        }
        val placed = HashSet<ID>(items.size)
        val ordered = ArrayList<T>(items.size)

        while (remaining.isNotEmpty()) {
            val ready = remaining.values.filter { item ->
                val parentId = parentIdOf(item)
                parentId == null || parentId in placed
            }
            if (ready.isEmpty()) {
                // Defensive cycle breaker
                val next = remaining.values.first()
                val nextId = idOf(next)
                remaining.remove(nextId)
                placed.add(nextId)
                ordered.add(clearParent(next))
            } else {
                for (item in ready) {
                    val id = idOf(item)
                    remaining.remove(id)
                    placed.add(id)
                    ordered.add(item)
                }
            }
        }
        return ordered
    }

    private fun Map<String, String>.entityId(): Long? {
        val raw = this["id"] ?: this["_id"] ?: return null
        return raw.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun Map<String, String>.positiveLong(key: String): Long? {
        return this[key]?.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun Map<String, String>.firstLong(keys: List<String>): Long? {
        for (key in keys) {
            val value = this[key]?.toLongOrNull()
            if (value != null) return value
        }
        return null
    }

    private fun Map<String, String>.longValue(key: String, default: Long): Long {
        return this[key]?.toLongOrNull() ?: default
    }

    private fun Map<String, String>.intValue(key: String, default: Int): Int {
        return this[key]?.toIntOrNull() ?: default
    }

    private fun Map<String, String>.booleanValue(key: String, default: Boolean): Boolean {
        return booleanValue(key, default = null) ?: default
    }

    private fun Map<String, String>.booleanValue(key: String, default: Boolean?): Boolean? {
        val raw = this[key]?.trim() ?: return default
        return when {
            raw == "1" || raw.equals("true", ignoreCase = true) -> true
            raw == "0" || raw.equals("false", ignoreCase = true) -> false
            else -> default
        }
    }

    private fun Map<String, String>.optionalInstant(
        keys: List<String>,
        treatZeroAsNull: Boolean,
    ): Instant? {
        val millis = firstLong(keys) ?: return null
        if (treatZeroAsNull && millis == 0L) return null
        return Instant.fromEpochMilliseconds(millis)
    }

    companion object {
        private const val LEGACY_DELETE_AFTER_EXPIRED_ATTRIBUTE_ID = -1L

        private val LEGACY_CARD_TYPES = setOf(
            "VISA",
            "VISA_ELECTRON",
            "MASTERCARD",
            "MAESTRO",
            "AMEX",
        )
    }
}
