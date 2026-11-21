To achieve this in Kotlin, you can use **Kotlin Reflection** (`kotlin-reflect`). It allows you to inspect the data class's primary constructor, read its parameters and their `@ColumnInfo` annotations, check if they have default values (`isOptional`), and construct the object dynamically.

Here is a complete, reusable solution tailored to your requirements. 

### Prerequisites
Make sure you have the Kotlin reflection dependency in your `build.gradle(.kts)`:
```kotlin
implementation("org.jetbrains.kotlin:kotlin-reflect:1.9.22") // use your Kotlin version
```

### The Deserialization Function

```kotlin
import androidx.room.ColumnInfo
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

/**
 * Extension/Inline wrapper to call the function easily using generic types.
 * Example: val location = deserializeRoomEntity<LocationEntity>(myMap)
 */
inline fun <reified T : Any> deserializeRoomEntity(map: Map<String, String>): T {
    return deserializeRoomEntity(T::class, map)
}

/**
 * Main deserialization logic
 */
fun <T : Any> deserializeRoomEntity(kClass: KClass<T>, map: Map<String, String>): T {
    // 1. Get the primary constructor
    val constructor = kClass.primaryConstructor
        ?: throw IllegalArgumentException("${kClass.simpleName} must have a primary constructor")

    val args = mutableMapOf<KParameter, Any?>()

    // 2. Iterate through all constructor parameters
    for (param in constructor.parameters) {
        val paramName = param.name ?: continue

        // 3. Find the @ColumnInfo annotation.
        // It could be on the constructor parameter or the class property.
        val columnInfo = param.findAnnotation<ColumnInfo>()
            ?: kClass.memberProperties.firstOrNull { it.name == paramName }?.findAnnotation<ColumnInfo>()

        // 4. Resolve the column name. Fallback to parameter name if no annotation exists
        // (Room uses INHERIT_FIELD_NAME / "\u0000" internally as the default fallback)
        val columnName = if (columnInfo != null && columnInfo.name != ColumnInfo.INHERIT_FIELD_NAME) {
            columnInfo.name
        } else {
            paramName
        }

        // 5. Check if the map contains the key and handle defaults
        if (map.containsKey(columnName)) {
            val stringValue = map[columnName] // value from map
            args[param] = convertValue(stringValue, param)
        } else {
            // If the key is missing from the map, check if it has a default value (isOptional).
            // If it is optional, we DO NOT add it to the `args` map. Kotlin's `callBy` 
            // will automatically insert the default value.
            if (!param.isOptional) {
                throw IllegalArgumentException("Missing required parameter in map: '$columnName' (for property '$paramName')")
            }
        }
    }

    // 6. Instantiate the entity
    return constructor.callBy(args)
}

/**
 * Type conversion logic
 */
private fun convertValue(value: String?, param: KParameter): Any? {
    if (value == null) return null // If your map somehow passes literal nulls

    // Get the base class of the parameter
    val classifier = param.type.classifier as? KClass<*>

    return when (classifier) {
        String::class -> value
        Int::class -> value.toInt()
        Float::class -> value.toFloat()
        Double::class -> value.toDouble()
        Boolean::class -> {
            // Handles both "true"/"false" strings, and "1"/"0" integers from DB representations
            value.toBooleanStrictOrNull() ?: (value == "1")
        }
        
        // --- Add custom types from your example here ---
        // Instant::class -> java.time.Instant.parse(value)
        // LocationId::class -> LocationId(value.toInt())
        
        else -> throw IllegalArgumentException("Unsupported type for deserialization: $classifier")
    }
}
```

### How it works:

1. **`isOptional` for default values**: Kotlin Reflection's `KParameter.isOptional` evaluates to `true` if you wrote `= null`, `= 0`, or `= false` in the constructor. By purposely excluding optional parameters from the `args` map, `constructor.callBy(args)` automatically triggers the defaults.
2. **Missing required fields**: If `map.containsKey` evaluates to false and `!param.isOptional`, an `IllegalArgumentException` is thrown to strictly enforce requirement mapping.
3. **`@ColumnInfo` mapping**: Sometimes in Kotlin data classes, Java-based annotations apply to the property getter/field rather than the constructor parameter natively. The code safely checks both places to ensure it captures `"is_payee"`, `"resolved_address"`, etc.
4. **Boolean `0/1` fallback**: For Room SQLite `Boolean`s that might be surfaced as strings `"1"` or `"0"` from the map, `value.toBooleanStrictOrNull() ?: (value == "1")` gracefully supports `"true"`, `"false"`, `"1"`, and `"0"`.

### Example usage:

Assuming your `LocationId` is a value class like `value class LocationId(val id: Int)` and `Instant` is `java.time.Instant`, uncomment their types in the `convertValue` function. 

Then you just call it like so:
```kotlin
val dataMap = mapOf(
    "name" to "Central Park",
    // "datetime" omitted -> defaults to null
    // "provider" omitted -> defaults to null
    "accuracy" to "12.5",
    "latitude" to "40.785091",
    "longitude" to "-73.968285",
    "is_payee" to "1", // will map to true
    "sort_order" to "5"
)

// 'id' is completely missing from the map, but it has `= LocationId(0)`, 
// so it is bypassed and dynamically defaults properly.

val entity = deserializeRoomEntity<LocationEntity>(dataMap)

println(entity) 
// Output: LocationEntity(id=LocationId(id=0), name=Central Park, datetime=null, provider=null, accuracy=12.5, latitude=40.785091, longitude=-73.968285, isPayee=true, resolvedAddress=null, updateDatetime=null, remoteKey=null, title=null, sortOrder=5, isActive=true)
```
