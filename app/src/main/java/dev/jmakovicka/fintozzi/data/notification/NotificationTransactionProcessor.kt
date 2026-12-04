package dev.jmakovicka.fintozzi.data.notification

import android.util.Log
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.data.repository.TagRepository
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class ProcessedNotificationTransaction(
    val transaction: Transaction,
    val template: NotificationTemplate,
    val fromAccount: Account,
    val fromCurrency: Currency?,
    val originalCurrency: Currency?,
    val payeeTitle: String?,
    val categoryId: CategoryId?,
)

@Singleton
class NotificationTransactionProcessor @Inject constructor(
    private val database: MainDatabase,
    private val templateRepository: NotificationTemplateRepository,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val payeeRepository: PayeeRepository,
    private val tagRepository: TagRepository,
    private val transactionDao: TransactionDao,
    private val transactionTagDao: TransactionTagDao,
    private val preferencesStore: AppPreferencesStore,
) {
    /**
     * Evaluates active [NotificationTemplate] rules matching [packageName] or [title],
     * and creates a transaction for the first rule whose pattern matches [body] and
     * resolves a positive amount and a valid source account.
     */
    suspend fun processNotification(
        packageName: String,
        title: String,
        body: String,
        isGroupSummary: Boolean,
        now: Instant = Clock.System.now(),
    ): ProcessedNotificationTransaction? {
        if (body.isBlank()) return null

        val templates = templateRepository.findActiveMatching(
            packageName = packageName,
            title = title,
        )
        if (templates.isEmpty()) return null

        val settings = preferencesStore.loadNotificationTemplateSettings()
        for (template in templates) {
            if (template.matchGroupSummary != isGroupSummary) continue

            val match = NotificationTemplateMatcher.match(template.template, body) ?: continue
            val price = match.price
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                Log.w(TAG, "Template ${template.id.value} matched but parsed non-positive price '${match.priceText}'")
                continue
            }

            val allAccounts = accountDao.getAll()
            val fromAccount = resolveFromAccount(
                accountName = match.accountName,
                accountDigits = match.accountDigits,
                fallbackAccountId = template.accountId,
                allAccounts = allAccounts,
            )
            if (fromAccount == null) {
                Log.w(TAG, "Template ${template.id.value} matched but no source account could be resolved")
                continue
            }

            val toAccount = resolveToAccount(
                transferToAccountName = match.transferToAccountName,
                fallbackToAccountId = template.toAccountId,
                fromAccountId = fromAccount.id,
                allAccounts = allAccounts,
            )

            val allCurrencies = currencyDao.getAll()
            val currencyById = allCurrencies.associateBy { it.id }
            val fromCurrency = currencyById[fromAccount.currencyId]
            val toCurrency = toAccount?.let { currencyById[it.currencyId] }
            val matchedForeignCurrency = match.currencyCode?.let { code ->
                allCurrencies.firstOrNull { it.name.trim().equals(code, ignoreCase = true) }
            }?.takeIf { fromCurrency != null && it.id != fromCurrency.id }

            val sign = if (template.isIncome) 1L else -1L
            val originalCurrencyId = matchedForeignCurrency?.id
            val originalFromAmount: Amount
            val fromAmount: Amount
            if (matchedForeignCurrency != null) {
                val scaledOriginal = runCatching {
                    NotificationTemplateMatcher.scaleToMinorUnits(price, matchedForeignCurrency.storageDecimals)
                }.getOrNull() ?: continue
                originalFromAmount = Amount(sign * scaledOriginal)
                fromAmount = Amount.ZERO
            } else {
                val scaledFrom = runCatching {
                    NotificationTemplateMatcher.scaleToMinorUnits(price, Currency.storageDecimalsOf(fromCurrency))
                }.getOrNull() ?: continue
                originalFromAmount = Amount.ZERO
                fromAmount = Amount(sign * scaledFrom)
            }

            val toAmount = if (toAccount != null) {
                val toSign = -sign
                val scaledTo = runCatching {
                    NotificationTemplateMatcher.scaleToMinorUnits(price, Currency.storageDecimalsOf(toCurrency))
                }.getOrNull() ?: continue
                Amount(toSign * scaledTo)
            } else {
                Amount.ZERO
            }

            val resolvedPayee = when {
                match.payeeText != null -> payeeRepository.findOrCreateByTitleOrAlias(match.payeeText, now = now)
                template.payeeId != null -> payeeRepository.getPayee(template.payeeId)
                else -> null
            }

            val resolvedCategoryId = template.categoryId
                ?: resolvedPayee?.let { payeeRepository.findLastCategoryId(it.id) }

            val resolvedTagId = when {
                match.tagText != null -> tagRepository.findOrCreateByTitle(match.tagText, now = now)?.id
                else -> template.tagId
            }

            val txDatetime = match.timestampMillis
                ?.takeIf { it > 0L }
                ?.let { Instant.fromEpochMilliseconds(it) }
                ?: now

            val resolvedNote = NotificationTemplateMatcher.resolveNote(
                templateNote = template.note,
                matchedText = match.text,
                fullBody = body,
                saveBodyToNote = settings.saveBodyToNote,
            )

            val newTransaction = Transaction(
                fromAccountId = fromAccount.id,
                toAccountId = toAccount?.id,
                categoryId = if (toAccount != null) null else resolvedCategoryId,
                payeeId = resolvedPayee?.id,
                note = resolvedNote,
                fromAmount = fromAmount,
                toAmount = toAmount,
                originalCurrencyId = originalCurrencyId,
                originalFromAmount = originalFromAmount,
                datetime = txDatetime,
                updateDatetime = now,
                status = settings.defaultStatus,
                type = TransactionType.REGULAR,
            )

            val inserted = database.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val savedTx = transactionDao.insertTransaction(newTransaction)
                    if (resolvedTagId != null) {
                        transactionTagDao.insertAll(
                            TransactionTag(transactionId = savedTx.id, tagId = resolvedTagId),
                        )
                    }
                    savedTx
                }
            }

            Log.i(TAG, "Created transaction ${inserted.id.value} from template ${template.id.value}")
            return ProcessedNotificationTransaction(
                transaction = inserted,
                template = template,
                fromAccount = fromAccount,
                fromCurrency = fromCurrency,
                originalCurrency = matchedForeignCurrency,
                payeeTitle = resolvedPayee?.title,
                categoryId = inserted.categoryId,
            )
        }

        return null
    }

    private suspend fun resolveFromAccount(
        accountName: String?,
        accountDigits: String?,
        fallbackAccountId: dev.jmakovicka.fintozzi.db.entities.AccountId?,
        allAccounts: List<Account>,
    ): Account? {
        if (!accountName.isNullOrBlank()) {
            findAccountByTitle(accountName, allAccounts)?.let { return it }
        }
        if (!accountDigits.isNullOrBlank()) {
            val matchedIds = accountDao.findIdsByNumberSubstring(accountDigits)
            if (matchedIds.isNotEmpty()) {
                if (matchedIds.size > 1) {
                    Log.w(TAG, "Multiple accounts match card number substring '$accountDigits'; using first")
                }
                val firstId = matchedIds.first()
                allAccounts.firstOrNull { it.id == firstId }?.let { return it }
            }
        }
        return fallbackAccountId?.let { id -> allAccounts.firstOrNull { it.id == id } }
    }

    private fun resolveToAccount(
        transferToAccountName: String?,
        fallbackToAccountId: dev.jmakovicka.fintozzi.db.entities.AccountId?,
        fromAccountId: dev.jmakovicka.fintozzi.db.entities.AccountId,
        allAccounts: List<Account>,
    ): Account? {
        val candidate = transferToAccountName
            ?.takeIf(String::isNotBlank)
            ?.let { findAccountByTitle(it, allAccounts) }
            ?: fallbackToAccountId?.let { id -> allAccounts.firstOrNull { it.id == id } }
        return candidate?.takeIf { it.id != fromAccountId }
    }

    private fun findAccountByTitle(name: String, allAccounts: List<Account>): Account? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val ordered = allAccounts.sortedWith(
            compareByDescending<Account> { it.isActive }
                .thenBy { it.sortOrder }
                .thenBy { it.id.value },
        )
        return ordered.firstOrNull { it.title.trim() == trimmed }
            ?: ordered.firstOrNull { it.title.trim().equals(trimmed, ignoreCase = true) }
    }

    companion object {
        private const val TAG = "NotificationTxProcessor"
    }
}
