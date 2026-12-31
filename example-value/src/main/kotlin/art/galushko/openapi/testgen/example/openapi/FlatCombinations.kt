package art.galushko.openapi.testgen.example.openapi

import art.galushko.openapi.testgen.example.util.CombinationBudget
import art.galushko.openapi.testgen.example.util.cartesianProduct
import io.swagger.v3.oas.models.media.Schema

/**
 * Expands a schema into one flat schema for every combination of its `oneOf` and `anyOf` branches.
 * An instance serves one call of [SchemaMerger], so that it can reuse results.
 */
internal class FlatCombinations(
    private val maxDepth: Int,
    private val budget: CombinationBudget?,
    resolve: (Schema<*>) -> Schema<*>,
) {
    private val subschemaMerge = SubschemaMerge(maxDepth, resolve)
    private val memo = TraversalMemo<List<Schema<*>>>(maxDepth)
    private val activePath = newIdentitySet<Schema<*>>()

    fun expand(schema: Schema<*>, depth: Int, visitedRefs: Set<String>): TraversalOutcome<List<Schema<*>>> {
        if (depth > maxDepth) return unexpanded(schema, Coverage.CUT_BY_DEPTH)
        if (!hasSubschemas(schema)) return unexpanded(schema, Coverage.COMPLETE)
        if (subschemasOf(schema).none { isUnvisited(it, visitedRefs) }) return unexpanded(schema, Coverage.CUT_BY_PATH)
        memo.lookup(schema, depth, visitedRefs)?.let { return it }
        if (!activePath.add(schema)) return unexpanded(schema, Coverage.CUT_BY_PATH)
        try {
            return expandChoices(schema, depth, visitedRefs).also { memo.record(schema, depth, it) }
        } finally {
            activePath.remove(schema)
        }
    }

    private fun unexpanded(schema: Schema<*>, coverage: Coverage): TraversalOutcome<List<Schema<*>>> {
        budget?.consume(1)
        return TraversalOutcome(listOf(withoutSubschemas(schema)), coverage)
    }

    private fun expandChoices(schema: Schema<*>, depth: Int, visitedRefs: Set<String>): TraversalOutcome<List<Schema<*>>> {
        val tracker = TraversalTracker()
        tracker.noteSubschemaRefs(schema, visitedRefs)
        val allOfs = schema.allOf.orEmpty().filter { isUnvisited(it, visitedRefs) }
        val results = ArrayList<Schema<*>>()
        forEachUnionChoice(schema, visitedRefs) { choice ->
            val choiceRefs = visitedRefs.toMutableSet()
            val members = (choice + allOfs).filter { tracker.enter(it, choiceRefs) }
            val alternatives = members.map { member ->
                if (hasSubschemas(member)) tracker.include(expand(member, depth + 1, choiceRefs)) else listOf(member)
            }
            // Charged before the product is built, so that the limit bounds the work and not only the distinct results.
            budget?.consume(productSize(alternatives))
            for (combination in alternatives.cartesianProduct()) {
                results += withoutSubschemas(tracker.include(mergeCombination(schema, combination, depth + 1)))
            }
        }
        return tracker.outcome(SchemaEquivalence.distinctSchemas(results))
    }

    /**
     * The members of a combination are already expanded, so their merge starts with no visited references and an empty path.
     * Its result therefore does not depend on the references visited by the expansion.
     */
    private fun mergeCombination(schema: Schema<*>, combination: List<Schema<*>>, depth: Int): TraversalOutcome<Schema<*>> =
        subschemaMerge.merge(schema, combination, depth, visitedRefs = mutableSetOf(), activePath = newIdentitySet())
            .copy(references = emptySet())

    private fun productSize(lists: List<List<Schema<*>>>): Int {
        if (lists.isEmpty()) return 0
        return lists.fold(1L) { size, list -> (size * list.size).coerceAtMost(Int.MAX_VALUE.toLong()) }.toInt()
    }
}
