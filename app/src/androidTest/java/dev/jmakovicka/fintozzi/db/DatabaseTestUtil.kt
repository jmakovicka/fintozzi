package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import kotlin.time.Instant

fun createCurrencies(
    currencyDao: CurrencyDao,
    currencies: List<CurrencyEntity>
): Map<String, Long> {
    val currencyIdMap = mutableMapOf<String, Long>()

    for (currency in currencies) {
        currencyIdMap[currency.name] = currencyDao.insert(currency)
    }

    return currencyIdMap
}

fun createAccounts(
    accountDao: AccountDao,
    accountCurrencies: Map<String, String>,
    currencyIds: Map<String, Long>
): Map<String, Long> {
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

    val insertedIds = accountDao.insertAll(accountsToInsert)

    return accountsToInsert.map { it.title }.zip(insertedIds).toMap()
}

fun createDefaultCategories(categoryDao: CategoryDao): Map<String, Long> {
    val categoryIdMap = mutableMapOf<String, Long>()

    fun createCategory(title: String, parentId: Long? = null) =
        categoryIdMap.put(
            title,
            categoryDao.insert(CategoryEntity(title = title, parentId = parentId))
        )

    createCategory("A")
    createCategory("B")
    createCategory("A1", categoryIdMap["A"])
    createCategory("A2", categoryIdMap["A"])
    createCategory("AA1", categoryIdMap["A1"])

    return categoryIdMap
}
