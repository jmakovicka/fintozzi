package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty1
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

open class EntitySerialization<T : Any>(
    private val kClass: KClass<T>,
    private val onUnknownKeys: (entityName: String, unknownKeys: List<String>) -> Unit = { _, _ -> }
) {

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

    private val validColumnNames: Set<String> = paramMetadata.map { it.columnName }.toSet()

    private fun camelToSnakeCase(str: String): String {
        if (str == "id")
            return "_id"

        return str.replace(Regex("([a-z])([A-Z]+)"), "$1_$2").lowercase()
    }

    @Suppress("UNCHECKED_CAST")
    private fun initMetadata(): List<ParamMeta> {
        val propertiesByName = kClass.memberProperties.associateBy { it.name }

        return constructor.parameters.mapNotNull { param ->
            val paramName = param.name ?: return@mapNotNull null
            val prop = propertiesByName[paramName] as? KProperty1<Any, *> ?: return@mapNotNull null
            val columnName = camelToSnakeCase(paramName)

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

        val unknownKeys = map.keys.filterNot { it in validColumnNames }
        if (unknownKeys.isNotEmpty()) {
            onUnknownKeys(kClass.simpleName.orEmpty(), unknownKeys)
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
        val classifier = param.type.classifier as? KClass<*> ?: return value

        if (classifier.isValue) {
            val vcConstructor = classifier.primaryConstructor
                ?: throw IllegalArgumentException("Value class ${classifier.simpleName} lacks a primary constructor")

            // Get the single parameter (e.g., 'val value: Long')
            val innerParam = vcConstructor.parameters.first()

            // Recursively convert the string to the inner type (e.g., String -> Long)
            val innerValue = convertToType(value, innerParam)

            // Instantiate the value class dynamically
            return vcConstructor.call(innerValue)
        }

        return when (classifier) {
            String::class -> value
            Int::class -> value.toInt()
            Long::class -> value.toLong()
            Float::class -> value.toFloat()
            Double::class -> value.toDouble()
            Boolean::class -> value.toBooleanStrictOrNull() ?: (value == "1")
            AccountType::class -> AccountType.valueOf(value)
            AttributeType::class -> AttributeType.fromCode(value.toInt())
            CategoryType::class -> CategoryType.fromCode(value.toInt())
            SymbolFormat::class -> SymbolFormat.fromCode(value)
            TransactionStatus::class -> TransactionStatus.fromCode(value)
            TransactionType::class -> TransactionType.fromCode(value.toInt())
            else -> throw IllegalArgumentException("Unsupported type for deserialization: $classifier")
        }
    }

    /**
     * OVERRIDABLE: Type -> String
     */
    protected open fun convertToString(value: Any?, param: KParameter): String? {
        if (value == null) return null
        val classifier = param.type.classifier as? KClass<*> ?: return value.toString()

        if (classifier.isValue) {
            val vcConstructor = classifier.primaryConstructor!!
            val innerParam = vcConstructor.parameters.first()

            // Find the property that matches the constructor parameter
            // (avoids accidental collisions if the value class has custom computed properties)
            val innerProperty = classifier.memberProperties.first { it.name == innerParam.name }

            // Extract the unwrapped inner value (e.g., the Long)
            val innerValue = innerProperty.getter.call(value)

            // Recursively serialize the inner value
            return convertToString(innerValue, innerParam)
        }
        return when (classifier) {
            String::class -> value as String
            Int::class, Long::class, Float::class, Double::class, Boolean::class -> value.toString()
            AccountType::class -> (value as AccountType).name
            AttributeType::class -> (value as AttributeType).code.toString()
            CategoryType::class -> (value as CategoryType).code.toString()
            SymbolFormat::class -> (value as SymbolFormat).code
            TransactionStatus::class -> (value as TransactionStatus).code
            TransactionType::class -> (value as TransactionType).code.toString()
            else -> throw IllegalArgumentException("Unsupported type for serialization: $classifier")
        }
    }

    companion object {
        // Inline factory so you can instantiate via EntitySerialization<Location>()
        inline operator fun <reified T : Any> invoke(
            noinline onUnknownKeys: (entityName: String, unknownKeys: List<String>) -> Unit = { _, _ -> }
        ): EntitySerialization<T> {
            return EntitySerialization(T::class, onUnknownKeys)
        }
    }
}