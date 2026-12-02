package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity
data class Payee(
    @PrimaryKey(autoGenerate = true)
    val id: PayeeId = PayeeId(0),
    val title: String?,
    val updateDatetime: Instant? = null,
    val isActive: Boolean = true
)
