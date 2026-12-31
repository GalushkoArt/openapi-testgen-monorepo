package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.example.util.CombinationBudget
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleValue
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory
import java.util.IdentityHashMap

/**
 * Flat schema combinations that are sound for negative-case generation.
 *
 * `allOf` conjuncts are merged (violating any conjunct invalidates the whole value). Multi-branch
 * `oneOf`/`anyOf` are not expanded: a value that violates one branch may satisfy another, so only the
 * constraints shared by the whole schema are mutated. Skipped branches are reported in the log as
 * "not generated: unsupported composition".
 */
internal object SchemaCombinations {
    private val log = LoggerFactory.getLogger(SchemaCombinations::class.java)

    fun forNegativeCases(
        schema: Schema<*>,
        context: TestGenerationContext,
        depth: Int,
        budget: CombinationBudget?,
        location: String,
    ): NegativeSchemas = forNegativeCases(schema, context, depth, budget) { location }

    inline fun forNegativeCases(
        schema: Schema<*>,
        context: TestGenerationContext,
        depth: Int,
        budget: CombinationBudget?,
        location: () -> String,
    ): NegativeSchemas {
        val deref = tryGetSchemaFromRef(schema, context.openAPI)
        if (deref.allOf.isNullOrEmpty() && deref.oneOf.isNullOrEmpty() && deref.anyOf.isNullOrEmpty()) {
            budget?.consume(1)
            return NegativeSchemas(listOf(deref), unionBaseline = null)
        }
        val resolve: (Schema<*>) -> Schema<*> = { tryGetSchemaFromRef(it, context.openAPI) }
        val sound = context.schemaMerger.withoutUnionBranches(deref, resolve)
        if (sound !== deref) {
            logUnsupportedComposition(location(), context.operation.operationId ?: "unknown")
        }
        return NegativeSchemas(
            schemas = context.schemaMerger.getSchemaFlatCombinations(sound, depth, context.visitedSchemaRefs.toMutableSet(), budget, resolve),
            unionBaseline = if (sound !== deref) UnionBaseline(deref, context) else null,
        )
    }

    @PublishedApi
    internal fun logUnsupportedComposition(location: String, operationId: String) {
        log.info(
            "Not generated: unsupported composition at {} of operation {}. oneOf/anyOf branch constraints are not mutated " +
                "because a value invalid for one branch may be valid for another; only whole-schema constraints are used.",
            location,
            operationId,
        )
    }
}

/**
 * Flat [schemas] to mutate for negative cases.
 *
 * Rules must take values through [isolate]: when union branches were skipped, a rule sees a schema without them.
 */
internal class NegativeSchemas(
    val schemas: List<Schema<*>>,
    private val unionBaseline: UnionBaseline?,
) {
    /**
     * Returns [invalid], produced by a rule for [schema], with every constraint except the mutated one satisfied, or `null`
     * when the mutation does not change a valid object, for example because a branch leaves the mutated property out.
     */
    fun isolate(schema: Schema<*>, invalid: RuleValue): RuleValue? =
        if (unionBaseline == null) invalid else unionBaseline.isolate(schema, invalid)
}

/**
 * Valid objects of a schema whose `oneOf`/`anyOf` branches are not mutated.
 *
 * Rules build an object from the schema without its branches, so the properties that a branch requires are missing and the
 * object is invalid regardless of the mutation. Moving the mutation onto a valid object of the [whole] schema fixes that.
 */
internal class UnionBaseline(private val whole: Schema<*>, private val context: TestGenerationContext) {
    private val validObject: Map<String, Any?>? by lazy(LazyThreadSafetyMode.NONE) { exampleObject(whole) }
    private val objectsWithoutBranches = IdentityHashMap<Schema<*>, Map<String, Any?>>()

    fun isolate(schema: Schema<*>, invalid: RuleValue): RuleValue? {
        val target = validObject
        if (target == null || invalid.value !is Map<*, *>) return invalid
        val source = objectsWithoutBranches.getOrPut(schema) { exampleObject(schema).orEmpty() }
        val moved = moveMembers(source, invalid.value, target)
        return if (moved == target) null else invalid.copy(value = moved)
    }

    /** Applies the difference between [source] and [mutated] to [target], down to the innermost changed value. */
    private fun move(source: Any?, mutated: Any?, target: Any?): Any? = when {
        source is Map<*, *> && mutated is Map<*, *> && target is Map<*, *> -> moveMembers(source, mutated, target)
        source is List<*> && mutated is List<*> && target is List<*> && isMovable(source, mutated, target) ->
            moveItems(source, mutated, target) + target.drop(source.size)
        else -> mutated
    }

    /** A branch may ask for more items. They are kept unless the mutation is about the number of items. */
    private fun isMovable(source: List<*>, mutated: List<*>, target: List<*>): Boolean =
        source.size == target.size || (source.size < target.size && source.size == mutated.size)

    /** Equal new items stay equal: the mutation may be that they repeat. */
    private fun moveItems(source: List<*>, mutated: List<*>, target: List<*>): List<Any?> {
        val moved = ArrayList<Any?>(mutated.size)
        mutated.forEachIndexed { index, item ->
            val unchanged = if (source.getOrNull(index) == item) index else source.indexOf(item)
            val value = when {
                unchanged >= 0 -> target[unchanged]
                mutated.indexOf(item) < index -> moved[mutated.indexOf(item)]
                else -> move(source.getOrNull(index), item, target.getOrNull(index))
            }
            moved.add(value)
        }
        return moved
    }

    private fun moveMembers(source: Map<*, *>, mutated: Map<*, *>, target: Map<*, *>): Map<Any?, Any?> {
        val result = LinkedHashMap<Any?, Any?>(target)
        result.keys.removeAll(source.keys - mutated.keys)
        mutated.filter { (name, value) -> name !in source || source[name] != value }
            .forEach { (name, value) -> result[name] = move(source[name], value, target[name]) }
        return result
    }

    private fun exampleObject(schema: Schema<*>): Map<String, Any?>? = try {
        context.schemaExampleValueGenerator.getExampleObject("object", schema, context.openAPI)
    } catch (e: IllegalStateException) {
        log.debug("No valid object for a schema with oneOf/anyOf of operation {}: {}", context.operation.operationId, e.message)
        null
    }

    private companion object {
        private val log = LoggerFactory.getLogger(UnionBaseline::class.java)
    }
}
