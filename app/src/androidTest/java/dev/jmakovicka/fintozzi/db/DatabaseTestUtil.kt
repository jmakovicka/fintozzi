package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity

fun createDefaultCurrency(): CurrencyEntity {
    return CurrencyEntity(title = "Singapore Dollar", name = "SGD", symbol = "S$")
}

fun createDefaultAccount(currencyEntity: CurrencyEntity): AccountEntity {
    return AccountEntity(title = "Cash", creationDate = 20250101, currencyId = currencyEntity.id)
}