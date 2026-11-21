package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["fromAccountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Project::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Location::class,
            parentColumns = ["id"],
            childColumns = ["locationId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Payee::class,
            parentColumns = ["id"],
            childColumns = ["payeeId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Transaction::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Currency::class,
            parentColumns = ["id"],
            childColumns = ["originalCurrencyId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        // Index for querying by account (performance for Account Blotter)
        Index(value = ["fromAccountId"]),
        Index(value = ["toAccountId"]),
        // Index for sorting by date (Most recent transactions first)
        Index(value = ["datetime"], orders = [Index.Order.DESC]),
        // Foreign keys
        Index(value = ["categoryId"]),
        Index(value = ["projectId"]),
        Index(value = ["locationId"]),
        Index(value = ["payeeId"]),
        Index(value = ["parentId"]),
        Index(value = ["originalCurrencyId"]),
    ]
)
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: TransactionId = TransactionId(0),
    val fromAccountId: AccountId,
    val toAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val projectId: ProjectId? = null,
    val locationId: LocationId? = null,
    val note: String? = null,
    val fromAmount: Long = 0,
    val toAmount: Long = 0,
    val datetime: Instant = Instant.fromEpochMilliseconds(0),
    val provider: String? = null,
    val accuracy: Double = 0.0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val type: TransactionType = TransactionType.REGULAR,
    val isSplitParent: Boolean = false,
    val templateName: String? = null,
    val recurrence: String? = null,
    val notificationOptions: String? = null,
    val status: TransactionStatus = TransactionStatus.UNRECONCILED,
    val attachedPicture: String? = null,
    val isCCardPayment: Boolean = false,
    val lastRecurrence: Long? = null,
    val payeeId: PayeeId? = null,
    val parentId: TransactionId? = null, // For splits
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val originalCurrencyId: CurrencyId? = null,
    val originalFromAmount: Long = 0,
    val blobKey: String? = null
)
