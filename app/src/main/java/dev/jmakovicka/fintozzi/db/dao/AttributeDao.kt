package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class AttributeWithUsage(
    @Embedded val attribute: Attribute,
    val categoryCount: Int,
    val transactionCount: Int,
)

@Dao
interface AttributeDao {
    @Insert
    suspend fun insert(attribute: Attribute): Long

    @Insert
    suspend fun insertAll(vararg attributes: Attribute): List<Long>

    @Delete
    suspend fun delete(attribute: Attribute)

    @Query("SELECT * FROM Attribute")
    suspend fun getAll(): List<Attribute>

    @Query("SELECT * FROM Attribute")
    fun observeAll(): Flow<List<Attribute>>

    @Query("SELECT * FROM Attribute WHERE id > 0 ORDER BY title COLLATE NOCASE ASC, id ASC")
    fun observeAllOrdered(): Flow<List<Attribute>>

    @Query(
        """
        SELECT a.*,
               (SELECT COUNT(*) FROM CategoryAttribute ca WHERE ca.attributeId = a.id) AS categoryCount,
               (SELECT COUNT(*) FROM TransactionAttribute ta WHERE ta.attributeId = a.id) AS transactionCount
        FROM Attribute a
        WHERE a.id > 0
        ORDER BY a.title COLLATE NOCASE ASC, a.id ASC
        """,
    )
    fun observeAllWithUsage(): Flow<List<AttributeWithUsage>>

    @Query("SELECT * FROM Attribute WHERE id = :attributeId")
    suspend fun getById(attributeId: AttributeId): Attribute?

    @Query(
        """
        UPDATE Attribute SET
            title = :title,
            type = :type,
            listValues = :listValues,
            defaultValue = :defaultValue,
            updateDatetime = :updateDatetime
        WHERE id = :attributeId
        """,
    )
    suspend fun updateEditableFields(
        attributeId: AttributeId,
        title: String,
        type: AttributeType,
        listValues: String?,
        defaultValue: String?,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM Attribute WHERE id = :attributeId")
    suspend fun deleteById(attributeId: AttributeId): Int
}
