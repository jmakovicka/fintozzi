package dev.jmakovicka.fintozzi.data.notification

import android.util.Log
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.notification.specialization.NotificationSpecialization
import dev.jmakovicka.fintozzi.data.notification.specialization.NotificationSpecializationRegistry
import dev.jmakovicka.fintozzi.data.notification.specialization.SpecializedAccountHint
import dev.jmakovicka.fintozzi.data.notification.specialization.SpecializedParsedTransaction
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
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class ProcessedNotificationTransaction(
    val transaction: Transaction,
    val template: NotificationTemplate? = null,
    val specialization: NotificationSpecialization? = null,
    val fromAccount: Account,
    val fromCurrency: Currency?,
    val toCurrency: Currency? = null,
    val originalCurrency: Currency?,
    val payeeTitle: String?,
    val categoryId: CategoryId?,
)

@Singleton
class NotificationTransactionProcessor @Inject constructor(
    private val database: MainDatabase,
    private val templateRepository: NotificationTemplateRepository,
    private val specializationRegistry: NotificationSpecializationRegistry,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val payeeRepository: PayeeRepository,
    private val tagRepository: TagRepository,
    private val transactionDao: TransactionDao,
    private val transactionTagDao: TransactionTagDao,
    private val preferencesStore: AppPreferencesStore,
) {
    /**
     * Evaluates enabled [NotificationSpecialization]s matching [notification]'s package first,
     * falling back to active user-defined [NotificationTemplate] rules if no specialization
     * produces a transaction.
     */
    suspend fun processNotification(
        notification: CapturedNotification,
        now: Instant = Clock.System.now(),
    ): ProcessedNotificationTransaction? {
        if (notification.body.isBlank() && notification.text.isBlank()) return null

        val templateSettings = preferencesStore.loadNotificationTemplateSettings()

        // 1. Try enabled app-specific specializations first
        val matchingSpecializations = specializationRegistry.matchingPackage(notification.packageName)
        for (spec in matchingSpecializations) {
            if (notification.isGroupSummary && !spec.supportsGroupSummary) continue
            val specSettings = preferencesStore.loadNotificationSpecializationSettings(spec.id)
            if (!specSettings.enabled) continue

            val parsed = spec.parse(notification) ?: continue
            val created = createFromSpecialization(
                specialization = spec,
                parsed = parsed,
                notification = notification,
                status = specSettings.defaultStatus,
                saveBodyToNote = templateSettings.saveBodyToNote,
                now = now,
            )
            if (created != null) {
                return created
            }
        }

        // 2. Fall back to user-defined notification templates
        return processTemplates(
            packageName = notification.packageName,
            title = notification.title,
            body = notification.body,
            isGroupSummary = notification.isGroupSummary,
            settings = templateSettings,
            now = now,
        )
    }

    /**
     * Convenience overload for callers/tests providing raw notification fields directly.
     */
    suspend fun processNotification(
        packageName: String,
        title: String,
        body: String,
        isGroupSummary: Boolean,
        now: Instant = Clock.System.now(),
    ): ProcessedNotificationTransaction? {
        val text = if (title.isNotEmpty() && body.startsWith(title)) {
            body.removePrefix(title).trim()
        } else {
            body
        }
        return processNotification(
            notification = CapturedNotification(
                key = "$packageName|$title",
                packageName = packageName,
                title = title,
                text = text,
                body = body,
                isGroupSummary = isGroupSummary,
                postTimeMillis = now.toEpochMilliseconds(),
            ),
            now = now,
        )
    }

    private suspend fun createFromSpecialization(
        specialization: NotificationSpecialization,
        parsed: SpecializedParsedTransaction,
        notification: CapturedNotification,
        status: TransactionStatus,
        saveBodyToNote: Boolean,
        now: Instant,
    ): ProcessedNotificationTransaction? {
        if (parsed.amount.compareTo(BigDecimal.ZERO) <= 0) {
            Log.w(TAG, "Specialization '${specialization.id}' parsed non-positive amount ${parsed.amount}")
            return null
        }

        val allAccounts = accountDao.getAll()
        val fromAccount = resolveSpecializedAccount(
            hint = parsed.accountHint,
            allAccounts = allAccounts,
        )
        if (fromAccount == null) {
            Log.w(
                TAG,
                "Specialization '${specialization.id}' found no matching account for " +
                    "label='${parsed.accountHint.accountLabel}', last4='${parsed.accountHint.cardLast4}'; skipping",
            )
            return null
        }

        val toAccount = parsed.toAccountHint?.let { toHint ->
            resolveSpecializedAccount(hint = toHint, allAccounts = allAccounts)
                ?.takeIf { it.id != fromAccount.id }
        }

        val prepared = prepareAmounts(
            price = parsed.amount,
            isIncome = parsed.isIncome,
            currencyCode = parsed.currencyCode,
            fromAccount = fromAccount,
            toAccount = toAccount,
        ) ?: return null

        val resolvedPayee = parsed.payeeName
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { payeeRepository.findOrCreateByTitleOrAlias(it, now = now) }

        val resolvedCategoryId = if (toAccount == null) {
            resolvedPayee?.let { payeeRepository.findLastCategoryId(it.id) }
        } else {
            null
        }

        val resolvedTagId = parsed.tagName
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { tagRepository.findOrCreateByTitle(it, now = now)?.id }

        val resolvedNote = parsed.note?.trim()?.takeIf(String::isNotEmpty)
            ?: if (saveBodyToNote) notification.body.trim().takeIf(String::isNotEmpty) else null

        val txDatetime = parsed.timestampMillis
            ?.takeIf { it > 0L }
            ?.let { Instant.fromEpochMilliseconds(it) }
            ?: now

        return persistTransaction(
            prepared = prepared,
            fromAccount = fromAccount,
            toAccount = toAccount,
            categoryId = resolvedCategoryId,
            payeeId = resolvedPayee?.id,
            payeeTitle = resolvedPayee?.title,
            tagId = resolvedTagId,
            note = resolvedNote,
            status = status,
            txDatetime = txDatetime,
            now = now,
            template = null,
            specialization = specialization,
        )
    }

    private suspend fun processTemplates(
        packageName: String,
        title: String,
        body: String,
        isGroupSummary: Boolean,
        settings: AppPreferencesStore.NotificationTemplateSettings,
        now: Instant,
    ): ProcessedNotificationTransaction? {
        if (body.isBlank()) return null

        val templates = templateRepository.findActiveMatching(
            packageName = packageName,
            title = title,
        )
        if (templates.isEmpty()) return null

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

            val prepared = prepareAmounts(
                price = price,
                isIncome = template.isIncome,
                currencyCode = match.currencyCode,
                fromAccount = fromAccount,
                toAccount = toAccount,
            ) ?: continue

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

            return persistTransaction(
                prepared = prepared,
                fromAccount = fromAccount,
                toAccount = toAccount,
                categoryId = if (toAccount != null) null else resolvedCategoryId,
                payeeId = resolvedPayee?.id,
                payeeTitle = resolvedPayee?.title,
                tagId = resolvedTagId,
                note = resolvedNote,
                status = settings.defaultStatus,
                txDatetime = txDatetime,
                now = now,
                template = template,
                specialization = null,
            )
        }

        return null
    }

    private data class PreparedTransactionAmounts(
        val fromCurrency: Currency?,
        val toCurrency: Currency?,
        val amounts: ResolvedAmounts,
    )

    private suspend fun prepareAmounts(
        price: BigDecimal,
        isIncome: Boolean,
        currencyCode: String?,
        fromAccount: Account,
        toAccount: Account?,
    ): PreparedTransactionAmounts? {
        val allCurrencies = currencyDao.getAll()
        val currencyById = allCurrencies.associateBy { it.id }
        val fromCurrency = currencyById[fromAccount.currencyId]
        val toCurrency = toAccount?.let { currencyById[it.currencyId] }
        val matchedCurrency = currencyCode?.let { code ->
            allCurrencies.firstOrNull { it.name.trim().equals(code, ignoreCase = true) }
        }

        val amounts = resolveTransactionAmounts(
            price = price,
            isIncome = isIncome,
            fromCurrency = fromCurrency,
            toCurrency = toCurrency,
            matchedCurrency = matchedCurrency,
            isTransfer = toAccount != null,
        ) ?: return null

        return PreparedTransactionAmounts(
            fromCurrency = fromCurrency,
            toCurrency = toCurrency,
            amounts = amounts,
        )
    }

    private suspend fun persistTransaction(
        prepared: PreparedTransactionAmounts,
        fromAccount: Account,
        toAccount: Account?,
        categoryId: CategoryId?,
        payeeId: dev.jmakovicka.fintozzi.db.entities.PayeeId?,
        payeeTitle: String?,
        tagId: TagId?,
        note: String?,
        status: TransactionStatus,
        txDatetime: Instant,
        now: Instant,
        template: NotificationTemplate?,
        specialization: NotificationSpecialization?,
    ): ProcessedNotificationTransaction {
        val resolvedAmounts = prepared.amounts

        val newTransaction = Transaction(
            fromAccountId = fromAccount.id,
            toAccountId = toAccount?.id,
            categoryId = if (toAccount != null) null else categoryId,
            payeeId = payeeId,
            note = note,
            fromAmount = resolvedAmounts.fromAmount,
            toAmount = resolvedAmounts.toAmount,
            originalCurrencyId = resolvedAmounts.originalCurrency?.id,
            originalFromAmount = resolvedAmounts.originalFromAmount,
            datetime = txDatetime,
            updateDatetime = now,
            status = status,
            type = TransactionType.REGULAR,
        )

        val inserted = database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val savedTx = transactionDao.insertTransaction(newTransaction)
                if (tagId != null) {
                    transactionTagDao.insertAll(
                        TransactionTag(transactionId = savedTx.id, tagId = tagId),
                    )
                }
                savedTx
            }
        }

        val sourceDesc = specialization?.let { "specialization '${it.id}'" }
            ?: "template ${template?.id?.value}"
        Log.i(TAG, "Created transaction ${inserted.id.value} from $sourceDesc")
        return ProcessedNotificationTransaction(
            transaction = inserted,
            template = template,
            specialization = specialization,
            fromAccount = fromAccount,
            fromCurrency = prepared.fromCurrency,
            toCurrency = prepared.toCurrency,
            originalCurrency = resolvedAmounts.originalCurrency,
            payeeTitle = payeeTitle,
            categoryId = inserted.categoryId,
        )
    }

    /**
     * Resolves an account for a [NotificationSpecialization] matching financisto-holo's priority:
     * 1. Card last-4 substring match on `Account.number`
     * 2. Exact, then case-insensitive match on `Account.title`
     * 3. Card label substring match on `Account.number`
     * 4. Account title (length >= 3) contained in the card label (when enabled by the hint)
     */
    private suspend fun resolveSpecializedAccount(
        hint: SpecializedAccountHint,
        allAccounts: List<Account>,
    ): Account? {
        val last4 = hint.cardLast4?.trim()?.takeIf(String::isNotEmpty)
        if (last4 != null) {
            findFirstAccountByNumberSubstring(last4, allAccounts)?.let { return it }
        }

        val label = hint.accountLabel?.trim()?.takeIf(String::isNotEmpty) ?: return null

        findAccountByTitle(label, allAccounts)?.let { return it }

        findFirstAccountByNumberSubstring(label, allAccounts)?.let { return it }

        if (hint.matchLabelAsTitleSubstring) {
            val labelLower = label.lowercase()
            val ordered = allAccounts.sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
            ordered.firstOrNull { account ->
                val title = account.title.trim()
                title.length >= MIN_SUBSTRING_TITLE_LENGTH && labelLower.contains(title.lowercase())
            }?.let { return it }
        }

        return null
    }

    private suspend fun resolveFromAccount(
        accountName: String?,
        accountDigits: String?,
        fallbackAccountId: AccountId?,
        allAccounts: List<Account>,
    ): Account? {
        if (!accountName.isNullOrBlank()) {
            findAccountByTitle(accountName, allAccounts)?.let { return it }
        }
        if (!accountDigits.isNullOrBlank()) {
            findFirstAccountByNumberSubstring(accountDigits, allAccounts)?.let { return it }
        }
        return fallbackAccountId?.let { id -> allAccounts.firstOrNull { it.id == id } }
    }

    private suspend fun findFirstAccountByNumberSubstring(
        needle: String,
        allAccounts: List<Account>,
    ): Account? {
        val matchedIds = accountDao.findIdsByNumberSubstring(needle)
        if (matchedIds.isEmpty()) return null
        if (matchedIds.size > 1) {
            Log.w(TAG, "Multiple accounts match card number substring '$needle'; using first")
        }
        val firstId = matchedIds.first()
        return allAccounts.firstOrNull { it.id == firstId }
    }

    private fun resolveToAccount(
        transferToAccountName: String?,
        fallbackToAccountId: AccountId?,
        fromAccountId: AccountId,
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
        val ordered = allAccounts.sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        return ordered.firstOrNull { it.title.trim() == trimmed }
            ?: ordered.firstOrNull { it.title.trim().equals(trimmed, ignoreCase = true) }
    }

    internal data class ResolvedAmounts(
        val fromAmount: Amount,
        val toAmount: Amount,
        val originalCurrency: Currency?,
        val originalFromAmount: Amount,
    )

    companion object {
        private const val TAG = "NotificationTxProcessor"
        private const val MIN_SUBSTRING_TITLE_LENGTH = 3

        /**
         * Computes transaction leg amounts for regular and transfer notification entries.
         *
         * Transfers never populate [ResolvedAmounts.originalCurrency] / [ResolvedAmounts.originalFromAmount].
         * For cross-currency transfers, only the leg whose currency matches the notification
         * currency (or `fromCurrency` when unspecified) is populated; a third currency matching
         * neither transfer leg returns `null` rather than crediting an unrelated currency 1:1.
         */
        internal fun resolveTransactionAmounts(
            price: BigDecimal,
            isIncome: Boolean,
            fromCurrency: Currency?,
            toCurrency: Currency?,
            matchedCurrency: Currency?,
            isTransfer: Boolean,
        ): ResolvedAmounts? {
            val sign = if (isIncome) 1L else -1L
            if (!isTransfer) {
                val foreignCurrency = matchedCurrency?.takeIf {
                    fromCurrency != null && it.id != fromCurrency.id
                }
                return if (foreignCurrency != null) {
                    val scaledOriginal = runCatching {
                        NotificationTemplateMatcher.scaleToMinorUnits(
                            price = price,
                            decimals = foreignCurrency.storageDecimals,
                        )
                    }.getOrNull() ?: return null
                    ResolvedAmounts(
                        fromAmount = Amount.ZERO,
                        toAmount = Amount.ZERO,
                        originalCurrency = foreignCurrency,
                        originalFromAmount = Amount(sign * scaledOriginal),
                    )
                } else {
                    val scaledFrom = runCatching {
                        NotificationTemplateMatcher.scaleToMinorUnits(
                            price = price,
                            decimals = Currency.storageDecimalsOf(fromCurrency),
                        )
                    }.getOrNull() ?: return null
                    ResolvedAmounts(
                        fromAmount = Amount(sign * scaledFrom),
                        toAmount = Amount.ZERO,
                        originalCurrency = null,
                        originalFromAmount = Amount.ZERO,
                    )
                }
            }

            val sameAccountCurrency = fromCurrency == null ||
                toCurrency == null ||
                fromCurrency.id == toCurrency.id

            if (matchedCurrency != null && fromCurrency != null && toCurrency != null) {
                return when {
                    sameAccountCurrency && matchedCurrency.id == fromCurrency.id -> {
                        val scaled = runCatching {
                            NotificationTemplateMatcher.scaleToMinorUnits(
                                price = price,
                                decimals = fromCurrency.storageDecimals,
                            )
                        }.getOrNull() ?: return null
                        ResolvedAmounts(
                            fromAmount = Amount(sign * scaled),
                            toAmount = Amount(-sign * scaled),
                            originalCurrency = null,
                            originalFromAmount = Amount.ZERO,
                        )
                    }
                    !sameAccountCurrency && matchedCurrency.id == fromCurrency.id -> {
                        val scaledFrom = runCatching {
                            NotificationTemplateMatcher.scaleToMinorUnits(
                                price = price,
                                decimals = fromCurrency.storageDecimals,
                            )
                        }.getOrNull() ?: return null
                        ResolvedAmounts(
                            fromAmount = Amount(sign * scaledFrom),
                            toAmount = Amount.ZERO,
                            originalCurrency = null,
                            originalFromAmount = Amount.ZERO,
                        )
                    }
                    !sameAccountCurrency && matchedCurrency.id == toCurrency.id -> {
                        val scaledTo = runCatching {
                            NotificationTemplateMatcher.scaleToMinorUnits(
                                price = price,
                                decimals = toCurrency.storageDecimals,
                            )
                        }.getOrNull() ?: return null
                        ResolvedAmounts(
                            fromAmount = Amount.ZERO,
                            toAmount = Amount(-sign * scaledTo),
                            originalCurrency = null,
                            originalFromAmount = Amount.ZERO,
                        )
                    }
                    else -> null
                }
            }

            val scaledFrom = runCatching {
                NotificationTemplateMatcher.scaleToMinorUnits(
                    price = price,
                    decimals = Currency.storageDecimalsOf(fromCurrency),
                )
            }.getOrNull() ?: return null

            val toAmount = if (sameAccountCurrency) {
                val scaledTo = runCatching {
                    NotificationTemplateMatcher.scaleToMinorUnits(
                        price = price,
                        decimals = Currency.storageDecimalsOf(toCurrency),
                    )
                }.getOrNull() ?: return null
                Amount(-sign * scaledTo)
            } else {
                Amount.ZERO
            }

            return ResolvedAmounts(
                fromAmount = Amount(sign * scaledFrom),
                toAmount = toAmount,
                originalCurrency = null,
                originalFromAmount = Amount.ZERO,
            )
        }
    }
}
