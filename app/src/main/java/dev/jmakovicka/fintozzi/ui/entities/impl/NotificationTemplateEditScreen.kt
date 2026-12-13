package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SectionHeader
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors

private data class PlaceholderChipSpec(
    val token: String,
    @param:StringRes val labelRes: Int,
)

private val QuickPlaceholders = listOf(
    PlaceholderChipSpec("{{p}}", R.string.notification_template_placeholder_amount),
    PlaceholderChipSpec("{{a}}", R.string.notification_template_placeholder_card),
    PlaceholderChipSpec("{{e}}", R.string.notification_template_placeholder_payee),
    PlaceholderChipSpec("{{*}}", R.string.notification_template_placeholder_any),
    PlaceholderChipSpec("{{t}}", R.string.notification_template_placeholder_note),
    PlaceholderChipSpec("{{u}}", R.string.notification_template_placeholder_text),
    PlaceholderChipSpec("{{c}}", R.string.notification_template_placeholder_account),
    PlaceholderChipSpec("{{x}}", R.string.notification_template_placeholder_to_account),
    PlaceholderChipSpec("{{f}}", R.string.notification_template_placeholder_currency),
    PlaceholderChipSpec("{{r}}", R.string.notification_template_placeholder_tag),
    PlaceholderChipSpec("{{g}}", R.string.notification_template_placeholder_time),
    PlaceholderChipSpec("{{b}}", R.string.notification_template_placeholder_balance),
    PlaceholderChipSpec("{{d}}", R.string.notification_template_placeholder_date),
)

private enum class TemplatePickerSheet {
    ACCOUNT,
    TO_ACCOUNT,
    CATEGORY,
    PAYEE,
    TAG,
}

@Composable
internal fun NotificationTemplateEditScreen(
    viewModel: NotificationTemplateEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                NotificationTemplateEditEvent.Saved,
                NotificationTemplateEditEvent.NotFound,
                -> onNavigateBack()
            }
        }
    }

    NotificationTemplateEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::onSaveClick,
        onActiveChanged = viewModel::onActiveChanged,
        onDescriptionChanged = viewModel::onDescriptionChanged,
        onSenderChanged = viewModel::onSenderChanged,
        onMatchGroupSummaryChanged = viewModel::onMatchGroupSummaryChanged,
        onPatternChanged = viewModel::onPatternChanged,
        onIncomeChanged = viewModel::onIncomeChanged,
        onAccountSelected = viewModel::onAccountSelected,
        onToAccountSelected = viewModel::onToAccountSelected,
        onCategorySelected = viewModel::onCategorySelected,
        onPayeeSelected = viewModel::onPayeeSelected,
        onTagSelected = viewModel::onTagSelected,
        onNoteChanged = viewModel::onNoteChanged,
        onSampleBodyChanged = viewModel::onSampleBodyChanged,
        modifier = modifier,
    )
}

@Composable
internal fun NotificationTemplateEditScreenContent(
    uiState: NotificationTemplateEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onActiveChanged: (Boolean) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onSenderChanged: (String) -> Unit,
    onMatchGroupSummaryChanged: (Boolean) -> Unit,
    onPatternChanged: (String) -> Unit,
    onIncomeChanged: (Boolean) -> Unit,
    onAccountSelected: (AccountId?) -> Unit,
    onToAccountSelected: (AccountId?) -> Unit,
    onCategorySelected: (CategoryId?) -> Unit,
    onPayeeSelected: (PayeeId?) -> Unit,
    onTagSelected: (TagId?) -> Unit,
    onNoteChanged: (String) -> Unit,
    onSampleBodyChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activePicker by remember { mutableStateOf<TemplatePickerSheet?>(null) }
    var testerExpanded by rememberSaveable { mutableStateOf(uiState.sampleBody.isNotBlank()) }

    var patternFieldValue by remember {
        mutableStateOf(TextFieldValue(text = uiState.pattern, selection = TextRange(uiState.pattern.length)))
    }
    LaunchedEffect(uiState.pattern) {
        if (patternFieldValue.text != uiState.pattern) {
            patternFieldValue = TextFieldValue(
                text = uiState.pattern,
                selection = TextRange(uiState.pattern.length),
            )
        }
    }

    fun insertPlaceholder(token: String) {
        val current = patternFieldValue
        val start = current.selection.min.coerceIn(0, current.text.length)
        val end = current.selection.max.coerceIn(0, current.text.length)
        val newText = buildString {
            append(current.text, 0, start)
            append(token)
            append(current.text, end, current.text.length)
        }
        val newCursor = start + token.length
        patternFieldValue = TextFieldValue(text = newText, selection = TextRange(newCursor))
        onPatternChanged(newText)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.entities_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditing) {
                            R.string.notification_template_edit_title
                        } else {
                            R.string.notification_template_edit_new_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = !uiState.isLoading && !uiState.isSaving,
                ) {
                    Text(stringResource(R.string.notification_template_edit_save))
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
            ) {
                LabeledSwitchRow(
                    title = stringResource(R.string.notification_template_edit_enabled_label),
                    summary = stringResource(R.string.notification_template_edit_enabled_summary),
                    checked = uiState.isActive,
                    onCheckedChange = onActiveChanged,
                )

                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.description,
                        onValueChange = onDescriptionChanged,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        label = {
                            Text(stringResource(R.string.notification_template_edit_description_label))
                        },
                        placeholder = {
                            Text(stringResource(R.string.notification_template_edit_description_placeholder))
                        },
                    )

                    OutlinedTextField(
                        value = uiState.sender,
                        onValueChange = onSenderChanged,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = uiState.senderError,
                        label = {
                            Text(stringResource(R.string.notification_template_edit_sender_label))
                        },
                        placeholder = {
                            Text(stringResource(R.string.notification_template_edit_sender_placeholder))
                        },
                        supportingText = {
                            Text(
                                text = stringResource(
                                    if (uiState.senderError) {
                                        R.string.notification_template_edit_sender_error
                                    } else {
                                        R.string.notification_template_edit_sender_supporting
                                    },
                                ),
                            )
                        },
                    )
                }

                LabeledSwitchRow(
                    title = stringResource(R.string.notification_template_edit_group_summary_label),
                    summary = stringResource(R.string.notification_template_edit_group_summary_summary),
                    checked = uiState.matchGroupSummary,
                    onCheckedChange = onMatchGroupSummaryChanged,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val patternErrorText = when (uiState.patternError) {
                        PatternValidationError.EMPTY ->
                            stringResource(R.string.notification_template_edit_pattern_error_empty)
                        PatternValidationError.MISSING_PRICE ->
                            stringResource(R.string.notification_template_edit_pattern_error_price)
                        null -> null
                    }

                    OutlinedTextField(
                        value = patternFieldValue,
                        onValueChange = { updated ->
                            patternFieldValue = updated
                            if (updated.text != uiState.pattern) {
                                onPatternChanged(updated.text)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        isError = patternErrorText != null,
                        label = {
                            Text(stringResource(R.string.notification_template_edit_pattern_label))
                        },
                        placeholder = {
                            Text(stringResource(R.string.notification_template_edit_pattern_placeholder))
                        },
                        supportingText = patternErrorText?.let { err -> { Text(err) } },
                    )

                    Text(
                        text = stringResource(R.string.notification_template_edit_placeholders_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = QuickPlaceholders,
                            key = { it.token },
                        ) { chip ->
                            AssistChip(
                                onClick = { insertPlaceholder(chip.token) },
                                label = {
                                    Text(
                                        text = "${chip.token} ${stringResource(chip.labelRes)}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    PatternTesterCard(
                        expanded = testerExpanded,
                        onToggleExpanded = { testerExpanded = !testerExpanded },
                        sampleBody = uiState.sampleBody,
                        onSampleBodyChanged = onSampleBodyChanged,
                        testResult = uiState.testResult,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp),
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                SectionHeader(
                    title = stringResource(R.string.notification_template_edit_section_transaction),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SegmentedButton(
                            selected = !uiState.isIncome,
                            onClick = { onIncomeChanged(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) {
                            Text(stringResource(R.string.notification_template_edit_type_expense))
                        }
                        SegmentedButton(
                            selected = uiState.isIncome,
                            onClick = { onIncomeChanged(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) {
                            Text(stringResource(R.string.notification_template_edit_type_income))
                        }
                    }

                    val selectedAccount = uiState.selectedAccountId?.let { id ->
                        uiState.accounts.firstOrNull { it.id == id }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.notification_template_edit_account_label),
                        value = selectedAccount?.title
                            ?: stringResource(R.string.notification_template_edit_account_none),
                        isPlaceholder = selectedAccount == null,
                        leadingIcon = Icons.Default.AccountBalanceWallet,
                        onClick = { activePicker = TemplatePickerSheet.ACCOUNT },
                        onClear = if (selectedAccount != null) {
                            { onAccountSelected(null) }
                        } else {
                            null
                        },
                    )

                    val selectedToAccount = uiState.selectedToAccountId?.let { id ->
                        uiState.accounts.firstOrNull { it.id == id }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.notification_template_edit_to_account_label),
                        value = selectedToAccount?.title
                            ?: stringResource(R.string.notification_template_edit_to_account_none),
                        isPlaceholder = selectedToAccount == null,
                        leadingIcon = Icons.Default.SwapHoriz,
                        onClick = { activePicker = TemplatePickerSheet.TO_ACCOUNT },
                        onClear = if (selectedToAccount != null) {
                            { onToAccountSelected(null) }
                        } else {
                            null
                        },
                    )

                    if (selectedToAccount == null) {
                        val selectedCategory = uiState.selectedCategoryId?.let { id ->
                            uiState.categoryNodes.firstOrNull { it.category.id == id }
                        }
                        EntitySelectorField(
                            label = stringResource(R.string.notification_template_edit_category_label),
                            value = selectedCategory?.displayTitle
                                ?: stringResource(R.string.notification_template_edit_category_none),
                            isPlaceholder = selectedCategory == null,
                            leadingIcon = Icons.Default.Category,
                            onClick = { activePicker = TemplatePickerSheet.CATEGORY },
                            onClear = if (selectedCategory != null) {
                                { onCategorySelected(null) }
                            } else {
                                null
                            },
                        )
                    }

                    val selectedPayee = uiState.selectedPayeeId?.let { id ->
                        uiState.payees.firstOrNull { it.id == id }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.notification_template_edit_payee_label),
                        value = selectedPayee?.title
                            ?: stringResource(R.string.notification_template_edit_payee_none),
                        isPlaceholder = selectedPayee == null,
                        leadingIcon = Icons.Default.Person,
                        onClick = { activePicker = TemplatePickerSheet.PAYEE },
                        onClear = if (selectedPayee != null) {
                            { onPayeeSelected(null) }
                        } else {
                            null
                        },
                    )

                    val selectedTag = uiState.selectedTagId?.let { id ->
                        uiState.tags.firstOrNull { it.id == id }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.notification_template_edit_tag_label),
                        value = selectedTag?.title
                            ?: stringResource(R.string.notification_template_edit_tag_none),
                        isPlaceholder = selectedTag == null,
                        leadingIcon = Icons.AutoMirrored.Filled.Label,
                        onClick = { activePicker = TemplatePickerSheet.TAG },
                        onClear = if (selectedTag != null) {
                            { onTagSelected(null) }
                        } else {
                            null
                        },
                    )

                    OutlinedTextField(
                        value = uiState.note,
                        onValueChange = onNoteChanged,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 3,
                        label = {
                            Text(stringResource(R.string.notification_template_edit_note_label))
                        },
                        placeholder = {
                            Text(stringResource(R.string.notification_template_edit_note_placeholder))
                        },
                    )
                }
            }
        }
    }

    when (activePicker) {
        TemplatePickerSheet.ACCOUNT,
        TemplatePickerSheet.TO_ACCOUNT,
        -> {
            val isToAccount = activePicker == TemplatePickerSheet.TO_ACCOUNT
            SearchableTemplatePickerSheet(
                title = stringResource(
                    if (isToAccount) {
                        R.string.notification_template_edit_to_account_label
                    } else {
                        R.string.notification_template_edit_account_label
                    },
                ),
                noneLabel = stringResource(
                    if (isToAccount) {
                        R.string.notification_template_edit_to_account_none
                    } else {
                        R.string.notification_template_edit_account_none
                    },
                ),
                noMatchesLabel = stringResource(R.string.notification_template_edit_account_no_matches),
                items = if (isToAccount) {
                    uiState.accounts.filter { it.id != uiState.selectedAccountId }
                } else {
                    uiState.accounts
                },
                selectedId = if (isToAccount) uiState.selectedToAccountId else uiState.selectedAccountId,
                idOf = { it.id },
                keyOf = { it.id.value },
                primarySearchText = { it.title },
                secondarySearchText = { listOfNotNull(it.number, it.currencyCode).joinToString(" ") },
                rowTitle = { option, _ -> option.title },
                rowSupporting = { option ->
                    listOfNotNull(
                        option.currencyCode,
                        option.number?.let { "#$it" },
                    ).joinToString(" · ").takeIf(String::isNotEmpty)
                },
                onSelect = { id ->
                    activePicker = null
                    if (isToAccount) onToAccountSelected(id) else onAccountSelected(id)
                },
                onDismiss = { activePicker = null },
            )
        }

        TemplatePickerSheet.CATEGORY -> {
            SearchableTemplatePickerSheet(
                title = stringResource(R.string.notification_template_edit_category_label),
                noneLabel = stringResource(R.string.notification_template_edit_category_none),
                noMatchesLabel = stringResource(R.string.notification_template_edit_category_no_matches),
                items = uiState.categoryNodes,
                selectedId = uiState.selectedCategoryId,
                idOf = { it.category.id },
                keyOf = { it.category.id.value },
                primarySearchText = { it.category.title },
                secondarySearchText = { it.displayTitle },
                rowTitle = { node, isSearching ->
                    if (isSearching) node.displayTitle else node.category.title
                },
                rowLeadingPadding = { node, isSearching ->
                    if (isSearching) 0.dp else (node.depth * 16).dp
                },
                onSelect = { id ->
                    activePicker = null
                    onCategorySelected(id)
                },
                onDismiss = { activePicker = null },
            )
        }

        TemplatePickerSheet.PAYEE -> {
            SearchableTemplatePickerSheet(
                title = stringResource(R.string.notification_template_edit_payee_label),
                noneLabel = stringResource(R.string.notification_template_edit_payee_none),
                noMatchesLabel = stringResource(R.string.notification_template_edit_payee_no_matches),
                items = uiState.payees,
                selectedId = uiState.selectedPayeeId,
                idOf = { it.id },
                keyOf = { it.id.value },
                primarySearchText = { it.title },
                secondarySearchText = { it.searchKeywords },
                rowTitle = { option, _ -> option.title },
                rowSupporting = { option -> option.aliasesSummary },
                onSelect = { id ->
                    activePicker = null
                    onPayeeSelected(id)
                },
                onDismiss = { activePicker = null },
            )
        }

        TemplatePickerSheet.TAG -> {
            SearchableTemplatePickerSheet(
                title = stringResource(R.string.notification_template_edit_tag_label),
                noneLabel = stringResource(R.string.notification_template_edit_tag_none),
                noMatchesLabel = stringResource(R.string.notification_template_edit_tag_no_matches),
                items = uiState.tags,
                selectedId = uiState.selectedTagId,
                idOf = { it.id },
                keyOf = { it.id.value },
                primarySearchText = { it.title },
                rowTitle = { option, _ -> option.title },
                onSelect = { id ->
                    activePicker = null
                    onTagSelected(id)
                },
                onDismiss = { activePicker = null },
            )
        }

        null -> Unit
    }
}

@Composable
private fun PatternTesterCard(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    sampleBody: String,
    onSampleBodyChanged: (String) -> Unit,
    testResult: PatternTestResult?,
) {
    val fintozziColors = LocalFintozziColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Science,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.notification_template_edit_tester_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (testResult != null) {
                    val (badgeLabel, badgeColor) = when {
                        !testResult.matched -> stringResource(R.string.notification_template_edit_tester_no_match) to
                            MaterialTheme.colorScheme.error
                        testResult.invalidPrice -> stringResource(R.string.notification_template_edit_tester_no_match) to
                            MaterialTheme.colorScheme.error
                        else -> stringResource(R.string.notification_template_edit_tester_matched) to
                            fintozziColors.positiveAmount
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier
                            .background(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = sampleBody,
                        onValueChange = onSampleBodyChanged,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        label = {
                            Text(stringResource(R.string.notification_template_edit_tester_sample_label))
                        },
                        placeholder = {
                            Text(stringResource(R.string.notification_template_edit_tester_sample_placeholder))
                        },
                    )

                    if (testResult != null) {
                        when {
                            !testResult.matched -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.notification_template_edit_tester_no_match),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            testResult.invalidPrice -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.notification_template_edit_tester_invalid_price),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            else -> {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = fintozziColors.positiveAmount,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.notification_template_edit_tester_matched),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = fintozziColors.positiveAmount,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }

                                        testResult.formattedAmount?.let { amt ->
                                            TestResultRow(
                                                label = stringResource(R.string.notification_template_edit_tester_amount),
                                                value = amt,
                                            )
                                        }

                                        if (testResult.accountMissing) {
                                            TestResultRow(
                                                label = stringResource(R.string.notification_template_edit_tester_account),
                                                value = stringResource(
                                                    R.string.notification_template_edit_tester_account_missing,
                                                ),
                                                valueColor = MaterialTheme.colorScheme.error,
                                            )
                                        } else {
                                            testResult.accountTitle?.let { acc ->
                                                TestResultRow(
                                                    label = stringResource(
                                                        R.string.notification_template_edit_tester_account,
                                                    ),
                                                    value = acc,
                                                )
                                            }
                                        }

                                        testResult.toAccountTitle?.let { toAcc ->
                                            TestResultRow(
                                                label = stringResource(
                                                    R.string.notification_template_edit_tester_to_account,
                                                ),
                                                value = toAcc,
                                            )
                                        }

                                        testResult.payeeTitle?.let { payee ->
                                            val displayPayee = if (testResult.isNewPayee) {
                                                stringResource(
                                                    R.string.notification_template_edit_tester_payee_new,
                                                    payee,
                                                )
                                            } else {
                                                payee
                                            }
                                            TestResultRow(
                                                label = stringResource(R.string.notification_template_edit_tester_payee),
                                                value = displayPayee,
                                            )
                                        }

                                        testResult.categoryTitle?.let { cat ->
                                            TestResultRow(
                                                label = stringResource(
                                                    R.string.notification_template_edit_tester_category,
                                                ),
                                                value = cat,
                                            )
                                        }

                                        testResult.tagTitle?.let { tag ->
                                            TestResultRow(
                                                label = stringResource(R.string.notification_template_edit_tester_tag),
                                                value = tag,
                                            )
                                        }

                                        testResult.currencyCode?.let { code ->
                                            TestResultRow(
                                                label = stringResource(
                                                    R.string.notification_template_edit_tester_currency,
                                                ),
                                                value = code,
                                            )
                                        }

                                        testResult.note?.let { note ->
                                            TestResultRow(
                                                label = stringResource(R.string.notification_template_edit_tester_note),
                                                value = note,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TestResultRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            modifier = Modifier.weight(0.65f),
        )
    }
}

@Composable
private fun <T, ID> SearchableTemplatePickerSheet(
    title: String,
    noneLabel: String,
    noMatchesLabel: String,
    items: List<T>,
    selectedId: ID?,
    idOf: (T) -> ID,
    keyOf: (T) -> Any,
    primarySearchText: (T) -> String,
    secondarySearchText: ((T) -> String?)? = null,
    rowTitle: (item: T, isSearching: Boolean) -> String,
    rowSupporting: (T) -> String? = { null },
    rowLeadingPadding: (item: T, isSearching: Boolean) -> Dp = { _, _ -> 0.dp },
    onSelect: (ID?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val isSearching = query.isNotBlank()
    val filtered = remember(items, query) {
        if (query.isBlank()) {
            items
        } else {
            FuzzySearchMatcher.filterAndRank(
                items = items,
                query = query,
                primaryText = primarySearchText,
                secondaryText = secondarySearchText,
            )
        }
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            if (isSearching && filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = noMatchesLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    if (!isSearching) {
                        item(key = "none") {
                            PickerOptionRow(
                                title = noneLabel,
                                supporting = null,
                                selected = selectedId == null,
                                onClick = { onSelect(null) },
                            )
                        }
                    }
                    items(
                        items = filtered,
                        key = keyOf,
                    ) { item ->
                        val itemId = idOf(item)
                        PickerOptionRow(
                            title = rowTitle(item, isSearching),
                            supporting = rowSupporting(item),
                            selected = itemId == selectedId,
                            leadingPadding = rowLeadingPadding(item, isSearching),
                            onClick = { onSelect(itemId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerOptionRow(
    title: String,
    supporting: String?,
    selected: Boolean,
    onClick: () -> Unit,
    leadingPadding: Dp = 0.dp,
) {
    ListItem(
        onClick = onClick,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            null
        },
        supportingContent = supporting?.let { text ->
            {
                Text(
                    text = text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = leadingPadding),
                )
            }
        },
    ) {
        Text(
            text = title,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = leadingPadding),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationTemplateEditPreview() {
    val sampleAccountId = AccountId(1)
    val sampleCategoryId = CategoryId(2)
    FintozziTheme {
        Surface {
            NotificationTemplateEditScreenContent(
                uiState = NotificationTemplateEditUiState(
                    isLoading = false,
                    isEditing = true,
                    isActive = true,
                    description = "Visa card purchase",
                    sender = "com.example.bank",
                    pattern = "Card *{{a}} paid {{p}} {{f}} at {{e}}",
                    isIncome = false,
                    selectedAccountId = sampleAccountId,
                    selectedCategoryId = sampleCategoryId,
                    sampleBody = "Bank Alert Card *4821 paid 14.50 EUR at COFFEE SHOP",
                    testResult = PatternTestResult(
                        matched = true,
                        formattedAmount = "-14.50 €",
                        accountTitle = "Checking",
                        payeeTitle = "Coffee Shop",
                        categoryTitle = "Dining",
                        currencyCode = "EUR",
                        note = "Bank Alert Card *4821 paid 14.50 EUR at COFFEE SHOP",
                    ),
                    accounts = listOf(
                        AccountPickerOption(
                            id = sampleAccountId,
                            title = "Checking",
                            number = "4821",
                            currencyCode = "EUR",
                            isActive = true,
                        ),
                    ),
                    categoryNodes = listOf(
                        CategoryTreeNode(
                            category = Category(
                                id = sampleCategoryId,
                                title = "Dining",
                                type = CategoryType.EXPENSE,
                            ),
                            depth = 0,
                            displayTitle = "Dining",
                        ),
                    ),
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onActiveChanged = {},
                onDescriptionChanged = {},
                onSenderChanged = {},
                onMatchGroupSummaryChanged = {},
                onPatternChanged = {},
                onIncomeChanged = {},
                onAccountSelected = {},
                onToAccountSelected = {},
                onCategorySelected = {},
                onPayeeSelected = {},
                onTagSelected = {},
                onNoteChanged = {},
                onSampleBodyChanged = {},
            )
        }
    }
}
