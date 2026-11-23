package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurInterval
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun BudgetEditScreen(
    viewModel: BudgetEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    BudgetEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onScopeSelected = viewModel::onScopeSelected,
        onCategoriesSelected = viewModel::onCategoriesSelected,
        onProjectsSelected = viewModel::onProjectsSelected,
        onAmountChanged = viewModel::onAmountChanged,
        onRecurrenceChanged = viewModel::onRecurrenceChanged,
        onIncludeSubcategoriesChanged = viewModel::onIncludeSubcategoriesChanged,
        onEaseConditionsChanged = viewModel::onEaseConditionsChanged,
        onIncludeCreditChanged = viewModel::onIncludeCreditChanged,
        onIsSavingBudgetChanged = viewModel::onIsSavingBudgetChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetEditScreenContent(
    uiState: BudgetEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onScopeSelected: (BudgetScope) -> Unit,
    onCategoriesSelected: (Set<CategoryId>) -> Unit,
    onProjectsSelected: (Set<ProjectId>) -> Unit,
    onAmountChanged: (String) -> Unit,
    onRecurrenceChanged: (BudgetRecurrence) -> Unit,
    onIncludeSubcategoriesChanged: (Boolean) -> Unit,
    onEaseConditionsChanged: (Boolean) -> Unit,
    onIncludeCreditChanged: (Boolean) -> Unit,
    onIsSavingBudgetChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showScopePicker by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }
    var showRecurrenceSheet by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val isScrolled by remember(scrollState) {
        derivedStateOf { scrollState.canScrollBackward }
    }
    val resources = LocalResources.current
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneOffset.UTC)
    }

    val actionsEnabled = !uiState.isLoading && !uiState.isSaving && !uiState.budgetNotFound

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditMode) {
                            R.string.budget_edit_title
                        } else {
                            R.string.budget_edit_new_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.budget_edit_close),
                    )
                }
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = actionsEnabled,
                ) {
                    Text(text = stringResource(R.string.budget_edit_save))
                }
            },
            windowInsets = WindowInsets(0),
        )

        if (isScrolled) {
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            uiState.budgetNotFound -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.budget_edit_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val scopeDisplayValue = when (val scope = uiState.selectedScope) {
                    is BudgetScope.CurrencyScope -> {
                        val currency = uiState.currenciesById[scope.currencyId]
                        if (currency != null) {
                            stringResource(R.string.budget_all_accounts_in_currency, currency.name)
                        } else {
                            stringResource(R.string.budget_edit_scope_placeholder)
                        }
                    }
                    is BudgetScope.AccountScope -> {
                        val account = uiState.accountsById[scope.accountId]
                        val currency = account?.currencyId?.let { uiState.currenciesById[it] }
                        when {
                            account != null && currency != null -> "${account.title} (${currency.name})"
                            account != null -> account.title
                            else -> stringResource(R.string.budget_edit_scope_placeholder)
                        }
                    }
                    null -> stringResource(R.string.budget_edit_scope_placeholder)
                }
                val isScopePlaceholder = when (val scope = uiState.selectedScope) {
                    is BudgetScope.CurrencyScope -> uiState.currenciesById[scope.currencyId] == null
                    is BudgetScope.AccountScope -> uiState.accountsById[scope.accountId] == null
                    null -> true
                }
                val scopeLeadingIcon = when (uiState.selectedScope) {
                    is BudgetScope.AccountScope -> Icons.Default.AccountBalanceWallet
                    else -> Icons.Default.CurrencyExchange
                }

                val selectedCategoryNames = remember(uiState.selectedCategoryIds, uiState.categoryTree) {
                    if (uiState.selectedCategoryIds.isEmpty()) {
                        emptyList()
                    } else {
                        uiState.categoryTree
                            .filter { it.category.id in uiState.selectedCategoryIds }
                            .map { it.category.title }
                    }
                }
                val categoriesDisplayValue = if (selectedCategoryNames.isEmpty()) {
                    stringResource(R.string.budget_all_categories)
                } else {
                    selectedCategoryNames.joinToString(", ")
                }

                val selectedProjectNames = remember(uiState.selectedProjectIds, uiState.projects) {
                    if (uiState.selectedProjectIds.isEmpty()) {
                        emptyList()
                    } else {
                        uiState.projects
                            .filter { it.id in uiState.selectedProjectIds }
                            .map { it.title.orEmpty().ifBlank { "#${it.id.value}" } }
                    }
                }
                val projectsDisplayValue = if (selectedProjectNames.isEmpty()) {
                    stringResource(R.string.budget_edit_projects_all)
                } else {
                    selectedProjectNames.joinToString(", ")
                }

                val recurrenceSummary = remember(uiState.recurrence, dateFormatter, resources) {
                    formatBudgetRecurrenceSummary(uiState.recurrence, dateFormatter, resources)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.isEditMode && uiState.isRecurringSeries) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.budget_edit_recurring_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }

                    // Title
                    OutlinedTextField(
                        value = uiState.title,
                        onValueChange = onTitleChanged,
                        label = { Text(stringResource(R.string.budget_edit_title_label)) },
                        placeholder = { Text(stringResource(R.string.budget_edit_title_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Account / Currency scope
                    BudgetSelectorField(
                        label = stringResource(R.string.budget_edit_scope_label),
                        value = scopeDisplayValue,
                        leadingIcon = scopeLeadingIcon,
                        isPlaceholder = isScopePlaceholder,
                        isError = uiState.scopeError,
                        errorText = if (uiState.scopeError) {
                            stringResource(R.string.budget_edit_scope_error)
                        } else {
                            null
                        },
                        onClick = { showScopePicker = true },
                    )

                    // Categories (multi-select)
                    BudgetSelectorField(
                        label = stringResource(R.string.budget_edit_categories_label),
                        value = categoriesDisplayValue,
                        leadingIcon = Icons.Default.Category,
                        isPlaceholder = selectedCategoryNames.isEmpty(),
                        onClick = { showCategoryPicker = true },
                        onClear = if (uiState.selectedCategoryIds.isNotEmpty()) {
                            { onCategoriesSelected(emptySet()) }
                        } else {
                            null
                        },
                    )

                    // Projects (multi-select; hidden when no active projects exist)
                    if (uiState.showProjectField) {
                        BudgetSelectorField(
                            label = stringResource(R.string.budget_edit_projects_label),
                            value = projectsDisplayValue,
                            leadingIcon = Icons.Default.Folder,
                            isPlaceholder = selectedProjectNames.isEmpty(),
                            onClick = { showProjectPicker = true },
                            onClear = if (uiState.selectedProjectIds.isNotEmpty()) {
                                { onProjectsSelected(emptySet()) }
                            } else {
                                null
                            },
                        )
                    }

                    // Amount + calculator
                    BudgetAmountWithCalculatorRow(
                        label = stringResource(R.string.budget_edit_amount_label),
                        amountText = uiState.amountText,
                        currency = uiState.effectiveCurrency,
                        isError = uiState.amountError,
                        onAmountChanged = onAmountChanged,
                    )

                    // Period & Recurrence
                    BudgetSelectorField(
                        label = stringResource(R.string.budget_edit_period_label),
                        value = recurrenceSummary,
                        leadingIcon = if (uiState.recurrence.isRecurring) {
                            Icons.Default.EventRepeat
                        } else {
                            Icons.Default.CalendarToday
                        },
                        isError = uiState.recurrenceError,
                        errorText = if (uiState.recurrenceError) {
                            stringResource(R.string.budget_edit_period_error)
                        } else {
                            null
                        },
                        onClick = { showRecurrenceSheet = true },
                    )

                    // Options card
                    Text(
                        text = stringResource(R.string.budget_edit_options_header),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BudgetOptionSwitchRow(
                                title = stringResource(R.string.budget_option_include_subcategories),
                                summary = stringResource(R.string.budget_edit_include_subcategories_summary),
                                checked = uiState.includeSubcategories,
                                onCheckedChange = onIncludeSubcategoriesChanged,
                            )

                            if (uiState.showProjectField || uiState.easeConditions) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                                BudgetOptionSwitchRow(
                                    title = stringResource(R.string.budget_edit_ease_conditions_label),
                                    summary = stringResource(R.string.budget_edit_ease_conditions_summary),
                                    checked = uiState.easeConditions,
                                    onCheckedChange = onEaseConditionsChanged,
                                )
                            }

                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            BudgetOptionSwitchRow(
                                title = stringResource(R.string.budget_option_include_credit),
                                summary = stringResource(R.string.budget_edit_include_credit_summary),
                                checked = uiState.includeCredit,
                                onCheckedChange = onIncludeCreditChanged,
                            )

                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            BudgetOptionSwitchRow(
                                title = stringResource(R.string.budget_edit_saving_label),
                                summary = stringResource(R.string.budget_edit_saving_summary),
                                checked = uiState.isSavingBudget,
                                onCheckedChange = onIsSavingBudgetChanged,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showScopePicker) {
        BudgetScopePickerSheet(
            currencies = uiState.currencies,
            accounts = uiState.accounts,
            currenciesById = uiState.currenciesById,
            selectedScope = uiState.selectedScope,
            onSelect = { scope ->
                onScopeSelected(scope)
                showScopePicker = false
            },
            onDismiss = { showScopePicker = false },
        )
    }

    if (showCategoryPicker) {
        BudgetCategoryMultiPickerSheet(
            categoryTree = uiState.categoryTree,
            initialSelectedIds = uiState.selectedCategoryIds,
            onConfirm = onCategoriesSelected,
            onDismiss = { showCategoryPicker = false },
        )
    }

    if (showProjectPicker) {
        BudgetProjectMultiPickerSheet(
            projects = uiState.projects,
            initialSelectedIds = uiState.selectedProjectIds,
            onConfirm = onProjectsSelected,
            onDismiss = { showProjectPicker = false },
        )
    }

    if (showRecurrenceSheet) {
        BudgetRecurrenceBottomSheet(
            initialRecurrence = uiState.recurrence,
            onConfirm = onRecurrenceChanged,
            onDismiss = { showRecurrenceSheet = false },
        )
    }
}

@Composable
private fun BudgetOptionSwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BudgetEditNewPreview() {
    val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$", isDefault = true)
    val categories = listOf(
        Category(id = CategoryId(1), title = "Food", type = CategoryType.EXPENSE),
        Category(id = CategoryId(2), title = "Groceries", parentId = CategoryId(1), type = CategoryType.EXPENSE),
    )
    FintozziTheme {
        Surface {
            BudgetEditScreenContent(
                uiState = BudgetEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    selectedScope = BudgetScope.CurrencyScope(usd.id),
                    recurrence = BudgetRecurrence(
                        interval = BudgetRecurInterval.NO_RECUR,
                        startDate = LocalDate(2026, 11, 1),
                        period = BudgetRecurPeriod.STOPS_ON_DATE,
                        stopsOnDate = LocalDate(2026, 11, 30),
                    ),
                    currencies = listOf(usd),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onScopeSelected = {},
                onCategoriesSelected = {},
                onProjectsSelected = {},
                onAmountChanged = {},
                onRecurrenceChanged = {},
                onIncludeSubcategoriesChanged = {},
                onEaseConditionsChanged = {},
                onIncludeCreditChanged = {},
                onIsSavingBudgetChanged = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BudgetEditRecurringPreview() {
    val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$", isDefault = true)
    val categories = listOf(
        Category(id = CategoryId(1), title = "Food", type = CategoryType.EXPENSE),
        Category(id = CategoryId(2), title = "Groceries", parentId = CategoryId(1), type = CategoryType.EXPENSE),
        Category(id = CategoryId(3), title = "Dining out", parentId = CategoryId(1), type = CategoryType.EXPENSE),
    )
    val projects = listOf(
        Project(id = ProjectId(1), title = "Home"),
        Project(id = ProjectId(2), title = "Summer Trip"),
    )
    FintozziTheme {
        Surface {
            BudgetEditScreenContent(
                uiState = BudgetEditUiState(
                    isLoading = false,
                    isEditMode = true,
                    isRecurringSeries = true,
                    title = "Monthly Groceries",
                    selectedScope = BudgetScope.CurrencyScope(usd.id),
                    selectedCategoryIds = setOf(CategoryId(2), CategoryId(3)),
                    selectedProjectIds = setOf(ProjectId(1)),
                    amountText = "600.00",
                    recurrence = BudgetRecurrence(
                        interval = BudgetRecurInterval.MONTHLY,
                        startDate = LocalDate(2026, 11, 1),
                        period = BudgetRecurPeriod.EXACTLY_TIMES,
                        stopsOnDate = LocalDate(2027, 10, 31),
                        times = 12,
                    ),
                    currencies = listOf(usd),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                    projects = projects,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onScopeSelected = {},
                onCategoriesSelected = {},
                onProjectsSelected = {},
                onAmountChanged = {},
                onRecurrenceChanged = {},
                onIncludeSubcategoriesChanged = {},
                onEaseConditionsChanged = {},
                onIncludeCreditChanged = {},
                onIsSavingBudgetChanged = {},
            )
        }
    }
}
