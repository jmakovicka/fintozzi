package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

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
    indices = [
        Index(value = ["category_id"]),
        Index(value = ["attribute_id"]),
    ]
)
data class CategoryAttributeEntity(
    @ColumnInfo(name = "category_id") val categoryId: CategoryId,
    @ColumnInfo(name = "attribute_id") val attributeId: AttributeId
)