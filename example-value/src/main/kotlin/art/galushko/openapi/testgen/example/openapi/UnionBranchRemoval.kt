package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema
import java.util.IdentityHashMap

/** Removes `oneOf` and `anyOf` with several branches from a schema and its conjuncts. An instance serves one call of [SchemaMerger]. */
internal class UnionBranchRemoval(
    private val maxDepth: Int,
    private val resolve: (Schema<*>) -> Schema<*>,
) {
    private val activePath = newIdentitySet<Schema<*>>()

    /** Complete results only. This traversal has no visited references, which is what [TraversalMemo] is for. */
    private val completed = IdentityHashMap<Schema<*>, TraversalOutcome<Schema<*>>>()

    fun strip(schema: Schema<*>, depth: Int): TraversalOutcome<Schema<*>> {
        completed[schema]?.takeIf { depth + it.height <= maxDepth }?.let { return it }
        if (depth > maxDepth) return TraversalOutcome(schema, Coverage.CUT_BY_DEPTH)
        if (!activePath.add(schema)) return TraversalOutcome(schema, Coverage.CUT_BY_PATH)
        try {
            return stripSubschemas(schema, depth).also { if (it.coverage == Coverage.COMPLETE) completed[schema] = it }
        } finally {
            activePath.remove(schema)
        }
    }

    private fun stripSubschemas(schema: Schema<*>, depth: Int): TraversalOutcome<Schema<*>> {
        val tracker = TraversalTracker()
        val allOf = stripMembers(schema.allOf, depth, tracker)
        val oneOf = stripUnion(schema.oneOf, depth, tracker)
        val anyOf = stripUnion(schema.anyOf, depth, tracker)
        if (allOf === schema.allOf && oneOf === schema.oneOf && anyOf === schema.anyOf) return tracker.outcome(schema)

        val copy = SchemaShallowCopy.copy(schema)
        copy.allOf = allOf
        copy.oneOf = oneOf
        copy.anyOf = anyOf
        return tracker.outcome(copy)
    }

    /** A union with a single branch is a conjunct like the members of `allOf`. */
    private fun stripUnion(branches: List<Schema<*>>?, depth: Int, tracker: TraversalTracker): List<Schema<*>>? =
        if (branches != null && branches.size > 1) null else stripMembers(branches, depth, tracker)

    /** Returns the same list when no member changes. Unchanged members keep their `$ref`. */
    private fun stripMembers(members: List<Schema<*>>?, depth: Int, tracker: TraversalTracker): List<Schema<*>>? {
        val stripped = members?.map { member ->
            val resolved = resolve(member)
            val result = tracker.include(strip(resolved, depth + 1))
            if (result === resolved) member else result
        }
        val changed = stripped != null && stripped.indices.any { stripped[it] !== members[it] }
        return if (changed) stripped else members
    }
}
