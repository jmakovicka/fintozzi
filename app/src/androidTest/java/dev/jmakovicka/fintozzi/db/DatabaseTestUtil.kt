package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import kotlin.time.Instant

fun createDefaultCurrency(currencyDao: CurrencyDao) =
    currencyDao.insert(CurrencyEntity(title = "Singapore Dollar", name = "SGD", symbol = "S$"))

fun createDefaultAccount(accountDao: AccountDao, currencyId: Long) =
    accountDao.insert(
        AccountEntity(
            title = "Cash",
            creationDatetime = Instant.parse("2025-01-01T00:00:00Z"),
            currencyId = currencyId
        )
    )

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
