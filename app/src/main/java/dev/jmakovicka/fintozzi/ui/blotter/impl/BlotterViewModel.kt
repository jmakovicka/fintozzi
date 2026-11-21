package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.BlotterTotalResult
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.time.Instant

internal enum class BlotterEntryKind {
    INCOME,
    EXPENSE,
    TRANSFER,
    SPLIT,
    NEUTRAL,
}

internal enum class BlotterAmountTone {
    POSITIVE,
    NEGATIVE,
    ZERO,
    TRANSFER;

    companion object {
        fun ofAmount(amount: Long): BlotterAmountTone = when {
            amount > 0L -> POSITIVE
            amount < 0L -> NEGATIVE
            else -> ZERO
        }
    }
}

internal data class BlotterListItemUiModel(
    val id: TransactionId,
    val accountTitle: String?,
    val title: String,
    val kind: BlotterEntryKind,
    val status: TransactionStatus,
    val datetime: Instant,
    val formattedAmount: String,
    val amountTone: BlotterAmountTone,
    val formattedBalance: String?,
)

internal sealed interface BlotterTotalUiModel {
    data class Value(
        val formattedAmount: String,
        val tone: BlotterAmountTone,
    ) : BlotterTotalUiModel

    data object MissingRate : BlotterTotalUiModel
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class BlotterViewModel @Inject constructor(
    private val blotterRepository: BlotterRepository,
    private val currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    private val currentPagingSource = AtomicReference<BlotterPagingSource<BlotterListItemUiModel>?>(null)

    val items: Flow<PagingData<BlotterListItemUiModel>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = PAGE_SIZE,
            prefetchDistance = PREFETCH_DISTANCE,
            enablePlaceholders = false,
        ),
        pagingSourceFactory = {
            var cachedCurrencies: Map<CurrencyId, Currency>? = null
            BlotterPagingSource { limit, offset ->
                val currencies = cachedCurrencies ?: currencyDao.getAll()
                    .associateBy { it.id }
                    .also { cachedCurrencies = it }
                blotterRepository.getGlobalBlotterPage(limit = limit, offset = offset)
                    .map { entry -> entry.toBlotterListItemUiModel(currencies) }
            }.also { currentPagingSource.set(it) }
        },
    ).flow.cachedIn(viewModelScope)

    val total: StateFlow<BlotterTotalUiModel?> = combine(
        blotterRepository.observeGlobalBlotterCount(),
        currencyDao.observeAll(),
        currencyExchangeRateDao.observeAll(),
    ) { _, _, _ -> }
        .mapLatest {
            withContext(Dispatchers.Default) {
                when (val result = blotterRepository.getBlotterTotalInHomeCurrency()) {
                    BlotterTotalResult.Empty -> null
                    BlotterTotalResult.MissingExchangeRate -> BlotterTotalUiModel.MissingRate
                    is BlotterTotalResult.Value -> BlotterTotalUiModel.Value(
                        formattedAmount = MoneyFormatter.formatAmount(result.amount, result.currency),
                        tone = BlotterAmountTone.ofAmount(result.amount),
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    init {
        viewModelScope.launch {
            combine(
                blotterRepository.observeGlobalBlotterCount(),
                currencyDao.observeAll(),
            ) { _, _ -> }
                .drop(1)
                .collect {
                    currentPagingSource.get()?.invalidate()
                }
        }
    }

    private companion object {
        const val PAGE_SIZE = 60
        const val PREFETCH_DISTANCE = 20
    }
}

internal fun BlotterEntry.toBlotterListItemUiModel(
    currencies: Map<CurrencyId, Currency>,
    locale: Locale = Locale.getDefault(),
): BlotterListItemUiModel {
    val tx = transaction
    val fromCurrency = currencies[fromAccount.currencyId]
    val toAccountRef = toAccount
    val isTransfer = tx.toAccountId != null && toAccountRef != null

    if (isTransfer) {
        val toCurrency = currencies[toAccountRef.currencyId]
        return BlotterListItemUiModel(
            id = tx.id,
            accountTitle = null,
            title = BlotterFormatting.formatTransferTitle(
                fromAccountTitle = fromAccount.title,
                toAccountTitle = toAccountRef.title,
            ),
            kind = BlotterEntryKind.TRANSFER,
            status = tx.status,
            datetime = tx.datetime,
            formattedAmount = BlotterFormatting.formatTransferAmount(
                fromAmount = tx.fromAmount,
                fromCurrency = fromCurrency,
                toAmount = tx.toAmount,
                toCurrency = toCurrency,
                locale = locale,
            ),
            amountTone = BlotterAmountTone.TRANSFER,
            formattedBalance = BlotterFormatting.formatTransferBalance(
                fromBalance = fromAccountBalance,
                fromCurrency = fromCurrency,
                toBalance = toAccountBalance,
                toCurrency = toCurrency,
                locale = locale,
            ),
        )
    }

    val originalCurrency = tx.originalCurrencyId?.let { currencies[it] }
    val kind = when {
        tx.isSplitParent -> BlotterEntryKind.SPLIT
        tx.fromAmount > 0L -> BlotterEntryKind.INCOME
        tx.fromAmount < 0L -> BlotterEntryKind.EXPENSE
        category?.type == CategoryType.INCOME -> BlotterEntryKind.INCOME
        category?.type == CategoryType.EXPENSE -> BlotterEntryKind.EXPENSE
        else -> BlotterEntryKind.NEUTRAL
    }

    val title = if (tx.isSplitParent) {
        BlotterFormatting.formatSplitTitle(
            payeeTitle = payeeTitle,
            locationName = locationName,
            note = tx.note,
        )
    } else {
        BlotterFormatting.formatRegularTitle(
            categoryTitle = category?.title,
            payeeTitle = payeeTitle,
            locationName = locationName,
            note = tx.note,
        )
    }

    return BlotterListItemUiModel(
        id = tx.id,
        accountTitle = fromAccount.title,
        title = title,
        kind = kind,
        status = tx.status,
        datetime = tx.datetime,
        formattedAmount = BlotterFormatting.formatRegularAmount(
            fromAmount = tx.fromAmount,
            fromCurrency = fromCurrency,
            originalFromAmount = tx.originalFromAmount,
            originalCurrency = originalCurrency,
            locale = locale,
        ),
        amountTone = BlotterAmountTone.ofAmount(tx.fromAmount),
        formattedBalance = fromAccountBalance?.let { balance ->
            MoneyFormatter.formatAmount(balance, fromCurrency, addPlus = false, locale = locale)
        },
    )
}
