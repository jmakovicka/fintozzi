Can you help with converting the SQL initialization statements to Room data classes? For example, converting the create statement below to Room class? The property names should follow Kotlin/Room conventions, original column names do not need to be preserved.
```
create table if not exists transactions (
        _id integer primary key autoincrement,
        from_account_id long not null,
        to_account_id long not null default 0,
        category_id long not null default 0,
        project_id long not null default 0,
        location_id long not null default 0,
        note text,
        from_amount integer not null default 0,
        to_amount integer not null default 0,
        datetime long not null,
        provider text,
        accuracy float,
        latitude double,
        longitude double
);

create index if not exists transaction_from_act_idx ON transactions (from_account_id);

create index if not exists transaction_to_act_idx ON transactions (to_account_id);

create index if not exists transaction_dt_idx ON transactions (datetime desc);
```

Here is the implementation of the `transactions` table as a modern Room entity.

I have applied the following "Modern Android" best practices:
1.  **CamelCase Properties:** Kotlin properties use standard camelCase (e.g., `fromAccountId`).
2.  **Snake_case Columns:** The database columns are mapped to snake_case using `@ColumnInfo`. This separates your code style from your SQL style.
3.  **Nullability:** `note` and `provider` are nullable (`String?`), while others are non-null with default values where appropriate.
4.  **Indices:** The indices, including the specific `DESC` order for the date, are defined in the `@Entity` annotation.

```kotlin
//import androidx.room.ColumnInfo
//import androidx.room.Entity
//import androidx.room.Index
//import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [
        // Index for querying by account (performance for Account Blotter)
        Index(value = ["from_account_id"]),
        Index(value = ["to_account_id"]),
        // Index for sorting by date (Most recent transactions first)
        Index(value = ["datetime"], orders = [Index.Order.DESC])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") 
    val id: Long = 0,

    @ColumnInfo(name = "from_account_id")
    val fromAccountId: Long,

    @ColumnInfo(name = "to_account_id")
    val toAccountId: Long = 0,

    @ColumnInfo(name = "category_id")
    val categoryId: Long = 0,

    @ColumnInfo(name = "project_id")
    val projectId: Long = 0,

    @ColumnInfo(name = "location_id")
    val locationId: Long = 0,

    @ColumnInfo(name = "note")
    val note: String? = null,

    // Money is stored as Long (cents/minor units) to avoid Floating Point errors
    @ColumnInfo(name = "from_amount")
    val fromAmount: Long = 0,

    @ColumnInfo(name = "to_amount")
    val toAmount: Long = 0,

    // Stored as epoch millis. See "Pro Tip" below about TypeConverters
    @ColumnInfo(name = "datetime")
    val datetime: Long,

    @ColumnInfo(name = "provider")
    val provider: String? = null,

    @ColumnInfo(name = "accuracy")
    val accuracy: Float = 0f,

    @ColumnInfo(name = "latitude")
    val latitude: Double = 0.0,

    @ColumnInfo(name = "longitude")
    val longitude: Double = 0.0
)
```

### 💡 Pro Tip: Handling Dates and Foreign Keys

Since you are building a modern stack, you should add two specific improvements to your codebase to make this Entity easier to work with:

#### 1. Use `java.time.Instant` instead of `Long`
Don't pass raw `Long` timestamps around your UI and Domain layers. Use a **TypeConverter** so Room handles the conversion automatically.

**The Converter:**
```kotlin
class DateConverter {
    @TypeConverter
    fun fromTimestamp(value: Long?): Instant? {
        return value?.let { Instant.ofEpochMilli(it) }
    }

    @TypeConverter
    fun dateToTimestamp(date: Instant?): Long? {
        return date?.toEpochMilli()
    }
}
```

**The Updated Entity Field:**
```kotlin
@ColumnInfo(name = "datetime")
val datetime: Instant // Room now understands this thanks to the converter
```

#### 2. Strict Foreign Keys (Optional but Recommended)
The original SQL did not enforce Foreign Keys (SQLite is loose by default), but Room can ensure data integrity so you don't have transactions pointing to non-existent accounts.

Update the `@Entity` annotation to include this:

```kotlin
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class, // Assuming you have this class
            parentColumns = ["id"],
            childColumns = ["from_account_id"],
            onDelete = ForeignKey.CASCADE // If Account is deleted, delete its transactions
        )
    ],
    indices = [/* ...*/]
)
class Transaction {}
```
