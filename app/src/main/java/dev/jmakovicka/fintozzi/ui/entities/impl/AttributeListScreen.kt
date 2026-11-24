package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.attribute.AttributeValueCodec
import dev.jmakovicka.fintozzi.db.dao.AttributeWithUsage
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@StringRes
internal fun AttributeType.labelRes(): Int = when (this) {
    AttributeType.TEXT -> R.string.attribute_type_text
    AttributeType.NUMBER -> R.string.attribute_type_number
    AttributeType.LIST -> R.string.attribute_type_list
    AttributeType.CHECKBOX -> R.string.attribute_type_checkbox
}

internal fun AttributeType.icon(): ImageVector = when (this) {
    AttributeType.TEXT -> Icons.AutoMirrored.Filled.ShortText
    AttributeType.NUMBER -> Icons.Default.Tag
    AttributeType.LIST -> Icons.AutoMirrored.Filled.FormatListBulleted
    AttributeType.CHECKBOX -> Icons.Default.CheckBox
}

internal fun Attribute.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

@Composable
internal fun AttributeListScreen(
    onNavigateBack: () -> Unit,
    onAddAttribute: () -> Unit,
    onEditAttribute: (AttributeId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AttributeListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AttributeListScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onAddAttribute = onAddAttribute,
        onEditAttribute = onEditAttribute,
        onDeleteAttribute = viewModel::deleteAttribute,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttributeListScreenContent(
    uiState: AttributeListUiState,
    onNavigateBack: () -> Unit,
    onAddAttribute: () -> Unit,
    onEditAttribute: (AttributeId) -> Unit,
    onDeleteAttribute: (AttributeId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)

    var selectedForSheet by remember { mutableStateOf<AttributeWithUsage?>(null) }
    var pendingDelete by remember { mutableStateOf<AttributeWithUsage?>(null) }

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
                    text = stringResource(R.string.attributes_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(bottomBarVisibility.nestedScrollConnection),
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.attributes.isEmpty() -> {
                    EmptyAttributesState(modifier = Modifier.fillMaxSize())
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.attributes,
                            key = { _, item -> item.attribute.id.value },
                        ) { index, item ->
                            AttributeListRow(
                                item = item,
                                onClick = { selectedForSheet = item },
                            )
                            if (index < uiState.attributes.lastIndex) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }

            FloatingBottomBar(
                visible = bottomBarVisibility.isVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                trailingContent = {
                    FloatingActionButton(onClick = onAddAttribute) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.attribute_add),
                        )
                    }
                },
            )
        }
    }

    selectedForSheet?.let { item ->
        AttributeActionsBottomSheet(
            item = item,
            onDismiss = { selectedForSheet = null },
            onEdit = {
                selectedForSheet = null
                onEditAttribute(item.attribute.id)
            },
            onDelete = {
                selectedForSheet = null
                pendingDelete = item
            },
        )
    }

    pendingDelete?.let { item ->
        val usageSummary = formatUsageSummary(item.categoryCount, item.transactionCount)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.attribute_delete_confirm_title)) },
            text = {
                Text(
                    if (usageSummary != null) {
                        stringResource(
                            R.string.attribute_delete_confirm_message_used,
                            item.attribute.displayTitle(),
                            usageSummary,
                        )
                    } else {
                        stringResource(
                            R.string.attribute_delete_confirm_message,
                            item.attribute.displayTitle(),
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteAttribute(item.attribute.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun AttributeTypeBadge(
    type: AttributeType,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = type.icon(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun AttributeListRow(
    item: AttributeWithUsage,
    onClick: () -> Unit,
) {
    val attribute = item.attribute
    val yesLabel = stringResource(R.string.attribute_checkbox_yes)
    val noLabel = stringResource(R.string.attribute_checkbox_no)
    val defaultValueText = remember(attribute, yesLabel, noLabel) {
        AttributeValueCodec.formatDefaultValueForDisplay(
            attribute = attribute,
            yesLabel = yesLabel,
            noLabel = noLabel,
        )
    }

    val typeLabel = stringResource(attribute.type.labelRes())
    val subtitle = buildList {
        add(typeLabel)
        when (attribute.type) {
            AttributeType.LIST -> {
                val count = AttributeValueCodec.parseListOptions(attribute.listValues).size
                if (count > 0) {
                    add(pluralStringResource(R.plurals.attribute_list_values_count, count, count))
                }
            }
            AttributeType.CHECKBOX -> {
                val (checkedLabel, uncheckedLabel) =
                    AttributeValueCodec.parseCheckboxLabels(attribute.listValues)
                if (checkedLabel.isNotEmpty() && uncheckedLabel.isNotEmpty()) {
                    add("$checkedLabel / $uncheckedLabel")
                }
            }
            AttributeType.TEXT,
            AttributeType.NUMBER,
            -> Unit
        }
        if (item.categoryCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.attribute_usage_categories,
                    item.categoryCount,
                    item.categoryCount,
                ),
            )
        }
    }.joinToString(" · ")

    ListItem(
        onClick = onClick,
        leadingContent = {
            AttributeTypeBadge(type = attribute.type)
        },
        supportingContent = {
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = if (defaultValueText != null) {
            {
                Text(
                    text = defaultValueText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            null
        },
    ) {
        Text(
            text = attribute.displayTitle(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AttributeActionsBottomSheet(
    item: AttributeWithUsage,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val attribute = item.attribute
    val yesLabel = stringResource(R.string.attribute_checkbox_yes)
    val noLabel = stringResource(R.string.attribute_checkbox_no)
    val defaultValueText = remember(attribute, yesLabel, noLabel) {
        AttributeValueCodec.formatDefaultValueForDisplay(
            attribute = attribute,
            yesLabel = yesLabel,
            noLabel = noLabel,
        )
    }
    val valuesSummary = remember(attribute.type, attribute.listValues) {
        when (attribute.type) {
            AttributeType.LIST -> AttributeValueCodec.parseListOptions(attribute.listValues)
                .takeIf(List<String>::isNotEmpty)
                ?.joinToString(", ")
            AttributeType.CHECKBOX -> {
                val (checkedLabel, uncheckedLabel) =
                    AttributeValueCodec.parseCheckboxLabels(attribute.listValues)
                if (checkedLabel.isNotEmpty() && uncheckedLabel.isNotEmpty()) {
                    "$checkedLabel / $uncheckedLabel"
                } else {
                    null
                }
            }
            AttributeType.TEXT,
            AttributeType.NUMBER,
            -> null
        }
    }
    val usageSummary = formatUsageSummary(item.categoryCount, item.transactionCount)

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AttributeTypeBadge(type = attribute.type)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attribute.displayTitle(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(stringResource(attribute.type.labelRes()))
                            if (defaultValueText != null) {
                                append(" · ")
                                append(stringResource(R.string.attribute_default_prefix, defaultValueText))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (valuesSummary != null || usageSummary != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (valuesSummary != null) {
                        Text(
                            text = "${stringResource(R.string.attribute_values_summary_label)}: $valuesSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (usageSummary != null) {
                        Text(
                            text = "${stringResource(R.string.attribute_usage_label)}: $usageSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                labelRes = R.string.attribute_action_edit,
                icon = Icons.Default.Edit,
                onClick = onEdit,
            )
            SheetActionItem(
                labelRes = R.string.attribute_action_delete,
                icon = Icons.Default.Delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

@Composable
private fun formatUsageSummary(
    categoryCount: Int,
    transactionCount: Int,
): String? {
    val parts = buildList {
        if (categoryCount > 0) {
            add(pluralStringResource(R.plurals.attribute_usage_categories, categoryCount, categoryCount))
        }
        if (transactionCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.attribute_usage_transactions,
                    transactionCount,
                    transactionCount,
                ),
            )
        }
    }
    return parts.takeIf(List<String>::isNotEmpty)?.joinToString(", ")
}

@Composable
private fun EmptyAttributesState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.attribute_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.attribute_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AttributeListScreenPreview() {
    val sample = listOf(
        AttributeWithUsage(
            attribute = Attribute(
                id = AttributeId(1L),
                type = AttributeType.NUMBER,
                title = "Odometer",
                defaultValue = null,
            ),
            categoryCount = 1,
            transactionCount = 12,
        ),
        AttributeWithUsage(
            attribute = Attribute(
                id = AttributeId(2L),
                type = AttributeType.LIST,
                title = "Fuel type",
                listValues = "Petrol;Diesel;EV",
                defaultValue = "Petrol",
            ),
            categoryCount = 1,
            transactionCount = 8,
        ),
        AttributeWithUsage(
            attribute = Attribute(
                id = AttributeId(3L),
                type = AttributeType.CHECKBOX,
                title = "Receipt",
                listValues = "Attached;Missing",
                defaultValue = "true",
            ),
            categoryCount = 3,
            transactionCount = 24,
        ),
        AttributeWithUsage(
            attribute = Attribute(
                id = AttributeId(4L),
                type = AttributeType.TEXT,
                title = "Order reference",
                defaultValue = "INV-",
            ),
            categoryCount = 0,
            transactionCount = 0,
        ),
    )
    FintozziTheme {
        Surface {
            AttributeListScreenContent(
                uiState = AttributeListUiState(isLoading = false, attributes = sample),
                onNavigateBack = {},
                onAddAttribute = {},
                onEditAttribute = {},
                onDeleteAttribute = {},
            )
        }
    }
}
