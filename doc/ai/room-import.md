I would like to implement custom serialization and deserialization of Android Room database entities. Is it possible to use Kotlin reflection to access properties of a generic @Entity? Consider the following example from Room tutorial:
```
@Entity(tableName = "users")
data class User (
    @PrimaryKey val id: Int,
    @ColumnInfo(name = "first_name") val firstName: String?,
    @ColumnInfo(name = "last_name") val lastName: String?
)
```
Can you show a code snippet that, when supplied `User::class` retrieves the table name, and a list of (propertyName, databaseColumnName) tuples?

Yes, it is possible to use Kotlin reflection to extract this information. Room stores this metadata in annotations (`@Entity` and `@ColumnInfo`), which are retained at runtime.

To achieve this, you will need the `kotlin-reflect` library in your `build.gradle`:
```gradle
implementation "org.jetbrains.kotlin:kotlin-reflect:$kotlin_version"
```

### The Implementation

Here is a utility function that extracts the table name and the mapping of property names to database column names.

```kotlin
//import androidx.room.ColumnInfo
//import androidx.room.Entity
//import androidx.room.Ignore
//import kotlin.reflect.KClass
//import kotlin.reflect.full.findAnnotation
//import kotlin.reflect.full.memberProperties

data class EntityMetadata(
    val tableName: String,
    val columnMapping: List<Pair<String, String>> // (PropertyName, DbColumnName)
)

fun <T : Any> reflectEntity(clazz: KClass<T>): EntityMetadata {
    // 1. Get Table Name
    val entityAnnotation = clazz.findAnnotation<Entity>()
        ?: throw IllegalArgumentException("Class ${clazz.simpleName} is not annotated with @Entity")

    // Room defaults to class name if tableName is empty
    val tableName = entityAnnotation.tableName.ifEmpty { clazz.simpleName!! }

    // 2. Get Property to Column Mapping
    val mapping = clazz.memberProperties.mapNotNull { prop ->
        // Skip properties marked with @Ignore
        if (prop.findAnnotation<Ignore>() != null) return@mapNotNull null

        val columnInfo = prop.findAnnotation<ColumnInfo>()
        
        // If @ColumnInfo(name = "...") is provided, use it. 
        // Otherwise, Room defaults to the property name.
        val columnName = if (columnInfo != null && columnInfo.name != ColumnInfo.VALUE_UNSPECIFIED) {
            columnInfo.name
        } else {
            prop.name
        }

        prop.name to columnName
    }

    return EntityMetadata(tableName, mapping)
}
```

### Example Usage

Using your `User` data class:

```kotlin
fun main() {
    val metadata = reflectEntity(User::class)

    println("Table Name: ${metadata.tableName}")
    println("Mappings:")
    metadata.columnMapping.forEach { (prop, col) ->
        println("  Property: $prop -> Column: $col")
    }
}
```

### Output:
```text
Table Name: users
Mappings:
  Property: firstName -> Column: first_name
  Property: id -> Column: id
  Property: lastName -> Column: last_name
```

### Key Considerations:

1.  **Defaults:** Room uses "sentinel" values for defaults (like `ColumnInfo.VALUE_UNSPECIFIED`). The code above checks for these to ensure that if you don't provide a `name` in `@ColumnInfo`, it correctly falls back to the property name.
2.  **Primary Keys:** If you define a primary key using `@Entity(primaryKeys = ["id"])` instead of marking the field, this reflection logic won't "see" that specific metadata, but it will still capture the property/column mapping correctly.
3.  **Performance:** Reflection is relatively slow in Android. if you are doing this inside a high-frequency loop (like during a large list migration), consider **caching** the `EntityMetadata` in a `Map<KClass<*>, EntityMetadata>`.
4.  **ProGuard/R8:** If you enable minification (obfuscation), the property names and annotations might be stripped or renamed. Ensure you keep your entity members and their annotations in your `proguard-rules.pro`:
    ```pro
    -keepattributes RuntimeVisibleAnnotations
    -keepclassmembers class * {
        @androidx.room.Entity *;
        @androidx.room.ColumnInfo *;
        @androidx.room.PrimaryKey *;
    }
    ```
