package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["_id"],
            childColumns = ["from_account_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["_id"],
            childColumns = ["to_account_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["_id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["_id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["_id"],
            childColumns = ["location_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = PayeeEntity::class,
            parentColumns = ["_id"],
            childColumns = ["payee_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["_id"],
            childColumns = ["parent_id"],
            onDelete = ForeignKey.RESTRICT
        ),
    ],
    indices = [
        // Index for querying by account (performance for Account Blotter)
        Index(value = ["from_account_id"]),
        Index(value = ["to_account_id"]),
        // Index for sorting by date (Most recent transactions first)
        Index(value = ["datetime"], orders = [Index.Order.DESC]),
        // Foreign keys
        Index(value = ["category_id"]),
        Index(value = ["project_id"]),
        Index(value = ["location_id"]),
        Index(value = ["payee_id"]),
        Index(value = ["parent_id"]),
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "_id") val id: TransactionId = TransactionId(0),
    @ColumnInfo(name = "from_account_id") val fromAccountId: AccountId,
    @ColumnInfo(name = "to_account_id") val toAccountId: AccountId? = null,
    @ColumnInfo(name = "category_id") val categoryId: CategoryId? = null,
    @ColumnInfo(name = "project_id") val projectId: ProjectId? = null,
    @ColumnInfo(name = "location_id") val locationId: LocationId? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "from_amount") val fromAmount: Long = 0,
    @ColumnInfo(name = "to_amount") val toAmount: Long = 0,
    @ColumnInfo(name = "datetime") val datetime: Instant = Instant.fromEpochMilliseconds(0),
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float = 0f,
    @ColumnInfo(name = "latitude") val latitude: Double = 0.0,
    @ColumnInfo(name = "longitude") val longitude: Double = 0.0,
    @ColumnInfo(name = "is_template") val isTemplate: Int = 0, // 0=No, 1/2 used in logic
    @ColumnInfo(name = "is_split_parent") val isSplitParent: Boolean = false,
    @ColumnInfo(name = "template_name") val templateName: String? = null,
    @ColumnInfo(name = "recurrence") val recurrence: String? = null,
    @ColumnInfo(name = "notification_options") val notificationOptions: String? = null,
    @ColumnInfo(name = "status") val status: String = "UR", // Unreconciled
    @ColumnInfo(name = "attached_picture") val attachedPicture: String? = null,
    @ColumnInfo(name = "is_ccard_payment") val isCCardPayment: Boolean = false,
    @ColumnInfo(name = "last_recurrence") val lastRecurrence: Long? = null,
    @ColumnInfo(name = "payee_id") val payeeId: PayeeId? = null,
    @ColumnInfo(name = "parent_id") val parentId: TransactionId? = null, // For splits
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "original_currency_id") val originalCurrencyId: CurrencyId? = null,
    @ColumnInfo(name = "original_from_amount") val originalFromAmount: Long = 0,
    @ColumnInfo(name = "blob_key") val blobKey: String? = null
)
