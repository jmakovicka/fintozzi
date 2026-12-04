package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.notification.NotificationTemplateMatcher
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.formattedAliasesSummary
import dev.jmakovicka.fintozzi.db.entities.searchableAliasText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Immutable
internal data class AccountPickerOption(
    val id: AccountId,
    val title: String,
    val number: String?,
    val currencyCode: String?,
    val isActive: Boolean,
)

@Immutable
internal data class PayeePickerOption(
    val id: PayeeId,
    val title: String,
    val aliasesSummary: String?,
    val searchKeywords: String?,
    val isActive: Boolean,
)

@Immutable
internal data class TagPickerOption(
    val id: TagId,
    val title: String,
    val isActive: Boolean,
)

internal enum class PatternValidationError {
    EMPTY,
    MISSING_PRICE,
}

@Immutable
internal data class PatternTestResult(
    val matched: Boolean,
    val invalidPrice: Boolean = false,
    val formattedAmount: String? = null,
    val accountTitle: String? = null,
    val accountMissing: Boolean = false,
    val toAccountTitle: String? = null,
    val payeeTitle: String? = null,
    val isNewPayee: Boolean = false,
    val categoryTitle: String? = null,
    val tagTitle: String? = null,
    val currencyCode: String? = null,
    val note: String? = null,
)

@Immutable
internal data class NotificationTemplateEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isActive: Boolean = true,
    val description: String = "",
    val sender: String = "",
    val senderError: Boolean = false,
    val matchGroupSummary: Boolean = false,
    val pattern: String = "",
    val patternError: PatternValidationError? = null,
    val isIncome: Boolean = false,
    val selectedAccountId: AccountId? = null,
    val selectedToAccountId: AccountId? = null,
    val selectedCategoryId: CategoryId? = null,
    val selectedPayeeId: PayeeId? = null,
    val selectedTagId: TagId? = null,
    val note: String = "",
    val sampleBody: String = "",
    val testResult: PatternTestResult? = null,
    val accounts: List<AccountPickerOption> = emptyList(),
    val categoryNodes: List<CategoryTreeNode> = emptyList(),
    val payees: List<PayeePickerOption> = emptyList(),
    val tags: List<TagPickerOption> = emptyList(),
)

internal sealed interface NotificationTemplateEditEvent {
    data object Saved : NotificationTemplateEditEvent
    data object NotFound : NotificationTemplateEditEvent
}

@HiltViewModel(assistedFactory = NotificationTemplateEditViewModel.Factory::class)
internal class NotificationTemplateEditViewModel @AssistedInject constructor(
    @Assisted("templateId") private val templateId: Long?,
    @Assisted("initialSender") initialSender: String?,
    @Assisted("initialSampleBody") initialSampleBody: String?,
    @Assisted("initialMatchGroupSummary") initialMatchGroupSummary: Boolean,
    private val templateRepository: NotificationTemplateRepository,
    accountDao: AccountDao,
    categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    tagDao: TagDao,
    currencyDao: CurrencyDao,
    private val preferencesStore: AppPreferencesStore,
) : ViewModel() {

    private data class FormDraft(
        val isLoading: Boolean,
        val isSaving: Boolean = false,
        val sortOrder: Int = 0,
        val isActive: Boolean = true,
        val description: String = "",
        val sender: String = "",
        val senderError: Boolean = false,
        val matchGroupSummary: Boolean = false,
        val pattern: String = "",
        val patternError: PatternValidationError? = null,
        val isIncome: Boolean = false,
        val accountId: AccountId? = null,
        val toAccountId: AccountId? = null,
        val categoryId: CategoryId? = null,
        val payeeId: PayeeId? = null,
        val tagId: TagId? = null,
        val note: String = "",
        val sampleBody: String = "",
    )

    private data class ReferenceData(
        val accounts: List<Account>,
        val currencies: List<Currency>,
        val categoryNodes: List<CategoryTreeNode>,
        val payees: List<Payee>,
        val tags: List<Tag>,
    )

    private val isEditing = templateId != null && templateId > 0L

    private val draft = MutableStateFlow(
        FormDraft(
            isLoading = isEditing,
            sender = initialSender.orEmpty(),
            matchGroupSummary = initialMatchGroupSummary,
            sampleBody = initialSampleBody.orEmpty(),
        ),
    )

    private val _events = MutableSharedFlow<NotificationTemplateEditEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<NotificationTemplateEditEvent> = _events.asSharedFlow()

    private val referenceData = combine(
        accountDao.observeAll(),
        currencyDao.observeAllOrdered(),
        categoryDao.observeAll(),
        payeeDao.observeAll(),
        tagDao.observeAll(),
    ) { accounts, currencies, categories, payees, tags ->
        ReferenceData(
            accounts = accounts.sortedWith(
                compareByDescending<Account> { it.isActive }
                    .thenBy { it.sortOrder }
                    .thenBy { it.id.value },
            ),
            currencies = currencies,
            categoryNodes = BlotterFilterUtils.flattenCategoryTree(categories),
            payees = payees.sortedWith(
                compareByDescending<Payee> { it.isActive }
                    .thenBy { it.title?.lowercase().orEmpty() },
            ),
            tags = tags.sortedWith(
                compareByDescending<Tag> { it.isActive }
                    .thenBy { it.title?.lowercase().orEmpty() },
            ),
        )
    }

    val uiState: StateFlow<NotificationTemplateEditUiState> = combine(
        draft,
        referenceData,
        preferencesStore.notificationTemplateSettings,
    ) { form, refs, settings ->
        val currencyById = refs.currencies.associateBy { it.id }
        val accountOptions = refs.accounts.map { acc ->
            AccountPickerOption(
                id = acc.id,
                title = acc.title,
                number = acc.number?.takeIf(String::isNotBlank),
                currencyCode = currencyById[acc.currencyId]?.name,
                isActive = acc.isActive,
            )
        }
        val payeeOptions = refs.payees.mapNotNull { payee ->
            val title = payee.title?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            PayeePickerOption(
                id = payee.id,
                title = title,
                aliasesSummary = payee.formattedAliasesSummary(),
                searchKeywords = payee.searchableAliasText(),
                isActive = payee.isActive,
            )
        }
        val tagOptions = refs.tags.mapNotNull { tag ->
            val title = tag.title?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            TagPickerOption(
                id = tag.id,
                title = title,
                isActive = tag.isActive,
            )
        }

        val testResult = evaluateSample(
            form = form,
            refs = refs,
            saveBodyToNote = settings.saveBodyToNote,
        )

        NotificationTemplateEditUiState(
            isLoading = form.isLoading,
            isEditing = isEditing,
            isSaving = form.isSaving,
            isActive = form.isActive,
            description = form.description,
            sender = form.sender,
            senderError = form.senderError,
            matchGroupSummary = form.matchGroupSummary,
            pattern = form.pattern,
            patternError = form.patternError,
            isIncome = form.isIncome,
            selectedAccountId = form.accountId,
            selectedToAccountId = form.toAccountId,
            selectedCategoryId = form.categoryId,
            selectedPayeeId = form.payeeId,
            selectedTagId = form.tagId,
            note = form.note,
            sampleBody = form.sampleBody,
            testResult = testResult,
            accounts = accountOptions,
            categoryNodes = refs.categoryNodes,
            payees = payeeOptions,
            tags = tagOptions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotificationTemplateEditUiState(
            isLoading = isEditing,
            isEditing = isEditing,
            sender = initialSender.orEmpty(),
            matchGroupSummary = initialMatchGroupSummary,
            sampleBody = initialSampleBody.orEmpty(),
        ),
    )

    init {
        viewModelScope.launch {
            try {
                preferencesStore.loadNotificationTemplateSettings()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep defaults
            }
        }
        if (isEditing && templateId != null) {
            viewModelScope.launch {
                val existing = templateRepository.getById(NotificationTemplateId(templateId))
                if (existing == null) {
                    _events.tryEmit(NotificationTemplateEditEvent.NotFound)
                    return@launch
                }
                draft.update {
                    it.copy(
                        isLoading = false,
                        sortOrder = existing.sortOrder,
                        isActive = existing.isActive,
                        description = existing.description,
                        sender = existing.title,
                        matchGroupSummary = existing.matchGroupSummary,
                        pattern = existing.template,
                        isIncome = existing.isIncome,
                        accountId = existing.accountId,
                        toAccountId = existing.toAccountId,
                        categoryId = existing.categoryId,
                        payeeId = existing.payeeId,
                        tagId = existing.tagId,
                        note = existing.note.orEmpty(),
                    )
                }
            }
        }
    }

    fun onActiveChanged(active: Boolean) {
        draft.update { it.copy(isActive = active) }
    }

    fun onDescriptionChanged(value: String) {
        draft.update { it.copy(description = value) }
    }

    fun onSenderChanged(value: String) {
        draft.update { it.copy(sender = value, senderError = false) }
    }

    fun onMatchGroupSummaryChanged(enabled: Boolean) {
        draft.update { it.copy(matchGroupSummary = enabled) }
    }

    fun onPatternChanged(value: String) {
        draft.update { it.copy(pattern = value, patternError = null) }
    }

    fun onIncomeChanged(isIncome: Boolean) {
        draft.update { it.copy(isIncome = isIncome) }
    }

    fun onAccountSelected(accountId: AccountId?) {
        draft.update { current ->
            val clearedTo = if (accountId != null && current.toAccountId == accountId) {
                null
            } else {
                current.toAccountId
            }
            current.copy(accountId = accountId, toAccountId = clearedTo)
        }
    }

    fun onToAccountSelected(toAccountId: AccountId?) {
        draft.update { current ->
            current.copy(
                toAccountId = toAccountId,
                categoryId = if (toAccountId != null) null else current.categoryId,
            )
        }
    }

    fun onCategorySelected(categoryId: CategoryId?) {
        draft.update { it.copy(categoryId = categoryId) }
    }

    fun onPayeeSelected(payeeId: PayeeId?) {
        draft.update { it.copy(payeeId = payeeId) }
    }

    fun onTagSelected(tagId: TagId?) {
        draft.update { it.copy(tagId = tagId) }
    }

    fun onNoteChanged(value: String) {
        draft.update { it.copy(note = value) }
    }

    fun onSampleBodyChanged(value: String) {
        draft.update { it.copy(sampleBody = value) }
    }

    fun onSaveClick() {
        val current = draft.value
        if (current.isLoading || current.isSaving) return

        val trimmedSender = current.sender.trim()
        val trimmedPattern = current.pattern.trim()

        val senderInvalid = trimmedSender.isEmpty()
        val patternError = when {
            trimmedPattern.isEmpty() -> PatternValidationError.EMPTY
            !NotificationTemplateMatcher.hasRequiredPricePlaceholder(trimmedPattern) ->
                PatternValidationError.MISSING_PRICE
            else -> null
        }

        if (senderInvalid || patternError != null) {
            draft.update {
                it.copy(
                    senderError = senderInvalid,
                    patternError = patternError,
                )
            }
            return
        }

        draft.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val entity = NotificationTemplate(
                    id = if (isEditing && templateId != null) {
                        NotificationTemplateId(templateId)
                    } else {
                        NotificationTemplateId(0)
                    },
                    title = trimmedSender,
                    description = current.description.trim(),
                    template = trimmedPattern,
                    note = current.note.trim().takeIf(String::isNotEmpty),
                    categoryId = if (current.toAccountId != null) null else current.categoryId,
                    payeeId = current.payeeId,
                    tagId = current.tagId,
                    accountId = current.accountId,
                    toAccountId = current.toAccountId,
                    isIncome = current.isIncome,
                    matchGroupSummary = current.matchGroupSummary,
                    isActive = current.isActive,
                    sortOrder = current.sortOrder,
                )
                templateRepository.save(entity)
                _events.tryEmit(NotificationTemplateEditEvent.Saved)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                draft.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun evaluateSample(
        form: FormDraft,
        refs: ReferenceData,
        saveBodyToNote: Boolean,
    ): PatternTestResult? {
        if (form.sampleBody.isBlank() || form.pattern.isBlank()) return null

        val match = NotificationTemplateMatcher.match(form.pattern, form.sampleBody)
            ?: return PatternTestResult(matched = false)

        val price = match.price
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return PatternTestResult(matched = true, invalidPrice = true)
        }

        val fromAccount = resolveFromAccount(
            accountName = match.accountName,
            accountDigits = match.accountDigits,
            fallbackAccountId = form.accountId,
            accounts = refs.accounts,
        )
        val toAccount = resolveToAccount(
            transferToAccountName = match.transferToAccountName,
            fallbackToAccountId = form.toAccountId,
            fromAccountId = fromAccount?.id,
            accounts = refs.accounts,
        )

        val currencyById = refs.currencies.associateBy { it.id }
        val fromCurrency = fromAccount?.let { currencyById[it.currencyId] }
        val matchedForeignCurrency = match.currencyCode?.let { code ->
            refs.currencies.firstOrNull { it.name.trim().equals(code, ignoreCase = true) }
        }?.takeIf { fromCurrency == null || it.id != fromCurrency.id }

        val displayCurrency = matchedForeignCurrency ?: fromCurrency
        val sign = if (form.isIncome) 1L else -1L
        val formattedAmount = runCatching {
            val scaled = NotificationTemplateMatcher.scaleToMinorUnits(
                price = price,
                decimals = Currency.storageDecimalsOf(displayCurrency),
            )
            MoneyFormatter.formatAmount(
                amount = Amount(sign * scaled),
                currency = displayCurrency,
                addPlus = form.isIncome,
            )
        }.getOrElse {
            (if (form.isIncome) "+" else "-") + price.stripTrailingZeros().toPlainString()
        }

        val (payeeTitle, isNewPayee) = when {
            match.payeeText != null -> {
                val existing = PayeeRepository.matchPayeeByTitleOrAlias(match.payeeText, refs.payees)
                if (existing != null) {
                    (existing.title ?: match.payeeText) to false
                } else {
                    match.payeeText to true
                }
            }
            form.payeeId != null -> {
                refs.payees.firstOrNull { it.id == form.payeeId }?.title to false
            }
            else -> null to false
        }

        val categoryTitle = if (toAccount == null && form.categoryId != null) {
            refs.categoryNodes.firstOrNull { it.category.id == form.categoryId }?.displayTitle
        } else {
            null
        }

        val tagTitle = when {
            match.tagText != null -> {
                refs.tags.firstOrNull {
                    it.title?.trim()?.equals(match.tagText, ignoreCase = true) == true
                }?.title ?: match.tagText
            }
            form.tagId != null -> refs.tags.firstOrNull { it.id == form.tagId }?.title
            else -> null
        }

        val resolvedNote = NotificationTemplateMatcher.resolveNote(
            templateNote = form.note.trim().takeIf(String::isNotEmpty),
            matchedText = match.text,
            fullBody = form.sampleBody,
            saveBodyToNote = saveBodyToNote,
        )

        return PatternTestResult(
            matched = true,
            formattedAmount = formattedAmount,
            accountTitle = fromAccount?.title,
            accountMissing = fromAccount == null,
            toAccountTitle = toAccount?.title,
            payeeTitle = payeeTitle,
            isNewPayee = isNewPayee,
            categoryTitle = categoryTitle,
            tagTitle = tagTitle,
            currencyCode = match.currencyCode ?: displayCurrency?.name,
            note = resolvedNote,
        )
    }

    private fun resolveFromAccount(
        accountName: String?,
        accountDigits: String?,
        fallbackAccountId: AccountId?,
        accounts: List<Account>,
    ): Account? {
        if (!accountName.isNullOrBlank()) {
            val byName = accounts.firstOrNull {
                it.title.trim().equals(accountName.trim(), ignoreCase = true)
            }
            if (byName != null) return byName
        }
        if (!accountDigits.isNullOrBlank()) {
            val needle = accountDigits.trim()
            val byNumber = accounts.firstOrNull { acc ->
                acc.number?.contains(needle, ignoreCase = true) == true
            }
            if (byNumber != null) return byNumber
        }
        return fallbackAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
    }

    private fun resolveToAccount(
        transferToAccountName: String?,
        fallbackToAccountId: AccountId?,
        fromAccountId: AccountId?,
        accounts: List<Account>,
    ): Account? {
        val candidate = if (!transferToAccountName.isNullOrBlank()) {
            accounts.firstOrNull {
                it.title.trim().equals(transferToAccountName.trim(), ignoreCase = true)
            }
        } else {
            fallbackToAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
        }
        return candidate?.takeIf { it.id != fromAccountId }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("templateId") templateId: Long?,
            @Assisted("initialSender") initialSender: String? = null,
            @Assisted("initialSampleBody") initialSampleBody: String? = null,
            @Assisted("initialMatchGroupSummary") initialMatchGroupSummary: Boolean = false,
        ): NotificationTemplateEditViewModel
    }
}
