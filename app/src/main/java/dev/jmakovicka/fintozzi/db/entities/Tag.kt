package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity
data class Tag(
    @PrimaryKey(autoGenerate = true)
    val id: TagId = TagId(0),
    val title: String?,
    val color: Int? = null,
    val isActive: Boolean = true,
    val updateDatetime: Instant? = null,
    val sortOrder: Int = 0,
)

fun parseTagIdsCsv(csv: String?): List<TagId> {
    if (csv.isNullOrBlank()) return emptyList()
    return csv.split(',')
        .mapNotNull { it.trim().toLongOrNull()?.takeIf { id -> id > 0L }?.let(::TagId) }
        .distinct()
}
