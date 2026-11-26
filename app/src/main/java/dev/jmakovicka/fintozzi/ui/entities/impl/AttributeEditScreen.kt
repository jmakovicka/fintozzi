package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Composable
internal fun AttributeEditScreen(
    viewModel: AttributeEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    AttributeEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onTypeSelected = viewModel::onTypeSelected,
        onListEntryValueChanged = viewModel::onListEntryValueChanged,
        onListEntryDefaultToggled = viewModel::onListEntryDefaultToggled,
        onClearDefaultListEntry = viewModel::onClearDefaultListEntry,
        onAddListEntry = viewModel::onAddListEntry,
        onRemoveListEntry = viewModel::onRemoveListEntry,
        onCheckboxCheckedLabelChanged = viewModel::onCheckboxCheckedLabelChanged,
        onCheckboxUncheckedLabelChanged = viewModel::onCheckboxUncheckedLabelChanged,
        onDefaultValueTextChanged = viewModel::onDefaultValueTextChanged,
        onDefaultValueCheckedChanged = viewModel::onDefaultValueCheckedChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttributeEditScreenContent(
    uiState: AttributeEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onTypeSelected: (AttributeType) -> Unit,
    onListEntryValueChanged: (Long, String) -> Unit,
    onListEntryDefaultToggled: (Long) -> Unit,
    onClearDefaultListEntry: () -> Unit,
    onAddListEntry: () -> Unit,
    onRemoveListEntry: (Long) -> Unit,
    onCheckboxCheckedLabelChanged: (String) -> Unit,
    onCheckboxUncheckedLabelChanged: (String) -> Unit,
    onDefaultValueTextChanged: (String) -> Unit,
    onDefaultValueCheckedChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditing) {
                            R.string.attribute_edit_title
                        } else {
                            R.string.attribute_edit_new_title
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
                    Text(text = stringResource(R.string.attribute_edit_save))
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
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Name
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = onTitleChanged,
                    label = { Text(stringResource(R.string.attribute_edit_name_label)) },
                    isError = uiState.showTitleError,
                    supportingText = if (uiState.showTitleError) {
                        { Text(stringResource(R.string.attribute_edit_name_error)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Type selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.attribute_edit_type_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val types = AttributeType.entries
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        types.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = uiState.type == option,
                                onClick = { onTypeSelected(option) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = types.size,
                                ),
                                icon = {},
                            ) {
                                Text(
                                    text = stringResource(option.labelRes()),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Type-specific values section
                when (uiState.type) {
                    AttributeType.LIST -> {
                        AttributeListEntriesEditor(
                            entries = uiState.listEntries,
                            defaultEntryId = uiState.defaultListEntryId,
                            onValueChanged = onListEntryValueChanged,
                            onDefaultToggled = onListEntryDefaultToggled,
                            onClearDefault = onClearDefaultListEntry,
                            onAddEntry = onAddListEntry,
                            onRemoveEntry = onRemoveListEntry,
                        )
                    }
                    AttributeType.CHECKBOX -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.attribute_edit_checkbox_labels_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedTextField(
                                    value = uiState.checkboxCheckedLabel,
                                    onValueChange = onCheckboxCheckedLabelChanged,
                                    label = {
                                        Text(
                                            text = stringResource(
                                                R.string.attribute_edit_checkbox_checked_label,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    placeholder = {
                                        Text(stringResource(R.string.attribute_checkbox_yes))
                                    },
                                    isError = uiState.showCheckboxLabelsError,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Next,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = uiState.checkboxUncheckedLabel,
                                    onValueChange = onCheckboxUncheckedLabelChanged,
                                    label = {
                                        Text(
                                            text = stringResource(
                                                R.string.attribute_edit_checkbox_unchecked_label,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    placeholder = {
                                        Text(stringResource(R.string.attribute_checkbox_no))
                                    },
                                    isError = uiState.showCheckboxLabelsError,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Done,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (uiState.showCheckboxLabelsError) {
                                        R.string.attribute_edit_checkbox_labels_error
                                    } else {
                                        R.string.attribute_edit_checkbox_labels_supporting
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.showCheckboxLabelsError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    AttributeType.TEXT,
                    AttributeType.NUMBER,
                    -> Unit
                }

                // Default value section
                when (uiState.type) {
                    AttributeType.TEXT -> {
                        OutlinedTextField(
                            value = uiState.defaultValueText,
                            onValueChange = onDefaultValueTextChanged,
                            label = {
                                Text(stringResource(R.string.attribute_edit_default_value_label))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AttributeType.NUMBER -> {
                        OutlinedTextField(
                            value = uiState.defaultValueText,
                            onValueChange = onDefaultValueTextChanged,
                            label = {
                                Text(stringResource(R.string.attribute_edit_default_value_label))
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AttributeType.LIST -> Unit
                    AttributeType.CHECKBOX -> {
                        val yesLabel = stringResource(R.string.attribute_checkbox_yes)
                        val noLabel = stringResource(R.string.attribute_checkbox_no)
                        val hasCustomLabels =
                            uiState.checkboxCheckedLabel.isNotBlank() &&
                                uiState.checkboxUncheckedLabel.isNotBlank()
                        val effectiveCheckedLabel = if (hasCustomLabels) {
                            uiState.checkboxCheckedLabel.trim()
                        } else {
                            yesLabel
                        }
                        val effectiveUncheckedLabel = if (hasCustomLabels) {
                            uiState.checkboxUncheckedLabel.trim()
                        } else {
                            noLabel
                        }
                        val summaryText = if (uiState.defaultValueChecked) {
                            stringResource(
                                R.string.attribute_edit_default_checkbox_checked,
                                effectiveCheckedLabel,
                            )
                        } else {
                            stringResource(
                                R.string.attribute_edit_default_checkbox_unchecked,
                                effectiveUncheckedLabel,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            LabeledSwitchRow(
                                title = stringResource(R.string.attribute_edit_default_value_label),
                                summary = summaryText,
                                checked = uiState.defaultValueChecked,
                                onCheckedChange = onDefaultValueCheckedChanged,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttributeListEntriesEditor(
    entries: List<AttributeListEntryItem>,
    defaultEntryId: Long?,
    onValueChanged: (Long, String) -> Unit,
    onDefaultToggled: (Long) -> Unit,
    onClearDefault: () -> Unit,
    onAddEntry: () -> Unit,
    onRemoveEntry: (Long) -> Unit,
) {
    val defaultRadioDescription = stringResource(R.string.attribute_edit_set_default_value)
    val lastEntryFocusRequester = remember { FocusRequester() }
    var focusLastEntry by remember { mutableStateOf(false) }

    LaunchedEffect(entries.size, focusLastEntry) {
        if (focusLastEntry && entries.isNotEmpty()) {
            focusLastEntry = false
            lastEntryFocusRequester.requestFocus()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.attribute_edit_values_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (defaultEntryId != null) {
                TextButton(
                    onClick = onClearDefault,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(text = stringResource(R.string.attribute_edit_clear_default))
                }
            }
        }

        Text(
            text = stringResource(R.string.attribute_edit_list_values_supporting),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        entries.forEachIndexed { index, entry ->
            key(entry.id) {
                val isSelected = defaultEntryId == entry.id
                val isLast = index == entries.lastIndex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RadioButton(
                        selected = isSelected,
                        enabled = entry.value.isNotBlank() || isSelected,
                        onClick = { onDefaultToggled(entry.id) },
                        modifier = Modifier.semantics {
                            contentDescription = defaultRadioDescription
                        },
                    )
                    OutlinedTextField(
                        value = entry.value,
                        onValueChange = { onValueChanged(entry.id, it) },
                        placeholder = {
                            Text(
                                stringResource(
                                    R.string.attribute_edit_list_entry_placeholder,
                                    index + 1,
                                ),
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (isLast) {
                                    Modifier.focusRequester(lastEntryFocusRequester)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                    IconButton(onClick = { onRemoveEntry(entry.id) }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.attribute_edit_remove_value),
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                focusLastEntry = true
                onAddEntry()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.attribute_edit_add_value))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AttributeEditListPreview() {
    FintozziTheme {
        Surface {
            AttributeEditScreenContent(
                uiState = AttributeEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Fuel type",
                    type = AttributeType.LIST,
                    listEntries = listOf(
                        AttributeListEntryItem(id = 1L, value = "Petrol"),
                        AttributeListEntryItem(id = 2L, value = "Diesel"),
                        AttributeListEntryItem(id = 3L, value = "EV"),
                    ),
                    defaultListEntryId = 1L,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onTypeSelected = {},
                onListEntryValueChanged = { _, _ -> },
                onListEntryDefaultToggled = {},
                onClearDefaultListEntry = {},
                onAddListEntry = {},
                onRemoveListEntry = {},
                onCheckboxCheckedLabelChanged = {},
                onCheckboxUncheckedLabelChanged = {},
                onDefaultValueTextChanged = {},
                onDefaultValueCheckedChanged = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AttributeEditCheckboxPreview() {
    FintozziTheme {
        Surface {
            AttributeEditScreenContent(
                uiState = AttributeEditUiState(
                    isLoading = false,
                    isEditing = false,
                    title = "Receipt",
                    type = AttributeType.CHECKBOX,
                    checkboxCheckedLabel = "Attached",
                    checkboxUncheckedLabel = "Missing",
                    defaultValueChecked = true,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onTypeSelected = {},
                onListEntryValueChanged = { _, _ -> },
                onListEntryDefaultToggled = {},
                onClearDefaultListEntry = {},
                onAddListEntry = {},
                onRemoveListEntry = {},
                onCheckboxCheckedLabelChanged = {},
                onCheckboxUncheckedLabelChanged = {},
                onDefaultValueTextChanged = {},
                onDefaultValueCheckedChanged = {},
            )
        }
    }
}
