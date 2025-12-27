package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "from_account_id") val fromAccountId: Long,
    @ColumnInfo(name = "to_account_id") val toAccountId: Long = 0,
    @ColumnInfo(name = "category_id") val categoryId: Long = 0,
    @ColumnInfo(name = "project_id") val projectId: Long = 0,
    @ColumnInfo(name = "location_id") val locationId: Long = 0,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "from_amount") val fromAmount: Long = 0,
    @ColumnInfo(name = "to_amount") val toAmount: Long = 0,
    @ColumnInfo(name = "datetime") val datetime: Instant? = null,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float = 0f,
    @ColumnInfo(name = "latitude") val latitude: Double = 0.0,
    @ColumnInfo(name = "longitude") val longitude: Double = 0.0,
    @ColumnInfo(name = "payee") val payee: String? = null,
    @ColumnInfo(name = "is_template") val isTemplate: Int = 0, // 0=No, 1/2 used in logic
    @ColumnInfo(name = "template_name") val templateName: String? = null,
    @ColumnInfo(name = "recurrence") val recurrence: String? = null,
    @ColumnInfo(name = "notification_options") val notificationOptions: String? = null,
    @ColumnInfo(name = "status") val status: String = "UR", // Unreconciled
    @ColumnInfo(name = "attached_picture") val attachedPicture: String? = null,
    @ColumnInfo(name = "is_ccard_payment") val isCCardPayment: Boolean = false,
    @ColumnInfo(name = "last_recurrence") val lastRecurrence: Long = 0,
    @ColumnInfo(name = "payee_id") val payeeId: Long? = null,
    @ColumnInfo(name = "parent_id") val parentId: Long = 0, // For splits
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "original_currency_id") val originalCurrencyId: Long = 0,
    @ColumnInfo(name = "original_from_amount") val originalFromAmount: Long = 0,
    @ColumnInfo(name = "blob_key") val blobKey: String? = null
)