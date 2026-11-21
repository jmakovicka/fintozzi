Merging these into a single generic Kotlin class is an excellent architectural choice. Not only does it keep the serialization and deserialization logic together, but it also provides two massive benefits:

1. **Performance via Caching**: Reflection is relatively slow. By using a class, we can perform the reflection checks (finding the constructor, reading `@ColumnInfo` annotations, matching parameters to properties) exactly **once** during initialization, and cache the metadata. Subsequent serializations/deserializations will be much faster.
2. **Extensibility**: By making the type conversion functions `protected open`, you can easily subclass the mapper to support your custom types (like `Instant` and `LocationId`) without cluttering the generic logic.

Here is the complete, unified `RoomEntityMapper` class:

### The Unified Class

```kotlin
import androidx.room.ColumnInfo
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty1
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

open class RoomEntityMapper<T : Any>(private val kClass: KClass<T>) {

    // Helper data class to hold cached reflection metadata for each property
    private data class ParamMeta(
        val parameter: KParameter,
        val property: KProperty1<Any, *>,
        val columnName: String
    )

    private val constructor = kClass.primaryConstructor
        ?: throw IllegalArgumentException("${kClass.simpleName} must have a primary constructor")

    // CACHE: Pre-compute and store all parameter/property/column mappings on initialization
    private val paramMetadata: List<ParamMeta> = initMetadata()

    @Suppress("UNCHECKED_CAST")
    private fun initMetadata(): List<ParamMeta> {
        val propertiesByName = kClass.memberProperties.associateBy { it.name }

        return constructor.parameters.mapNotNull { param ->
            val paramName = param.name ?: return@mapNotNull null
            val prop = propertiesByName[paramName] as? KProperty1<Any, *> ?: return@mapNotNull null

            val columnInfo = param.findAnnotation<ColumnInfo>() ?: prop.findAnnotation<ColumnInfo>()
            val columnName = if (columnInfo != null && columnInfo.name != ColumnInfo.INHERIT_FIELD_NAME) {
                columnInfo.name
            } else {
                paramName
            }

            ParamMeta(param, prop, columnName)
        }
    }

    /**
     * DESERIALIZATION
     * Map<String, String?> -> Room Entity
     */
    fun deserialize(map: Map<String, String?>): T {
        val args = mutableMapOf<KParameter, Any?>()

        for (meta in paramMetadata) {
            if (map.containsKey(meta.columnName)) {
                val stringValue = map[meta.columnName]
                args[meta.parameter] = convertToType(stringValue, meta.parameter)
            } else {
                if (!meta.parameter.isOptional) {
                    throw IllegalArgumentException("Missing required parameter: '${meta.columnName}'")
                }
            }
        }

        return constructor.callBy(args)
    }

    /**
     * SERIALIZATION
     * Room Entity -> Map<String, String?>
     */
    fun serialize(instance: T): Map<String, String?> {
        // 1. Create Baseline instance for default value comparison
        val baselineArgs = mutableMapOf<KParameter, Any?>()
        for (meta in paramMetadata) {
            if (!meta.parameter.isOptional) {
                baselineArgs[meta.parameter] = meta.property.get(instance)
            }
        }
        val baselineInstance = constructor.callBy(baselineArgs)

        // 2. Map actual values
        val resultMap = mutableMapOf<String, String?>()
        for (meta in paramMetadata) {
            val currentValue = meta.property.get(instance)

            // Skip if it is optional AND matches the default baseline value
            if (meta.parameter.isOptional) {
                val defaultValue = meta.property.get(baselineInstance)
                if (currentValue == defaultValue) continue
            }

            resultMap[meta.columnName] = convertToString(currentValue, meta.parameter)
        }

        return resultMap
    }

    /**
     * OVERRIDABLE: String -> Type
     */
    protected open fun convertToType(value: String?, param: KParameter): Any? {
        if (value == null) return null
        val classifier = param.type.classifier as? KClass<*>

        return when (classifier) {
            String::class -> value
            Int::class -> value.toInt()
            Float::class -> value.toFloat()
            Double::class -> value.toDouble()
            Boolean::class -> value.toBooleanStrictOrNull() ?: (value == "1")
            else -> throw IllegalArgumentException("Unsupported type for deserialization: $classifier")
        }
    }

    /**
     * OVERRIDABLE: Type -> String
     */
    protected open fun convertToString(value: Any?, param: KParameter): String? {
        if (value == null) return null
        val classifier = param.type.classifier as? KClass<*>

        return when (classifier) {
            String::class -> value as String
            Int::class, Float::class, Double::class, Boolean::class -> value.toString()
            else -> throw IllegalArgumentException("Unsupported type for serialization: $classifier")
        }
    }

    companion object {
        // Inline factory so you can instantiate via RoomEntityMapper<LocationEntity>()
        inline operator fun <reified T : Any> invoke(): RoomEntityMapper<T> {
            return RoomEntityMapper(T::class)
        }
    }
}
```

### How to use and extend it:

Since `Instant` and `LocationId` are domain-specific types, you can create a customized mapper for your application by simply inheriting from the base mapper and overriding the conversion hooks.

```kotlin
// 1. Create a Custom Mapper for your App
class AppEntityMapper<T : Any>(kClass: KClass<T>) : RoomEntityMapper<T>(kClass) {

    override fun convertToType(value: String?, param: KParameter): Any? {
        if (value == null) return null
        val classifier = param.type.classifier as? KClass<*>

        return when (classifier) {
            Instant::class -> Instant.parse(value)
            LocationId::class -> LocationId(value.toInt())
            else -> super.convertToType(value, param) // Fallback to primitives
        }
    }

    override fun convertToString(value: Any?, param: KParameter): String? {
        if (value == null) return null
        val classifier = param.type.classifier as? KClass<*>

        return when (classifier) {
            Instant::class -> value.toString()
            LocationId::class -> (value as LocationId).id.toString()
            else -> super.convertToString(value, param) // Fallback to primitives
        }
    }

    companion object {
        inline operator fun <reified T : Any> invoke() = AppEntityMapper(T::class)
    }
}
```

### Execution Example:

Because reflection is now calculated upon object creation, you only need to instantiate the mapper once per entity type (you could easily store it in a DI graph or as a singleton/top-level property).

```kotlin
fun main() {
    // Instantiate your cached mapper once
    val locationMapper = AppEntityMapper<LocationEntity>()

    val originalEntity = LocationEntity(
        name = "Empire State Building",
        latitude = 40.7484,
        longitude = -73.9857,
        isPayee = true,
        sortOrder = 0 // Matches default, will be omitted
    )

    // SERIALIZE
    val serializedMap = locationMapper.serialize(originalEntity)
    println("Serialized: $serializedMap")
    // Output: Serialized: {name=Empire State Building, latitude=40.7484, longitude=-73.9857, is_payee=true}

    // DESERIALIZE
    val reconstructedEntity = locationMapper.deserialize(serializedMap)
    println("Deserialized: $reconstructedEntity")
    // Output: Deserialized: LocationEntity(id=LocationId(id=0), name=Empire State Building, ... sortOrder=0, isActive=true)
}
```
