package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.currency.CurrencyEditableFields
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

enum class CurrencyDeleteResult {
    DELETED,
    IN_USE,
    NOT_FOUND,
}

@Singleton
class CurrencyRepository @Inject constructor(
    private val database: MainDatabase,
    private val currencyDao: CurrencyDao,
) {
    fun observeAllOrdered(): Flow<List<Currency>> = currencyDao.observeAllOrdered()

    suspend fun getCurrency(currencyId: CurrencyId): Currency? = currencyDao.getById(currencyId)

    suspend fun isEmpty(): Boolean = currencyDao.count() == 0

    suspend fun createCurrency(
        fields: CurrencyEditableFields,
        now: Instant = Clock.System.now(),
    ): CurrencyId {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val shouldBeDefault = normalized.isDefault || currencyDao.count() == 0
                if (shouldBeDefault) {
                    currencyDao.clearDefault()
                }
                CurrencyId(
                    currencyDao.insert(
                        Currency(
                            name = normalized.code,
                            title = normalized.title,
                            symbol = normalized.symbol,
                            isDefault = shouldBeDefault,
                            decimals = normalized.decimals,
                            decimalSeparator = normalized.decimalSeparator.storedValue,
                            groupSeparator = normalized.groupSeparator.storedValue,
                            symbolFormat = normalized.symbolFormat,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun createFromPreset(
        preset: CurrencyPreset,
        now: Instant = Clock.System.now(),
    ): CurrencyId = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val shouldBeDefault = currencyDao.count() == 0
            if (shouldBeDefault) {
                currencyDao.clearDefault()
            }
            CurrencyId(
                currencyDao.insert(
                    preset.toCurrency(isDefault = shouldBeDefault, now = now),
                ),
            )
        }
    }

    suspend fun updateCurrency(
        currencyId: CurrencyId,
        fields: CurrencyEditableFields,
        now: Instant = Clock.System.now(),
    ) {
        val normalized = fields.normalized()
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = currencyDao.getById(currencyId) ?: return@immediateTransaction
                val effectiveIsDefault =
                    normalized.isDefault || existing.isDefault || currencyDao.countDefault() == 0
                if (effectiveIsDefault) {
                    currencyDao.clearDefault()
                }
                currencyDao.updateEditableFields(
                    currencyId = currencyId,
                    title = normalized.title,
                    name = normalized.code,
                    symbol = normalized.symbol,
                    decimals = normalized.decimals,
                    decimalSeparator = normalized.decimalSeparator.storedValue,
                    groupSeparator = normalized.groupSeparator.storedValue,
                    symbolFormat = normalized.symbolFormat,
                    isDefault = effectiveIsDefault,
                    updateDatetime = now,
                )
            }
        }
    }

    suspend fun makeDefault(
        currencyId: CurrencyId,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                currencyDao.clearDefault()
                currencyDao.setDefault(currencyId = currencyId, updateDatetime = now)
            }
        }
    }

    suspend fun deleteCurrency(
        currencyId: CurrencyId,
        now: Instant = Clock.System.now(),
    ): CurrencyDeleteResult =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val deleted = currencyDao.deleteIfUnused(currencyId)
                if (deleted > 0) {
                    if (currencyDao.countDefault() == 0) {
                        currencyDao.getFirstOrderedId()?.let { fallbackId ->
                            currencyDao.setDefault(currencyId = fallbackId, updateDatetime = now)
                        }
                    }
                    CurrencyDeleteResult.DELETED
                } else if (currencyDao.getById(currencyId) == null) {
                    CurrencyDeleteResult.NOT_FOUND
                } else {
                    CurrencyDeleteResult.IN_USE
                }
            }
        }
}
