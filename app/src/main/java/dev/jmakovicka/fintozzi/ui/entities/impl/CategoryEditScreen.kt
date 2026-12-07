package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Composable
internal fun CategoryEditScreen(
    viewModel: CategoryEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: ((CategoryId) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved, uiState.savedCategoryId) {
        if (uiState.isSaved) {
            val savedId = uiState.savedCategoryId
            if (savedId != null && onSaved != null) {
                onSaved(savedId)
            } else {
                onNavigateBack()
            }
        }
    }

    CategoryEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onParentSelected = viewModel::onParentSelected,
        onTypeSelected = viewModel::onTypeSelected,
        onAddAttribute = viewModel::onAddAttribute,
        onRemoveAttribute = viewModel::onRemoveAttribute,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CategoryEditScreenContent(
    uiState: CategoryEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onParentSelected: (CategoryId?) -> Unit,
    onTypeSelected: (CategoryType) -> Unit,
    onAddAttribute: (AttributeId) -> Unit,
    onRemoveAttribute: (AttributeId) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showParentPicker by remember { mutableStateOf(false) }
    var showAttributePicker by remember { mutableStateOf(false) }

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
                            R.string.category_edit_title
                        } else {
                            R.string.category_edit_new_title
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
                    Text(text = stringResource(R.string.category_edit_save))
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
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Title
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = onTitleChanged,
                    label = { Text(stringResource(R.string.category_edit_name_label)) },
                    isError = uiState.showTitleError,
                    supportingText = if (uiState.showTitleError) {
                        { Text(stringResource(R.string.category_edit_name_error)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Parent category selector
                EntitySelectorField(
                    label = stringResource(R.string.category_edit_parent_label),
                    value = uiState.parentPath ?: stringResource(R.string.category_edit_parent_none),
                    onClick = { showParentPicker = true },
                    leadingContent = if (uiState.parentId != null) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(categoryTypeColor(uiState.type)),
                            )
                        }
                    } else {
                        {
                            Icon(
                                imageVector = Icons.Default.Category,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    isPlaceholder = uiState.parentId == null,
                    enabled = uiState.selectableParents.isNotEmpty() || uiState.parentId != null,
                    onClear = if (uiState.parentId != null) {
                        { onParentSelected(null) }
                    } else {
                        null
                    },
                )

                // Type selector (Expense / Income)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.category_edit_type_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val types = CategoryType.entries
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        types.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = uiState.type == option,
                                onClick = { onTypeSelected(option) },
                                enabled = !uiState.isTypeInherited,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = types.size,
                                ),
                                icon = {},
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(categoryTypeColor(option)),
                                    )
                                    Text(
                                        text = categoryTypeLabel(option),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (uiState.isTypeInherited) {
                        Text(
                            text = stringResource(R.string.category_edit_type_inherited_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    } else if (uiState.hasSubcategories) {
                        Text(
                            text = stringResource(R.string.category_edit_type_propagates_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                // Direct attributes assignment (links to existing attributes only)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.category_edit_attributes_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (uiState.availableAttributesToAdd.isNotEmpty()) {
                            TextButton(onClick = { showAttributePicker = true }) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text(text = stringResource(R.string.category_edit_attributes_add))
                            }
                        }
                    }

                    val assigned = uiState.assignedAttributes
                    if (assigned.isEmpty()) {
                        Text(
                            text = stringResource(
                                if (uiState.allAttributes.isEmpty()) {
                                    R.string.category_edit_attributes_none_available
                                } else {
                                    R.string.category_edit_attributes_empty
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            assigned.forEach { attribute ->
                                val title = attribute.displayTitle()
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveAttribute(attribute.id) },
                                    label = {
                                        Text(
                                            text = title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(
                                                R.string.category_edit_attributes_remove,
                                                title,
                                            ),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // Read-only inherited attributes from parent / ancestors
                if (uiState.inheritedAttributes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.category_edit_parent_attributes_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uiState.inheritedAttributes.forEach { attribute ->
                                val title = attribute.displayTitle()
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = "$title · ${stringResource(attribute.type.labelRes())}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showParentPicker) {
        ParentCategoryPickerSheet(
            categories = uiState.selectableParents,
            selectedParentId = uiState.parentId,
            onSelect = { selected ->
                showParentPicker = false
                onParentSelected(selected)
            },
            onDismiss = { showParentPicker = false },
        )
    }

    if (showAttributePicker) {
        CategoryAttributePickerSheet(
            attributes = uiState.availableAttributesToAdd,
            onSelect = { attributeId ->
                showAttributePicker = false
                onAddAttribute(attributeId)
            },
            onDismiss = { showAttributePicker = false },
        )
    }
}

@Composable
private fun ParentCategoryPickerSheet(
    categories: List<CategoryTreeNode>,
    selectedParentId: CategoryId?,
    onSelect: (CategoryId?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(categories, query) {
        FuzzySearchMatcher.filterAndRank(
            items = categories,
            query = query,
            primaryText = { it.category.title },
            secondaryText = { node -> node.displayTitle.takeIf { it != node.category.title } },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.category_edit_parent_picker_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )
            HorizontalDivider(thickness = Dp.Hairline)

            if (query.isNotBlank() && filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.category_edit_parent_picker_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    if (query.isBlank()) {
                        item(key = "parent_none") {
                            val isNoneSelected = selectedParentId == null
                            ListItem(
                                onClick = { onSelect(null) },
                                trailingContent = if (isNoneSelected) {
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
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            ) {
                                Text(
                                    text = stringResource(R.string.category_edit_parent_none),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (isNoneSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }

                    items(filtered, key = { it.category.id.value }) { node ->
                        val isSelected = node.category.id == selectedParentId
                        val indent = (minOf(node.depth, 5) * 16).dp
                        val typeColor = categoryTypeColor(node.category.type)
                        ListItem(
                            onClick = { onSelect(node.category.id) },
                            leadingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (query.isBlank() && node.depth > 0) {
                                        Spacer(modifier = Modifier.size(width = indent, height = 1.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(typeColor),
                                    )
                                }
                            },
                            supportingContent = if (node.depth == 0) {
                                {
                                    Text(
                                        text = categoryTypeLabel(node.category.type),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            } else {
                                null
                            },
                            trailingContent = if (isSelected) {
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
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = if (query.isBlank()) node.category.title else node.displayTitle,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryAttributePickerSheet(
    attributes: List<Attribute>,
    onSelect: (AttributeId) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(attributes, query) {
        FuzzySearchMatcher.filterAndRank(
            items = attributes,
            query = query,
            primaryText = { it.title.orEmpty() },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.category_edit_attributes_picker_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (attributes.size > 5) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.category_edit_attributes_picker_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                ) {
                    items(filtered, key = { it.id.value }) { attribute ->
                        val title = attribute.displayTitle()
                        ListItem(
                            onClick = { onSelect(attribute.id) },
                            leadingContent = {
                                Icon(
                                    imageVector = attribute.type.icon(),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            supportingContent = {
                                Text(text = stringResource(attribute.type.labelRes()))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CategoryEditSubcategoryPreview() {
    val attrReceipt = Attribute(id = AttributeId(1L), type = AttributeType.CHECKBOX, title = "Receipt")
    val attrFuel = Attribute(id = AttributeId(2L), type = AttributeType.LIST, title = "Fuel type")
    val attrOdometer = Attribute(id = AttributeId(3L), type = AttributeType.NUMBER, title = "Odometer")

    FintozziTheme {
        Surface {
            CategoryEditScreenContent(
                uiState = CategoryEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Fuel",
                    parentId = CategoryId(10L),
                    parentPath = "Transport › Car",
                    type = CategoryType.EXPENSE,
                    selectableParents = listOf(
                        CategoryTreeNode(
                            category = Category(id = CategoryId(10L), title = "Car", type = CategoryType.EXPENSE),
                            depth = 0,
                        ),
                    ),
                    allAttributes = listOf(attrReceipt, attrFuel, attrOdometer),
                    assignedAttributeIds = listOf(attrFuel.id),
                    inheritedAttributes = listOf(attrOdometer),
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onParentSelected = {},
                onTypeSelected = {},
                onAddAttribute = {},
                onRemoveAttribute = {},
            )
        }
    }
}
