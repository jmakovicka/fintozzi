package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "category_attribute",
    primaryKeys = ["category_id", "attribute_id"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["_id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AttributeEntity::class,
            parentColumns = ["_id"],
            childColumns = ["attribute_id"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
)
data class CategoryAttributeEntity(
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "attribute_id") val attributeId: Long
)