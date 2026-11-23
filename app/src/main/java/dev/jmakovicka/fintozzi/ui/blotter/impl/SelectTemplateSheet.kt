package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectTemplateBottomSheet(
    templates: List<BlotterTemplateUiModel>,
    onSelectTemplate: (templateId: TransactionId, editAfterCreation: Boolean) -> Unit,
    onEditTemplate: (TransactionId) -> Unit,
    onCreateTemplate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        SelectTemplateSheetContent(
            templates = templates,
            onSelectTemplate = onSelectTemplate,
            onEditTemplate = onEditTemplate,
            onCreateTemplate = onCreateTemplate,
        )
    }
}

@Composable
internal fun SelectTemplateSheetContent(
    templates: List<BlotterTemplateUiModel>,
    onSelectTemplate: (templateId: TransactionId, editAfterCreation: Boolean) -> Unit,
    onEditTemplate: (TransactionId) -> Unit,
    onCreateTemplate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val filteredTemplates = remember(templates, query) {
        FuzzySearchMatcher.filterAndRank(
            items = templates,
            query = query,
            primaryText = { it.name },
            secondaryText = { it.searchMetadata },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.blotter_new_from_template),
                style = MaterialTheme.typography.titleMedium.increaseFontSize(),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onCreateTemplate) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = stringResource(R.string.blotter_template_new))
            }
        }

        if (templates.isNotEmpty()) {
            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )
            Text(
                text = stringResource(R.string.blotter_template_picker_hint),
                style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 4.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        when {
            templates.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.blotter_templates_empty_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.blotter_templates_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(onClick = onCreateTemplate) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.transaction_edit_new_template_title))
                    }
                }
            }
            filteredTemplates.isEmpty() -> {
                Text(
                    text = stringResource(R.string.blotter_templates_no_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    itemsIndexed(
                        items = filteredTemplates,
                        key = { _, item -> item.id.value },
                    ) { index, template ->
                        BlotterTemplateRow(
                            template = template,
                            onClick = { onSelectTemplate(template.id, false) },
                            onLongClick = { onSelectTemplate(template.id, true) },
                            onEditClick = { onEditTemplate(template.id) },
                        )
                        if (index < filteredTemplates.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlotterTemplateRow(
    template: BlotterTemplateUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val fallbackName = when (template.kind) {
        BlotterEntryKind.TRANSFER -> stringResource(R.string.blotter_transfer)
        BlotterEntryKind.SPLIT -> stringResource(R.string.blotter_split_transaction)
        else -> stringResource(R.string.blotter_transaction)
    }
    val displayTitle = template.name.ifBlank { fallbackName }
    val kindColor = entryKindIconColor(template.kind)
    val kindIcon = template.kind.icon() ?: Icons.Default.Bookmarks

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(kindColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = kindIcon,
                contentDescription = null,
                tint = kindColor,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (template.subtitle != null) {
                Text(
                    text = template.subtitle,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text = template.formattedAmount,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = blotterAmountColor(template.amountTone),
            maxLines = 1,
            softWrap = false,
        )

        IconButton(onClick = onEditClick) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = stringResource(R.string.transaction_edit_template_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private val previewTemplates = listOf(
    BlotterTemplateUiModel(
        id = TransactionId(1),
        name = "Monthly Rent",
        subtitle = "Main Checking · Housing · Landlord",
        kind = BlotterEntryKind.EXPENSE,
        formattedAmount = "-1 200.00 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        isZeroAmount = false,
        searchMetadata = "Main Checking Housing Landlord",
    ),
    BlotterTemplateUiModel(
        id = TransactionId(2),
        name = "Weekly Groceries",
        subtitle = "Main Checking · Groceries",
        kind = BlotterEntryKind.EXPENSE,
        formattedAmount = "0.00 €",
        amountTone = BlotterAmountTone.ZERO,
        isZeroAmount = true,
        searchMetadata = "Main Checking Groceries",
    ),
    BlotterTemplateUiModel(
        id = TransactionId(3),
        name = "Savings Transfer",
        subtitle = "Main Checking → Savings",
        kind = BlotterEntryKind.TRANSFER,
        formattedAmount = "500.00 €",
        amountTone = BlotterAmountTone.TRANSFER,
        isZeroAmount = false,
        searchMetadata = "Main Checking Savings",
    ),
    BlotterTemplateUiModel(
        id = TransactionId(4),
        name = "Monthly Paycheck",
        subtitle = "Main Checking · Salary · Acme Corp",
        kind = BlotterEntryKind.INCOME,
        formattedAmount = "+3 500.00 €",
        amountTone = BlotterAmountTone.POSITIVE,
        isZeroAmount = false,
        searchMetadata = "Main Checking Salary Acme Corp",
    ),
)

@Preview(name = "Select Template Sheet", showBackground = true)
@Composable
private fun SelectTemplateSheetPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            SelectTemplateSheetContent(
                templates = previewTemplates,
                onSelectTemplate = { _, _ -> },
                onEditTemplate = {},
                onCreateTemplate = {},
            )
        }
    }
}

@Preview(name = "Select Template Sheet Empty", showBackground = true)
@Composable
private fun SelectTemplateSheetEmptyPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            SelectTemplateSheetContent(
                templates = emptyList(),
                onSelectTemplate = { _, _ -> },
                onEditTemplate = {},
                onCreateTemplate = {},
            )
        }
    }
}
