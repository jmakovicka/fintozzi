package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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