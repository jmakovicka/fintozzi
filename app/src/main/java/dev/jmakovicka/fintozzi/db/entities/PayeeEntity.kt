package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(tableName = "payee",
    foreignKeys = [
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["id"],
            childColumns = ["lastCategoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["lastCategoryId"]),
    ]
)
data class PayeeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: PayeeId = PayeeId(0),
    val title: String?,
    val lastCategoryId: CategoryId? = null,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
)