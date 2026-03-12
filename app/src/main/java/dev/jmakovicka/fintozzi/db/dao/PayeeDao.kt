package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.PayeeEntity

@Dao
interface PayeeDao {
    @Insert
    fun insertAll(vararg payees: PayeeEntity): List<Long>

    @Delete
    fun delete(payee: PayeeEntity)

    @Query("SELECT * FROM payee")
    fun getAll(): List<PayeeEntity>
}