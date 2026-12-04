package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.ui.blotter.api.FilteredBlotterNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.ActiveNotificationsNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.AttributeEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.AttributeListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.CategoryEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.CategoryListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.EntitiesNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.ExchangeRateEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.ExchangeRateListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.NotificationTemplateEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.NotificationTemplateListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.PayeeEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.PayeeListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.TagEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.TagListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.entitiesEntryBuilder(
    navigator: Navigator,
) {
    entry<EntitiesNavKey> {
        EntitiesScreen(
            onNavigateBack = navigator::navigateBack,
            onEntityClick = { item ->
                when (item) {
                    EntityMenuItem.CURRENCIES -> navigator.navigate(CurrencyListNavKey)
                    EntityMenuItem.EXCHANGE_RATES -> navigator.navigate(ExchangeRateListNavKey)
                    EntityMenuItem.CATEGORIES -> navigator.navigate(CategoryListNavKey)
                    EntityMenuItem.ATTRIBUTES -> navigator.navigate(AttributeListNavKey)
                    EntityMenuItem.PAYEES -> navigator.navigate(PayeeListNavKey)
                    EntityMenuItem.TAGS -> navigator.navigate(TagListNavKey)
                    EntityMenuItem.NOTIFICATION_TEMPLATES -> navigator.navigate(NotificationTemplateListNavKey)
                }
            },
        )
    }
    entry<CurrencyListNavKey> {
        CurrencyListScreen(
            onNavigateBack = navigator::navigateBack,
            onCreateCustomCurrency = {
                navigator.navigate(CurrencyEditNavKey(currencyId = null))
            },
            onEditCurrency = { currencyId ->
                navigator.navigate(CurrencyEditNavKey(currencyId = currencyId.value))
            },
        )
    }
    entry<CurrencyEditNavKey> { key ->
        val viewModel = hiltViewModel<CurrencyEditViewModel, CurrencyEditViewModel.Factory>(
            creationCallback = { factory -> factory.create(currencyId = key.currencyId) },
        )
        CurrencyEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<ExchangeRateListNavKey> {
        ExchangeRateListScreen(
            onNavigateBack = navigator::navigateBack,
            onManageCurrencies = { navigator.navigate(CurrencyListNavKey) },
            onAddRate = { fromId, toId ->
                navigator.navigate(
                    ExchangeRateEditNavKey(
                        fromCurrencyId = fromId.value,
                        toCurrencyId = toId.value,
                        rateDateIso = null,
                    ),
                )
            },
            onEditRate = { fromId, toId, rateDate ->
                navigator.navigate(
                    ExchangeRateEditNavKey(
                        fromCurrencyId = fromId.value,
                        toCurrencyId = toId.value,
                        rateDateIso = rateDate.toString(),
                    ),
                )
            },
        )
    }
    entry<ExchangeRateEditNavKey> { key ->
        val viewModel = hiltViewModel<ExchangeRateEditViewModel, ExchangeRateEditViewModel.Factory>(
            creationCallback = { factory ->
                factory.create(
                    fromCurrencyId = key.fromCurrencyId,
                    toCurrencyId = key.toCurrencyId,
                    rateDateIso = key.rateDateIso,
                )
            },
        )
        ExchangeRateEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<CategoryListNavKey> {
        CategoryListScreen(
            onNavigateBack = navigator::navigateBack,
            onAddCategory = { parentId ->
                navigator.navigate(
                    CategoryEditNavKey(
                        categoryId = null,
                        initialParentId = parentId?.value,
                    ),
                )
            },
            onEditCategory = { categoryId ->
                navigator.navigate(
                    CategoryEditNavKey(
                        categoryId = categoryId.value,
                        initialParentId = null,
                    ),
                )
            },
        )
    }
    entry<CategoryEditNavKey> { key ->
        val viewModel = hiltViewModel<CategoryEditViewModel, CategoryEditViewModel.Factory>(
            creationCallback = { factory ->
                factory.create(
                    categoryId = key.categoryId,
                    initialParentId = key.initialParentId,
                    initialType = key.initialType,
                    initialTitle = key.initialTitle,
                )
            },
        )
        CategoryEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
            onSaved = { savedId ->
                key.resultKey?.let { resultKey ->
                    navigator.setResult(resultKey, savedId.value)
                }
                navigator.navigateBack()
            },
        )
    }
    entry<AttributeListNavKey> {
        AttributeListScreen(
            onNavigateBack = navigator::navigateBack,
            onAddAttribute = {
                navigator.navigate(AttributeEditNavKey(attributeId = null))
            },
            onEditAttribute = { attributeId ->
                navigator.navigate(AttributeEditNavKey(attributeId = attributeId.value))
            },
        )
    }
    entry<AttributeEditNavKey> { key ->
        val viewModel = hiltViewModel<AttributeEditViewModel, AttributeEditViewModel.Factory>(
            creationCallback = { factory -> factory.create(attributeId = key.attributeId) },
        )
        AttributeEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<PayeeListNavKey> {
        PayeeListScreen(
            onNavigateBack = navigator::navigateBack,
            onAddPayee = {
                navigator.navigate(PayeeEditNavKey(payeeId = null))
            },
            onEditPayee = { payeeId ->
                navigator.navigate(PayeeEditNavKey(payeeId = payeeId.value))
            },
            onViewTransactions = { payeeId, title ->
                navigator.navigate(
                    FilteredBlotterNavKey.from(
                        criteria = BlotterFilterCriteria(payeeIds = setOf(payeeId)),
                        title = title,
                    ),
                )
            },
        )
    }
    entry<PayeeEditNavKey> { key ->
        val viewModel = hiltViewModel<PayeeEditViewModel, PayeeEditViewModel.Factory>(
            creationCallback = { factory ->
                factory.create(
                    payeeId = key.payeeId,
                    initialTitle = key.initialTitle,
                )
            },
        )
        PayeeEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
            onSaved = { savedId ->
                key.resultKey?.let { resultKey ->
                    navigator.setResult(resultKey, savedId.value)
                }
                navigator.navigateBack()
            },
        )
    }
    entry<TagListNavKey> {
        TagListScreen(
            onNavigateBack = navigator::navigateBack,
            onAddTag = {
                navigator.navigate(TagEditNavKey(tagId = null))
            },
            onEditTag = { tagId ->
                navigator.navigate(TagEditNavKey(tagId = tagId.value))
            },
            onViewTransactions = { tagId, title ->
                navigator.navigate(
                    FilteredBlotterNavKey.from(
                        criteria = BlotterFilterCriteria(tagIds = setOf(tagId)),
                        title = title,
                    ),
                )
            },
        )
    }
    entry<TagEditNavKey> { key ->
        val viewModel = hiltViewModel<TagEditViewModel, TagEditViewModel.Factory>(
            creationCallback = { factory -> factory.create(tagId = key.tagId) },
        )
        TagEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<NotificationTemplateListNavKey> {
        NotificationTemplateListScreen(
            onNavigateBack = navigator::navigateBack,
            onAddTemplate = {
                navigator.navigate(NotificationTemplateEditNavKey())
            },
            onEditTemplate = { templateId ->
                navigator.navigate(NotificationTemplateEditNavKey(templateId = templateId.value))
            },
            onOpenActiveNotifications = {
                navigator.navigate(ActiveNotificationsNavKey)
            },
        )
    }
    entry<NotificationTemplateEditNavKey> { key ->
        val viewModel = hiltViewModel<NotificationTemplateEditViewModel, NotificationTemplateEditViewModel.Factory>(
            creationCallback = { factory ->
                factory.create(
                    templateId = key.templateId,
                    initialSender = key.initialSender,
                    initialSampleBody = key.initialSampleBody,
                    initialMatchGroupSummary = key.initialMatchGroupSummary,
                )
            },
        )
        NotificationTemplateEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<ActiveNotificationsNavKey> {
        ActiveNotificationsScreen(
            onNavigateBack = navigator::navigateBack,
            onCreateTemplate = { notification ->
                navigator.navigate(
                    NotificationTemplateEditNavKey(
                        templateId = null,
                        initialSender = notification.packageName,
                        initialSampleBody = notification.body,
                        initialMatchGroupSummary = notification.isGroupSummary,
                    ),
                )
            },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object EntitiesModule {

    @IntoSet
    @Provides
    fun provideEntitiesEntryBuilder(): EntryProviderInstaller = { navigator ->
        entitiesEntryBuilder(navigator)
    }
}
