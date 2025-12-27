package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import kotlin.time.Instant

fun createDefaultCurrency(): CurrencyEntity {
    return CurrencyEntity(title = "Singapore Dollar", name = "SGD", symbol = "S$")
}

fun createDefaultAccount(currencyEntity: CurrencyEntity): AccountEntity {
    return AccountEntity(
        title = "Cash",
        creationDatetime = Instant.parse("2025-01-01T00:00:00Z"),
        currencyId = currencyEntity.id
    )
}