package dev.jmakovicka.fintozzi.ui.blotter.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.rates.ExchangeRateDownloadService
import dev.jmakovicka.fintozzi.data.receipt.ReceiptAutofillMapper
import dev.jmakovicka.fintozzi.data.receipt.ReceiptExtractionOutcome
import dev.jmakovicka.fintozzi.data.receipt.ReceiptPromptBuilder
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScanStage
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScannerAvailability
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScannerSession
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScannerSessionFactory
import dev.jmakovicka.fintozzi.data.repository.SplitDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationOptions
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledTransactionScheduler
import dev.jmakovicka.fintozzi.data.transaction.CategoryAttributeResolver
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.data.transaction.SplitAdjuster
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.getRecentlyUsedCategoryIds
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

internal data class SplitItemDraft(
    val localId: Long,
    val existingId: TransactionId = TransactionId(0),
    val isTransfer: Boolean = false,
    /**
     * When [isTransfer] is true: `false` means transfer out (`parent -> counterparty`),
     * `true` means transfer in (`counterparty -> parent`).
     */
    val isIncomingTransfer: Boolean = false,
    val categoryId: CategoryId? = null,
    /**
     * Counterparty account when [isTransfer] is true (destination for transfer-out,
     * source for transfer-in).
     */
    val toAccountId: AccountId? = null,
    /**
     * Signed amount in the parent transaction's active currency (original currency when parent is
     * multi-currency, otherwise fromAccount's currency). Negative for transfer-out, positive for
     * transfer-in.
     */
    val fromAmount: Amount = Amount.ZERO,
    /**
     * Positive amount magnitude in the counterparty account's currency when [isTransfer] is true.
     */
    val toAmount: Amount = Amount.ZERO,
    val tagIds: Set<TagId> = emptySet(),
    val note: String = "",
    val attributes: Map<AttributeId, String?> = emptyMap(),
)

internal data class SplitEditorDialogState(
    val localId: Long,
    val existingId: TransactionId = TransactionId(0),
    val isNew: Boolean = true,
    val isTransfer: Boolean = false,
    val isIncomingTransfer: Boolean = false,
    val categoryId: CategoryId? = null,
    val toAccountId: AccountId? = null,
    val fromAmountText: String = "",
    val isExpense: Boolean = true,
    val toAmountText: String = "",
    val rateText: String = "",
    val tagIds: Set<TagId> = emptySet(),
    val note: String = "",
    val attributeValues: Map<AttributeId, String?> = emptyMap(),
    /**
     * Available unsplit budget including this split's previous contribution.
     * Remaining unsplit = [baseUnsplitAmount] - currentSignedFromAmount.
     */
    val baseUnsplitAmount: Amount = Amount.ZERO,
    val toAccountError: Boolean = false,
    val sameAccountError: Boolean = false,
    val fromAmountError: Boolean = false,
    val toAmountError: Boolean = false,
    val isDownloadingRate: Boolean = false,
    val rateDownloadError: String? = null,
)

internal data class PreservedScheduledFields(
    val recurrence: String? = null,
    val notificationOptions: String? = null,
    val lastRecurrence: Long? = null,
    val deleteAfterExpired: Boolean = false,
)

internal enum class ReceiptScanFeedback {
    FILLED,
    NO_FIELDS_FOUND,
    NO_TEXT_FOUND,
    MODEL_UNAVAILABLE,
    MODEL_DOWNLOAD_FAILED,
    SCAN_FAILED,
    SCANNER_LAUNCH_FAILED,
}

/**
 * Transient context carried across Transaction <-> Transfer mode switches within an editing
 * session so foreign-currency amounts and prior counterpart accounts are preserved without
 * forcing an immediate account guess.
 */
internal data class TransferConversionHint(
    val foreignCurrencyId: CurrencyId? = null,
    val foreignAmountText: String = "",
    val counterpartAccountId: AccountId? = null,
)

internal data class TransactionEditUiState(
    val isEditMode: Boolean = false,
    val isUpdateBalanceMode: Boolean = false,
    val currentBalance: Amount = Amount.ZERO,
    val editingTransactionId: TransactionId = TransactionId(0),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val isDeleting: Boolean = false,
    val isDeleted: Boolean = false,
    val savedAndNewCount: Int = 0,
    val transactionNotFound: Boolean = false,
    val mode: TransactionEditorMode = TransactionEditorMode.TRANSACTION,
    val transactionType: TransactionType = TransactionType.REGULAR,
    val status: TransactionStatus = TransactionStatus.UNRECONCILED,
    val datetime: Instant = Clock.System.now(),
    val templateName: String = "",
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val payeeId: PayeeId? = null,
    /**
     * Financisto's default `ntsl_show_payee_in_transfers` is false; if an existing transfer already
     * carries a payee we reveal the field so editing it never silently drops data.
     */
    val showPayeeInTransfer: Boolean = false,
    val categoryId: CategoryId? = null,
    val isSplitMode: Boolean = false,
    val originalCurrencyId: CurrencyId? = null,
    val primaryAmountText: String = "",
    val isExpense: Boolean = true,
    val secondaryAmountText: String = "",
    val rateText: String = "",
    val note: String = "",
    val tagIds: Set<TagId> = emptySet(),
    val attributeValues: Map<AttributeId, String?> = emptyMap(),
    val splits: List<SplitItemDraft> = emptyList(),
    val splitEditor: SplitEditorDialogState? = null,
    val scheduledRecurrence: ScheduledRecurrence? = null,
    val notifyOnExecution: Boolean = true,
    val deleteAfterExpired: Boolean = false,
    val hasEditedRecurrence: Boolean = false,
    val preservedScheduledFields: PreservedScheduledFields = PreservedScheduledFields(),
    // Reference data
    val accounts: List<Account> = emptyList(),
    val currencies: List<Currency> = emptyList(),
    val categories: List<Category> = emptyList(),
    val categoryTree: List<CategoryTreeNode> = emptyList(),
    val recentCategoryIds: List<CategoryId> = emptyList(),
    val payees: List<Payee> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val attributes: List<Attribute> = emptyList(),
    val categoryAttributes: List<CategoryAttribute> = emptyList(),
    // Validation errors
    val templateNameError: Boolean = false,
    val fromAccountError: Boolean = false,
    val toAccountError: Boolean = false,
    val sameAccountError: Boolean = false,
    val primaryAmountError: Boolean = false,
    val secondaryAmountError: Boolean = false,
    val splitsEmptyError: Boolean = false,
    val unsplitAmountError: Boolean = false,
    // Receipt scanning (ML Kit Text Recognition + Gemini Nano V3+)
    val isReceiptScanSupported: Boolean = false,
    val receiptScanStage: ReceiptScanStage? = null,
    val receiptScanFeedback: ReceiptScanFeedback? = null,
    val isDownloadingRate: Boolean = false,
    val rateDownloadError: String? = null,
    val conversionTransferHint: TransferConversionHint? = null,
) {
    val isScanningReceipt: Boolean
        get() = receiptScanStage != null

    val canScanReceipt: Boolean
        get() = isReceiptScanSupported &&
            !isLoading &&
            !transactionNotFound &&
            !isUpdateBalanceMode &&
            !isTemplate &&
            !isScheduled &&
            mode == TransactionEditorMode.TRANSACTION

    val isTemplate: Boolean
        get() = transactionType == TransactionType.TEMPLATE

    val isScheduled: Boolean
        get() = transactionType == TransactionType.SCHEDULED

    val canDeleteAfterExpired: Boolean
        get() = isScheduled && (scheduledRecurrence == null || scheduledRecurrence.canExpire)

    val canDeleteTemplate: Boolean
        get() = isEditMode && isTemplate && editingTransactionId != TransactionId(0)

    val canDeleteScheduled: Boolean
        get() = isEditMode && isScheduled && editingTransactionId != TransactionId(0)

    val canDeleteInEditor: Boolean
        get() = canDeleteTemplate || canDeleteScheduled

    val isDateTimeEnabled: Boolean
        get() = transactionType != TransactionType.TEMPLATE &&
            !(transactionType == TransactionType.SCHEDULED && scheduledRecurrence != null)

    val showPayeeField: Boolean
        get() = when (mode) {
            TransactionEditorMode.TRANSACTION -> payees.isNotEmpty()
            TransactionEditorMode.TRANSFER -> showPayeeInTransfer && payees.isNotEmpty()
        }

    val showTagField: Boolean
        get() = !isSplitMode && tags.isNotEmpty()

    val showSplitTagField: Boolean
        get() = tags.isNotEmpty()

    val currenciesById: Map<CurrencyId, Currency>
        get() = currencies.associateBy { it.id }

    val accountsById: Map<AccountId, Account>
        get() = accounts.associateBy { it.id }

    val categoriesById: Map<CategoryId, Category>
        get() = categories.associateBy { it.id }

    val categoryDisplayNames: Map<CategoryId, String>
        get() = categoryTree.associate { it.category.id to it.displayTitle }

    fun categoryDisplayName(categoryId: CategoryId): String? =
        categoryDisplayNames[categoryId] ?: categoriesById[categoryId]?.title

    val fromAccount: Account?
        get() = fromAccountId?.let { id -> accounts.firstOrNull { it.id == id } }

    val toAccount: Account?
        get() = toAccountId?.let { id -> accounts.firstOrNull { it.id == id } }

    val fromAccountCurrency: Currency?
        get() = fromAccount?.currencyId?.let { cid -> currencies.firstOrNull { it.id == cid } }

    val toAccountCurrency: Currency?
        get() = toAccount?.currencyId?.let { cid -> currencies.firstOrNull { it.id == cid } }

    val selectedOriginalCurrency: Currency?
        get() = originalCurrencyId?.let { cid -> currencies.firstOrNull { it.id == cid } }

    val isMultiCurrency: Boolean
        get() = if (isUpdateBalanceMode) {
            false
        } else {
            when (mode) {
                TransactionEditorMode.TRANSACTION -> {
                    val accountCurrency = fromAccountCurrency
                    val origCurrency = selectedOriginalCurrency
                    accountCurrency != null && origCurrency != null && origCurrency.id != accountCurrency.id
                }
                TransactionEditorMode.TRANSFER -> {
                    val fromCurr = fromAccountCurrency
                    val toCurr = toAccountCurrency
                    fromCurr != null && toCurr != null && fromCurr.id != toCurr.id
                }
            }
        }

    /**
     * Currency of the primary amount input (original currency for multi-currency transaction,
     * otherwise `fromAccount`'s currency).
     */
    val primaryCurrency: Currency?
        get() = when (mode) {
            TransactionEditorMode.TRANSACTION -> if (isMultiCurrency) selectedOriginalCurrency else fromAccountCurrency
            TransactionEditorMode.TRANSFER -> fromAccountCurrency ?: toAccountCurrency
        }

    /**
     * Currency of the secondary amount input when [isMultiCurrency] is true
     * (`fromAccount`'s currency for transactions, `toAccount`'s currency for transfers).
     */
    val secondaryCurrency: Currency?
        get() = when (mode) {
            TransactionEditorMode.TRANSACTION -> fromAccountCurrency
            TransactionEditorMode.TRANSFER -> toAccountCurrency
        }

    /**
     * Non-null `(primaryCurrency, secondaryCurrency)` pair when [isMultiCurrency] is true.
     */
    val multiCurrencyPair: Pair<Currency, Currency>?
        get() = if (isMultiCurrency) {
            val primary = primaryCurrency
            val secondary = secondaryCurrency
            if (primary != null && secondary != null) primary to secondary else null
        } else {
            null
        }

    val activeAttributes: List<Attribute>
        get() = if (isSplitMode) {
            emptyList()
        } else {
            CategoryAttributeResolver.attributesForCategory(
                categoryId = categoryId,
                categories = categories,
                categoryAttributes = categoryAttributes,
                attributes = attributes,
            )
        }

    val signedPrimaryAmount: Amount?
        get() {
            val magnitude = MoneyFormatter.parseAmountToMinorUnits(primaryAmountText, primaryCurrency)
                ?.takeIf { !it.isNegative } ?: return null
            return when (mode) {
                TransactionEditorMode.TRANSFER -> if (magnitude.isZero) Amount.ZERO else -magnitude
                TransactionEditorMode.TRANSACTION -> when {
                    magnitude.isZero -> Amount.ZERO
                    isExpense -> -magnitude
                    else -> magnitude
                }
            }
        }

    val balanceDifference: Amount?
        get() {
            if (!isUpdateBalanceMode) return null
            val newBalance = signedPrimaryAmount ?: return null
            return newBalance - currentBalance
        }

    val unsplitAmount: Amount
        get() {
            val parentAmount = signedPrimaryAmount ?: Amount.ZERO
            return parentAmount - splits.sumOfAmount { it.fromAmount }
        }

    val canAddSplitTransfer: Boolean
        get() = !isUpdateBalanceMode && mode == TransactionEditorMode.TRANSACTION && !isMultiCurrency
}

internal sealed interface TransactionValidationResult {
    data class Valid(val draft: TransactionDraftForSave) : TransactionValidationResult

    data class Invalid(
        val templateNameError: Boolean = false,
        val fromAccountError: Boolean = false,
        val toAccountError: Boolean = false,
        val sameAccountError: Boolean = false,
        val primaryAmountError: Boolean = false,
        val secondaryAmountError: Boolean = false,
        val splitsEmptyError: Boolean = false,
        val unsplitAmountError: Boolean = false,
    ) : TransactionValidationResult
}

internal fun validateTransactionEditState(
    state: TransactionEditUiState,
): TransactionValidationResult {
    val templateNameError = state.isTemplate && state.templateName.trim().isEmpty()
    val fromAccountId = state.fromAccountId
    val fromAccountError = fromAccountId == null

    val isSplit = !state.isUpdateBalanceMode &&
        state.mode == TransactionEditorMode.TRANSACTION &&
        state.isSplitMode

    val toAccountId = if (state.mode == TransactionEditorMode.TRANSFER) state.toAccountId else null
    val toAccountError = state.mode == TransactionEditorMode.TRANSFER && toAccountId == null
    val sameAccountError = (
        state.mode == TransactionEditorMode.TRANSFER &&
            fromAccountId != null &&
            toAccountId != null &&
            fromAccountId == toAccountId
        ) || (
        isSplit &&
            fromAccountId != null &&
            state.splits.any { it.isTransfer && it.toAccountId == fromAccountId }
        )

    val primaryMagnitude = MoneyFormatter.parseAmountToMinorUnits(
        state.primaryAmountText,
        state.primaryCurrency,
    )?.takeIf { !it.isNegative }
    val primaryAmountError = primaryMagnitude == null

    val secondaryMagnitude = if (state.isMultiCurrency) {
        MoneyFormatter.parseAmountToMinorUnits(
            state.secondaryAmountText,
            state.secondaryCurrency,
        )?.takeIf { !it.isNegative }
    } else {
        Amount.ZERO
    }
    val secondaryAmountError = state.isMultiCurrency && secondaryMagnitude == null

    val splitsEmptyError = isSplit && state.splits.isEmpty()

    val signedPrimary = if (primaryMagnitude != null) {
        when (state.mode) {
            TransactionEditorMode.TRANSFER -> if (primaryMagnitude.isZero) Amount.ZERO else -primaryMagnitude
            TransactionEditorMode.TRANSACTION -> when {
                primaryMagnitude.isZero -> Amount.ZERO
                state.isExpense -> -primaryMagnitude
                else -> primaryMagnitude
            }
        }
    } else {
        Amount.ZERO
    }

    val unsplitAmountError = isSplit &&
        !splitsEmptyError &&
        primaryMagnitude != null &&
        !(signedPrimary - state.splits.sumOfAmount { it.fromAmount }).isZero

    if (
        templateNameError ||
        fromAccountError ||
        toAccountError ||
        sameAccountError ||
        primaryAmountError ||
        secondaryAmountError ||
        splitsEmptyError ||
        unsplitAmountError
    ) {
        return TransactionValidationResult.Invalid(
            templateNameError = templateNameError,
            fromAccountError = fromAccountError,
            toAccountError = toAccountError,
            sameAccountError = sameAccountError,
            primaryAmountError = primaryAmountError,
            secondaryAmountError = secondaryAmountError,
            splitsEmptyError = splitsEmptyError,
            unsplitAmountError = unsplitAmountError,
        )
    }

    val resolvedFromAccountId = fromAccountId
    val resolvedPrimaryMag = primaryMagnitude
    val resolvedSecondaryMag = secondaryMagnitude ?: Amount.ZERO

    val finalFromAmount: Amount
    val finalToAmount: Amount
    val finalOriginalCurrencyId: CurrencyId?
    val finalOriginalFromAmount: Amount

    when {
        state.isUpdateBalanceMode -> {
            val newBalance = when {
                resolvedPrimaryMag.isZero -> Amount.ZERO
                state.isExpense -> -resolvedPrimaryMag
                else -> resolvedPrimaryMag
            }
            finalFromAmount = newBalance - state.currentBalance
            finalToAmount = Amount.ZERO
            finalOriginalCurrencyId = null
            finalOriginalFromAmount = Amount.ZERO
        }
        state.mode == TransactionEditorMode.TRANSFER -> {
            finalFromAmount = if (resolvedPrimaryMag.isZero) Amount.ZERO else -resolvedPrimaryMag
            finalToAmount = if (state.isMultiCurrency) resolvedSecondaryMag else resolvedPrimaryMag
            finalOriginalCurrencyId = null
            finalOriginalFromAmount = Amount.ZERO
        }
        else -> {
            val signedPrimaryAmount = when {
                resolvedPrimaryMag.isZero -> Amount.ZERO
                state.isExpense -> -resolvedPrimaryMag
                else -> resolvedPrimaryMag
            }
            if (state.isMultiCurrency) {
                val signedSecondaryAmount = when {
                    resolvedSecondaryMag.isZero -> Amount.ZERO
                    state.isExpense -> -resolvedSecondaryMag
                    else -> resolvedSecondaryMag
                }
                finalOriginalCurrencyId = state.originalCurrencyId
                finalOriginalFromAmount = signedPrimaryAmount
                finalFromAmount = signedSecondaryAmount
                finalToAmount = Amount.ZERO
            } else {
                finalOriginalCurrencyId = null
                finalOriginalFromAmount = Amount.ZERO
                finalFromAmount = signedPrimaryAmount
                finalToAmount = Amount.ZERO
            }
        }
    }

    val splitDrafts = if (isSplit) {
        val convertedAccountAmounts = if (finalOriginalCurrencyId != null) {
            ExchangeRateMath.distributeMultiCurrencySplitAmounts(
                parentOriginalAmount = finalOriginalFromAmount,
                parentAccountAmount = finalFromAmount,
                splitOriginalAmounts = state.splits.map { it.fromAmount },
            )
        } else {
            null
        }
        state.splits.mapIndexed { index, split ->
            val splitAttrIds = CategoryAttributeResolver.attributesForCategory(
                categoryId = split.categoryId,
                categories = state.categories,
                categoryAttributes = state.categoryAttributes,
                attributes = state.attributes,
            ).mapTo(HashSet()) { it.id }
            val parentSideAccountAmount = convertedAccountAmounts?.get(index) ?: split.fromAmount
            val isIncoming = split.isTransfer && split.isIncomingTransfer
            val splitFromAccountId = if (isIncoming) split.toAccountId else null
            val splitToAccountId = when {
                !split.isTransfer -> null
                isIncoming -> resolvedFromAccountId
                else -> split.toAccountId
            }
            val splitFromAmount = if (isIncoming) {
                if (split.toAmount.isZero) Amount.ZERO else -split.toAmount.abs()
            } else {
                parentSideAccountAmount
            }
            val splitToAmount = when {
                !split.isTransfer -> Amount.ZERO
                isIncoming -> parentSideAccountAmount
                else -> split.toAmount.abs()
            }
            SplitDraftForSave(
                existingId = split.existingId,
                categoryId = if (split.isTransfer) null else split.categoryId,
                fromAccountId = splitFromAccountId,
                toAccountId = splitToAccountId,
                tagIds = split.tagIds,
                note = split.note,
                fromAmount = splitFromAmount,
                toAmount = splitToAmount,
                originalCurrencyId = if (isIncoming) null else finalOriginalCurrencyId,
                originalFromAmount = if (isIncoming || finalOriginalCurrencyId == null) {
                    Amount.ZERO
                } else {
                    split.fromAmount
                },
                attributes = if (split.isTransfer) {
                    emptyMap()
                } else {
                    split.attributes.filterKeys { it in splitAttrIds }
                },
            )
        }
    } else {
        emptyList()
    }

    val activeAttrIds = state.activeAttributes.mapTo(HashSet()) { it.id }
    val filteredParentAttributes = if (isSplit) {
        emptyMap()
    } else {
        state.attributeValues.filterKeys { it in activeAttrIds }
    }

    val finalPayeeId = when (state.mode) {
        TransactionEditorMode.TRANSACTION -> state.payeeId
        TransactionEditorMode.TRANSFER -> if (state.showPayeeInTransfer) state.payeeId else null
    }

    val preserved = state.preservedScheduledFields
    val finalRecurrence = if (state.isScheduled) {
        when {
            state.scheduledRecurrence != null -> state.scheduledRecurrence.toWireStringOrNull()
            state.hasEditedRecurrence -> null
            else -> preserved.recurrence
        }
    } else {
        preserved.recurrence
    }
    val finalNotificationOptions = if (state.isScheduled) {
        ScheduledNotificationOptions.resolveForSave(
            enabled = state.notifyOnExecution,
            originalRaw = preserved.notificationOptions,
        )
    } else {
        preserved.notificationOptions
    }
    val finalDeleteAfterExpired = if (state.isScheduled) {
        state.canDeleteAfterExpired && state.deleteAfterExpired
    } else {
        preserved.deleteAfterExpired
    }

    return TransactionValidationResult.Valid(
        draft = TransactionDraftForSave(
            existingId = if (state.isEditMode) state.editingTransactionId else TransactionId(0),
            fromAccountId = resolvedFromAccountId,
            toAccountId = toAccountId,
            categoryId = if (isSplit) null else state.categoryId,
            payeeId = finalPayeeId,
            tagIds = if (isSplit) emptySet() else state.tagIds,
            note = state.note,
            fromAmount = finalFromAmount,
            toAmount = finalToAmount,
            datetime = state.datetime,
            type = state.transactionType,
            templateName = if (state.isTemplate) state.templateName else null,
            status = state.status,
            originalCurrencyId = finalOriginalCurrencyId,
            originalFromAmount = finalOriginalFromAmount,
            attributes = filteredParentAttributes,
            splits = splitDrafts,
            preservedRecurrence = finalRecurrence,
            preservedNotificationOptions = finalNotificationOptions,
            preservedLastRecurrence = preserved.lastRecurrence,
            deleteAfterExpired = finalDeleteAfterExpired,
        ),
    )
}

@HiltViewModel(assistedFactory = TransactionEditViewModel.Factory::class)
internal class TransactionEditViewModel @AssistedInject constructor(
    private val transactionRepository: TransactionRepository,
    private val appPreferencesStore: AppPreferencesStore,
    private val exchangeRateDownloadService: ExchangeRateDownloadService,
    private val scheduledTransactionScheduler: ScheduledTransactionScheduler,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val payeeDao: PayeeDao,
    private val tagDao: TagDao,
    private val attributeDao: AttributeDao,
    private val categoryAttributeDao: CategoryAttributeDao,
    receiptScannerSessionFactory: ReceiptScannerSessionFactory,
    @Assisted("transactionId") private val editingTransactionId: Long?,
    @Assisted private val initialMode: TransactionEditorMode,
    @Assisted private val initialType: TransactionType,
    @Assisted("preselectedAccountId") private val preselectedAccountId: Long?,
    @Assisted("isUpdateBalanceMode") private val isUpdateBalanceMode: Boolean,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("transactionId") transactionId: Long?,
            initialMode: TransactionEditorMode,
            initialType: TransactionType,
            @Assisted("preselectedAccountId") preselectedAccountId: Long?,
            @Assisted("isUpdateBalanceMode") isUpdateBalanceMode: Boolean = false,
        ): TransactionEditViewModel
    }

    private val receiptScannerSession: ReceiptScannerSession = receiptScannerSessionFactory.create()
    private var receiptScanJob: Job? = null
    private var mainRateDownloadJob: Job? = null
    private var splitRateDownloadJob: Job? = null
    private var payeeLastCategoryJob: Job? = null
    private var autoSelectedCategoryId: CategoryId? = null
    private var hasUserTouchedCategory: Boolean = false
    private var nextLocalSplitId: Long = -1L

    private val effectiveUpdateBalanceMode: Boolean = editingTransactionId == null && isUpdateBalanceMode

    private val _uiState = MutableStateFlow(
        TransactionEditUiState(
            isEditMode = editingTransactionId != null,
            isUpdateBalanceMode = effectiveUpdateBalanceMode,
            mode = if (effectiveUpdateBalanceMode) TransactionEditorMode.TRANSACTION else initialMode,
            transactionType = if (effectiveUpdateBalanceMode) TransactionType.REGULAR else initialType,
        ),
    )
    val uiState: StateFlow<TransactionEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            loadInitialData()
        }
        viewModelScope.launch {
            checkReceiptScanAvailability()
        }
        viewModelScope.launch {
            observeRecentCategories()
        }
        viewModelScope.launch {
            observePayees()
        }
        viewModelScope.launch {
            observeCategories()
        }
    }

    private suspend fun observeRecentCategories() {
        _uiState
            .filter { !it.isLoading && !it.transactionNotFound }
            .map { it.fromAccountId to it.savedAndNewCount }
            .distinctUntilChanged()
            .collectLatest { (accountId, _) ->
                val recentIds = categoryDao.getRecentlyUsedCategoryIds(accountId)
                _uiState.update { it.copy(recentCategoryIds = recentIds) }
            }
    }

    private suspend fun observePayees() {
        _uiState.first { !it.isLoading }
        if (_uiState.value.transactionNotFound) return
        payeeDao.observeAll().collect { allPayees ->
            val sortedPayees = sortPayees(allPayees)
            _uiState.update { state ->
                state.copy(payees = filterVisiblePayees(sortedPayees, state.payeeId))
            }
        }
    }

    private suspend fun observeCategories() {
        _uiState.first { !it.isLoading }
        if (_uiState.value.transactionNotFound) return
        combine(
            categoryDao.observeAll(),
            categoryAttributeDao.observeAll(),
            attributeDao.observeAll(),
        ) { allCategories, allCategoryAttributes, allAttributes ->
            Triple(allCategories, allCategoryAttributes, allAttributes)
        }.collect { (allCategories, allCategoryAttributes, allAttributes) ->
            _uiState.update { state ->
                state.copy(
                    categories = allCategories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(allCategories),
                    categoryAttributes = allCategoryAttributes,
                    attributes = allAttributes,
                )
            }
        }
    }

    override fun onCleared() {
        receiptScanJob?.cancel()
        mainRateDownloadJob?.cancel()
        splitRateDownloadJob?.cancel()
        payeeLastCategoryJob?.cancel()
        receiptScannerSession.close()
    }

    private suspend fun checkReceiptScanAvailability() {
        val availability = receiptScannerSession.checkAvailability()
        _uiState.update {
            it.copy(isReceiptScanSupported = availability != ReceiptScannerAvailability.UNSUPPORTED)
        }
    }

    fun onReceiptScannerLaunchFailed() {
        _uiState.update { it.copy(receiptScanFeedback = ReceiptScanFeedback.SCANNER_LAUNCH_FAILED) }
    }

    fun consumeReceiptScanFeedback() {
        _uiState.update { it.copy(receiptScanFeedback = null) }
    }

    fun cancelReceiptScan() {
        receiptScanJob?.cancel()
        receiptScanJob = null
        _uiState.update { it.copy(receiptScanStage = null) }
    }

    fun onReceiptImageCaptured(imageUri: Uri) {
        val snapshot = _uiState.value
        if (!snapshot.canScanReceipt || snapshot.isScanningReceipt || snapshot.isSaving || snapshot.isDeleting) {
            return
        }

        receiptScanJob?.cancel()
        receiptScanJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        receiptScanStage = ReceiptScanStage.RECOGNIZING_TEXT,
                        receiptScanFeedback = null,
                    )
                }

                val recentPayees = payeeDao.getMostRecentlyUsedActive(
                    limit = ReceiptPromptBuilder.DEFAULT_RECENT_PAYEES_LIMIT,
                )
                val timeZone = TimeZone.currentSystemDefault()
                val today = Clock.System.now().toLocalDateTime(timeZone).date
                val currentState = _uiState.value
                val promptContext = ReceiptAutofillMapper.buildPromptContext(
                    categories = currentState.categories,
                    recentPayees = recentPayees,
                    currencies = currentState.currencies,
                    today = today,
                )

                val outcome = receiptScannerSession.scanAndExtract(
                    imageUri = imageUri,
                    context = promptContext,
                    onStageChanged = { stage ->
                        _uiState.update { it.copy(receiptScanStage = stage) }
                    },
                )

                when (outcome) {
                    is ReceiptExtractionOutcome.Success -> {
                        val latestState = _uiState.value
                        val autofill = ReceiptAutofillMapper.map(
                            extracted = outcome.data,
                            categories = latestState.categories,
                            allActivePayees = latestState.payees.filter { it.isActive },
                            recentPayees = recentPayees,
                            currencies = latestState.currencies,
                            fromAccountCurrency = latestState.fromAccountCurrency,
                            fallbackDatetime = latestState.datetime,
                            timeZone = timeZone,
                        )
                        if (!autofill.hasAnyField) {
                            _uiState.update {
                                it.copy(
                                    receiptScanStage = null,
                                    receiptScanFeedback = ReceiptScanFeedback.NO_FIELDS_FOUND,
                                )
                            }
                            return@launch
                        }

                        var shouldFetchRate = false
                        _uiState.update { state ->
                            val nextDatetime = if (state.isDateTimeEnabled && autofill.datetime != null) {
                                autofill.datetime
                            } else {
                                state.datetime
                            }
                            val nextPayeeId = autofill.payeeId ?: state.payeeId
                            val nextCategoryId = if (!state.isSplitMode && autofill.categoryId != null) {
                                autofill.categoryId
                            } else {
                                state.categoryId
                            }
                            val nextAttrs = if (!state.isSplitMode && autofill.categoryId != null) {
                                initializeAttributeValues(
                                    categoryId = nextCategoryId,
                                    existingValues = state.attributeValues,
                                    categories = state.categories,
                                    categoryAttributes = state.categoryAttributes,
                                    attributes = state.attributes,
                                )
                            } else {
                                state.attributeValues
                            }

                            var nextOriginalCurrencyId = state.originalCurrencyId
                            var nextSecondaryText = state.secondaryAmountText
                            var nextRateText = state.rateText
                            if (autofill.currencyMatched) {
                                val targetOrigCurrency = autofill.originalCurrencyId
                                if (targetOrigCurrency != state.originalCurrencyId) {
                                    nextOriginalCurrencyId = targetOrigCurrency
                                    nextSecondaryText = ""
                                    nextRateText = ""
                                }
                                if (targetOrigCurrency != null) {
                                    shouldFetchRate = true
                                }
                            }

                            val nextPrimaryText = autofill.primaryAmountText ?: state.primaryAmountText
                            val nextIsExpense = autofill.isExpense ?: state.isExpense
                            val nextNote = autofill.note ?: state.note

                            if (nextOriginalCurrencyId != null && nextPrimaryText.isNotBlank()) {
                                val nextPrimaryCurrency = state.currenciesById[nextOriginalCurrencyId]
                                val nextSecondaryCurrency = state.fromAccountCurrency
                                val parsedPrimary = nextPrimaryCurrency?.let { currency ->
                                    MoneyFormatter.parseMoney(nextPrimaryText, currency)
                                        ?.takeIf { it.isPositive }
                                }
                                val parsedRate = ExchangeRateMath.parseRate(nextRateText)
                                if (parsedPrimary != null && nextSecondaryCurrency != null && parsedRate != null) {
                                    val computed = ExchangeRateMath.calculateTarget(
                                        from = parsedPrimary,
                                        toCurrency = nextSecondaryCurrency,
                                        rate = parsedRate,
                                        targetSign = 1,
                                    )
                                    nextSecondaryText = MoneyFormatter.formatEditableAmount(computed)
                                } else {
                                    shouldFetchRate = true
                                }
                            }

                            state.copy(
                                datetime = nextDatetime,
                                payeeId = nextPayeeId,
                                categoryId = nextCategoryId,
                                attributeValues = nextAttrs,
                                originalCurrencyId = nextOriginalCurrencyId,
                                primaryAmountText = nextPrimaryText,
                                isExpense = nextIsExpense,
                                secondaryAmountText = nextSecondaryText,
                                rateText = nextRateText,
                                note = nextNote,
                                primaryAmountError = if (autofill.primaryAmountText != null) {
                                    false
                                } else {
                                    state.primaryAmountError
                                },
                                secondaryAmountError = false,
                                unsplitAmountError = false,
                                receiptScanStage = null,
                                receiptScanFeedback = ReceiptScanFeedback.FILLED,
                            )
                        }
                        if (autofill.categoryId != null) {
                            payeeLastCategoryJob?.cancel()
                            payeeLastCategoryJob = null
                            autoSelectedCategoryId = null
                        } else if (autofill.payeeId != null) {
                            maybeAutofillLastCategoryForPayee(autofill.payeeId)
                        }
                        if (shouldFetchRate) {
                            maybeFetchExchangeRateForMain()
                        }
                    }
                    ReceiptExtractionOutcome.NoTextRecognized -> {
                        _uiState.update {
                            it.copy(
                                receiptScanStage = null,
                                receiptScanFeedback = ReceiptScanFeedback.NO_TEXT_FOUND,
                            )
                        }
                    }
                    ReceiptExtractionOutcome.ModelUnavailable -> {
                        _uiState.update {
                            it.copy(
                                isReceiptScanSupported = false,
                                receiptScanStage = null,
                                receiptScanFeedback = ReceiptScanFeedback.MODEL_UNAVAILABLE,
                            )
                        }
                    }
                    ReceiptExtractionOutcome.ModelDownloadFailed -> {
                        _uiState.update {
                            it.copy(
                                receiptScanStage = null,
                                receiptScanFeedback = ReceiptScanFeedback.MODEL_DOWNLOAD_FAILED,
                            )
                        }
                    }
                    is ReceiptExtractionOutcome.ExtractionFailed -> {
                        _uiState.update {
                            it.copy(
                                receiptScanStage = null,
                                receiptScanFeedback = ReceiptScanFeedback.SCAN_FAILED,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(receiptScanStage = null) }
                throw ce
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        receiptScanStage = null,
                        receiptScanFeedback = ReceiptScanFeedback.SCAN_FAILED,
                    )
                }
            }
        }
    }

    private suspend fun loadInitialData() {
        val loaded = coroutineScope {
            val accountsDeferred = async { accountDao.getAll() }
            val currenciesDeferred = async { currencyDao.getAll() }
            val categoriesDeferred = async { categoryDao.getAll() }
            val payeesDeferred = async { payeeDao.getAll() }
            val tagsDeferred = async { tagDao.getAll() }
            val attributesDeferred = async { attributeDao.getAll() }
            val categoryAttributesDeferred = async { categoryAttributeDao.getAll() }
            val editTxDeferred = async {
                editingTransactionId?.let { id ->
                    transactionRepository.loadTransactionForEdit(TransactionId(id))
                }
            }

            InitialLoadBundle(
                accounts = accountsDeferred.await(),
                currencies = currenciesDeferred.await(),
                categories = categoriesDeferred.await(),
                payees = payeesDeferred.await(),
                tags = tagsDeferred.await(),
                attributes = attributesDeferred.await(),
                categoryAttributes = categoryAttributesDeferred.await(),
                loadedTransaction = editTxDeferred.await(),
            )
        }

        val sortedAccounts = loaded.accounts.sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        val sortedCurrencies = loaded.currencies.sortedWith(
            compareByDescending<Currency> { it.isDefault }
                .thenBy { it.name.lowercase(Locale.getDefault()) },
        )
        val currenciesById = sortedCurrencies.associateBy { it.id }
        val sortedPayees = sortPayees(loaded.payees)
        val sortedTags = loaded.tags.sortedWith(EntityFilterUtils.TAG_COMPARATOR)

        if (editingTransactionId != null) {
            val existing = loaded.loadedTransaction
            if (existing == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        transactionNotFound = true,
                        accounts = sortedAccounts,
                        currencies = sortedCurrencies,
                    )
                }
                return
            }

            val tx = existing.transaction
            val isTransfer = tx.toAccountId != null && !tx.isSplitParent && existing.splits.isEmpty()
            val mode = if (isTransfer) TransactionEditorMode.TRANSFER else TransactionEditorMode.TRANSACTION
            val isSplitMode = !isTransfer && (tx.isSplitParent || existing.splits.isNotEmpty())

            val fromAccount = sortedAccounts.firstOrNull { it.id == tx.fromAccountId }
            val toAccount = tx.toAccountId?.let { id -> sortedAccounts.firstOrNull { it.id == id } }
            val fromCurrency = fromAccount?.currencyId?.let { currenciesById[it] }
            val toCurrency = toAccount?.currencyId?.let { currenciesById[it] }

            val effectiveOriginalCurrencyId = if (!isTransfer && tx.originalCurrencyId != null &&
                tx.originalCurrencyId != fromAccount?.currencyId
            ) {
                tx.originalCurrencyId
            } else {
                null
            }
            val origCurrency = effectiveOriginalCurrencyId?.let { currenciesById[it] }

            val primaryAmountText: String
            val secondaryAmountText: String
            val isExpense: Boolean
            val rateText: String

            if (isTransfer) {
                val multiCurrency = fromCurrency != null && toCurrency != null && fromCurrency.id != toCurrency.id
                isExpense = true
                primaryAmountText = if (!tx.fromAmount.isZero) {
                    MoneyFormatter.formatEditableAmount(tx.fromAmount.abs(), fromCurrency)
                } else {
                    ""
                }
                secondaryAmountText = if (multiCurrency && !tx.toAmount.isZero) {
                    MoneyFormatter.formatEditableAmount(Money(tx.toAmount.abs(), toCurrency))
                } else {
                    ""
                }
                rateText = if (multiCurrency) {
                    ExchangeRateMath.calculateRate(
                        from = Money(tx.fromAmount, fromCurrency),
                        to = Money(tx.toAmount, toCurrency),
                    )?.let(ExchangeRateMath::formatRateForInput)
                        .orEmpty()
                } else {
                    ""
                }
            } else {
                val multiCurrency = effectiveOriginalCurrencyId != null && origCurrency != null
                val primarySigned = if (multiCurrency) tx.originalFromAmount else tx.fromAmount
                isExpense = !primarySigned.isPositive
                primaryAmountText = if (!primarySigned.isZero) {
                    MoneyFormatter.formatEditableAmount(
                        primarySigned.abs(),
                        if (multiCurrency) origCurrency else fromCurrency,
                    )
                } else {
                    ""
                }
                secondaryAmountText = if (multiCurrency && !tx.fromAmount.isZero) {
                    MoneyFormatter.formatEditableAmount(tx.fromAmount.abs(), fromCurrency)
                } else {
                    ""
                }
                rateText = if (multiCurrency) {
                    ExchangeRateMath.calculateRate(
                        fromAmount = tx.originalFromAmount,
                        toAmount = tx.fromAmount,
                        fromCurrency = origCurrency,
                        toCurrency = fromCurrency,
                    )?.let(ExchangeRateMath::formatRateForInput)
                        .orEmpty()
                } else {
                    ""
                }
            }

            val splitDrafts = existing.splits.map { loadedSplit ->
                val splitTx = loadedSplit.transaction
                val isIncomingTransfer = SplitTransactionRules.isTransferInSplit(splitTx, tx.fromAccountId)
                val isSplitTransfer = splitTx.toAccountId != null
                val splitFromAmount = if (isIncomingTransfer) {
                    splitTx.toAmount
                } else if (effectiveOriginalCurrencyId != null && splitTx.originalCurrencyId != null) {
                    splitTx.originalFromAmount
                } else {
                    splitTx.fromAmount
                }
                val counterpartyAccountId = if (isIncomingTransfer) splitTx.fromAccountId else splitTx.toAccountId
                val counterpartyAmount = if (isIncomingTransfer) splitTx.fromAmount.abs() else splitTx.toAmount.abs()
                val inheritedParentTagIds = if (existing.splits.all { it.tagIds.isEmpty() }) {
                    existing.tagIds
                } else {
                    emptySet()
                }
                SplitItemDraft(
                    localId = splitTx.id.value,
                    existingId = splitTx.id,
                    isTransfer = isSplitTransfer,
                    isIncomingTransfer = isIncomingTransfer,
                    categoryId = if (isSplitTransfer) null else splitTx.categoryId,
                    toAccountId = counterpartyAccountId,
                    fromAmount = splitFromAmount,
                    toAmount = counterpartyAmount,
                    tagIds = loadedSplit.tagIds.ifEmpty { inheritedParentTagIds },
                    note = splitTx.note.orEmpty(),
                    attributes = loadedSplit.attributes,
                )
            }

            val initialAttrValues = initializeAttributeValues(
                categoryId = if (isSplitMode) null else tx.categoryId,
                existingValues = existing.attributes,
                categories = loaded.categories,
                categoryAttributes = loaded.categoryAttributes,
                attributes = loaded.attributes,
            )

            val parsedRecurrence = if (tx.type == TransactionType.SCHEDULED) {
                ScheduledRecurrence.parse(tx.recurrence)?.takeIf { it.isRecurring }
            } else {
                null
            }
            val initialNotifyOnExecution = ScheduledNotificationOptions.isEnabled(tx.notificationOptions)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isEditMode = true,
                    editingTransactionId = tx.id,
                    mode = mode,
                    transactionType = tx.type,
                    status = tx.status,
                    datetime = parsedRecurrence?.startInstant() ?: tx.datetime,
                    templateName = tx.templateName.orEmpty(),
                    fromAccountId = tx.fromAccountId,
                    toAccountId = tx.toAccountId,
                    payeeId = tx.payeeId,
                    showPayeeInTransfer = isTransfer && tx.payeeId != null,
                    categoryId = if (isSplitMode) null else tx.categoryId,
                    isSplitMode = isSplitMode,
                    originalCurrencyId = effectiveOriginalCurrencyId,
                    primaryAmountText = primaryAmountText,
                    isExpense = isExpense,
                    secondaryAmountText = secondaryAmountText,
                    rateText = rateText,
                    note = tx.note.orEmpty(),
                    tagIds = if (isSplitMode) emptySet() else existing.tagIds,
                    attributeValues = initialAttrValues,
                    splits = splitDrafts,
                    scheduledRecurrence = parsedRecurrence,
                    notifyOnExecution = initialNotifyOnExecution,
                    deleteAfterExpired = tx.deleteAfterExpired,
                    hasEditedRecurrence = false,
                    preservedScheduledFields = tx.toPreservedScheduledFields(),
                    accounts = filterVisibleAccounts(
                        sortedAccounts,
                        buildSet {
                            add(tx.fromAccountId)
                            tx.toAccountId?.let(::add)
                            splitDrafts.mapNotNullTo(this) { it.toAccountId }
                        },
                    ),
                    currencies = sortedCurrencies,
                    categories = loaded.categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(loaded.categories),
                    payees = filterVisiblePayees(sortedPayees, tx.payeeId),
                    tags = filterVisibleTags(
                        sortedTags,
                        buildSet {
                            addAll(existing.tagIds)
                            splitDrafts.flatMapTo(this) { it.tagIds }
                        },
                    ),
                    attributes = loaded.attributes,
                    categoryAttributes = loaded.categoryAttributes,
                )
            }

            if (rateText.isEmpty()) {
                maybeFetchExchangeRateForMain()
            }
        } else {
            val activeAccounts = sortedAccounts.filter { it.isActive }
            val preferredAccount = preselectedAccountId
                ?.let { preId -> sortedAccounts.firstOrNull { it.id == AccountId(preId) } }
                ?: activeAccounts
                    .maxWithOrNull(
                        compareBy<Account> { it.lastTransactionDatetime ?: Instant.DISTANT_PAST }
                            .thenBy { it.sortOrder },
                    )
                ?: sortedAccounts.firstOrNull()

            val visibleAccounts = filterVisibleAccounts(
                sortedAccounts,
                setOfNotNull(preferredAccount?.id),
            )
            val initialCurrentBalance = if (effectiveUpdateBalanceMode) {
                preferredAccount?.totalAmount ?: Amount.ZERO
            } else {
                Amount.ZERO
            }
            val initialAccountCurrency = preferredAccount?.currencyId?.let { currenciesById[it] }
            val initialPrimaryText = if (effectiveUpdateBalanceMode && !initialCurrentBalance.isZero) {
                MoneyFormatter.formatEditableAmount(initialCurrentBalance.abs(), initialAccountCurrency)
            } else {
                ""
            }
            val initialIsExpense = if (effectiveUpdateBalanceMode) {
                initialCurrentBalance.isNegative
            } else {
                true
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isEditMode = false,
                    isUpdateBalanceMode = effectiveUpdateBalanceMode,
                    currentBalance = initialCurrentBalance,
                    mode = if (effectiveUpdateBalanceMode) TransactionEditorMode.TRANSACTION else initialMode,
                    transactionType = if (effectiveUpdateBalanceMode) TransactionType.REGULAR else initialType,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = Clock.System.now(),
                    fromAccountId = preferredAccount?.id,
                    primaryAmountText = initialPrimaryText,
                    isExpense = initialIsExpense,
                    accounts = visibleAccounts,
                    currencies = sortedCurrencies,
                    categories = loaded.categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(loaded.categories),
                    payees = filterVisiblePayees(sortedPayees, null),
                    tags = filterVisibleTags(sortedTags, emptySet()),
                    attributes = loaded.attributes,
                    categoryAttributes = loaded.categoryAttributes,
                )
            }
        }
    }

    fun onModeSelected(mode: TransactionEditorMode) {
        if (_uiState.value.isUpdateBalanceMode || _uiState.value.mode == mode) return
        cancelMainRateDownload()
        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = null
        autoSelectedCategoryId = null
        val contextAccountId = preselectedAccountId?.let(::AccountId)
        _uiState.update { state -> applyModeSelection(state, mode, contextAccountId) }
        maybeFetchExchangeRateForMain()
    }

    fun onStatusSelected(status: TransactionStatus) {
        _uiState.update { it.copy(status = status) }
    }

    fun onDatetimeChanged(datetime: Instant) {
        if (!_uiState.value.isDateTimeEnabled) return
        _uiState.update { it.copy(datetime = datetime) }
    }

    fun onTemplateNameChanged(name: String) {
        _uiState.update { it.copy(templateName = name, templateNameError = false) }
    }

    fun onScheduledRecurrenceChanged(recurrence: ScheduledRecurrence?) {
        val effective = recurrence?.takeIf { it.isRecurring }
        _uiState.update { state ->
            state.copy(
                scheduledRecurrence = effective,
                hasEditedRecurrence = true,
                datetime = effective?.startInstant() ?: state.datetime,
            )
        }
    }

    fun onNotifyOnExecutionChanged(enabled: Boolean) {
        _uiState.update { it.copy(notifyOnExecution = enabled) }
    }

    fun onDeleteAfterExpiredChanged(enabled: Boolean) {
        _uiState.update { it.copy(deleteAfterExpired = enabled) }
    }

    fun onFromAccountSelected(accountId: AccountId) {
        var didChange = false
        var pairChanged = false
        _uiState.update { state ->
            val prevPair = state.multiCurrencyPair
            val updated = applyFromAccountSelection(state, accountId)
            if (updated !== state) didChange = true
            val nextPair = updated.multiCurrencyPair
            if (prevPair?.first?.id != nextPair?.first?.id || prevPair?.second?.id != nextPair?.second?.id) {
                pairChanged = true
            }
            if (pairChanged) {
                updated.copy(isDownloadingRate = false, rateDownloadError = null)
            } else {
                updated
            }
        }
        if (pairChanged) {
            mainRateDownloadJob?.cancel()
            mainRateDownloadJob = null
        }
        if (didChange && !_uiState.value.isUpdateBalanceMode) {
            maybeFetchExchangeRateForMain()
        }
    }

    fun onToAccountSelected(accountId: AccountId) {
        var didChange = false
        var pairChanged = false
        _uiState.update { state ->
            val prevPair = state.multiCurrencyPair
            val updated = applyToAccountSelection(state, accountId)
            if (updated !== state) didChange = true
            val nextPair = updated.multiCurrencyPair
            if (prevPair?.first?.id != nextPair?.first?.id || prevPair?.second?.id != nextPair?.second?.id) {
                pairChanged = true
            }
            if (pairChanged) {
                updated.copy(isDownloadingRate = false, rateDownloadError = null)
            } else {
                updated
            }
        }
        if (pairChanged) {
            mainRateDownloadJob?.cancel()
            mainRateDownloadJob = null
        }
        if (didChange) {
            maybeFetchExchangeRateForMain()
        }
    }

    fun onPayeeSelected(payeeId: PayeeId?) {
        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = null
        _uiState.update { it.copy(payeeId = payeeId) }
        if (payeeId != null) {
            maybeAutofillLastCategoryForPayee(payeeId)
        }
    }

    fun onCreatedPayeeReturned(payeeId: PayeeId) {
        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = null
        viewModelScope.launch {
            _uiState.first { !it.isLoading }
            if (_uiState.value.transactionNotFound) return@launch
            val sortedPayees = sortPayees(payeeDao.getAll())
            _uiState.update { state ->
                state.copy(
                    payees = filterVisiblePayees(sortedPayees, payeeId),
                    payeeId = payeeId,
                )
            }
        }
    }

    fun onCategorySelected(categoryId: CategoryId?) {
        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = null
        autoSelectedCategoryId = null
        hasUserTouchedCategory = true
        _uiState.update { state -> applyCategorySelection(state, categoryId) }
    }

    fun onCreatedCategoryReturned(categoryId: CategoryId, forSplit: Boolean) {
        if (!forSplit) {
            payeeLastCategoryJob?.cancel()
            payeeLastCategoryJob = null
            autoSelectedCategoryId = null
            hasUserTouchedCategory = true
        }
        viewModelScope.launch {
            _uiState.first { !it.isLoading }
            if (_uiState.value.transactionNotFound) return@launch
            val (allCategories, allCategoryAttributes, allAttributes) = coroutineScope {
                val categoriesDeferred = async { categoryDao.getAll() }
                val categoryAttributesDeferred = async { categoryAttributeDao.getAll() }
                val attributesDeferred = async { attributeDao.getAll() }
                Triple(
                    categoriesDeferred.await(),
                    categoryAttributesDeferred.await(),
                    attributesDeferred.await(),
                )
            }
            _uiState.update { state ->
                val refreshed = state.copy(
                    categories = allCategories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(allCategories),
                    categoryAttributes = allCategoryAttributes,
                    attributes = allAttributes,
                )
                if (forSplit && refreshed.splitEditor != null) {
                    applySplitCategorySelection(refreshed, categoryId)
                } else {
                    applyCategorySelection(refreshed, categoryId)
                }
            }
        }
    }

    fun onSplitModeSelected() {
        if (_uiState.value.isUpdateBalanceMode || _uiState.value.mode != TransactionEditorMode.TRANSACTION) return
        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = null
        autoSelectedCategoryId = null
        hasUserTouchedCategory = true
        _uiState.update { state ->
            state.copy(
                categoryId = null,
                isSplitMode = true,
                tagIds = emptySet(),
                splitsEmptyError = false,
                unsplitAmountError = false,
            )
        }
    }

    private fun maybeAutofillLastCategoryForPayee(payeeId: PayeeId) {
        val snapshot = _uiState.value
        if (
            snapshot.isUpdateBalanceMode ||
            snapshot.mode != TransactionEditorMode.TRANSACTION ||
            snapshot.isSplitMode ||
            hasUserTouchedCategory
        ) {
            return
        }
        val canOverwriteCategory = snapshot.categoryId == null ||
            (autoSelectedCategoryId != null && snapshot.categoryId == autoSelectedCategoryId)
        if (!canOverwriteCategory) return

        payeeLastCategoryJob?.cancel()
        payeeLastCategoryJob = viewModelScope.launch {
            try {
                val lastCategoryId = payeeDao.findLastCategoryIdForPayee(payeeId) ?: return@launch
                _uiState.update { state ->
                    val result = applyPayeeLastCategoryAutofill(
                        state = state,
                        expectedPayeeId = payeeId,
                        lastCategoryId = lastCategoryId,
                        autoSelectedCategoryId = autoSelectedCategoryId,
                        hasUserTouchedCategory = hasUserTouchedCategory,
                    )
                    autoSelectedCategoryId = result.autoSelectedCategoryId
                    result.state
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Non-critical convenience autofill
            }
        }
    }

    fun onOriginalCurrencySelected(currencyId: CurrencyId?) {
        if (_uiState.value.isUpdateBalanceMode || _uiState.value.mode != TransactionEditorMode.TRANSACTION) return
        var currencyChanged = false
        _uiState.update { state ->
            val accountCurrencyId = state.fromAccountCurrency?.id
            val effectiveCurrencyId = if (currencyId == null || currencyId == accountCurrencyId) {
                null
            } else {
                currencyId
            }
            if (effectiveCurrencyId == null) {
                if (state.originalCurrencyId != null) {
                    currencyChanged = true
                }
                val carryAmount = if (state.isMultiCurrency && state.secondaryAmountText.isNotBlank()) {
                    state.secondaryAmountText
                } else {
                    state.primaryAmountText
                }
                state.copy(
                    originalCurrencyId = null,
                    primaryAmountText = carryAmount,
                    secondaryAmountText = "",
                    rateText = "",
                    secondaryAmountError = false,
                    isDownloadingRate = false,
                    rateDownloadError = null,
                )
            } else {
                val changed = state.originalCurrencyId != effectiveCurrencyId
                if (changed) {
                    currencyChanged = true
                }
                state.copy(
                    originalCurrencyId = effectiveCurrencyId,
                    secondaryAmountText = if (changed && state.primaryAmountText.isNotBlank()) {
                        ""
                    } else {
                        state.secondaryAmountText
                    },
                    rateText = if (changed) "" else state.rateText,
                    secondaryAmountError = false,
                    isDownloadingRate = if (changed) false else state.isDownloadingRate,
                    rateDownloadError = if (changed) null else state.rateDownloadError,
                )
            }
        }
        if (currencyChanged) {
            mainRateDownloadJob?.cancel()
            mainRateDownloadJob = null
        }
        maybeFetchExchangeRateForMain()
    }

    fun onPrimaryAmountChanged(rawText: String) {
        _uiState.update { state ->
            var isExpense = state.isExpense
            val cleaned = if (state.mode == TransactionEditorMode.TRANSACTION) {
                extractAmountWithSign(rawText, isExpense).also { (_, nextExpense) ->
                    isExpense = nextExpense
                }.first
            } else {
                stripSignCharacters(rawText)
            }

            var nextSecondary = state.secondaryAmountText
            var nextRate = state.rateText

            state.multiCurrencyPair?.let { (primaryCurrency, secondaryCurrency) ->
                val parsedPrimary = MoneyFormatter.parseMoney(cleaned, primaryCurrency)
                    ?.takeIf { !it.isNegative }
                val parsedRate = ExchangeRateMath.parseRate(state.rateText)
                if (parsedPrimary != null && parsedRate != null) {
                    nextSecondary = if (parsedPrimary.isZero) {
                        ""
                    } else {
                        val computedSecondary = ExchangeRateMath.calculateTarget(
                            from = parsedPrimary,
                            toCurrency = secondaryCurrency,
                            rate = parsedRate,
                            targetSign = 1,
                        )
                        MoneyFormatter.formatEditableAmount(computedSecondary)
                    }
                } else if (parsedPrimary != null && parsedPrimary.isPositive) {
                    val parsedSecondary = MoneyFormatter.parseMoney(
                        state.secondaryAmountText,
                        secondaryCurrency,
                    )?.takeIf { it.isPositive }
                    if (parsedSecondary != null) {
                        nextRate = ExchangeRateMath.calculateRate(
                            from = parsedPrimary,
                            to = parsedSecondary,
                        )?.let(ExchangeRateMath::formatRateForInput)
                            .orEmpty()
                    }
                }
            }

            state.copy(
                primaryAmountText = cleaned,
                isExpense = isExpense,
                secondaryAmountText = nextSecondary,
                rateText = nextRate,
                primaryAmountError = false,
                secondaryAmountError = false,
                unsplitAmountError = false,
                conversionTransferHint = if (state.mode == TransactionEditorMode.TRANSFER) {
                    null
                } else {
                    state.conversionTransferHint
                },
            )
        }
    }

    fun onExpenseSignChanged(isExpense: Boolean) {
        if (_uiState.value.mode != TransactionEditorMode.TRANSACTION) return
        _uiState.update {
            it.copy(
                isExpense = isExpense,
                unsplitAmountError = false,
            )
        }
    }

    fun onSecondaryAmountChanged(rawText: String) {
        val cleaned = stripSignCharacters(rawText)
        _uiState.update { state ->
            var nextRate = state.rateText
            state.multiCurrencyPair?.let { (primaryCurrency, secondaryCurrency) ->
                val parsedPrimary = MoneyFormatter.parseMoney(
                    state.primaryAmountText,
                    primaryCurrency,
                )?.takeIf { it.isPositive }
                val parsedSecondary = MoneyFormatter.parseMoney(
                    cleaned,
                    secondaryCurrency,
                )?.takeIf { it.isPositive }
                if (parsedPrimary != null && parsedSecondary != null) {
                    nextRate = ExchangeRateMath.calculateRate(
                        from = parsedPrimary,
                        to = parsedSecondary,
                    )?.let(ExchangeRateMath::formatRateForInput)
                        .orEmpty()
                }
            }
            state.copy(
                secondaryAmountText = cleaned,
                rateText = nextRate,
                secondaryAmountError = false,
                conversionTransferHint = if (state.mode == TransactionEditorMode.TRANSFER) {
                    null
                } else {
                    state.conversionTransferHint
                },
            )
        }
    }

    fun onRateChanged(rawText: String) {
        val cleaned = rawText.filter { it.isDigit() || it == '.' || it == ',' }
        _uiState.update { state ->
            var nextSecondary = state.secondaryAmountText
            state.multiCurrencyPair?.let { (primaryCurrency, secondaryCurrency) ->
                val parsedRate = ExchangeRateMath.parseRate(cleaned)
                val parsedPrimary = MoneyFormatter.parseMoney(
                    state.primaryAmountText,
                    primaryCurrency,
                )?.takeIf { it.isPositive }
                if (parsedRate != null && parsedPrimary != null) {
                    val computedSecondary = ExchangeRateMath.calculateTarget(
                        from = parsedPrimary,
                        toCurrency = secondaryCurrency,
                        rate = parsedRate,
                        targetSign = 1,
                    )
                    nextSecondary = MoneyFormatter.formatEditableAmount(computedSecondary)
                }
            }
            state.copy(
                rateText = cleaned,
                secondaryAmountText = nextSecondary,
                secondaryAmountError = false,
                rateDownloadError = null,
                conversionTransferHint = if (state.mode == TransactionEditorMode.TRANSFER) {
                    null
                } else {
                    state.conversionTransferHint
                },
            )
        }
    }

    fun downloadRateForMain() {
        val current = _uiState.value
        if (current.isLoading || current.isSaving || current.isDeleting || current.isDownloadingRate) return
        val (fromCurrency, toCurrency) = current.multiCurrencyPair ?: return
        val targetDate = resolveRateDownloadDate(
            transactionType = current.transactionType,
            datetime = current.datetime,
        )

        mainRateDownloadJob?.cancel()
        _uiState.update { it.copy(isDownloadingRate = true, rateDownloadError = null) }
        mainRateDownloadJob = viewModelScope.launch {
            try {
                val downloaded = exchangeRateDownloadService.downloadSingleRate(
                    fromCurrency = fromCurrency,
                    toCurrency = toCurrency,
                    date = targetDate,
                )
                val rate = downloaded.rate
                if (downloaded.isSuccess && rate != null) {
                    _uiState.update { state ->
                        applyDownloadedRateToMain(
                            state = state,
                            expectedFromCurrencyId = fromCurrency.id,
                            expectedToCurrencyId = toCurrency.id,
                            rate = rate,
                        )
                    }
                } else {
                    _uiState.update { state ->
                        val pairMatches = state.multiCurrencyPair?.let { (curFrom, curTo) ->
                            curFrom.id == fromCurrency.id && curTo.id == toCurrency.id
                        } == true
                        state.copy(
                            isDownloadingRate = false,
                            rateDownloadError = if (pairMatches) downloaded.errorMessage.orEmpty() else null,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isDownloadingRate = false) }
                throw ce
            } catch (e: Exception) {
                _uiState.update { state ->
                    val pairMatches = state.multiCurrencyPair?.let { (curFrom, curTo) ->
                        curFrom.id == fromCurrency.id && curTo.id == toCurrency.id
                    } == true
                    state.copy(
                        isDownloadingRate = false,
                        rateDownloadError = if (pairMatches) e.message.orEmpty() else null,
                    )
                }
            }
        }
    }

    fun clearRateDownloadError() {
        _uiState.update { it.copy(rateDownloadError = null) }
    }

    private fun cancelMainRateDownload() {
        mainRateDownloadJob?.cancel()
        mainRateDownloadJob = null
        _uiState.update { state ->
            if (state.isDownloadingRate || state.rateDownloadError != null) {
                state.copy(isDownloadingRate = false, rateDownloadError = null)
            } else {
                state
            }
        }
    }

    private fun cancelSplitRateDownload() {
        splitRateDownloadJob?.cancel()
        splitRateDownloadJob = null
    }

    fun onNoteChanged(note: String) {
        _uiState.update { it.copy(note = note) }
    }

    fun onTagsSelected(tagIds: Set<TagId>) {
        _uiState.update { it.copy(tagIds = tagIds) }
    }

    fun onAttributeValueChanged(attributeId: AttributeId, value: String?) {
        _uiState.update { state ->
            state.copy(attributeValues = state.attributeValues + (attributeId to value))
        }
    }

    // --- Splits management ---

    fun onAddSplitClick(asTransfer: Boolean) {
        val state = _uiState.value
        if (asTransfer && !state.canAddSplitTransfer) return
        cancelSplitRateDownload()

        val unsplit = state.unsplitAmount
        val localId = nextLocalSplitId--
        val primaryCurrency = state.primaryCurrency
        val initialIsIncoming = asTransfer && unsplit.isPositive
        val initialIsExpense = if (asTransfer) !initialIsIncoming else !unsplit.isPositive
        val initialFromAmountText = if (!unsplit.isZero) {
            MoneyFormatter.formatEditableAmount(unsplit.abs(), primaryCurrency)
        } else {
            ""
        }

        _uiState.update {
            it.copy(
                splitEditor = SplitEditorDialogState(
                    localId = localId,
                    existingId = TransactionId(0),
                    isNew = true,
                    isTransfer = asTransfer,
                    isIncomingTransfer = initialIsIncoming,
                    fromAmountText = initialFromAmountText,
                    isExpense = initialIsExpense,
                    baseUnsplitAmount = unsplit,
                ),
            )
        }
    }

    fun onEditSplitClick(localId: Long) {
        val state = _uiState.value
        val split = state.splits.firstOrNull { it.localId == localId } ?: return
        cancelSplitRateDownload()
        val primaryCurrency = state.primaryCurrency
        val toCurrency = split.toAccountId?.let { id ->
            state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                state.currencies.firstOrNull { it.id == cid }
            }
        }
        val isSplitMultiCurrency = split.isTransfer &&
            primaryCurrency != null &&
            toCurrency != null &&
            primaryCurrency.id != toCurrency.id

        val initialAttrs = if (split.isTransfer) {
            emptyMap()
        } else {
            initializeAttributeValues(
                categoryId = split.categoryId,
                existingValues = split.attributes,
                categories = state.categories,
                categoryAttributes = state.categoryAttributes,
                attributes = state.attributes,
            )
        }

        _uiState.update {
            it.copy(
                splitEditor = SplitEditorDialogState(
                    localId = split.localId,
                    existingId = split.existingId,
                    isNew = false,
                    isTransfer = split.isTransfer,
                    isIncomingTransfer = split.isIncomingTransfer,
                    categoryId = split.categoryId,
                    toAccountId = split.toAccountId,
                    fromAmountText = if (!split.fromAmount.isZero) {
                        MoneyFormatter.formatEditableAmount(split.fromAmount.abs(), primaryCurrency)
                    } else {
                        ""
                    },
                    isExpense = if (split.isTransfer) !split.isIncomingTransfer else !split.fromAmount.isPositive,
                    toAmountText = if (isSplitMultiCurrency && !split.toAmount.isZero) {
                        MoneyFormatter.formatEditableAmount(Money(split.toAmount.abs(), toCurrency))
                    } else {
                        ""
                    },
                    rateText = if (isSplitMultiCurrency) {
                        ExchangeRateMath.calculateRate(
                            from = Money(split.fromAmount, primaryCurrency),
                            to = Money(split.toAmount, toCurrency),
                        )?.let(ExchangeRateMath::formatRateForInput)
                            .orEmpty()
                    } else {
                        ""
                    },
                    tagIds = split.tagIds,
                    note = split.note,
                    attributeValues = initialAttrs,
                    baseUnsplitAmount = split.fromAmount + state.unsplitAmount,
                ),
            )
        }
    }

    fun onDeleteSplitClick(localId: Long) {
        _uiState.update { state ->
            state.copy(
                splits = state.splits.filterNot { it.localId == localId },
                splitsEmptyError = false,
                unsplitAmountError = false,
            )
        }
    }

    fun onAdjustParentAmountToSplits() {
        _uiState.update { state ->
            val splitsSum = state.splits.sumOfAmount { it.fromAmount }
            val nextIsExpense = !splitsSum.isPositive
            val nextPrimaryText = if (!splitsSum.isZero) {
                MoneyFormatter.formatEditableAmount(splitsSum.abs(), state.primaryCurrency)
            } else {
                ""
            }
            var nextSecondaryText = state.secondaryAmountText
            state.multiCurrencyPair?.let { (primaryCurrency, secondaryCurrency) ->
                val parsedRate = ExchangeRateMath.parseRate(state.rateText)
                if (parsedRate != null) {
                    nextSecondaryText = if (splitsSum.isZero) {
                        ""
                    } else {
                        val computedSecondary = ExchangeRateMath.calculateTarget(
                            from = Money(splitsSum.abs(), primaryCurrency),
                            toCurrency = secondaryCurrency,
                            rate = parsedRate,
                            targetSign = 1,
                        )
                        MoneyFormatter.formatEditableAmount(computedSecondary)
                    }
                }
            }
            state.copy(
                primaryAmountText = nextPrimaryText,
                isExpense = nextIsExpense,
                secondaryAmountText = nextSecondaryText,
                primaryAmountError = false,
                unsplitAmountError = false,
            )
        }
    }

    fun onAdjustSplitsEvenly() {
        _uiState.update { state ->
            val unsplit = state.unsplitAmount
            if (state.splits.isEmpty() || unsplit.isZero) return@update state
            val adjustedAmounts = SplitAdjuster.adjustEvenly(
                amounts = state.splits.map { it.fromAmount },
                unsplitAmount = unsplit,
            )
            state.copy(
                splits = applyAdjustedSplitAmounts(state, adjustedAmounts),
                unsplitAmountError = false,
            )
        }
    }

    fun onAdjustLastSplit() {
        _uiState.update { state ->
            val unsplit = state.unsplitAmount
            if (state.splits.isEmpty() || unsplit.isZero) return@update state
            val adjustedAmounts = SplitAdjuster.adjustLast(
                amounts = state.splits.map { it.fromAmount },
                unsplitAmount = unsplit,
            )
            state.copy(
                splits = applyAdjustedSplitAmounts(state, adjustedAmounts),
                unsplitAmountError = false,
            )
        }
    }

    fun onDismissSplitEditor() {
        cancelSplitRateDownload()
        _uiState.update { it.copy(splitEditor = null) }
    }

    fun onSplitCategorySelected(categoryId: CategoryId?) {
        _uiState.update { state -> applySplitCategorySelection(state, categoryId) }
    }

    fun onSplitTransferDirectionChanged(isIncoming: Boolean) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            if (!editor.isTransfer || editor.isIncomingTransfer == isIncoming) return@update state
            state.copy(
                splitEditor = editor.copy(
                    isIncomingTransfer = isIncoming,
                    isExpense = !isIncoming,
                ),
            )
        }
    }

    fun onSplitToAccountSelected(accountId: AccountId) {
        val state = _uiState.value
        val editor = state.splitEditor ?: return
        val fromCurrency = state.fromAccountCurrency
        val newToCurrency = state.accounts.firstOrNull { it.id == accountId }
            ?.currencyId?.let { cid -> state.currencies.firstOrNull { it.id == cid } }
        val prevToCurrency = editor.toAccountId?.let { id ->
            state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                state.currencies.firstOrNull { it.id == cid }
            }
        }
        val sameCurrency = fromCurrency != null && newToCurrency != null && fromCurrency.id == newToCurrency.id

        val currencyChanged = sameCurrency || prevToCurrency?.id != newToCurrency?.id

        if (currencyChanged) {
            cancelSplitRateDownload()
        }

        _uiState.update { current ->
            val currentEditor = current.splitEditor ?: return@update current
            current.copy(
                splitEditor = currentEditor.copy(
                    toAccountId = accountId,
                    toAmountText = if (currencyChanged) "" else currentEditor.toAmountText,
                    rateText = if (currencyChanged) "" else currentEditor.rateText,
                    toAccountError = false,
                    sameAccountError = false,
                    toAmountError = false,
                    isDownloadingRate = if (currencyChanged) false else currentEditor.isDownloadingRate,
                    rateDownloadError = if (currencyChanged) null else currentEditor.rateDownloadError,
                ),
            )
        }
        maybeFetchExchangeRateForSplit()
    }

    fun onSplitFromAmountChanged(rawText: String) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            var isExpense = editor.isExpense
            val cleaned = if (!editor.isTransfer) {
                extractAmountWithSign(rawText, isExpense).also { (_, nextExpense) ->
                    isExpense = nextExpense
                }.first
            } else {
                stripSignCharacters(rawText)
            }

            val fromCurrency = state.fromAccountCurrency
            val toCurrency = editor.toAccountId?.let { id ->
                state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                    state.currencies.firstOrNull { it.id == cid }
                }
            }
            val isSplitMultiCurrency = editor.isTransfer &&
                fromCurrency != null &&
                toCurrency != null &&
                fromCurrency.id != toCurrency.id

            var nextToText = editor.toAmountText
            var nextRateText = editor.rateText
            if (isSplitMultiCurrency) {
                val parsedFrom = MoneyFormatter.parseMoney(cleaned, fromCurrency)
                    ?.takeIf { !it.isNegative }
                val parsedRate = ExchangeRateMath.parseRate(editor.rateText)
                if (parsedFrom != null && parsedRate != null) {
                    nextToText = if (parsedFrom.isZero) {
                        ""
                    } else {
                        val computedTo = ExchangeRateMath.calculateTarget(
                            from = parsedFrom,
                            toCurrency = toCurrency,
                            rate = parsedRate,
                            targetSign = 1,
                        )
                        MoneyFormatter.formatEditableAmount(computedTo)
                    }
                } else if (parsedFrom != null && parsedFrom.isPositive) {
                    val parsedTo = MoneyFormatter.parseMoney(editor.toAmountText, toCurrency)
                        ?.takeIf { it.isPositive }
                    if (parsedTo != null) {
                        nextRateText = ExchangeRateMath.calculateRate(
                            from = parsedFrom,
                            to = parsedTo,
                        )?.let(ExchangeRateMath::formatRateForInput)
                            .orEmpty()
                    }
                }
            }

            state.copy(
                splitEditor = editor.copy(
                    fromAmountText = cleaned,
                    isExpense = isExpense,
                    toAmountText = nextToText,
                    rateText = nextRateText,
                    fromAmountError = false,
                    toAmountError = false,
                ),
            )
        }
    }

    fun onSplitExpenseSignChanged(isExpense: Boolean) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            if (editor.isTransfer) return@update state
            state.copy(splitEditor = editor.copy(isExpense = isExpense))
        }
    }

    fun onSplitToAmountChanged(rawText: String) {
        val cleaned = stripSignCharacters(rawText)
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            val fromCurrency = state.fromAccountCurrency
            val toCurrency = editor.toAccountId?.let { id ->
                state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                    state.currencies.firstOrNull { it.id == cid }
                }
            }
            val nextRate = if (fromCurrency != null && toCurrency != null) {
                val parsedFrom = MoneyFormatter.parseMoney(editor.fromAmountText, fromCurrency)
                    ?.takeIf { it.isPositive }
                val parsedTo = MoneyFormatter.parseMoney(cleaned, toCurrency)
                    ?.takeIf { it.isPositive }
                if (parsedFrom != null && parsedTo != null) {
                    ExchangeRateMath.calculateRate(
                        from = parsedFrom,
                        to = parsedTo,
                    )?.let(ExchangeRateMath::formatRateForInput)
                        .orEmpty()
                } else {
                    editor.rateText
                }
            } else {
                editor.rateText
            }
            state.copy(
                splitEditor = editor.copy(
                    toAmountText = cleaned,
                    rateText = nextRate,
                    toAmountError = false,
                ),
            )
        }
    }

    fun onSplitRateChanged(rawText: String) {
        val cleaned = rawText.filter { it.isDigit() || it == '.' || it == ',' }
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            val fromCurrency = state.fromAccountCurrency
            val toCurrency = editor.toAccountId?.let { id ->
                state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                    state.currencies.firstOrNull { it.id == cid }
                }
            }
            val parsedRate = ExchangeRateMath.parseRate(cleaned)
            val nextTo = if (parsedRate != null && fromCurrency != null && toCurrency != null) {
                val parsedFrom = MoneyFormatter.parseMoney(editor.fromAmountText, fromCurrency)
                    ?.takeIf { it.isPositive }
                if (parsedFrom != null) {
                    val computedTo = ExchangeRateMath.calculateTarget(
                        from = parsedFrom,
                        toCurrency = toCurrency,
                        rate = parsedRate,
                        targetSign = 1,
                    )
                    MoneyFormatter.formatEditableAmount(computedTo)
                } else {
                    editor.toAmountText
                }
            } else {
                editor.toAmountText
            }
            state.copy(
                splitEditor = editor.copy(
                    rateText = cleaned,
                    toAmountText = nextTo,
                    toAmountError = false,
                    rateDownloadError = null,
                ),
            )
        }
    }

    fun downloadRateForSplit() {
        val state = _uiState.value
        val editor = state.splitEditor ?: return
        if (!editor.isTransfer || editor.isDownloadingRate) return
        val fromCurrency = state.fromAccountCurrency ?: return
        val toCurrency = editor.toAccountId?.let { id ->
            state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                state.currencies.firstOrNull { it.id == cid }
            }
        } ?: return
        if (fromCurrency.id == toCurrency.id) return

        val editorLocalId = editor.localId
        val targetDate = resolveRateDownloadDate(
            transactionType = state.transactionType,
            datetime = state.datetime,
        )

        splitRateDownloadJob?.cancel()
        _uiState.update { current ->
            val currentEditor = current.splitEditor ?: return@update current
            if (currentEditor.localId != editorLocalId) return@update current
            current.copy(
                splitEditor = currentEditor.copy(
                    isDownloadingRate = true,
                    rateDownloadError = null,
                ),
            )
        }

        splitRateDownloadJob = viewModelScope.launch {
            try {
                val downloaded = exchangeRateDownloadService.downloadSingleRate(
                    fromCurrency = fromCurrency,
                    toCurrency = toCurrency,
                    date = targetDate,
                )
                val rate = downloaded.rate
                if (downloaded.isSuccess && rate != null) {
                    _uiState.update { current ->
                        applyDownloadedRateToSplit(
                            state = current,
                            expectedEditorLocalId = editorLocalId,
                            expectedFromCurrencyId = fromCurrency.id,
                            expectedToCurrencyId = toCurrency.id,
                            rate = rate,
                        )
                    }
                } else {
                    _uiState.update { current ->
                        val currentEditor = current.splitEditor ?: return@update current
                        if (currentEditor.localId != editorLocalId) return@update current
                        val currentToCurrencyId = currentEditor.toAccountId?.let { id ->
                            current.accounts.firstOrNull { it.id == id }?.currencyId
                        }
                        val pairMatches = currentEditor.isTransfer &&
                            current.fromAccountCurrency?.id == fromCurrency.id &&
                            currentToCurrencyId == toCurrency.id
                        current.copy(
                            splitEditor = currentEditor.copy(
                                isDownloadingRate = false,
                                rateDownloadError = if (pairMatches) downloaded.errorMessage.orEmpty() else null,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { current ->
                    val currentEditor = current.splitEditor ?: return@update current
                    if (currentEditor.localId != editorLocalId) return@update current
                    current.copy(splitEditor = currentEditor.copy(isDownloadingRate = false))
                }
                throw ce
            } catch (e: Exception) {
                _uiState.update { current ->
                    val currentEditor = current.splitEditor ?: return@update current
                    if (currentEditor.localId != editorLocalId) return@update current
                    val currentToCurrencyId = currentEditor.toAccountId?.let { id ->
                        current.accounts.firstOrNull { it.id == id }?.currencyId
                    }
                    val pairMatches = currentEditor.isTransfer &&
                        current.fromAccountCurrency?.id == fromCurrency.id &&
                        currentToCurrencyId == toCurrency.id
                    current.copy(
                        splitEditor = currentEditor.copy(
                            isDownloadingRate = false,
                            rateDownloadError = if (pairMatches) e.message.orEmpty() else null,
                        ),
                    )
                }
            }
        }
    }

    fun onSplitTagsSelected(tagIds: Set<TagId>) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            state.copy(splitEditor = editor.copy(tagIds = tagIds))
        }
    }

    fun onSplitNoteChanged(note: String) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            state.copy(splitEditor = editor.copy(note = note))
        }
    }

    fun onSplitAttributeValueChanged(attributeId: AttributeId, value: String?) {
        _uiState.update { state ->
            val editor = state.splitEditor ?: return@update state
            state.copy(
                splitEditor = editor.copy(
                    attributeValues = editor.attributeValues + (attributeId to value),
                ),
            )
        }
    }

    fun onSaveSplit() {
        val state = _uiState.value
        val editor = state.splitEditor ?: return

        val fromMag = MoneyFormatter.parseAmountToMinorUnits(editor.fromAmountText, state.primaryCurrency)
            ?.takeIf { !it.isNegative }
        val fromAmountError = fromMag == null

        val toAccountError = editor.isTransfer && editor.toAccountId == null
        val sameAccountError = editor.isTransfer &&
            editor.toAccountId != null &&
            editor.toAccountId == state.fromAccountId

        val fromCurrency = state.fromAccountCurrency
        val toCurrency = editor.toAccountId?.let { id ->
            state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                state.currencies.firstOrNull { it.id == cid }
            }
        }
        val isSplitMultiCurrency = editor.isTransfer &&
            fromCurrency != null &&
            toCurrency != null &&
            fromCurrency.id != toCurrency.id

        val toMag = if (isSplitMultiCurrency) {
            MoneyFormatter.parseAmountToMinorUnits(editor.toAmountText, toCurrency)?.takeIf { !it.isNegative }
        } else {
            fromMag
        }
        val toAmountError = isSplitMultiCurrency && toMag == null

        if (fromAmountError || toAccountError || sameAccountError || toAmountError) {
            _uiState.update { current ->
                current.copy(
                    splitEditor = current.splitEditor?.copy(
                        fromAmountError = fromAmountError,
                        toAccountError = toAccountError,
                        sameAccountError = sameAccountError,
                        toAmountError = toAmountError,
                    ),
                )
            }
            return
        }

        val resolvedFromMag = fromMag
        val signedFromAmount = when {
            resolvedFromMag.isZero -> Amount.ZERO
            editor.isTransfer -> if (editor.isIncomingTransfer) resolvedFromMag else -resolvedFromMag
            editor.isExpense -> -resolvedFromMag
            else -> resolvedFromMag
        }
        val finalToAmount = if (editor.isTransfer) (toMag ?: resolvedFromMag) else Amount.ZERO

        val savedItem = SplitItemDraft(
            localId = editor.localId,
            existingId = editor.existingId,
            isTransfer = editor.isTransfer,
            isIncomingTransfer = editor.isTransfer && editor.isIncomingTransfer,
            categoryId = if (editor.isTransfer) null else editor.categoryId,
            toAccountId = if (editor.isTransfer) editor.toAccountId else null,
            fromAmount = signedFromAmount,
            toAmount = finalToAmount,
            tagIds = editor.tagIds,
            note = editor.note,
            attributes = if (editor.isTransfer) emptyMap() else editor.attributeValues,
        )

        cancelSplitRateDownload()
        _uiState.update { current ->
            val exists = current.splits.any { it.localId == savedItem.localId }
            val updatedSplits = if (exists) {
                current.splits.map { if (it.localId == savedItem.localId) savedItem else it }
            } else {
                current.splits + savedItem
            }
            current.copy(
                splits = updatedSplits,
                splitEditor = null,
                splitsEmptyError = false,
                unsplitAmountError = false,
            )
        }
    }

    // --- Save / Save & New / Delete template ---

    fun save(saveAndNew: Boolean = false) {
        val current = _uiState.value
        if (current.isLoading || current.isSaving || current.isDeleting || current.isSaved || current.isDeleted) return

        when (val validation = validateTransactionEditState(current)) {
            is TransactionValidationResult.Invalid -> {
                _uiState.update {
                    it.copy(
                        templateNameError = validation.templateNameError,
                        fromAccountError = validation.fromAccountError,
                        toAccountError = validation.toAccountError,
                        sameAccountError = validation.sameAccountError,
                        primaryAmountError = validation.primaryAmountError,
                        secondaryAmountError = validation.secondaryAmountError,
                        splitsEmptyError = validation.splitsEmptyError,
                        unsplitAmountError = validation.unsplitAmountError,
                    )
                }
            }
            is TransactionValidationResult.Valid -> {
                cancelMainRateDownload()
                cancelSplitRateDownload()
                payeeLastCategoryJob?.cancel()
                payeeLastCategoryJob = null
                _uiState.update { it.copy(isSaving = true) }
                viewModelScope.launch {
                    try {
                        transactionRepository.saveTransaction(validation.draft)
                        if (validation.draft.type == TransactionType.SCHEDULED) {
                            scheduledTransactionScheduler.enqueueImmediateSync(ScheduledExecutionMode.NORMAL)
                        }
                        if (saveAndNew && !current.isEditMode && !current.isUpdateBalanceMode) {
                            autoSelectedCategoryId = null
                            hasUserTouchedCategory = false
                            _uiState.update { state ->
                                state.copy(
                                    isSaving = false,
                                    savedAndNewCount = state.savedAndNewCount + 1,
                                    // Preserve mode, transactionType, datetime, and fromAccountId like Financisto
                                    status = TransactionStatus.UNRECONCILED,
                                    templateName = "",
                                    toAccountId = null,
                                    payeeId = null,
                                    categoryId = null,
                                    isSplitMode = false,
                                    originalCurrencyId = null,
                                    primaryAmountText = "",
                                    isExpense = true,
                                    secondaryAmountText = "",
                                    rateText = "",
                                    note = "",
                                    tagIds = emptySet(),
                                    attributeValues = emptyMap(),
                                    splits = emptyList(),
                                    splitEditor = null,
                                    scheduledRecurrence = null,
                                    notifyOnExecution = true,
                                    deleteAfterExpired = false,
                                    hasEditedRecurrence = false,
                                    templateNameError = false,
                                    fromAccountError = false,
                                    toAccountError = false,
                                    sameAccountError = false,
                                    primaryAmountError = false,
                                    secondaryAmountError = false,
                                    splitsEmptyError = false,
                                    unsplitAmountError = false,
                                    isDownloadingRate = false,
                                    rateDownloadError = null,
                                    conversionTransferHint = null,
                                )
                            }
                        } else {
                            _uiState.update { it.copy(isSaving = false, isSaved = true) }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isSaving = false) }
                    }
                }
            }
        }
    }

    fun deleteTemplate() {
        val current = _uiState.value
        if (
            !current.canDeleteInEditor ||
            current.isLoading ||
            current.isSaving ||
            current.isDeleting ||
            current.isSaved ||
            current.isDeleted
        ) {
            return
        }
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            try {
                transactionRepository.deleteTransaction(current.editingTransactionId)
                if (current.isScheduled) {
                    scheduledTransactionScheduler.enqueueImmediateSync(ScheduledExecutionMode.NORMAL)
                }
                _uiState.update { it.copy(isDeleting = false, isDeleted = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isDeleting = false) }
            }
        }
    }

    private fun maybeFetchExchangeRateForMain() {
        val state = _uiState.value
        if (!state.isMultiCurrency) return
        val fromCurrency = state.primaryCurrency ?: return
        val toCurrency = state.secondaryCurrency ?: return
        if (fromCurrency.id == toCurrency.id) return

        viewModelScope.launch {
            val rateSource = appPreferencesStore.loadExchangeRateSource()
            val latestRate = transactionRepository.findLatestExchangeRate(
                fromCurrencyId = fromCurrency.id,
                toCurrencyId = toCurrency.id,
                source = rateSource,
            ) ?: return@launch

            _uiState.update { current ->
                if (!current.isMultiCurrency) return@update current
                if (current.primaryCurrency?.id != fromCurrency.id || current.secondaryCurrency?.id != toCurrency.id) {
                    return@update current
                }
                if (current.rateText.isNotBlank()) return@update current

                val formattedRate = ExchangeRateMath.formatRateForInput(latestRate)
                val parsedPrimary = MoneyFormatter.parseMoney(
                    current.primaryAmountText,
                    fromCurrency,
                )?.takeIf { it.isPositive }
                val parsedSecondary = MoneyFormatter.parseMoney(
                    current.secondaryAmountText,
                    toCurrency,
                )?.takeIf { it.isPositive }
                val nextPrimary = if (parsedPrimary == null && parsedSecondary != null && current.primaryAmountText.isBlank()) {
                    val inverseRate = (1.0 / latestRate).takeIf { it.isFinite() && it > 0.0 }
                    if (inverseRate != null) {
                        val computed = ExchangeRateMath.calculateTarget(
                            from = parsedSecondary,
                            toCurrency = fromCurrency,
                            rate = inverseRate,
                            targetSign = 1,
                        )
                        MoneyFormatter.formatEditableAmount(computed)
                    } else {
                        current.primaryAmountText
                    }
                } else {
                    current.primaryAmountText
                }
                val nextSecondary = if (parsedPrimary != null && current.secondaryAmountText.isBlank()) {
                    val computed = ExchangeRateMath.calculateTarget(
                        from = parsedPrimary,
                        toCurrency = toCurrency,
                        rate = latestRate,
                        targetSign = 1,
                    )
                    MoneyFormatter.formatEditableAmount(computed)
                } else {
                    current.secondaryAmountText
                }
                current.copy(
                    rateText = formattedRate,
                    primaryAmountText = nextPrimary,
                    secondaryAmountText = nextSecondary,
                )
            }
        }
    }

    private fun maybeFetchExchangeRateForSplit() {
        val state = _uiState.value
        val editor = state.splitEditor ?: return
        if (!editor.isTransfer) return
        val fromCurrency = state.fromAccountCurrency ?: return
        val toCurrency = editor.toAccountId?.let { id ->
            state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
                state.currencies.firstOrNull { it.id == cid }
            }
        } ?: return
        if (fromCurrency.id == toCurrency.id) return

        viewModelScope.launch {
            val rateSource = appPreferencesStore.loadExchangeRateSource()
            val latestRate = transactionRepository.findLatestExchangeRate(
                fromCurrencyId = fromCurrency.id,
                toCurrencyId = toCurrency.id,
                source = rateSource,
            ) ?: return@launch

            _uiState.update { current ->
                val currentEditor = current.splitEditor ?: return@update current
                if (!currentEditor.isTransfer || currentEditor.rateText.isNotBlank()) return@update current
                val currentToCurrencyId = currentEditor.toAccountId?.let { id ->
                    current.accounts.firstOrNull { it.id == id }?.currencyId
                }
                if (current.fromAccountCurrency?.id != fromCurrency.id || currentToCurrencyId != toCurrency.id) {
                    return@update current
                }
                val formattedRate = ExchangeRateMath.formatRateForInput(latestRate)
                val parsedFrom = MoneyFormatter.parseMoney(
                    currentEditor.fromAmountText,
                    fromCurrency,
                )?.takeIf { it.isPositive }
                val nextTo = if (parsedFrom != null && currentEditor.toAmountText.isBlank()) {
                    val computed = ExchangeRateMath.calculateTarget(
                        from = parsedFrom,
                        toCurrency = toCurrency,
                        rate = latestRate,
                        targetSign = 1,
                    )
                    MoneyFormatter.formatEditableAmount(computed)
                } else {
                    currentEditor.toAmountText
                }
                current.copy(
                    splitEditor = currentEditor.copy(
                        rateText = formattedRate,
                        toAmountText = nextTo,
                    ),
                )
            }
        }
    }

    private fun applyAdjustedSplitAmounts(
        state: TransactionEditUiState,
        adjustedAmounts: List<Amount>,
    ): List<SplitItemDraft> {
        val fromCurrency = state.fromAccountCurrency
        val fromCurrencyId = fromCurrency?.id
        return state.splits.mapIndexed { index, split ->
            val newFrom = adjustedAmounts[index]
            if (!split.isTransfer) {
                split.copy(fromAmount = newFrom)
            } else {
                val toCurrencyId = split.toAccountId?.let { id ->
                    state.accounts.firstOrNull { it.id == id }?.currencyId
                }
                val toCurrency = toCurrencyId?.let { state.currenciesById[it] }
                val newTo = if (fromCurrencyId != null && toCurrencyId == fromCurrencyId) {
                    newFrom.abs()
                } else {
                    val rate = ExchangeRateMath.calculateRate(
                        fromAmount = split.fromAmount,
                        toAmount = split.toAmount,
                        fromCurrency = fromCurrency,
                        toCurrency = toCurrency,
                    )
                    if (rate != null) {
                        ExchangeRateMath.calculateTargetAmount(
                            fromAmount = newFrom,
                            rate = rate,
                            targetSign = 1,
                            fromCurrency = fromCurrency,
                            toCurrency = toCurrency,
                        )
                    } else {
                        newFrom.abs()
                    }
                }
                val newIsIncoming = when {
                    newFrom.isPositive -> true
                    newFrom.isNegative -> false
                    else -> split.isIncomingTransfer
                }
                split.copy(
                    isIncomingTransfer = newIsIncoming,
                    fromAmount = newFrom,
                    toAmount = newTo,
                )
            }
        }
    }

    private data class InitialLoadBundle(
        val accounts: List<Account>,
        val currencies: List<Currency>,
        val categories: List<Category>,
        val payees: List<Payee>,
        val tags: List<Tag>,
        val attributes: List<Attribute>,
        val categoryAttributes: List<CategoryAttribute>,
        val loadedTransaction: dev.jmakovicka.fintozzi.data.repository.LoadedTransactionForEdit?,
    )
}

private fun Transaction.toPreservedScheduledFields(): PreservedScheduledFields =
    PreservedScheduledFields(
        recurrence = recurrence,
        notificationOptions = notificationOptions,
        lastRecurrence = lastRecurrence,
        deleteAfterExpired = deleteAfterExpired,
    )

private fun filterVisibleAccounts(
    all: List<Account>,
    selectedIds: Set<AccountId>,
): List<Account> = EntityFilterUtils.filterVisibleAccounts(all, selectedIds)

private fun filterVisiblePayees(
    all: List<Payee>,
    selectedId: PayeeId?,
): List<Payee> = all.filter { it.isActive || it.id == selectedId }

private fun sortPayees(payees: List<Payee>): List<Payee> = payees.sortedWith(
    compareBy<Payee> { it.title.orEmpty().lowercase(Locale.getDefault()) }
        .thenBy { it.id.value },
)

private fun filterVisibleTags(
    all: List<Tag>,
    selectedIds: Set<TagId>,
): List<Tag> = EntityFilterUtils.filterVisibleTags(all, selectedIds)

private fun initializeAttributeValues(
    categoryId: CategoryId?,
    existingValues: Map<AttributeId, String?>,
    categories: List<Category>,
    categoryAttributes: List<CategoryAttribute>,
    attributes: List<Attribute>,
): Map<AttributeId, String?> {
    val applicable = CategoryAttributeResolver.attributesForCategory(
        categoryId = categoryId,
        categories = categories,
        categoryAttributes = categoryAttributes,
        attributes = attributes,
    )
    if (applicable.isEmpty()) return existingValues
    val updated = existingValues.toMutableMap()
    for (attribute in applicable) {
        if (attribute.id !in updated) {
            updated[attribute.id] = when (attribute.type) {
                AttributeType.CHECKBOX -> {
                    val defaultChecked = attribute.defaultValue.equals("true", ignoreCase = true)
                    defaultChecked.toString()
                }
                else -> attribute.defaultValue.orEmpty()
            }
        }
    }
    return updated
}

private fun extractAmountWithSign(rawText: String, currentExpense: Boolean): Pair<String, Boolean> {
    var isExpense = currentExpense
    val cleaned = buildString(rawText.length) {
        for (ch in rawText) {
            when (ch) {
                '-', '\u2212' -> isExpense = true
                '+' -> isExpense = false
                else -> append(ch)
            }
        }
    }
    return cleaned to isExpense
}

private fun stripSignCharacters(rawText: String): String = buildString(rawText.length) {
    for (ch in rawText) {
        if (ch != '-' && ch != '\u2212' && ch != '+') {
            append(ch)
        }
    }
}

internal fun applyModeSelection(
    state: TransactionEditUiState,
    targetMode: TransactionEditorMode,
    contextAccountId: AccountId? = null,
): TransactionEditUiState {
    if (state.isUpdateBalanceMode || state.mode == targetMode) return state

    fun computeRateText(
        fromAmountText: String,
        toAmountText: String,
        fromCurrency: Currency?,
        toCurrency: Currency?,
        fallbackInverseOfRateText: String? = null,
    ): String {
        val parsedFrom = MoneyFormatter.parseAmountToMinorUnits(fromAmountText, fromCurrency)
            ?.takeIf { it.isPositive }
        val parsedTo = MoneyFormatter.parseAmountToMinorUnits(toAmountText, toCurrency)
            ?.takeIf { it.isPositive }
        if (parsedFrom != null && parsedTo != null) {
            return ExchangeRateMath.calculateRate(
                fromAmount = parsedFrom,
                toAmount = parsedTo,
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
            )?.let(ExchangeRateMath::formatRateForInput)
                .orEmpty()
        }
        val inverse = fallbackInverseOfRateText
            ?.let(ExchangeRateMath::parseRate)
            ?.let { rate -> (1.0 / rate).takeIf { it.isFinite() && it > 0.0 } }
        return inverse?.let(ExchangeRateMath::formatRateForInput).orEmpty()
    }

    return when (targetMode) {
        TransactionEditorMode.TRANSFER -> {
            val accountId = state.fromAccountId
            val accountCurrency = state.fromAccountCurrency
            val wasMultiCurrency = state.isMultiCurrency
            val accountAmountText = if (wasMultiCurrency) {
                state.secondaryAmountText.ifBlank { state.primaryAmountText }
            } else {
                state.primaryAmountText
            }
            val foreignAmountText = if (wasMultiCurrency && state.secondaryAmountText.isNotBlank()) {
                state.primaryAmountText
            } else {
                ""
            }
            val foreignCurrencyId = if (foreignAmountText.isNotBlank()) {
                state.originalCurrencyId
            } else {
                null
            }
            val hasEnteredAmount =
                !(MoneyFormatter.parseAmountToMinorUnits(state.primaryAmountText, state.primaryCurrency) ?: Amount.ZERO).isZero ||
                    !(MoneyFormatter.parseAmountToMinorUnits(state.secondaryAmountText, state.secondaryCurrency) ?: Amount.ZERO).isZero
            val isIncoming = !state.isExpense && accountId != null && (hasEnteredAmount || state.isEditMode)
            val restoredCounterpart = state.conversionTransferHint?.counterpartAccountId
                ?.takeIf { id -> id != accountId && state.accounts.any { it.id == id } }

            val nextFromAccountId: AccountId?
            val nextToAccountId: AccountId?
            val nextPrimaryText: String
            val nextSecondaryText: String
            val nextRateText: String
            val nextHint: TransferConversionHint?

            if (isIncoming) {
                nextFromAccountId = restoredCounterpart
                nextToAccountId = accountId
                if (nextFromAccountId == null) {
                    nextPrimaryText = accountAmountText
                    nextSecondaryText = ""
                    nextRateText = ""
                    nextHint = if (foreignCurrencyId != null && foreignAmountText.isNotBlank()) {
                        TransferConversionHint(
                            foreignCurrencyId = foreignCurrencyId,
                            foreignAmountText = foreignAmountText,
                        )
                    } else {
                        null
                    }
                } else {
                    val fromCurrency = state.accounts.firstOrNull { it.id == nextFromAccountId }
                        ?.currencyId
                        ?.let { state.currenciesById[it] }
                    when {
                        fromCurrency?.id == accountCurrency?.id -> {
                            nextPrimaryText = accountAmountText
                            nextSecondaryText = ""
                            nextRateText = ""
                        }
                        fromCurrency != null && fromCurrency.id == foreignCurrencyId && foreignAmountText.isNotBlank() -> {
                            nextPrimaryText = foreignAmountText
                            nextSecondaryText = accountAmountText
                            nextRateText = computeRateText(
                                fromAmountText = foreignAmountText,
                                toAmountText = accountAmountText,
                                fromCurrency = fromCurrency,
                                toCurrency = accountCurrency,
                            ).ifBlank { state.rateText }
                        }
                        else -> {
                            nextPrimaryText = ""
                            nextSecondaryText = accountAmountText
                            nextRateText = ""
                        }
                    }
                    nextHint = null
                }
            } else {
                nextFromAccountId = accountId
                nextToAccountId = restoredCounterpart
                if (nextToAccountId == null) {
                    nextPrimaryText = accountAmountText
                    nextSecondaryText = ""
                    nextRateText = ""
                    nextHint = if (foreignCurrencyId != null && foreignAmountText.isNotBlank()) {
                        TransferConversionHint(
                            foreignCurrencyId = foreignCurrencyId,
                            foreignAmountText = foreignAmountText,
                        )
                    } else {
                        null
                    }
                } else {
                    val toCurrency = state.accounts.firstOrNull { it.id == nextToAccountId }
                        ?.currencyId
                        ?.let { state.currenciesById[it] }
                    when {
                        toCurrency?.id == accountCurrency?.id -> {
                            nextPrimaryText = accountAmountText
                            nextSecondaryText = ""
                            nextRateText = ""
                        }
                        toCurrency != null && toCurrency.id == foreignCurrencyId && foreignAmountText.isNotBlank() -> {
                            nextPrimaryText = accountAmountText
                            nextSecondaryText = foreignAmountText
                            nextRateText = computeRateText(
                                fromAmountText = accountAmountText,
                                toAmountText = foreignAmountText,
                                fromCurrency = accountCurrency,
                                toCurrency = toCurrency,
                                fallbackInverseOfRateText = state.rateText,
                            )
                        }
                        else -> {
                            nextPrimaryText = accountAmountText
                            nextSecondaryText = ""
                            nextRateText = ""
                        }
                    }
                    nextHint = null
                }
            }

            state.copy(
                mode = TransactionEditorMode.TRANSFER,
                isSplitMode = false,
                splits = emptyList(),
                fromAccountId = nextFromAccountId,
                toAccountId = nextToAccountId,
                originalCurrencyId = null,
                primaryAmountText = nextPrimaryText,
                secondaryAmountText = nextSecondaryText,
                rateText = nextRateText,
                isExpense = true,
                fromAccountError = false,
                toAccountError = false,
                sameAccountError = false,
                secondaryAmountError = false,
                splitsEmptyError = false,
                unsplitAmountError = false,
                conversionTransferHint = nextHint,
            )
        }
        TransactionEditorMode.TRANSACTION -> {
            // Case 1: Income transaction was toggled to Transfer (fromAccountId == null, toAccountId != null)
            // and toggled back before selecting a source account.
            if (state.fromAccountId == null && state.toAccountId != null) {
                val toCurrency = state.toAccountCurrency
                val hint = state.conversionTransferHint
                val restoreForeign = hint?.foreignCurrencyId != null &&
                    hint.foreignCurrencyId != toCurrency?.id &&
                    hint.foreignAmountText.isNotBlank()
                if (restoreForeign) {
                    val origCurrency = state.currenciesById[hint.foreignCurrencyId]
                    val nextRate = computeRateText(
                        fromAmountText = hint.foreignAmountText,
                        toAmountText = state.primaryAmountText,
                        fromCurrency = origCurrency,
                        toCurrency = toCurrency,
                    )
                    state.copy(
                        mode = TransactionEditorMode.TRANSACTION,
                        fromAccountId = state.toAccountId,
                        toAccountId = null,
                        originalCurrencyId = hint.foreignCurrencyId,
                        primaryAmountText = hint.foreignAmountText,
                        secondaryAmountText = state.primaryAmountText,
                        rateText = nextRate,
                        isExpense = false,
                        fromAccountError = false,
                        toAccountError = false,
                        sameAccountError = false,
                        secondaryAmountError = false,
                        conversionTransferHint = null,
                    )
                } else {
                    state.copy(
                        mode = TransactionEditorMode.TRANSACTION,
                        fromAccountId = state.toAccountId,
                        toAccountId = null,
                        originalCurrencyId = null,
                        primaryAmountText = state.primaryAmountText,
                        secondaryAmountText = "",
                        rateText = "",
                        isExpense = false,
                        fromAccountError = false,
                        toAccountError = false,
                        sameAccountError = false,
                        secondaryAmountError = false,
                        conversionTransferHint = null,
                    )
                }
            } else if (
                contextAccountId != null &&
                state.toAccountId == contextAccountId &&
                state.fromAccountId != contextAccountId
            ) {
                // Case 2: Opened from the destination account's blotter — keep the transaction on
                // that account as income and retain the source currency as foreign original currency.
                val fromCurrency = state.fromAccountCurrency
                val toCurrency = state.toAccountCurrency
                val keepMultiCurrency = state.isMultiCurrency &&
                    fromCurrency != null &&
                    state.primaryAmountText.isNotBlank() &&
                    state.secondaryAmountText.isNotBlank()
                val nextOriginalCurrencyId = if (keepMultiCurrency) fromCurrency.id else null
                val nextPrimaryText = if (keepMultiCurrency) {
                    state.primaryAmountText
                } else if (state.isMultiCurrency) {
                    state.secondaryAmountText.ifBlank { state.primaryAmountText }
                } else {
                    state.primaryAmountText
                }
                val nextSecondaryText = if (keepMultiCurrency) state.secondaryAmountText else ""
                val nextRateText = if (keepMultiCurrency) {
                    state.rateText.ifBlank {
                        computeRateText(
                            fromAmountText = state.primaryAmountText,
                            toAmountText = state.secondaryAmountText,
                            fromCurrency = fromCurrency,
                            toCurrency = toCurrency,
                        )
                    }
                } else {
                    ""
                }
                state.copy(
                    mode = TransactionEditorMode.TRANSACTION,
                    fromAccountId = state.toAccountId,
                    toAccountId = null,
                    originalCurrencyId = nextOriginalCurrencyId,
                    primaryAmountText = nextPrimaryText,
                    secondaryAmountText = nextSecondaryText,
                    rateText = nextRateText,
                    isExpense = false,
                    fromAccountError = false,
                    toAccountError = false,
                    sameAccountError = false,
                    secondaryAmountError = false,
                    conversionTransferHint = state.fromAccountId?.let {
                        TransferConversionHint(counterpartAccountId = it)
                    },
                )
            } else {
                // Case 3: Default — keep the transaction on fromAccount as expense and retain
                // the destination currency as foreign original currency when multi-currency.
                val fromCurrency = state.fromAccountCurrency
                val toCurrency = state.toAccountCurrency
                val keepMultiCurrency = state.isMultiCurrency &&
                    toCurrency != null &&
                    state.primaryAmountText.isNotBlank() &&
                    state.secondaryAmountText.isNotBlank()
                val nextOriginalCurrencyId = if (keepMultiCurrency) toCurrency.id else null
                val nextPrimaryText = if (keepMultiCurrency) {
                    state.secondaryAmountText
                } else {
                    state.primaryAmountText
                }
                val nextSecondaryText = if (keepMultiCurrency) state.primaryAmountText else ""
                val nextRateText = if (keepMultiCurrency) {
                    computeRateText(
                        fromAmountText = state.secondaryAmountText,
                        toAmountText = state.primaryAmountText,
                        fromCurrency = toCurrency,
                        toCurrency = fromCurrency,
                        fallbackInverseOfRateText = state.rateText,
                    )
                } else {
                    ""
                }
                state.copy(
                    mode = TransactionEditorMode.TRANSACTION,
                    toAccountId = null,
                    originalCurrencyId = nextOriginalCurrencyId,
                    primaryAmountText = nextPrimaryText,
                    secondaryAmountText = nextSecondaryText,
                    rateText = nextRateText,
                    isExpense = true,
                    toAccountError = false,
                    sameAccountError = false,
                    secondaryAmountError = false,
                    conversionTransferHint = state.toAccountId?.let {
                        TransferConversionHint(counterpartAccountId = it)
                    },
                )
            }
        }
    }
}

internal fun applyFromAccountSelection(
    state: TransactionEditUiState,
    accountId: AccountId,
): TransactionEditUiState {
    val prevFromAccountId = state.fromAccountId
    val prevAccountCurrencyId = state.fromAccountCurrency?.id
    val newAccount = state.accounts.firstOrNull { it.id == accountId } ?: return state
    val newAccountCurrencyId = newAccount.currencyId
    val newAccountCurrency = state.currencies.firstOrNull { it.id == newAccountCurrencyId }

    if (state.isUpdateBalanceMode) {
        val nextBalance = newAccount.totalAmount
        return state.copy(
            fromAccountId = accountId,
            currentBalance = nextBalance,
            originalCurrencyId = null,
            primaryAmountText = if (!nextBalance.isZero) {
                MoneyFormatter.formatEditableAmount(nextBalance.abs(), newAccountCurrency)
            } else {
                ""
            },
            isExpense = nextBalance.isNegative,
            secondaryAmountText = "",
            rateText = "",
            fromAccountError = false,
            sameAccountError = false,
            primaryAmountError = false,
            secondaryAmountError = false,
        )
    }

    var nextOriginalCurrencyId = state.originalCurrencyId
    var nextPrimaryText = state.primaryAmountText
    var nextSecondaryText = state.secondaryAmountText
    var nextRateText = state.rateText
    var nextHint = state.conversionTransferHint

    if (state.mode == TransactionEditorMode.TRANSACTION) {
        if (nextOriginalCurrencyId != null && nextOriginalCurrencyId == newAccountCurrencyId) {
            // Switching to an account whose currency matches the original currency collapses to
            // single-currency mode; primaryAmountText is already denominated in that currency.
            nextOriginalCurrencyId = null
            nextSecondaryText = ""
            nextRateText = ""
        } else if (nextOriginalCurrencyId != null && prevAccountCurrencyId != newAccountCurrencyId) {
            // Secondary amount and rate were denominated in the previous account's currency.
            nextSecondaryText = ""
            nextRateText = ""
        }
    } else {
        val toCurrency = state.toAccountCurrency
        val toCurrencyId = toCurrency?.id
        if (prevFromAccountId == null && state.toAccountId != null) {
            // Choosing the source account for an incoming transfer converted from an income
            // transaction: primaryAmountText currently holds the destination account's amount.
            if (toCurrencyId == newAccountCurrencyId) {
                nextSecondaryText = ""
                nextRateText = ""
            } else {
                val destAmountText = state.primaryAmountText
                nextSecondaryText = destAmountText
                val hint = state.conversionTransferHint
                if (hint?.foreignCurrencyId == newAccountCurrencyId && hint.foreignAmountText.isNotBlank()) {
                    nextPrimaryText = hint.foreignAmountText
                    nextRateText = if (newAccountCurrency != null && toCurrency != null) {
                        val parsedFrom = MoneyFormatter.parseMoney(hint.foreignAmountText, newAccountCurrency)
                            ?.takeIf { it.isPositive }
                        val parsedTo = MoneyFormatter.parseMoney(destAmountText, toCurrency)
                            ?.takeIf { it.isPositive }
                        if (parsedFrom != null && parsedTo != null) {
                            ExchangeRateMath.calculateRate(
                                from = parsedFrom,
                                to = parsedTo,
                            )?.let(ExchangeRateMath::formatRateForInput)
                                .orEmpty()
                        } else {
                            ""
                        }
                    } else {
                        ""
                    }
                } else {
                    nextPrimaryText = ""
                    nextRateText = ""
                }
            }
            nextHint = null
        } else if (toCurrencyId == newAccountCurrencyId) {
            nextSecondaryText = ""
            nextRateText = ""
            nextHint = null
        } else if (prevAccountCurrencyId != newAccountCurrencyId) {
            if (state.primaryAmountText.isNotBlank()) {
                nextSecondaryText = ""
            }
            nextRateText = ""
            nextHint = null
        }
    }

    return state.copy(
        fromAccountId = accountId,
        originalCurrencyId = nextOriginalCurrencyId,
        primaryAmountText = nextPrimaryText,
        secondaryAmountText = nextSecondaryText,
        rateText = nextRateText,
        fromAccountError = false,
        sameAccountError = false,
        secondaryAmountError = false,
        conversionTransferHint = nextHint,
    )
}

internal fun applyToAccountSelection(
    state: TransactionEditUiState,
    accountId: AccountId,
): TransactionEditUiState {
    val prevToCurrencyId = state.toAccountCurrency?.id
    val newToAccount = state.accounts.firstOrNull { it.id == accountId } ?: return state
    val newToCurrency = state.currencies.firstOrNull { it.id == newToAccount.currencyId }
    val fromCurrency = state.fromAccountCurrency
    val fromCurrencyId = fromCurrency?.id
    val sameCurrency = fromCurrencyId == newToAccount.currencyId
    val hint = state.conversionTransferHint

    val nextSecondaryText: String
    val nextRateText: String
    when {
        sameCurrency -> {
            nextSecondaryText = ""
            nextRateText = ""
        }
        hint?.foreignCurrencyId == newToAccount.currencyId && hint.foreignAmountText.isNotBlank() -> {
            nextSecondaryText = hint.foreignAmountText
            nextRateText = if (fromCurrency != null && newToCurrency != null) {
                val parsedFrom = MoneyFormatter.parseMoney(state.primaryAmountText, fromCurrency)
                    ?.takeIf { it.isPositive }
                val parsedTo = MoneyFormatter.parseMoney(hint.foreignAmountText, newToCurrency)
                    ?.takeIf { it.isPositive }
                if (parsedFrom != null && parsedTo != null) {
                    ExchangeRateMath.calculateRate(
                        from = parsedFrom,
                        to = parsedTo,
                    )?.let(ExchangeRateMath::formatRateForInput)
                        .orEmpty()
                } else {
                    ""
                }
            } else {
                ""
            }
        }
        else -> {
            val currencyChanged = prevToCurrencyId != newToAccount.currencyId
            nextSecondaryText = if (currencyChanged) "" else state.secondaryAmountText
            nextRateText = if (currencyChanged) "" else state.rateText
        }
    }

    return state.copy(
        toAccountId = accountId,
        secondaryAmountText = nextSecondaryText,
        rateText = nextRateText,
        toAccountError = false,
        sameAccountError = false,
        secondaryAmountError = false,
        conversionTransferHint = null,
    )
}

internal fun applyCategorySelection(
    state: TransactionEditUiState,
    categoryId: CategoryId?,
): TransactionEditUiState {
    val selectedCategory = categoryId?.let { id -> state.categories.firstOrNull { it.id == id } }
    val hasEnteredAmount =
        !(MoneyFormatter.parseAmountToMinorUnits(state.primaryAmountText, state.primaryCurrency) ?: Amount.ZERO).isZero ||
            !(MoneyFormatter.parseAmountToMinorUnits(state.secondaryAmountText, state.secondaryCurrency) ?: Amount.ZERO).isZero
    val nextIsExpense = if (
        !state.isUpdateBalanceMode &&
        state.mode == TransactionEditorMode.TRANSACTION &&
        selectedCategory != null &&
        !hasEnteredAmount
    ) {
        selectedCategory.type == CategoryType.EXPENSE
    } else {
        state.isExpense
    }
    val updatedAttrs = initializeAttributeValues(
        categoryId = categoryId,
        existingValues = state.attributeValues,
        categories = state.categories,
        categoryAttributes = state.categoryAttributes,
        attributes = state.attributes,
    )
    return state.copy(
        categoryId = categoryId,
        isSplitMode = false,
        isExpense = nextIsExpense,
        attributeValues = updatedAttrs,
        splitsEmptyError = false,
        unsplitAmountError = false,
    )
}

internal fun applySplitCategorySelection(
    state: TransactionEditUiState,
    categoryId: CategoryId?,
): TransactionEditUiState {
    val editor = state.splitEditor ?: return state
    val selectedCategory = categoryId?.let { id -> state.categories.firstOrNull { it.id == id } }
    val hasEnteredAmount =
        !(MoneyFormatter.parseAmountToMinorUnits(editor.fromAmountText, state.primaryCurrency) ?: Amount.ZERO).isZero
    val nextIsExpense = if (!editor.isTransfer && selectedCategory != null && !hasEnteredAmount) {
        selectedCategory.type == CategoryType.EXPENSE
    } else {
        editor.isExpense
    }
    val nextAttrs = initializeAttributeValues(
        categoryId = categoryId,
        existingValues = editor.attributeValues,
        categories = state.categories,
        categoryAttributes = state.categoryAttributes,
        attributes = state.attributes,
    )
    return state.copy(
        splitEditor = editor.copy(
            categoryId = categoryId,
            isExpense = nextIsExpense,
            attributeValues = nextAttrs,
        ),
    )
}

internal fun resolveRateDownloadDate(
    transactionType: TransactionType,
    datetime: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    now: Instant = Clock.System.now(),
): LocalDate {
    if (transactionType == TransactionType.TEMPLATE || datetime.toEpochMilliseconds() <= 0L) {
        return now.toLocalDateTime(timeZone).date
    }
    return datetime.toLocalDateTime(timeZone).date
}

internal fun applyDownloadedRateToMain(
    state: TransactionEditUiState,
    expectedFromCurrencyId: CurrencyId,
    expectedToCurrencyId: CurrencyId,
    rate: Double,
): TransactionEditUiState {
    val pair = state.multiCurrencyPair
    if (
        !rate.isFinite() ||
        rate <= 0.0 ||
        pair == null ||
        pair.first.id != expectedFromCurrencyId ||
        pair.second.id != expectedToCurrencyId
    ) {
        return state.copy(isDownloadingRate = false)
    }

    val (fromCurrency, toCurrency) = pair
    val formattedRate = ExchangeRateMath.formatRateForInput(rate)
    val parsedPrimary = MoneyFormatter.parseMoney(
        state.primaryAmountText,
        fromCurrency,
    )?.takeIf { it.isPositive }
    val parsedSecondary = MoneyFormatter.parseMoney(
        state.secondaryAmountText,
        toCurrency,
    )?.takeIf { it.isPositive }

    var nextPrimary = state.primaryAmountText
    var nextSecondary = state.secondaryAmountText
    var updatedPrimary = false
    var updatedSecondary = false

    if (parsedPrimary != null) {
        val computedSecondary = ExchangeRateMath.calculateTarget(
            from = parsedPrimary,
            toCurrency = toCurrency,
            rate = rate,
            targetSign = 1,
        )
        nextSecondary = MoneyFormatter.formatEditableAmount(computedSecondary)
        updatedSecondary = true
    } else if (parsedSecondary != null) {
        val inverseRate = (1.0 / rate).takeIf { it.isFinite() && it > 0.0 }
        if (inverseRate != null) {
            val computedPrimary = ExchangeRateMath.calculateTarget(
                from = parsedSecondary,
                toCurrency = fromCurrency,
                rate = inverseRate,
                targetSign = 1,
            )
            nextPrimary = MoneyFormatter.formatEditableAmount(computedPrimary)
            updatedPrimary = true
        }
    }

    return state.copy(
        rateText = formattedRate,
        primaryAmountText = nextPrimary,
        secondaryAmountText = nextSecondary,
        primaryAmountError = if (updatedPrimary) false else state.primaryAmountError,
        secondaryAmountError = if (updatedSecondary) false else state.secondaryAmountError,
        isDownloadingRate = false,
        rateDownloadError = null,
        conversionTransferHint = if (state.mode == TransactionEditorMode.TRANSFER) {
            null
        } else {
            state.conversionTransferHint
        },
    )
}

internal fun applyDownloadedRateToSplit(
    state: TransactionEditUiState,
    expectedEditorLocalId: Long,
    expectedFromCurrencyId: CurrencyId,
    expectedToCurrencyId: CurrencyId,
    rate: Double,
): TransactionEditUiState {
    val editor = state.splitEditor ?: return state
    if (editor.localId != expectedEditorLocalId) return state

    val fromCurrency = state.fromAccountCurrency
    val toCurrency = editor.toAccountId?.let { id ->
        state.accounts.firstOrNull { it.id == id }?.currencyId?.let { cid ->
            state.currencies.firstOrNull { it.id == cid }
        }
    }
    if (
        !rate.isFinite() ||
        rate <= 0.0 ||
        !editor.isTransfer ||
        fromCurrency?.id != expectedFromCurrencyId ||
        toCurrency?.id != expectedToCurrencyId
    ) {
        return state.copy(splitEditor = editor.copy(isDownloadingRate = false))
    }

    val formattedRate = ExchangeRateMath.formatRateForInput(rate)
    val parsedFrom = MoneyFormatter.parseMoney(
        editor.fromAmountText,
        fromCurrency,
    )?.takeIf { it.isPositive }
    val parsedTo = MoneyFormatter.parseMoney(
        editor.toAmountText,
        toCurrency,
    )?.takeIf { it.isPositive }

    var nextFrom = editor.fromAmountText
    var nextTo = editor.toAmountText
    var updatedFrom = false
    var updatedTo = false

    if (parsedFrom != null) {
        val computedTo = ExchangeRateMath.calculateTarget(
            from = parsedFrom,
            toCurrency = toCurrency,
            rate = rate,
            targetSign = 1,
        )
        nextTo = MoneyFormatter.formatEditableAmount(computedTo)
        updatedTo = true
    } else if (parsedTo != null) {
        val inverseRate = (1.0 / rate).takeIf { it.isFinite() && it > 0.0 }
        if (inverseRate != null) {
            val computedFrom = ExchangeRateMath.calculateTarget(
                from = parsedTo,
                toCurrency = fromCurrency,
                rate = inverseRate,
                targetSign = 1,
            )
            nextFrom = MoneyFormatter.formatEditableAmount(computedFrom)
            updatedFrom = true
        }
    }

    return state.copy(
        splitEditor = editor.copy(
            rateText = formattedRate,
            fromAmountText = nextFrom,
            toAmountText = nextTo,
            fromAmountError = if (updatedFrom) false else editor.fromAmountError,
            toAmountError = if (updatedTo) false else editor.toAmountError,
            isDownloadingRate = false,
            rateDownloadError = null,
        ),
    )
}

internal data class PayeeCategoryAutofillResult(
    val state: TransactionEditUiState,
    val autoSelectedCategoryId: CategoryId?,
)

internal fun applyPayeeLastCategoryAutofill(
    state: TransactionEditUiState,
    expectedPayeeId: PayeeId,
    lastCategoryId: CategoryId?,
    autoSelectedCategoryId: CategoryId?,
    hasUserTouchedCategory: Boolean,
): PayeeCategoryAutofillResult {
    if (
        lastCategoryId == null ||
        state.isUpdateBalanceMode ||
        state.mode != TransactionEditorMode.TRANSACTION ||
        state.isSplitMode ||
        state.payeeId != expectedPayeeId ||
        hasUserTouchedCategory
    ) {
        return PayeeCategoryAutofillResult(state, autoSelectedCategoryId)
    }
    val canOverwriteCategory = state.categoryId == null ||
        (autoSelectedCategoryId != null && state.categoryId == autoSelectedCategoryId)
    if (!canOverwriteCategory) {
        return PayeeCategoryAutofillResult(state, autoSelectedCategoryId)
    }
    if (state.categories.none { it.id == lastCategoryId }) {
        return PayeeCategoryAutofillResult(state, autoSelectedCategoryId)
    }
    val updated = applyCategorySelection(state, lastCategoryId)
    return PayeeCategoryAutofillResult(updated, lastCategoryId)
}
