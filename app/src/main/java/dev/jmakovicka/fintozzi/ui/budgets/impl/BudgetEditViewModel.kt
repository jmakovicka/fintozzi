package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurInterval
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.BudgetDraftForSave
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface BudgetScope {
    data class CurrencyScope(val currencyId: CurrencyId) : BudgetScope
    data class AccountScope(val accountId: AccountId) : BudgetScope
}

data class BudgetEditUiState(
    val isLoading: Boolean = true,
    val isEditMode: Boolean = false,
    val budgetNotFound: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val editingRootId: BudgetId? = null,
    val isRecurringSeries: Boolean = false,
    val title: String = "",
    val selectedScope: BudgetScope? = null,
    val selectedCategoryIds: Set<CategoryId> = emptySet(),
    val selectedProjectIds: Set<ProjectId> = emptySet(),
    val includeSubcategories: Boolean = true,
    val includeCredit: Boolean = true,
    val easeConditions: Boolean = false,
    val isSavingBudget: Boolean = false,
    val amountText: String = "",
    val recurrence: BudgetRecurrence = BudgetRecurrence.createDefault(),
    val preservedSortOrder: Int = 0,
    // Reference data
    val accounts: List<Account> = emptyList(),
    val currencies: List<Currency> = emptyList(),
    val categories: List<Category> = emptyList(),
    val categoryTree: List<CategoryTreeNode> = emptyList(),
    val projects: List<Project> = emptyList(),
    // Validation errors
    val scopeError: Boolean = false,
    val amountError: Boolean = false,
    val recurrenceError: Boolean = false,
) {
    val showProjectField: Boolean
        get() = projects.isNotEmpty()

    val currenciesById: Map<CurrencyId, Currency>
        get() = currencies.associateBy { it.id }

    val accountsById: Map<AccountId, Account>
        get() = accounts.associateBy { it.id }

    val categoriesById: Map<CategoryId, Category>
        get() = categories.associateBy { it.id }

    val projectsById: Map<ProjectId, Project>
        get() = projects.associateBy { it.id }

    val effectiveCurrency: Currency?
        get() = when (val scope = selectedScope) {
            is BudgetScope.CurrencyScope -> currenciesById[scope.currencyId]
            is BudgetScope.AccountScope -> accountsById[scope.accountId]?.currencyId?.let { currenciesById[it] }
            null -> null
        }
}

data class BudgetEditValidationResult(
    val scopeError: Boolean,
    val amountError: Boolean,
    val recurrenceError: Boolean,
    val signedAmountMinorUnits: Long?,
    val budgetCurrencyId: CurrencyId?,
    val budgetAccountId: AccountId?,
    val effectiveCurrencyId: CurrencyId?,
) {
    val isValid: Boolean
        get() = !scopeError && !amountError && !recurrenceError
}

internal fun validateBudgetEditState(state: BudgetEditUiState): BudgetEditValidationResult {
    val currenciesById = state.currenciesById
    val accountsById = state.accountsById

    val budgetCurrencyId: CurrencyId?
    val budgetAccountId: AccountId?
    val effectiveCurrencyId: CurrencyId?
    val scopeError: Boolean

    when (val scope = state.selectedScope) {
        is BudgetScope.CurrencyScope -> {
            val currency = currenciesById[scope.currencyId]
            scopeError = currency == null
            budgetCurrencyId = currency?.id
            budgetAccountId = null
            effectiveCurrencyId = currency?.id
        }
        is BudgetScope.AccountScope -> {
            val account = accountsById[scope.accountId]
            scopeError = account == null
            budgetCurrencyId = null
            budgetAccountId = account?.id
            effectiveCurrencyId = account?.currencyId
        }
        null -> {
            scopeError = true
            budgetCurrencyId = null
            budgetAccountId = null
            effectiveCurrencyId = null
        }
    }

    val parsedAmount = MoneyFormatter.parseAmountToMinorUnits(state.amountText)
    val amountError = parsedAmount == null || parsedAmount < 0L
    val signedAmount = if (!amountError) {
        if (state.isSavingBudget) -parsedAmount else parsedAmount
    } else {
        null
    }

    val recurrence = state.recurrence
    val recurrenceError = when {
        recurrence.interval == BudgetRecurInterval.EVERY_X_DAY && recurrence.everyXDays < 1 -> true
        recurrence.interval == BudgetRecurInterval.NO_RECUR ||
            recurrence.period == BudgetRecurPeriod.STOPS_ON_DATE -> {
            recurrence.stopsOnDate < recurrence.startDate
        }
        recurrence.period == BudgetRecurPeriod.EXACTLY_TIMES -> {
            recurrence.times !in 1..BudgetRecurrence.MAX_GENERATED_PERIODS
        }
        else -> false
    }

    return BudgetEditValidationResult(
        scopeError = scopeError,
        amountError = amountError,
        recurrenceError = recurrenceError,
        signedAmountMinorUnits = signedAmount,
        budgetCurrencyId = budgetCurrencyId,
        budgetAccountId = budgetAccountId,
        effectiveCurrencyId = effectiveCurrencyId,
    )
}

@HiltViewModel(assistedFactory = BudgetEditViewModel.Factory::class)
class BudgetEditViewModel @AssistedInject constructor(
    private val budgetRepository: BudgetRepository,
    @Assisted private val budgetId: Long?,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(budgetId: Long?): BudgetEditViewModel
    }

    private val _uiState = MutableStateFlow(
        BudgetEditUiState(
            isLoading = true,
            isEditMode = budgetId != null,
        ),
    )
    val uiState: StateFlow<BudgetEditUiState> = _uiState.asStateFlow()

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val refs = budgetRepository.loadEditorReferenceData()
            val sortedCurrencies = refs.currencies.sortedWith(
                compareByDescending<Currency> { it.isDefault }
                    .thenBy { it.name.lowercase() },
            )
            val currenciesById = sortedCurrencies.associateBy { it.id }

            if (budgetId != null) {
                val loaded = budgetRepository.loadBudgetForEdit(BudgetId(budgetId))
                if (loaded == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            budgetNotFound = true,
                        )
                    }
                    return@launch
                }

                val root = loaded.rootBudget
                val initialScope: BudgetScope? = when {
                    root.budgetCurrencyId != null -> BudgetScope.CurrencyScope(root.budgetCurrencyId)
                    root.budgetAccountId != null -> BudgetScope.AccountScope(root.budgetAccountId)
                    root.currencyId != null -> BudgetScope.CurrencyScope(root.currencyId)
                    else -> null
                }

                val visibleAccounts = filterAccounts(
                    allAccounts = refs.accounts,
                    pinnedAccountId = (initialScope as? BudgetScope.AccountScope)?.accountId,
                )
                val visibleCategories = filterCategories(
                    allCategories = refs.categories,
                    pinnedCategoryIds = loaded.categoryIds,
                )
                val visibleProjects = filterProjects(
                    allProjects = refs.projects,
                    pinnedProjectIds = loaded.projectIds,
                )

                val effectiveCurrency = when (initialScope) {
                    is BudgetScope.CurrencyScope -> currenciesById[initialScope.currencyId]
                    is BudgetScope.AccountScope -> {
                        visibleAccounts.firstOrNull { it.id == initialScope.accountId }
                            ?.currencyId?.let { currenciesById[it] }
                    }
                    null -> null
                }

                val isSaving = root.amount < 0L
                val absAmount = abs(root.amount)
                val formattedAmount = if (absAmount == 0L) {
                    ""
                } else {
                    MoneyFormatter.formatEditableAmount(absAmount, effectiveCurrency)
                }

                val parsedRecurrence = BudgetRecurrence.parse(
                    raw = root.recur,
                    fallbackStart = root.startDate,
                    fallbackEnd = root.endDate,
                )

                _uiState.value = BudgetEditUiState(
                    isLoading = false,
                    isEditMode = true,
                    editingRootId = root.id,
                    isRecurringSeries = loaded.isRecurringSeries,
                    title = root.title.orEmpty(),
                    selectedScope = initialScope,
                    selectedCategoryIds = loaded.categoryIds,
                    selectedProjectIds = loaded.projectIds,
                    includeSubcategories = root.includeSubcategories,
                    includeCredit = root.includeCredit,
                    easeConditions = root.expanded,
                    isSavingBudget = isSaving,
                    amountText = formattedAmount,
                    recurrence = parsedRecurrence,
                    preservedSortOrder = root.sortOrder,
                    accounts = visibleAccounts,
                    currencies = sortedCurrencies,
                    categories = visibleCategories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(visibleCategories),
                    projects = visibleProjects,
                )
            } else {
                val visibleAccounts = filterAccounts(
                    allAccounts = refs.accounts,
                    pinnedAccountId = null,
                )
                val visibleCategories = filterCategories(
                    allCategories = refs.categories,
                    pinnedCategoryIds = emptySet(),
                )
                val visibleProjects = filterProjects(
                    allProjects = refs.projects,
                    pinnedProjectIds = emptySet(),
                )
                val defaultScope = sortedCurrencies.firstOrNull()?.let {
                    BudgetScope.CurrencyScope(it.id)
                } ?: visibleAccounts.firstOrNull()?.let {
                    BudgetScope.AccountScope(it.id)
                }

                _uiState.value = BudgetEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    selectedScope = defaultScope,
                    recurrence = BudgetRecurrence.createDefault(),
                    accounts = visibleAccounts,
                    currencies = sortedCurrencies,
                    categories = visibleCategories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(visibleCategories),
                    projects = visibleProjects,
                )
            }
        }
    }

    fun onTitleChanged(value: String) {
        _uiState.update { it.copy(title = value) }
    }

    fun onScopeSelected(scope: BudgetScope) {
        _uiState.update { it.copy(selectedScope = scope, scopeError = false) }
    }

    fun onCategoriesSelected(categoryIds: Set<CategoryId>) {
        _uiState.update { it.copy(selectedCategoryIds = categoryIds) }
    }

    fun onProjectsSelected(projectIds: Set<ProjectId>) {
        _uiState.update { it.copy(selectedProjectIds = projectIds) }
    }

    fun onAmountChanged(value: String) {
        _uiState.update { it.copy(amountText = value, amountError = false) }
    }

    fun onRecurrenceChanged(recurrence: BudgetRecurrence) {
        _uiState.update { it.copy(recurrence = recurrence, recurrenceError = false) }
    }

    fun onIncludeSubcategoriesChanged(checked: Boolean) {
        _uiState.update { it.copy(includeSubcategories = checked) }
    }

    fun onEaseConditionsChanged(checked: Boolean) {
        _uiState.update { it.copy(easeConditions = checked) }
    }

    fun onIncludeCreditChanged(checked: Boolean) {
        _uiState.update { it.copy(includeCredit = checked) }
    }

    fun onIsSavingBudgetChanged(checked: Boolean) {
        _uiState.update { it.copy(isSavingBudget = checked) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isLoading || current.isSaving || current.budgetNotFound) return

        val validation = validateBudgetEditState(current)
        if (!validation.isValid) {
            _uiState.update {
                it.copy(
                    scopeError = validation.scopeError,
                    amountError = validation.amountError,
                    recurrenceError = validation.recurrenceError,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSaving = true,
                scopeError = false,
                amountError = false,
                recurrenceError = false,
            )
        }

        viewModelScope.launch {
            val draft = BudgetDraftForSave(
                existingRootId = current.editingRootId,
                title = current.title,
                budgetCurrencyId = validation.budgetCurrencyId,
                budgetAccountId = validation.budgetAccountId,
                effectiveCurrencyId = validation.effectiveCurrencyId,
                amount = validation.signedAmountMinorUnits ?: 0L,
                includeSubcategories = current.includeSubcategories,
                includeCredit = current.includeCredit,
                expanded = current.easeConditions,
                categoryIds = current.selectedCategoryIds,
                projectIds = current.selectedProjectIds,
                recurrence = current.recurrence,
                sortOrder = current.preservedSortOrder,
            )
            try {
                budgetRepository.saveBudget(draft)
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun filterAccounts(
        allAccounts: List<Account>,
        pinnedAccountId: AccountId?,
    ): List<Account> = allAccounts
        .filter { it.isActive || it.id == pinnedAccountId }
        .sortedWith(
            compareByDescending<Account> { it.isActive }
                .thenByDescending { it.sortOrder }
                .thenBy { it.title.lowercase() },
        )

    private fun filterCategories(
        allCategories: List<Category>,
        pinnedCategoryIds: Set<CategoryId>,
    ): List<Category> {
        val byId = allCategories.associateBy { it.id }
        val keptIds = HashSet<CategoryId>()
        for (cat in allCategories) {
            if (cat.isActive || cat.id in pinnedCategoryIds) {
                var current: Category? = cat
                while (current != null && keptIds.add(current.id)) {
                    current = current.parentId?.let { byId[it] }
                }
            }
        }
        return allCategories.filter { it.id in keptIds }
    }

    private fun filterProjects(
        allProjects: List<Project>,
        pinnedProjectIds: Set<ProjectId>,
    ): List<Project> = allProjects
        .filter { it.isActive || it.id in pinnedProjectIds }
        .sortedWith(
            compareBy<Project> { it.sortOrder }
                .thenBy { it.title.orEmpty().lowercase() },
        )
}
