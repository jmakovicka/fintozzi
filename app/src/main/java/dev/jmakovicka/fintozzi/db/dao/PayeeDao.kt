package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Payee

@Dao
interface PayeeDao {
    @Insert
    fun insertAll(vararg payees: Payee): List<Long>

    @Delete
    fun delete(payee: Payee)

    @Query("SELECT * FROM Payee")
    fun getAll(): List<Payee>
}