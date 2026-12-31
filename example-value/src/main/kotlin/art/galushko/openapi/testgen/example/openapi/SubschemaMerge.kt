package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema

/** Merges composed schemas with their subschemas. An instance serves one call of [SchemaMerger], so that it can reuse results. */
internal class SubschemaMerge(
    private val maxDepth: Int,
    private val resolve: (Schema<*>) -> Schema<*>,
) {
    private val memo = TraversalMemo<Schema<*>>(maxDepth)
    private val combiner = ResolvedSchemaCombiner(resolve)

    /** Merges [input] with all its `allOf` conjuncts and with the `oneOf` and `anyOf` branches that [UnionBranchPicker] selects. */
    fun mergeWithSubschemas(
        input: Schema<*>,
        depth: Int,
        visitedRefs: MutableSet<String>,
        activePath: MutableSet<Schema<*>>,
    ): TraversalOutcome<Schema<*>> {
        if (!hasSubschemas(input)) return TraversalOutcome(input)
        memo.lookup(input, depth, visitedRefs)?.let { return it }
        if (!activePath.add(input)) return TraversalOutcome(withoutSubschemas(input), Coverage.CUT_BY_PATH)
        try {
            val tracker = TraversalTracker()
            tracker.noteSubschemaRefs(input, visitedRefs)
            val members = input.allOf.orEmpty().filter { isUnvisited(it, visitedRefs) } +
                UnionBranchPicker.pick(input, visitedRefs)
            val merged = tracker.include(merge(input, members, depth + 1, visitedRefs, activePath))
            return tracker.outcome(merged).also { memo.record(input, depth, it) }
        } finally {
            activePath.remove(input)
        }
    }

    /** Merges [source] with [schemasToMerge], each of them merged with its own subschemas first. */
    fun merge(
        source: Schema<*>,
        schemasToMerge: List<Schema<*>>,
        depth: Int,
        visitedRefs: MutableSet<String>,
        activePath: MutableSet<Schema<*>>,
    ): TraversalOutcome<Schema<*>> {
        if (depth > maxDepth) return TraversalOutcome(withoutSubschemas(source), Coverage.CUT_BY_DEPTH)
        val tracker = TraversalTracker()
        if (!tracker.enter(source, visitedRefs)) return tracker.outcome(withoutSubschemas(source))

        val inputs = ArrayList<Schema<*>>(schemasToMerge.size)
        for (schema in schemasToMerge) {
            if (!tracker.enter(schema, visitedRefs)) continue
            val resolved = resolve(schema)
            inputs += if (hasSubschemas(resolved)) {
                tracker.include(mergeWithSubschemas(resolved, depth, visitedRefs.toMutableSet(), activePath), levels = 0)
            } else {
                resolved
            }
        }
        return tracker.outcome(combiner.combine(source, inputs))
    }
}
