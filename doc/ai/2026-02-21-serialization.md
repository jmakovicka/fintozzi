To build the serialization counterpart, we face an interesting challenge: **Kotlin reflection does not provide a direct way to read a parameter's default value.**

To figure out if a property's current value "differs from the default," we can use a clever trick: we dynamically instantiate a **"baseline"** instance of your entity. By using `constructor.callBy()` and providing *only* the required parameters from your actual instance, Kotlin automatically fills in all the optional parameters with their exact default values. We can then compare your actual instance against this baseline.

### Note on `Map<String, String>` vs `Map<String, String?>`
I have slightly adjusted the return type to `Map<String, String?>`. 
*Why?* Suppose you have a property with a non-null default: `@ColumnInfo(name="provider") val provider: String? = "GPS"`. If you explicitly set this to `null`, the serializer *must* include `"provider" to null` in the map. If it omits it, your deserializer will mistakenly reconstruct it as `"GPS"`.

### The Serialization Function

```kotlin
import androidx.room.ColumnInfo
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

/**
 * Extension/Inline wrapper to call the function easily using generic types.
 * Example: val map = serializeRoomEntity(location)
 */
inline fun <reified T : Any> serializeRoomEntity(instance: T): Map<String, String?> {
    return serializeRoomEntity(T::class, instance)
}

/**
 * Main serialization logic
 */
fun <T : Any> serializeRoomEntity(kClass: KClass<T>, instance: T): Map<String, String?> {
    val constructor = kClass.primaryConstructor
        ?: throw IllegalArgumentException("${kClass.simpleName} must have a primary constructor")

    val properties = kClass.memberProperties.associateBy { it.name }

    // 1. Create a "baseline" instance to evaluate default values.
    // We pass ONLY the required parameters (derived from the current instance).
    // Kotlin's `callBy` will automatically evaluate and fill in all default values.
    val baselineArgs = mutableMapOf<KParameter, Any?>()
    for (param in constructor.parameters) {
        if (!param.isOptional) {
            val prop = properties[param.name] ?: continue
            baselineArgs[param] = prop.getter.call(instance)
        }
    }
    val baselineInstance = constructor.callBy(baselineArgs)

    // 2. Build the serialized map
    val resultMap = mutableMapOf<String, String?>()

    for (param in constructor.parameters) {
        val paramName = param.name ?: continue
        val prop = properties[paramName] ?: continue

        // Get the actual value from the instance we are serializing
        val currentValue = prop.getter.call(instance)

        // 3. Filtering Condition: 
        // If it is optional (has a default), check if it matches the baseline default.
        if (param.isOptional) {
            val defaultValue = prop.getter.call(baselineInstance)
            if (currentValue == defaultValue) {
                continue // It matches the default, so we omit it from the map
            }
        }

        // 4. Resolve the Column Name (same logic as deserialization)
        val columnInfo = param.findAnnotation<ColumnInfo>()
            ?: prop.findAnnotation<ColumnInfo>()

        val columnName = if (columnInfo != null && columnInfo.name != ColumnInfo.INHERIT_FIELD_NAME) {
            columnInfo.name
        } else {
            paramName
        }

        // 5. Convert value to String and add to map
        resultMap[columnName] = serializeValue(currentValue, param)
    }

    return resultMap
}

/**
 * Type conversion counterpart to `convertValue`
 */
private fun serializeValue(value: Any?, param: KParameter): String? {
    if (value == null) return null

    val classifier = param.type.classifier as? KClass<*>

    return when (classifier) {
        String::class -> value as String
        Int::class, Float::class, Double::class -> value.toString()
        Boolean::class -> {
            // Depending on how you want Booleans stored in your map. 
            // If you prefer "1"/"0", use: if (value as Boolean) "1" else "0"
            value.toString() 
        }
        
        // --- Add custom types from your example here ---
        // Instant::class -> value.toString() // e.g. "2023-10-01T12:00:00Z"
        // LocationId::class -> (value as LocationId).id.toString()

        else -> throw IllegalArgumentException("Unsupported type for serialization: $classifier")
    }
}
```

### How it works:

1. **The Baseline Trick**: If `LocationEntity` requires `name` but allows defaults for everything else, `baselineArgs` will only contain `name = "Central Park"`. Calling `callBy(baselineArgs)` generates an entity where `sortOrder` is exactly `0`, `isPayee` is `false`, etc.
2. **Comparison**: We simply loop through the real instance properties. If `param.isOptional` is `true`, we grab the baseline value (`defaultValue`). If `currentValue == defaultValue`, we just skip adding it to the map.
3. **Required Members**: If a member does not have a default (`!param.isOptional`), the filtering step is skipped entirely, guaranteeing it ends up in the map.

### Example Execution:

```kotlin
// Create an instance where we leave most defaults, but change a few
val myLocation = LocationEntity(
    name = "Central Park", // Required
    isPayee = true,        // Differs from default (false)
    accuracy = 15.5f,      // Differs from default (null)
    sortOrder = 0          // Matches default (0)
)

val serializedMap = serializeRoomEntity(myLocation)

println(serializedMap)
```

**Output:**
```text
{name=Central Park, is_payee=true, accuracy=15.5}
```
*Notice how `id`, `datetime`, `provider`, and `sortOrder` are automatically excluded because they match the defaults, while `name` (required) and the modified defaults are perfectly captured based on their `@ColumnInfo` names!*
