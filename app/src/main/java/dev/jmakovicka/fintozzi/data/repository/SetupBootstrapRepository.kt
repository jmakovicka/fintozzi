package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SetupBootstrapRepository @Inject constructor(
    private val currencyDao: CurrencyDao,
    private val accountDao: AccountDao,
    private val blotterDao: BlotterDao,
) {
    fun observeSnapshot(): Flow<SetupBootstrapSnapshot> = combine(
        currencyDao.observeCount().map { it > 0 }.distinctUntilChanged(),
        accountDao.observeCount().map { it > 0 }.distinctUntilChanged(),
        blotterDao.observeGlobalBlotterCount().map { it > 0 }.distinctUntilChanged(),
    ) { hasCurrencies, hasAccounts, hasTransactions ->
        SetupBootstrapSnapshot(
            hasCurrencies = hasCurrencies,
            hasAccounts = hasAccounts,
            hasTransactions = hasTransactions,
        )
    }.distinctUntilChanged()
}
