package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import dev.jmakovicka.fintozzi.db.entities.AccountEntity

@Dao
interface AccountDao {
    @Insert
    fun insert(account: AccountEntity): Long

    @Upsert
    fun upsert(account: AccountEntity): Long

    @Insert
    fun insertAll(vararg accounts: AccountEntity): List<Long>

    @Delete
    fun delete(account: AccountEntity)

    @Query("SELECT * FROM account")
    fun getAll(): List<AccountEntity>
}