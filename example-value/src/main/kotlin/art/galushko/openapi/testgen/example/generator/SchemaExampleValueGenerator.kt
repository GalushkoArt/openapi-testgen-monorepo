package art.galushko.openapi.testgen.example.generator

import art.galushko.openapi.testgen.example.generator.internal.ExampleGenerationContext
import art.galushko.openapi.testgen.example.generator.internal.acceptsAnyType
import art.galushko.openapi.testgen.example.generator.internal.checkMinLengthFits
import art.galushko.openapi.testgen.example.generator.internal.cloneGeneratedValue
import art.galushko.openapi.testgen.example.generator.internal.constValue
import art.galushko.openapi.testgen.example.generator.internal.distinctVariations
import art.galushko.openapi.testgen.example.generator.internal.fillUpToMinProperties
import art.galushko.openapi.testgen.example.generator.internal.isCloneable
import art.galushko.openapi.testgen.example.generator.internal.provideWithinStringLimit
import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import art.galushko.openapi.testgen.example.openapi.SchemaMerger
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isArray
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isObject
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isReadOnly
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isWriteOnly
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.example.openapi.isCanonicalScalar
import art.galushko.openapi.testgen.example.providers.PlainStringValueProvider
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory

/**
 * Generates synthetic example values from OpenAPI schemas for use in tests.
 *
 * Provider order matters: the first provider that returns a non-null value wins.
 *
 * @property valueProviders ordered list of providers that attempt to generate values
 * @property schemaMerger merges composed schemas before generating values
 * @property options configuration options controlling generation behavior
 */
public class SchemaExampleValueGenerator @JvmOverloads constructor(
    private val valueProviders: List<SchemaValueProvider>,
    private val schemaMerger: SchemaMerger = SchemaMerger(),
    public val options: SchemaExampleValueGeneratorOptions = SchemaExampleValueGeneratorOptions(),
) {
    /** The configured options with the include and fallback flags of [SchemaExampleValueGeneratorOptions.RESPONSE_DEFAULTS]. */
    internal val responseOptions: SchemaExampleValueGeneratorOptions by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val effective = options.copy(
            includeOptionalExampleProperties = true,
            includeWriteOnly = false,
            includeReadOnly = true,
            useSchemaExampleFallback = true,
        )
        if (effective != options) {
            log.debug(
                "Response extraction overrides configured generator options {} with response defaults {}",
                options,
                effective,
            )
        }
        effective
    }

    /**
     * Retrieves the example value for a given parameter based on its schema.
     *
     * Behavior:
     * - When variationIndex is 0, schema-level `example` is returned when present.
     * - Otherwise, composed schemas are merged before value generation.
     *
     * @param name parameter name (used in error messages)
     * @param schema parameter schema (may be a $ref)
     * @param openAPI OpenAPI model used to resolve references
     * @param variationIndex index used to generate varied values
     * @return example value matching the schema
     * @throws IllegalStateException if no provider can generate a value
     */
    @JvmOverloads
    public fun getExampleValue(name: String, schema: Schema<*>, openAPI: OpenAPI, variationIndex: Int = 0): Any {
        val ctx = ExampleGenerationContext(name, openAPI, options, variationIndex = variationIndex)
        return generateExampleValue(schema, ctx)
    }

    /**
     * Retrieves the example value with custom options for per-call customization.
     *
     * This method allows overriding the default options for specific use cases,
     * such as generating response examples with different behavior than request examples.
     *
     * @param name parameter name (used in error messages)
     * @param schema parameter schema (may be a $ref)
     * @param openAPI OpenAPI model used to resolve references
     * @param options custom options for this specific call
     * @param variationIndex index used to generate varied values
     * @return example value matching the schema
     * @throws IllegalStateException if no provider can generate a value
     */
    @JvmOverloads
    public fun getExampleValueWithOptions(
        name: String,
        schema: Schema<*>,
        openAPI: OpenAPI,
        options: SchemaExampleValueGeneratorOptions,
        variationIndex: Int = 0,
    ): Any {
        val limit = options.maxStringLength
        // Plain strings are built up to a limit of their own, which has to follow the override.
        val providers = if (limit == this.options.maxStringLength) {
            valueProviders
        } else {
            valueProviders.map { if (it is PlainStringValueProvider) PlainStringValueProvider(it.validCharsString, limit) else it }
        }
        return SchemaExampleValueGenerator(providers, schemaMerger, options).getExampleValue(name, schema, openAPI, variationIndex)
    }

    /**
     * Produces an example array value that satisfies array constraints.
     *
     * @param name parameter name (used in error messages)
     * @param schema array schema
     * @param openAPI OpenAPI model used to resolve references
     * @return list of example items with size >= minItems
     * @throws IllegalStateException if item schema is missing
     */
    public fun getExampleArrayValues(name: String, schema: Schema<*>, openAPI: OpenAPI): List<Any> {
        val ctx = ExampleGenerationContext(name, openAPI, options)
        return generateMergedArrayValues(merge(schema, ctx), ctx)
    }

    /**
     * Produces an example array value from explicit array and item schemas.
     *
     * @param name parameter name (used in error messages)
     * @param arraySchema array schema containing constraints (minItems, uniqueItems)
     * @param itemSchema schema for array items
     * @param openAPI OpenAPI model used to resolve references
     * @param depth traversal depth of the array; its items are one level below
     * @param visitedRefs set of visited $ref paths for circular reference detection
     * @return list of example items
     */
    @JvmOverloads
    public fun getExampleArrayValuesByItem(
        name: String,
        arraySchema: Schema<*>,
        itemSchema: Schema<*>,
        openAPI: OpenAPI,
        depth: Int = 0,
        visitedRefs: MutableSet<String> = mutableSetOf(),
    ): List<Any> {
        val ctx = ExampleGenerationContext(
            name = name,
            openAPI = openAPI,
            options = options,
            depth = depth,
            visitedRefs = visitedRefs,
        )
        return generateArrayValuesByItem(arraySchema, itemSchema, ctx)
    }

    /**
     * Generates a valid object based on the provided schema.
     *
     * Required properties are populated, and as many optional ones as [options] ask for or `minProperties` needs.
     * Properties that [options] exclude as `readOnly` or `writeOnly` are omitted even when required.
     *
     * @param name object name (used in error messages)
     * @param schema object schema (may be a $ref or composed)
     * @param openAPI OpenAPI model used to resolve references
     * @return property names in alphabetical order with their example values
     * @throws IllegalStateException if schema is invalid for an object
     */
    public fun getExampleObject(name: String, schema: Schema<*>, openAPI: OpenAPI): Map<String, Any> {
        val ctx = ExampleGenerationContext(name, openAPI, options)
        if (!ctx.isDepthAllowed()) return emptyMap()
        ctx.registerVisited(schema.`$ref`)
        return generateMergedObject(merge(tryGetSchemaFromRef(schema, openAPI), ctx), ctx)
    }

    private fun merge(
        schema: Schema<*>,
        ctx: ExampleGenerationContext,
        visitedRefs: MutableSet<String> = ctx.visitedRefs,
    ): Schema<*> = schemaMerger.mergeWithSubSchemas(schema, ctx.depth, visitedRefs) { tryGetSchemaFromRef(it, ctx.openAPI) }

    @Suppress("ReturnCount")
    private fun generateExampleValue(schema: Schema<*>, ctx: ExampleGenerationContext): Any {
        ctx.addedValueLimit?.count(ctx.depth)
        ctx.registerVisited(schema.`$ref`)
        val dereferenced = tryGetSchemaFromRef(schema, ctx.openAPI)
        val ownExample = explicitSchemaExample(dereferenced, ctx)
        if (ownExample != null && !ctx.options.fullExample) {
            return ownExample
        }

        val mergedSchema = merge(dereferenced, ctx)
        val explicitExample = ownExample ?: explicitSchemaExample(mergedSchema, ctx)
        if (explicitExample != null && (!ctx.options.fullExample || !isStructuralSchema(mergedSchema))) {
            return explicitExample
        }

        validateNonNullSchemaConstraints(mergedSchema, ctx)
        constValue(mergedSchema)?.let { return it }

        if (isArray(mergedSchema)) {
            return if (ctx.isDepthAllowed()) generateMergedArrayValues(mergedSchema, ctx) else emptyList<Any>()
        }
        if (isObject(mergedSchema)) {
            return if (ctx.isDepthAllowed()) generateMergedObject(mergedSchema, ctx) else emptyMap<String, Any>()
        }
        return resolveScalarValue(mergedSchema, ctx)
    }

    private fun resolveScalarValue(mergedSchema: Schema<*>, ctx: ExampleGenerationContext): Any {
        checkMinLengthFits(mergedSchema, ctx.options.maxStringLength)
        valueProviders.firstNotNullOfOrNull { provideWithinStringLimit(it, mergedSchema, ctx) }?.let { return it }
        if (acceptsAnyType(mergedSchema)) return emptyMap<String, Any>()
        throw IllegalStateException("Provide example for param ${ctx.name}")
    }

    private fun generateMergedArrayValues(mergedSchema: Schema<*>, ctx: ExampleGenerationContext): List<Any> {
        val items = mergedSchema.items
            ?: throw IllegalStateException("Empty array item schema for param ${ctx.name}")
        return generateArrayValuesByItem(mergedSchema, merge(items, ctx), ctx)
    }

    private fun generateArrayValuesByItem(
        arraySchema: Schema<*>,
        itemSchema: Schema<*>,
        ctx: ExampleGenerationContext,
    ): List<Any> {
        val itemCtx = ctx.descend()
        if (!itemCtx.isDepthAllowed()) return emptyList()

        val size = resolveMinimumArraySize(arraySchema, ctx)
        if (size == 0) return emptyList()

        fun generateItem(variationIndex: Int): Any =
            generateExampleValue(itemSchema, itemCtx.copyVisitedRefsWithVariation(variationIndex))
        if (arraySchema.uniqueItems == true) return distinctVariations(size, ::generateItem)

        val firstItem = generateItem(0)
        if (size == 1) return listOf(firstItem)
        val cloneable = isCanonicalScalar(firstItem) ||
            // Clones would escape the limit, and nested arrays multiply them.
            (ctx.addedValueLimit == null && isCloneable(firstItem))
        return List(size) { index ->
            when {
                index == 0 -> firstItem
                cloneable -> cloneGeneratedValue(firstItem)
                else -> generateItem(0)
            }
        }
    }

    private fun generateMergedObject(mergedSchema: Schema<*>, ctx: ExampleGenerationContext): Map<String, Any> {
        val required = mergedSchema.required?.toSet() ?: emptySet()
        val properties = mergedSchema.properties

        if (properties == null) {
            if (required.isNotEmpty()) {
                throw IllegalStateException("No properties in object schema ${ctx.name}")
            }
            return LinkedHashMap()
        }

        val propertyNames = (required + optionalPropertyNames(required, properties, ctx)).sorted()
        val result = LinkedHashMap.newLinkedHashMap<String, Any>(propertyNames.size)
        val childDepthAllowed = ctx.descend().isDepthAllowed()
        for (propertyName in propertyNames) {
            val property = properties[propertyName]
                ?: throw IllegalStateException("Required $propertyName property schema not found ${ctx.name}")

            if (isExcludedByAccessMode(property, ctx)) {
                continue
            }

            if (childDepthAllowed) {
                val descendedCtx = ctx.descendWithCopiedVisitedRefs(propertyName)
                result[propertyName] = generateExampleValue(property, descendedCtx)
            }
        }
        if (mergedSchema.minProperties == null || !childDepthAllowed) return result
        val writable = properties.filterValues { !isExcludedByAccessMode(it, ctx) }
        return fillUpToMinProperties(result, writable, mergedSchema.minProperties, ctx, ::generateExampleValue)
    }

    /** Names of the optional properties that belong to the example, before `minProperties` is taken into account. */
    private fun optionalPropertyNames(
        required: Set<String>,
        properties: Map<String, Schema<*>>,
        ctx: ExampleGenerationContext,
    ): Set<String> = when {
        ctx.options.fullExample -> properties.keys
        ctx.options.includeOptionalExampleProperties -> properties.filter { (name, property) ->
            name !in required && hasExplicitExample(
                merge(tryGetSchemaFromRef(property, ctx.openAPI), ctx, visitedRefs = ctx.visitedRefs.toMutableSet()),
                includeDefault = ctx.options.useSchemaExampleFallback,
            )
        }.keys
        else -> emptySet()
    }

    private companion object {
        private val log = LoggerFactory.getLogger(SchemaExampleValueGenerator::class.java)
    }
}

/**
 * Honors `readOnly`/`writeOnly` (resolved through `$ref` and `allOf`) according to the active options.
 */
private fun isExcludedByAccessMode(property: Schema<*>, ctx: ExampleGenerationContext): Boolean =
    (!ctx.options.includeWriteOnly && isWriteOnly(property, ctx.openAPI)) ||
        (!ctx.options.includeReadOnly && isReadOnly(property, ctx.openAPI))

private fun resolveMinimumArraySize(arraySchema: Schema<*>, ctx: ExampleGenerationContext): Int {
    val declaredMin = arraySchema.minItems ?: 0
    val minimumSize = when {
        !ctx.options.fullExample -> declaredMin
        arraySchema.maxItems == 0 -> 0
        else -> maxOf(declaredMin, 1)
    }
    check(minimumSize <= ctx.options.maxArrayItems) {
        "Array ${ctx.name} is unrepresentable: minItems $minimumSize exceeds exampleValues.maxArrayItems ${ctx.options.maxArrayItems}"
    }
    return minimumSize
}

private fun validateNonNullSchemaConstraints(mergedSchema: Schema<*>, ctx: ExampleGenerationContext) {
    val enumValues = mergedSchema.enum
    if (!enumValues.isNullOrEmpty() && enumValues.all { ExampleValueNormalizer.isNullLike(it) }) {
        throw IllegalStateException("Enum for ${ctx.name} contains only null values and cannot produce a non-null example")
    }
    if (mergedSchema.const != null && ExampleValueNormalizer.isNullLike(mergedSchema.const)) {
        throw IllegalStateException("Const for ${ctx.name} is null and cannot produce a non-null example")
    }
    if (isNullOnlyType(mergedSchema)) {
        throw IllegalStateException("Schema for ${ctx.name} allows only null and cannot produce a non-null example")
    }
}

private fun isNullOnlyType(schema: Schema<*>): Boolean {
    val types = schema.types
    if (!types.isNullOrEmpty()) {
        return types.all { it == "null" }
    }
    return schema.type == "null"
}

private fun hasExplicitExample(schema: Schema<*>, includeDefault: Boolean): Boolean {
    if (!ExampleValueNormalizer.isNullLike(schema.example)) return true
    if (schema.examples?.any { !ExampleValueNormalizer.isNullLike(it) } == true) return true
    if (includeDefault && !ExampleValueNormalizer.isNullLike(schema.default)) return true
    return false
}

private fun explicitSchemaExample(schema: Schema<*>, ctx: ExampleGenerationContext): Any? {
    if (ctx.variationIndex != 0) return null

    ExampleValueNormalizer.normalize(schema.example, schema)?.let { return it }
    if (!ctx.options.useSchemaExampleFallback) return null

    schema.examples?.firstNotNullOfOrNull { ExampleValueNormalizer.normalize(it, schema) }?.let { return it }
    return ExampleValueNormalizer.normalize(schema.default, schema)
}

private fun isStructuralSchema(schema: Schema<*>): Boolean =
    isArray(schema) || isObject(schema)
