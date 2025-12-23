package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "category_attribute", primaryKeys = ["category_id", "attribute_id"])
data class CategoryAttributeEntity(
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "attribute_id") val attributeId: Long
)