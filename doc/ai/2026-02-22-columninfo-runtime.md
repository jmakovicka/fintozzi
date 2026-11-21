You have just hit a classic Android limitation: Room's `@ColumnInfo` annotation is defined with **`@Retention(RetentionPolicy.CLASS)`**. 

In Java/Kotlin, annotations with `CLASS` retention are recorded in the compiled `.class` files, but **the Android Dalvik/ART Virtual Machine discards them at runtime** to save memory. Because they are not loaded into memory, `kotlin-reflect` will always return `null` when searching for them.

Since it is technically impossible to read `@ColumnInfo` at runtime using standard reflection, you have two great ways to work around this.

---

### Approach 1: The Snake-Case & Override Strategy (Recommended)
If you look closely at your `LocationEntity`, almost all of your `@ColumnInfo` names are simply the **`snake_case`** versions of your `camelCase` Kotlin properties (`isPayee` -> `is_payee`, `resolvedAddress` -> `resolved_address`). 

Instead of reading annotations, we can automatically convert the property names to `snake_case`, and pass in a simple map for exceptions (like `"id"` to `"_id"`). This requires **zero extra annotations**.

Update your mapper to accept a custom naming map, and modify `initMetadata()`:

```kotlin
// Add this helper function outside the class
fun String.camelToSnakeCase(): String {
    return this.replace(Regex("([a-z])([A-Z]+)"), "$1_$2").lowercase()
}

open class RoomEntityMapper<T : Any>(
    private val kClass: KClass<T>,
    // 1. Allow passing a map for exceptions (e.g. "id" -> "_id")
    private val explicitColumnMapping: Map<String, String> = emptyMap() 
) {
    // ...

    @Suppress("UNCHECKED_CAST")
    private fun initMetadata(): List<ParamMeta> {
        val propertiesByName = kClass.memberProperties.associateBy { it.name }

        return constructor.parameters.mapNotNull { param ->
            val paramName = param.name ?: return@mapNotNull null
            val prop = propertiesByName[paramName] as? KProperty1<Any, *> ?: return@mapNotNull null

            // 2. Use explicit map if provided, otherwise auto-generate snake_case
            val columnName = explicitColumnMapping[paramName] ?: paramName.camelToSnakeCase()

            ParamMeta(param, prop, columnName)
        }
    }
    
    // ... rest of the generic code (convertToType, convertToString)
}
```

**How to use it:**
You instantiate the mapper and tell it about the `id` exception. Everything else maps automatically!
```kotlin
// Pass in the mapping for "_id", the rest is handled automatically!
val locationMapper = AppEntityMapper<LocationEntity>(
    explicitColumnMapping = mapOf("id" to "_id")
)
```

---

### Approach 2: The Custom Annotation Strategy
If you have highly irregular database column names and you really want to keep the mapping directly inside your data class alongside `@ColumnInfo`, you can create your own custom annotation that has **`RUNTIME`** retention.

**1. Create the Annotation:**
```kotlin
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME) // RUNTIME ensures reflection can see it!
annotation class DbName(val name: String)
```

**2. Annotate your Entity (Double Annotation):**
```kotlin
@Entity(tableName = "location")
data class LocationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    @DbName("_id") // Add your custom annotation
    val id: LocationId = LocationId(0),
    
    @ColumnInfo(name = "is_payee")
    @DbName("is_payee")
    val isPayee: Boolean = false,
    // ...
)
```

**3. Update `initMetadata()` to look for `@DbName`:**
```kotlin
    private fun initMetadata(): List<ParamMeta> {
        val propertiesByName = kClass.memberProperties.associateBy { it.name }

        return constructor.parameters.mapNotNull { param ->
            val paramName = param.name ?: return@mapNotNull null
            val prop = propertiesByName[paramName] as? KProperty1<Any, *> ?: return@mapNotNull null

            // Look for our custom RUNTIME annotation instead of Room's CLASS annotation
            val dbName = param.findAnnotation<DbName>() ?: prop.findAnnotation<DbName>()
            
            val columnName = dbName?.name ?: paramName

            ParamMeta(param, prop, columnName)
        }
    }
```

**Which should you choose?**
I strongly recommend **Approach 1**. It keeps your data classes clean by avoiding annotation duplication, leverages the standard Android Room naming conventions, and is much easier to maintain as your application grows.
