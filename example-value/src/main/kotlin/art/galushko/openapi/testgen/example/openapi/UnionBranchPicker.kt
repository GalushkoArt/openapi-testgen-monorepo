package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema

/** Chooses the `oneOf` and `anyOf` branches that an example value satisfies. */
internal object UnionBranchPicker {

    /** Returns the first unvisited branch of `oneOf` or `anyOf`. When the schema has both, the branches together satisfy both. */
    fun pick(schema: Schema<*>, visitedRefs: Set<String>): List<Schema<*>> {
        val oneOfs = candidates(schema.oneOf, visitedRefs)
        val anyOfs = candidates(schema.anyOf, visitedRefs)
        if (oneOfs.isEmpty() || anyOfs.isEmpty()) return (oneOfs + anyOfs).take(1)
        return pickFromBoth(SchemaEquivalence.distinctSchemas(oneOfs), SchemaEquivalence.distinctSchemas(anyOfs))
    }

    /** `anyOf: [{type: "null"}, X]` is the 3.1 spelling of a nullable X, and an example is always a value of X. */
    private fun candidates(branches: List<Schema<*>>?, visitedRefs: Set<String>): List<Schema<*>> {
        val unvisited = branches.orEmpty().filter { isUnvisited(it, visitedRefs) }
        return unvisited.filterNot { it.types?.singleOrNull() == "null" }.ifEmpty { unvisited }
    }

    /** Returns two different branches if possible. A branch that both unions list satisfies both, so the other one can come from either. */
    private fun pickFromBoth(oneOfs: List<Schema<*>>, anyOfs: List<Schema<*>>): List<Schema<*>> {
        val anyOfBuckets = SchemaEquivalence.indexByBucket(anyOfs)
        val (shared, onlyInOneOf) = oneOfs.partition { SchemaEquivalence.containsEquivalent(anyOfBuckets, it) }
        if (shared.isEmpty()) return listOf(oneOfs.first(), anyOfs.first())

        val oneOfBuckets = SchemaEquivalence.indexByBucket(oneOfs)
        val notShared = onlyInOneOf.firstOrNull()
            ?: anyOfs.firstOrNull { !SchemaEquivalence.containsEquivalent(oneOfBuckets, it) }
        return if (notShared != null) listOf(notShared, shared.first()) else shared.take(2)
    }
}
