package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlin.time.Instant

fun createCurrencies(
    currencyDao: CurrencyDao,
    currencies: List<CurrencyEntity>
): Map<String, CurrencyId> {
    val currencyIdMap = mutableMapOf<String, CurrencyId>()

    for (currency in currencies) {
        currencyIdMap[currency.name] = CurrencyId(currencyDao.insert(currency))
    }

    return currencyIdMap
}

fun createAccounts(
    accountDao: AccountDao,
    accountCurrencies: Map<String, String>,
    currencyIds: Map<String, CurrencyId>
): Map<String, AccountId> {
    val accountsToInsert = accountCurrencies.map { (accountName, currencyCode) ->
        val currencyId = requireNotNull(currencyIds[currencyCode]) {
            "No currency ID found for currency code: $currencyCode"
        }

        AccountEntity(
            title = accountName,
            creationDatetime = Instant.parse("2025-01-01T00:00:00Z"),
            currencyId = currencyId
        )
    }

    val insertedIds = accountDao.insertAll(accountsToInsert).map { AccountId(it) }

    return accountsToInsert.map { it.title }.zip(insertedIds).toMap()
}

fun createDefaultCategories(categoryDao: CategoryDao): Map<String, CategoryId> {
    val categoryIdMap = mutableMapOf<String, CategoryId>()

    fun createCategory(title: String, parentId: CategoryId? = null) =
        categoryIdMap.put(
            title,
            CategoryId(categoryDao.insert(CategoryEntity(title = title, parentId = parentId)))
        )

    createCategory("A")
    createCategory("B")
    createCategory("A1", categoryIdMap["A"])
    createCategory("A2", categoryIdMap["A"])
    createCategory("AA1", categoryIdMap["A1"])

    return categoryIdMap
}
