package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Dao
interface CurrencyDao {
    @Insert
    suspend fun insert(currency: Currency): Long

    @Upsert
    suspend fun upsert(currency: Currency): Long

    @Insert
    suspend fun insertAll(vararg currencies: Currency): List<Long>

    @Delete
    suspend fun delete(currency: Currency)

    @Query("SELECT * FROM Currency")
    suspend fun getAll(): List<Currency>

    @Query("SELECT * FROM Currency")
    fun observeAll(): Flow<List<Currency>>

    @Query("SELECT * FROM Currency ORDER BY isDefault DESC, name COLLATE NOCASE ASC, id ASC")
    fun observeAllOrdered(): Flow<List<Currency>>

    @Query("SELECT * FROM Currency WHERE id = :currencyId")
    suspend fun getById(currencyId: CurrencyId): Currency?

    @Query("SELECT COUNT(*) FROM Currency")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM Currency")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM Currency WHERE isDefault != 0")
    suspend fun countDefault(): Int

    @Query("SELECT id FROM Currency ORDER BY isDefault DESC, name COLLATE NOCASE ASC, id ASC LIMIT 1")
    suspend fun getFirstOrderedId(): CurrencyId?

    @Query("SELECT id FROM Currency WHERE isDefault = 1 ORDER BY sortOrder ASC, id ASC LIMIT 1")
    suspend fun getDefaultCurrencyId(): CurrencyId?

    @Query("UPDATE Currency SET isDefault = 0 WHERE isDefault != 0")
    suspend fun clearDefault()

    @Query("UPDATE Currency SET isDefault = 1, updateDatetime = :updateDatetime WHERE id = :currencyId")
    suspend fun setDefault(currencyId: CurrencyId, updateDatetime: Instant)

    @Query(
        """
        UPDATE Currency SET
            title = :title,
            name = :name,
            symbol = :symbol,
            decimals = :decimals,
            decimalSeparator = :decimalSeparator,
            groupSeparator = :groupSeparator,
            symbolFormat = :symbolFormat,
            isDefault = :isDefault,
            updateDatetime = :updateDatetime
        WHERE id = :currencyId
        """,
    )
    suspend fun updateEditableFields(
        currencyId: CurrencyId,
        title: String,
        name: String,
        symbol: String,
        decimals: Int,
        decimalSeparator: String?,
        groupSeparator: String?,
        symbolFormat: SymbolFormat,
        isDefault: Boolean,
        updateDatetime: Instant,
    )

    @Query(
        """
        SELECT
            EXISTS (SELECT 1 FROM Account WHERE currencyId = :currencyId)
            OR EXISTS (SELECT 1 FROM `Transaction` WHERE originalCurrencyId = :currencyId)
            OR EXISTS (SELECT 1 FROM Budget WHERE currencyId = :currencyId OR budgetCurrencyId = :currencyId)
        """,
    )
    suspend fun isInUse(currencyId: CurrencyId): Boolean

    @Query(
        """
        DELETE FROM Currency
        WHERE id = :currencyId
          AND NOT EXISTS (SELECT 1 FROM Account WHERE currencyId = :currencyId)
          AND NOT EXISTS (SELECT 1 FROM `Transaction` WHERE originalCurrencyId = :currencyId)
          AND NOT EXISTS (SELECT 1 FROM Budget WHERE currencyId = :currencyId OR budgetCurrencyId = :currencyId)
        """,
    )
    suspend fun deleteIfUnused(currencyId: CurrencyId): Int
}
