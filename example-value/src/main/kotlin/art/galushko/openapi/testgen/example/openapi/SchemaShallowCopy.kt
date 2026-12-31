package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.ArbitrarySchema
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.BinarySchema
import io.swagger.v3.oas.models.media.BooleanSchema
import io.swagger.v3.oas.models.media.ByteArraySchema
import io.swagger.v3.oas.models.media.ComposedSchema
import io.swagger.v3.oas.models.media.DateSchema
import io.swagger.v3.oas.models.media.DateTimeLocalSchema
import io.swagger.v3.oas.models.media.DateTimeSchema
import io.swagger.v3.oas.models.media.DurationSchema
import io.swagger.v3.oas.models.media.EmailSchema
import io.swagger.v3.oas.models.media.FileSchema
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.JsonSchema
import io.swagger.v3.oas.models.media.MapSchema
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.PasswordSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.media.TimeLocalSchema
import io.swagger.v3.oas.models.media.TimeSchema
import io.swagger.v3.oas.models.media.UUIDSchema

/**
 * Setter-safe, reflection-free shallow copy of Swagger [Schema] instances.
 *
 * Preserves the exact runtime subclass across all 22 concrete Swagger [Schema] subclasses and copies
 * every non-static declared field while keeping child [Schema] references shared so DAGs remain O(V).
 *
 * Setter ordering avoids Swagger setter traps:
 * - `example`, `default`, and `const` are copied BEFORE `types` so `JsonSchema.cast` does not coerce
 *   values such as `"true"` into `Boolean` or fail on empty `types`.
 * - `specVersion`, `type`, `format`, and `types` are assigned unconditionally to override subclass
 *   constructor defaults.
 * - `$ref` uses [Schema.raw$ref] so bare names are not rewritten to `#/components/schemas/...`.
 * - `required` is copied via [setRequiredPreservingOrder] AFTER `properties` without dropping names
 *   absent from `properties` and without altering ordering.
 * - `exampleSetFlag` and `defaultSetFlag` are restored LAST.
 */
internal object SchemaShallowCopy {

    private val SUBCLASS_FACTORIES: Map<Class<out Schema<*>>, () -> Schema<*>> = mapOf(
        ArbitrarySchema::class.java to ::ArbitrarySchema,
        ArraySchema::class.java to ::ArraySchema,
        BinarySchema::class.java to ::BinarySchema,
        BooleanSchema::class.java to ::BooleanSchema,
        ByteArraySchema::class.java to ::ByteArraySchema,
        ComposedSchema::class.java to ::ComposedSchema,
        DateSchema::class.java to ::DateSchema,
        DateTimeLocalSchema::class.java to ::DateTimeLocalSchema,
        DateTimeSchema::class.java to ::DateTimeSchema,
        DurationSchema::class.java to ::DurationSchema,
        EmailSchema::class.java to ::EmailSchema,
        FileSchema::class.java to ::FileSchema,
        IntegerSchema::class.java to ::IntegerSchema,
        JsonSchema::class.java to ::JsonSchema,
        MapSchema::class.java to ::MapSchema,
        NumberSchema::class.java to ::NumberSchema,
        ObjectSchema::class.java to ::ObjectSchema,
        PasswordSchema::class.java to ::PasswordSchema,
        StringSchema::class.java to ::StringSchema,
        TimeLocalSchema::class.java to ::TimeLocalSchema,
        TimeSchema::class.java to ::TimeSchema,
        UUIDSchema::class.java to ::UUIDSchema,
    )

    fun copy(input: Schema<*>): Schema<*> {
        val copy = instantiateSameSubclass(input)
        copyValueFieldsBeforeTypes(input, copy)
        copyIdentityAndTypeFields(input, copy)
        copyConstraintFields(input, copy)
        copyStructuralFields(input, copy)
        copyJsonSchemaAndCollectionFields(input, copy)
        // Restore flags last so setters above cannot leave inaccurate flag states.
        copy.exampleSetFlag = input.exampleSetFlag
        copy.defaultSetFlag = input.defaultSetFlag
        return copy
    }

    /**
     * Copies [required] onto [target] without filtering against `target.properties` and without reordering.
     */
    fun setRequiredPreservingOrder(target: Schema<*>, required: List<String>?) {
        if (required == null) {
            target.required(null)
        } else {
            target.required(emptyList())
            target.required.addAll(required)
        }
    }

    private fun instantiateSameSubclass(input: Schema<*>): Schema<*> =
        SUBCLASS_FACTORIES[input.javaClass]?.invoke() ?: Schema<Any>()

    private fun copyValueFieldsBeforeTypes(input: Schema<*>, copy: Schema<*>) {
        if (input.exampleSetFlag || input.example != null) {
            copy.example = input.example
        }
        if (input.defaultSetFlag || input.default != null) {
            @Suppress("UNCHECKED_CAST")
            (copy as Schema<Any?>).default = input.default
        }
        if (input.const != null) {
            copy.setConst(input.const)
        }
    }

    private fun copyIdentityAndTypeFields(input: Schema<*>, copy: Schema<*>) {
        copy.specVersion = input.specVersion
        copy.type = input.type
        copy.format = input.format
        copy.types = input.types?.let(::LinkedHashSet)
        copy.name = input.name
        copy.title = input.title
        copy.description = input.description
        copy.deprecated = input.deprecated
        copy.nullable = input.nullable
        copy.readOnly = input.readOnly
        copy.writeOnly = input.writeOnly
        copy.externalDocs = input.externalDocs
        copy.xml = input.xml
        copy.discriminator = input.discriminator
        copy.`raw$ref`(input.`$ref`)
    }

    private fun copyConstraintFields(input: Schema<*>, copy: Schema<*>) {
        copy.multipleOf = input.multipleOf
        copy.maximum = input.maximum
        copy.exclusiveMaximum = input.exclusiveMaximum
        copy.exclusiveMaximumValue = input.exclusiveMaximumValue
        copy.minimum = input.minimum
        copy.exclusiveMinimum = input.exclusiveMinimum
        copy.exclusiveMinimumValue = input.exclusiveMinimumValue
        copy.maxLength = input.maxLength
        copy.minLength = input.minLength
        copy.pattern = input.pattern
        copy.maxItems = input.maxItems
        copy.minItems = input.minItems
        copy.uniqueItems = input.uniqueItems
        copy.maxProperties = input.maxProperties
        copy.minProperties = input.minProperties
        copy.maxContains = input.maxContains
        copy.minContains = input.minContains
    }

    private fun copyStructuralFields(input: Schema<*>, copy: Schema<*>) {
        copy.not = input.not
        copy.items = input.items
        copy.additionalProperties = input.additionalProperties
        copy.properties = input.properties?.let(::LinkedHashMap)
        setRequiredPreservingOrder(copy, input.required)
        copy.allOf = input.allOf?.let(::ArrayList)
        copy.anyOf = input.anyOf?.let(::ArrayList)
        copy.oneOf = input.oneOf?.let(::ArrayList)
        copy.prefixItems = input.prefixItems?.let(::ArrayList)
        copy.patternProperties = input.patternProperties?.let(::LinkedHashMap)
        copy.dependentSchemas = input.dependentSchemas?.let(::LinkedHashMap)
        copy.dependentRequired = copyDependentRequired(input.dependentRequired)
        copy.contains = input.contains
        copy.contentSchema = input.contentSchema
        copy.propertyNames = input.propertyNames
        copy.unevaluatedProperties = input.unevaluatedProperties
        copy.additionalItems = input.additionalItems
        copy.unevaluatedItems = input.unevaluatedItems
        copy.`if` = input.`if`
        copy.`else` = input.`else`
        copy.then = input.then
    }

    private fun copyJsonSchemaAndCollectionFields(input: Schema<*>, copy: Schema<*>) {
        copy.`$id` = input.`$id`
        copy.`$schema` = input.`$schema`
        copy.`$anchor` = input.`$anchor`
        copy.`$vocabulary` = input.`$vocabulary`
        copy.`$dynamicAnchor` = input.`$dynamicAnchor`
        copy.`$dynamicRef` = input.`$dynamicRef`
        copy.`$comment` = input.`$comment`
        copy.contentEncoding = input.contentEncoding
        copy.contentMediaType = input.contentMediaType
        copy.booleanSchemaValue = input.booleanSchemaValue
        copy.jsonSchema = input.jsonSchema?.let(::LinkedHashMap)
        copy.jsonSchemaImpl = input.jsonSchemaImpl
        @Suppress("UNCHECKED_CAST")
        (copy as Schema<Any?>).enum = input.enum?.let(::ArrayList)
        @Suppress("UNCHECKED_CAST")
        (copy as Schema<Any?>).examples = input.examples?.let(::ArrayList)
        copy.extensions = input.extensions?.let(::LinkedHashMap)
    }

    private fun copyDependentRequired(
        source: Map<String, List<String>?>?,
    ): Map<String, List<String>>? {
        if (source == null) return null
        val copy = LinkedHashMap<String, List<String>?>(source.size)
        for ((key, value) in source) {
            copy[key] = value?.let(::ArrayList)
        }
        @Suppress("UNCHECKED_CAST")
        return copy as Map<String, List<String>>
    }
}
