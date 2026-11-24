package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

internal enum class EntityMenuItem(
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
) {
    CURRENCIES(
        titleRes = R.string.entity_currencies_title,
        descriptionRes = R.string.entity_currencies_description,
        icon = Icons.Default.Payments,
    ),
    EXCHANGE_RATES(
        titleRes = R.string.entity_exchange_rates_title,
        descriptionRes = R.string.entity_exchange_rates_description,
        icon = Icons.Default.CurrencyExchange,
    ),
    CATEGORIES(
        titleRes = R.string.entity_categories_title,
        descriptionRes = R.string.entity_categories_description,
        icon = Icons.Default.Category,
    ),
    ATTRIBUTES(
        titleRes = R.string.entity_attributes_title,
        descriptionRes = R.string.entity_attributes_description,
        icon = Icons.Default.Tune,
    ),
    PAYEES(
        titleRes = R.string.entity_payees_title,
        descriptionRes = R.string.entity_payees_description,
        icon = Icons.Default.Person,
    ),
    PROJECTS(
        titleRes = R.string.entity_projects_title,
        descriptionRes = R.string.entity_projects_description,
        icon = Icons.Default.Folder,
    ),
    LOCATIONS(
        titleRes = R.string.entity_locations_title,
        descriptionRes = R.string.entity_locations_description,
        icon = Icons.Default.LocationOn,
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntitiesScreen(
    onNavigateBack: () -> Unit,
    onEntityClick: (EntityMenuItem) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                    text = stringResource(R.string.entities_title),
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

        val entries = EntityMenuItem.entries
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(
                items = entries,
                key = { _, item -> item.name },
            ) { index, item ->
                ListItem(
                    onClick = { onEntityClick(item) },
                    leadingContent = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(item.descriptionRes))
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(item.titleRes))
                }
                if (index < entries.lastIndex) {
                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EntitiesScreenPreview() {
    FintozziTheme {
        Surface {
            EntitiesScreen(
                onNavigateBack = {},
                onEntityClick = {},
            )
        }
    }
}
