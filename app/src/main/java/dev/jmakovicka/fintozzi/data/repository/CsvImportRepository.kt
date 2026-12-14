package dev.jmakovicka.fintozzi.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import androidx.room3.withReadTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.csv.CsvImportError
import dev.jmakovicka.fintozzi.data.csv.CsvImportException
import dev.jmakovicka.fintozzi.data.csv.CsvTransactionImportParser
import dev.jmakovicka.fintozzi.data.csv.CsvTransferMatcher
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import java.io.IOException
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class CsvImportAccountOption(
    val account: Account,
    val currency: Currency,
)

data class CsvImportSummary(
    val accountTitle: String,
    val importedTransactionsCount: Int,
    val pairedTransfersCount: Int = 0,
    val createdCategoriesCount: Int,
    val createdPayeesCount: Int,
    val createdTagsCount: Int,
    val createdCurrenciesCount: Int,
)

@Singleton
class CsvImportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: MainDatabase,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val payeeDao: PayeeDao,
    private val tagDao: TagDao,
    private val transactionTagDao: TransactionTagDao,
    private val transactionDao: TransactionDao,
    private val runningBalanceDao: RunningBalanceDao,
) {

    /**
     * Observes active accounts paired with their currencies for the import target picker.
     */
    fun observeActiveAccounts(): Flow<List<CsvImportAccountOption>> = combine(
        accountDao.observeAll(),
        currencyDao.observeAll(),
    ) { accounts, currencies ->
        val currencyById = currencies.associateBy { it.id }
        accounts
            .asSequence()
            .filter { it.isActive }
            .sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
            .mapNotNull { account ->
                val currency = currencyById[account.currencyId] ?: return@mapNotNull null
                CsvImportAccountOption(account = account, currency = currency)
            }
            .toList()
    }

    /**
     * Resolves a human-readable file name for a SAF [uri] on [Dispatchers.IO].
     */
    suspend fun resolveDisplayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    /**
     * Imports transactions from an RFC 4180 CSV file at [uri] into [accountId] atomically.
     *
     * When [counterAccountIds] is non-empty, eligible payee-less CSV rows that unambiguously match
     * an opposite-side same-currency regular transaction in those accounts are converted into
     * transfers instead of inserting duplicate transactions.
     */
    suspend fun importFromUri(
        accountId: AccountId,
        uri: Uri,
        counterAccountIds: Set<AccountId> = emptySet(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        now: Instant = Clock.System.now(),
    ): CsvImportSummary = withContext(Dispatchers.IO) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected CSV file.")
        inputStream.use { stream ->
            InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                importFromReader(
                    accountId = accountId,
                    reader = reader,
                    counterAccountIds = counterAccountIds,
                    timeZone = timeZone,
                    now = now,
                )
            }
        }
    }

    /**
     * Imports transactions from [reader] into [accountId] inside a single database transaction,
     * pairing unambiguous opposite-side transactions in [counterAccountIds] as transfers,
     * auto-creating missing categories (preserving hierarchy), payees, tags, and original
     * currencies, and rebuilding running balances and account totals in O(N log N) time.
     */
    suspend fun importFromReader(
        accountId: AccountId,
        reader: Reader,
        counterAccountIds: Set<AccountId> = emptySet(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        now: Instant = Clock.System.now(),
    ): CsvImportSummary = withContext(Dispatchers.IO) {
        val initialSnapshot = database.withReadTransaction {
            val account = accountDao.getById(accountId)
                ?: throw CsvImportException(
                    error = CsvImportError.AccountNotFound(accountId.value),
                    message = "Target account ${accountId.value} not found",
                )
            val currency = currencyDao.getById(account.currencyId)
                ?: throw IOException("Currency ${account.currencyId.value} not found for account.")
            val decimalsByKey = currencyDao.getAll()
                .mapNotNull { curr ->
                    val key = curr.name.trim().lowercase(Locale.ROOT)
                    if (key.isEmpty()) null else key to curr.storageDecimals
                }
                .toMap()
            InitialImportSnapshot(
                account = account,
                currency = currency,
                currencyDecimalsByKey = decimalsByKey,
            )
        }
        val initialAccount = initialSnapshot.account
        val initialCurrency = initialSnapshot.currency
        val initialCurrencyDecimalsByKey = initialSnapshot.currencyDecimalsByKey

        // Parse and validate the full CSV file before acquiring the SQLite writer lock.
        val parsedRows = CsvTransactionImportParser.parse(
            reader = reader,
            accountCurrencyName = initialCurrency.name,
            timeZone = timeZone,
            accountStorageDecimals = initialCurrency.storageDecimals,
            originalStorageDecimalsProvider = { rawName ->
                initialCurrencyDecimalsByKey[rawName.trim().lowercase(Locale.ROOT)]
                    ?: Currency.DEFAULT_DECIMALS
            },
        )

        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val account = accountDao.getById(accountId)
                    ?: throw CsvImportException(
                        error = CsvImportError.AccountNotFound(accountId.value),
                        message = "Target account ${accountId.value} not found",
                    )

                if (parsedRows.isEmpty()) {
                    return@immediateTransaction CsvImportSummary(
                        accountTitle = account.title,
                        importedTransactionsCount = 0,
                        createdCategoriesCount = 0,
                        createdPayeesCount = 0,
                        createdTagsCount = 0,
                        createdCurrenciesCount = 0,
                    )
                }

                // Verify account currency and any referenced currency decimal scales did not
                // change between pre-transaction CSV parsing and acquiring the writer lock.
                val currentCurrencies = currencyDao.getAll()
                val currentAccountCurrency = currentCurrencies.firstOrNull { it.id == account.currencyId }
                    ?: throw IOException("Currency ${account.currencyId.value} not found for account.")
                if (
                    account.currencyId != initialAccount.currencyId ||
                    currentAccountCurrency.storageDecimals != initialCurrency.storageDecimals ||
                    !currentAccountCurrency.name.trim().equals(initialCurrency.name.trim(), ignoreCase = true)
                ) {
                    throw IOException(
                        "Account currency settings changed during CSV import. Please retry the import.",
                    )
                }

                val currencyByKey = HashMap<String, CurrencyId>()
                val currentDecimalsByKey = HashMap<String, Int>()
                for (currency in currentCurrencies) {
                    val key = currency.name.trim().lowercase(Locale.ROOT)
                    if (key.isNotEmpty()) {
                        currencyByKey.putIfAbsent(key, currency.id)
                        currentDecimalsByKey.putIfAbsent(key, currency.storageDecimals)
                    }
                }

                for (row in parsedRows) {
                    if (!row.originalFromAmount.isZero && !row.originalCurrencyName.isNullOrEmpty()) {
                        val key = row.originalCurrencyName.lowercase(Locale.ROOT)
                        val parsedDecimals = initialCurrencyDecimalsByKey[key] ?: Currency.DEFAULT_DECIMALS
                        val currentDecimals = currentDecimalsByKey[key] ?: Currency.DEFAULT_DECIMALS
                        if (currentDecimals != parsedDecimals) {
                            throw IOException(
                                "Currency '${row.originalCurrencyName}' decimals changed during CSV import. Please retry the import.",
                            )
                        }
                    }
                }

                // Load existing lookup caches.
                val existingCategories = categoryDao.getAll()
                val categoryByParentAndKey = HashMap<Pair<CategoryId?, String>, Category>(
                    existingCategories.size * 2,
                )
                val nextCategorySortOrder = HashMap<CategoryId?, Int>()
                for (category in existingCategories) {
                    val key = category.parentId to category.title.trim().lowercase(Locale.ROOT)
                    categoryByParentAndKey.putIfAbsent(key, category)
                    val currentNext = nextCategorySortOrder[category.parentId] ?: 0
                    if (category.sortOrder + 1 > currentNext) {
                        nextCategorySortOrder[category.parentId] = category.sortOrder + 1
                    }
                }

                val payeeByKey = HashMap<String, PayeeId>()
                for (payee in payeeDao.getAll()) {
                    val key = payee.title?.trim()?.lowercase(Locale.ROOT)
                    if (!key.isNullOrEmpty()) {
                        payeeByKey.putIfAbsent(key, payee.id)
                    }
                }

                val tagByKey = HashMap<String, TagId>()
                for (tag in tagDao.getAll()) {
                    val key = tag.title?.trim()?.lowercase(Locale.ROOT)
                    if (!key.isNullOrEmpty()) {
                        tagByKey.putIfAbsent(key, tag.id)
                    }
                }

                var createdCategoriesCount = 0
                var createdPayeesCount = 0
                var createdTagsCount = 0
                var createdCurrenciesCount = 0

                suspend fun resolveCategory(path: List<String>, fromAmount: Amount): CategoryId? {
                    if (path.isEmpty()) return null
                    var parent: Category? = null
                    for (segment in path) {
                        val lookupKey = parent?.id to segment.lowercase(Locale.ROOT)
                        val existing = categoryByParentAndKey[lookupKey]
                        if (existing != null) {
                            parent = existing
                        } else {
                            val effectiveParentId = parent?.id
                            val effectiveType = parent?.type
                                ?: if (fromAmount.isPositive) CategoryType.INCOME else CategoryType.EXPENSE
                            val sortOrder = nextCategorySortOrder[effectiveParentId] ?: 0
                            nextCategorySortOrder[effectiveParentId] = sortOrder + 1
                            val newCategory = Category(
                                title = segment,
                                parentId = effectiveParentId,
                                sortOrder = sortOrder,
                                type = effectiveType,
                                updateDatetime = now,
                            )
                            val newId = CategoryId(categoryDao.insert(newCategory))
                            val persisted = newCategory.copy(id = newId)
                            categoryByParentAndKey[lookupKey] = persisted
                            createdCategoriesCount++
                            parent = persisted
                        }
                    }
                    return parent?.id
                }

                suspend fun resolvePayee(title: String?): PayeeId? {
                    if (title.isNullOrEmpty()) return null
                    val key = title.lowercase(Locale.ROOT)
                    payeeByKey[key]?.let { return it }
                    val newId = PayeeId(
                        payeeDao.insert(
                            Payee(
                                title = title,
                                isActive = true,
                                updateDatetime = now,
                            ),
                        ),
                    )
                    payeeByKey[key] = newId
                    createdPayeesCount++
                    return newId
                }

                suspend fun resolveTags(titles: List<String>): List<TagId> {
                    if (titles.isEmpty()) return emptyList()
                    val resolved = ArrayList<TagId>(titles.size)
                    for (title in titles) {
                        if (title.isEmpty()) continue
                        val key = title.lowercase(Locale.ROOT)
                        val existingId = tagByKey[key]
                        if (existingId != null) {
                            resolved.add(existingId)
                        } else {
                            val newId = TagId(
                                tagDao.insert(
                                    Tag(
                                        title = title,
                                        isActive = true,
                                        updateDatetime = now,
                                    ),
                                ),
                            )
                            tagByKey[key] = newId
                            createdTagsCount++
                            resolved.add(newId)
                        }
                    }
                    return resolved.distinct()
                }

                suspend fun resolveCurrency(code: String?): CurrencyId? {
                    if (code.isNullOrEmpty()) return null
                    val key = code.lowercase(Locale.ROOT)
                    currencyByKey[key]?.let { return it }
                    val newId = CurrencyId(
                        currencyDao.insert(
                            Currency(
                                name = code,
                                title = code,
                                symbol = code,
                                isDefault = false,
                                updateDatetime = now,
                            ),
                        ),
                    )
                    currencyByKey[key] = newId
                    createdCurrenciesCount++
                    return newId
                }

                // Resolve eligible same-currency counter accounts and find unambiguous transfer matches.
                val requestedCounterIds = counterAccountIds.filter { it != account.id }
                val eligibleCounterAccounts = if (requestedCounterIds.isEmpty()) {
                    emptyList()
                } else {
                    requestedCounterIds
                        .chunked(BATCH_CHUNK_SIZE)
                        .flatMap { chunk -> accountDao.getByIds(chunk) }
                        .filter { it.currencyId == account.currencyId }
                }
                val eligibleCounterAccountIds = eligibleCounterAccounts.mapTo(LinkedHashSet()) { it.id }
                val pairedByRowIndex = if (eligibleCounterAccountIds.isEmpty()) {
                    emptyMap()
                } else {
                    val candidates = eligibleCounterAccountIds.toList()
                        .chunked(BATCH_CHUNK_SIZE)
                        .flatMap { chunk -> transactionDao.getTransferPairingCandidates(chunk) }
                    CsvTransferMatcher.findUnambiguousMatches(
                        parsedRows = parsedRows,
                        existingCandidates = candidates,
                        eligibleCounterAccountIds = eligibleCounterAccountIds,
                    )
                }

                val transactionsToInsert = ArrayList<Transaction>(parsedRows.size)
                val insertedTransactionTagIds = ArrayList<List<TagId>>(parsedRows.size)
                val transfersToUpdate = ArrayList<Transaction>(pairedByRowIndex.size)
                val transactionTagsToInsert = ArrayList<TransactionTag>()
                val affectedAccountIds = LinkedHashSet<AccountId>().apply { add(account.id) }

                parsedRows.forEachIndexed { index, row ->
                    val matchedExisting = pairedByRowIndex[index]
                    if (matchedExisting != null) {
                        val csvCategoryId = if (matchedExisting.categoryId == null) {
                            resolveCategory(row.categoryPath, row.fromAmount)
                        } else {
                            null
                        }
                        val csvTagIds = resolveTags(row.tagTitles)
                        for (tagId in csvTagIds) {
                            transactionTagsToInsert.add(
                                TransactionTag(transactionId = matchedExisting.id, tagId = tagId),
                            )
                        }
                        transfersToUpdate.add(
                            CsvTransferMatcher.convertToTransfer(
                                existing = matchedExisting,
                                targetAccountId = account.id,
                                csvRow = row,
                                resolvedCsvCategoryId = csvCategoryId,
                                now = now,
                            ),
                        )
                        affectedAccountIds.add(matchedExisting.fromAccountId)
                    } else {
                        val categoryId = resolveCategory(row.categoryPath, row.fromAmount)
                        val payeeId = resolvePayee(row.payeeTitle)
                        val tagIds = resolveTags(row.tagTitles)
                        val originalCurrencyId = if (!row.originalFromAmount.isZero) {
                            resolveCurrency(row.originalCurrencyName)
                        } else {
                            null
                        }
                        transactionsToInsert.add(
                            Transaction(
                                fromAccountId = account.id,
                                categoryId = categoryId,
                                payeeId = payeeId,
                                note = row.note,
                                fromAmount = row.fromAmount,
                                datetime = row.datetime,
                                type = TransactionType.REGULAR,
                                status = row.status,
                                updateDatetime = now,
                                originalCurrencyId = originalCurrencyId,
                                originalFromAmount = if (originalCurrencyId != null) row.originalFromAmount else Amount.ZERO,
                            ),
                        )
                        insertedTransactionTagIds.add(tagIds)
                    }
                }

                if (transactionsToInsert.isNotEmpty()) {
                    var offset = 0
                    transactionsToInsert.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                        val insertedIds = transactionDao.insertRawBatch(chunk)
                        insertedIds.forEachIndexed { localIndex, rawId ->
                            val tagIds = insertedTransactionTagIds[offset + localIndex]
                            if (tagIds.isNotEmpty()) {
                                val txId = TransactionId(rawId)
                                for (tagId in tagIds) {
                                    transactionTagsToInsert.add(
                                        TransactionTag(transactionId = txId, tagId = tagId),
                                    )
                                }
                            }
                        }
                        offset += chunk.size
                    }
                }
                if (transfersToUpdate.isNotEmpty()) {
                    transfersToUpdate.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                        transactionDao.updateRawBatch(chunk)
                    }
                }
                if (transactionTagsToInsert.isNotEmpty()) {
                    transactionTagsToInsert.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                        transactionTagDao.insertAll(chunk)
                    }
                }

                // Rebuild running balances and account summaries in O(N log N) time for the target
                // account and any counter accounts involved in paired transfers.
                AccountBalanceRebuildHelper.rebuildAndPersist(
                    accountIds = affectedAccountIds,
                    accountDao = accountDao,
                    transactionDao = transactionDao,
                    runningBalanceDao = runningBalanceDao,
                    deleteExistingRunningBalances = true,
                    chunkSize = BATCH_CHUNK_SIZE,
                )

                CsvImportSummary(
                    accountTitle = account.title,
                    importedTransactionsCount = transactionsToInsert.size,
                    pairedTransfersCount = transfersToUpdate.size,
                    createdCategoriesCount = createdCategoriesCount,
                    createdPayeesCount = createdPayeesCount,
                    createdTagsCount = createdTagsCount,
                    createdCurrenciesCount = createdCurrenciesCount,
                )
            }
        }
    }

    private data class InitialImportSnapshot(
        val account: Account,
        val currency: Currency,
        val currencyDecimalsByKey: Map<String, Int>,
    )

    private companion object {
        const val BATCH_CHUNK_SIZE = 500
    }
}
