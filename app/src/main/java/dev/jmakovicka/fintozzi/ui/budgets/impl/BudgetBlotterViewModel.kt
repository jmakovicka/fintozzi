package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.BudgetBlotterTransactionItem
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Instant

@Immutable
internal data class BudgetBlotterRowUiModel(
    val key: String,
    val transactionId: TransactionId,
    val title: String?,
    val subtitle: String?,
    val accountLabel: String,
    val isTransfer: Boolean,
    val isSplitChild: Boolean,
    val status: TransactionStatus,
    val datetime: Instant,
    val formattedAmount: String,
    val amountSign: AmountSign,
)

@Immutable
internal data class BudgetBlotterUiState(
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    val budget: BudgetListItemUiModel? = null,
    val preselectedAccountId: AccountId? = null,
    val transactions: List<BudgetBlotterRowUiModel> = emptyList(),
)

@HiltViewModel(assistedFactory = BudgetBlotterViewModel.Factory::class)
internal class BudgetBlotterViewModel @AssistedInject constructor(
    @Assisted private val budgetId: Long,
    budgetRepository: BudgetRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(budgetId: Long): BudgetBlotterViewModel
    }

    val uiState: StateFlow<BudgetBlotterUiState> = budgetRepository
        .observeBudgetBlotter(BudgetId(budgetId))
        .map { data ->
            if (data == null) {
                BudgetBlotterUiState(
                    isLoading = false,
                    notFound = true,
                )
            } else {
                val currency = data.computed.effectiveCurrency
                BudgetBlotterUiState(
                    isLoading = false,
                    notFound = false,
                    budget = data.computed.toUiModel(),
                    preselectedAccountId = data.computed.targetAccount?.id,
                    transactions = data.transactions.map {
                        it.toRowUiModel(currency, data.categoryDisplayNames, data.tagsById)
                    },
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BudgetBlotterUiState(),
        )
}

private fun BudgetBlotterTransactionItem.toRowUiModel(
    currency: Currency?,
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
): BudgetBlotterRowUiModel {
    val tx = entry.transaction
    val isTransfer = tx.toAccountId != null
    val accountLabel = if (isTransfer && entry.toAccount != null) {
        BlotterFormatting.formatTransferTitle(entry.fromAccount.title, entry.toAccount.title)
    } else {
        entry.fromAccount.title
    }
    val resolvedCategory = tx.categoryId?.let { categoryDisplayNames[it] } ?: entry.category?.title
    val categoryTitle = resolvedCategory?.trim()?.takeIf(String::isNotEmpty)
    val payeeTitle = entry.payeeTitle?.trim()?.takeIf(String::isNotEmpty)
    val note = tx.note?.trim()?.takeIf(String::isNotEmpty)
    val tagTitles = entry.tagIds
        .mapNotNull { tagsById[it]?.title?.trim()?.takeIf(String::isNotEmpty) }
        .distinct()
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
        .joinToString(", ")
        .takeIf(String::isNotEmpty)

    val title = when {
        payeeTitle != null -> payeeTitle
        categoryTitle != null -> categoryTitle
        note != null -> note
        else -> null
    }

    val subtitleParts = buildList {
        if (categoryTitle != null && categoryTitle != title) add(categoryTitle)
        if (tagTitles != null) add(tagTitles)
        if (note != null && note != title) add(note)
    }

    return BudgetBlotterRowUiModel(
        key = "${tx.id.value}_${if (isIncomingLeg) "in" else "out"}",
        transactionId = tx.id,
        title = title,
        subtitle = subtitleParts.joinToString(" · ").takeIf(String::isNotEmpty),
        accountLabel = accountLabel,
        isTransfer = isTransfer,
        isSplitChild = tx.parentId != null,
        status = tx.status,
        datetime = tx.datetime,
        formattedAmount = MoneyFormatter.formatAmount(budgetSignedAmount, currency, addPlus = true),
        amountSign = AmountSign.of(budgetSignedAmount),
    )
}
