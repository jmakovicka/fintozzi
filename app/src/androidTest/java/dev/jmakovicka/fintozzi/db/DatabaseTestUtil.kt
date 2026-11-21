package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlin.time.Instant

suspend fun createCurrencies(
    currencyDao: CurrencyDao,
    currencies: List<Currency>
): Map<String, CurrencyId> {
    val currencyIdMap = mutableMapOf<String, CurrencyId>()

    for (currency in currencies) {
        currencyIdMap[currency.name] = CurrencyId(currencyDao.insert(currency))
    }

    return currencyIdMap
}

suspend fun createAccounts(
    accountDao: AccountDao,
    accountCurrencies: Map<String, String>,
    currencyIds: Map<String, CurrencyId>
): Map<String, AccountId> {
    val accountsToInsert = accountCurrencies.map { (accountName, currencyCode) ->
        val currencyId = requireNotNull(currencyIds[currencyCode]) {
            "No currency ID found for currency code: $currencyCode"
        }

        Account(
            title = accountName,
            creationDatetime = Instant.parse("2025-01-01T00:00:00Z"),
            currencyId = currencyId
        )
    }

    val insertedIds = accountDao.insertAll(accountsToInsert).map { AccountId(it) }

    return accountsToInsert.map { it.title }.zip(insertedIds).toMap()
}

suspend fun createDefaultCategories(categoryDao: CategoryDao): Map<String, CategoryId> {
    val categoryIdMap = mutableMapOf<String, CategoryId>()

    suspend fun createCategory(title: String, parentId: CategoryId? = null) =
        categoryIdMap.put(
            title,
            CategoryId(categoryDao.insert(Category(title = title, parentId = parentId)))
        )

    createCategory("A")
    createCategory("B")
    createCategory("A1", categoryIdMap["A"])
    createCategory("A2", categoryIdMap["A"])
    createCategory("AA1", categoryIdMap["A1"])

    return categoryIdMap
}
