package dev.jmakovicka.fintozzi.ui.entities.impl

import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.formattedAliasesSummary
import dev.jmakovicka.fintozzi.db.entities.searchableAliasText
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal fun Payee.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

@HiltViewModel
internal class PayeeListViewModel @Inject constructor(
    payeeRepository: PayeeRepository,
) : BaseSimpleEntityListViewModel(
    itemsFlow = payeeRepository.observeAllWithUsage().map { items ->
        items.map { item ->
            SimpleEntityListItem(
                id = item.payee.id.value,
                title = item.payee.displayTitle(),
                isActive = item.payee.isActive,
                transactionCount = item.transactionCount,
                secondaryText = item.payee.formattedAliasesSummary(),
                searchKeywords = item.payee.searchableAliasText(),
            )
        }
    },
    setItemActive = { id, isActive ->
        payeeRepository.setActive(payeeId = PayeeId(id), isActive = isActive)
    },
    deleteItem = { id ->
        payeeRepository.deletePayee(PayeeId(id))
    },
    deleteUnusedItems = {
        payeeRepository.deleteOrphanPayees()
    },
    mergeItems = { keepId, mergeIds, includeMergedTitlesAsAliases ->
        payeeRepository.mergePayees(
            keepPayeeId = PayeeId(keepId),
            mergePayeeIds = mergeIds.map(::PayeeId),
            includeMergedTitlesAsAliases = includeMergedTitlesAsAliases,
        ).mergedPayeeCount
    },
)
