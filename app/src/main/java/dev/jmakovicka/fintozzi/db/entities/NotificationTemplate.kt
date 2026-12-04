package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = Payee::class,
            parentColumns = ["id"],
            childColumns = ["payeeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["title"]),
        Index(value = ["categoryId"]),
        Index(value = ["payeeId"]),
        Index(value = ["tagId"]),
        Index(value = ["accountId"]),
        Index(value = ["toAccountId"]),
    ],
)
data class NotificationTemplate(
    @PrimaryKey(autoGenerate = true)
    val id: NotificationTemplateId = NotificationTemplateId(0),
    val title: String,
    val description: String = "",
    val template: String,
    val note: String? = null,
    val categoryId: CategoryId? = null,
    val payeeId: PayeeId? = null,
    val tagId: TagId? = null,
    val accountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val isIncome: Boolean = false,
    val matchGroupSummary: Boolean = false,
    val isActive: Boolean = true,
    val sortOrder: Int = 0,
    val updateDatetime: Instant? = null,
)
