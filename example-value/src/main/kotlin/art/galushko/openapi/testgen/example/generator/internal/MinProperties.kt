package art.galushko.openapi.testgen.example.generator.internal

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isArray
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isObject
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("art.galushko.openapi.testgen.example.generator.MinProperties")

/**
 * Limit for the value of one property that is added only to reach `minProperties`.
 *
 * Such a property is optional, so a recursive or very large value is given up instead of being generated down to the depth limit.
 */
internal class AddedValueLimit(private val startDepth: Int) {
    private var values = 0

    var exceeded = false
        private set

    /** Counts one more value at [depth]; throws [IllegalStateException] once the limit is exceeded. */
    fun count(depth: Int) {
        values++
        exceeded = exceeded || values > MAX_VALUES || depth - startDepth > MAX_DEPTH
        check(!exceeded) { "its value is recursive or has more than $MAX_VALUES parts" }
    }

    private companion object {
        const val MAX_VALUES = 500
        const val MAX_DEPTH = 20
    }
}

/**
 * Adds properties to [example] until it has [minProperties] of them, because a smaller object is invalid.
 *
 * Takes [candidates] in name order, scalars before objects and arrays, and passes over those for which [generate] finds no
 * value. A property already being added further up is passed over too: a recursive schema would grow a tree of itself.
 * The same goes for a property whose value exceeds [AddedValueLimit], which properties added inside it share.
 * Returns [example] itself when nothing is missing.
 */
internal fun fillUpToMinProperties(
    example: Map<String, Any>,
    candidates: Map<String, Schema<*>>,
    minProperties: Int,
    ctx: ExampleGenerationContext,
    generate: (Schema<*>, ExampleGenerationContext) -> Any,
): Map<String, Any> {
    val missing = minProperties - example.size
    if (missing <= 0) return example
    val added = candidates.asSequence()
        .filter { it.key !in example }
        .map { (name, property) -> name to tryGetSchemaFromRef(property, ctx.openAPI) }
        .filter { (_, property) -> ctx.addedOptional.none { it === property } }
        .sortedWith(compareBy({ (_, property) -> isStructural(property) }, { (name, _) -> name }))
        .mapNotNull { (name, property) ->
            val limit = ctx.addedValueLimit ?: AddedValueLimit(ctx.depth)
            try {
                val nested = ctx.descendWithCopiedVisitedRefs(name).copy(addedOptional = ctx.addedOptional + property, addedValueLimit = limit)
                name to generate(candidates.getValue(name), nested)
            } catch (e: IllegalStateException) {
                if (ctx.addedValueLimit?.exceeded == true) throw e
                log.debug("Property '{}' cannot be used to reach minProperties: {}", name, e.message)
                null
            }
        }
        .take(missing)
    return LinkedHashMap((example + added).toSortedMap())
}

private fun isStructural(schema: Schema<*>): Boolean =
    isArray(schema) || isObject(schema) ||
        listOf(schema.allOf, schema.oneOf, schema.anyOf).any { !it.isNullOrEmpty() }
