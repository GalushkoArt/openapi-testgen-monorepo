package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema
import java.util.Collections
import java.util.IdentityHashMap

/** How much of a composition a result covers, from best to worst. A result is only as good as its worst part. */
internal enum class Coverage {
    COMPLETE,

    /** Subschemas below the depth limit are missing, so the result holds only for the depth at which the schema was reached. */
    CUT_BY_DEPTH,

    /** Subschemas that were already visited are missing, so the result holds only for the path that led to the schema. */
    CUT_BY_PATH,
}

/**
 * Result for one schema, with the facts that decide where else it can be used.
 *
 * @property height how many levels below the schema were visited
 * @property references the `$ref` values that would have changed the result if they had been visited before
 */
internal data class TraversalOutcome<T>(
    val value: T,
    val coverage: Coverage = Coverage.COMPLETE,
    val height: Int = 0,
    val references: Set<String> = emptySet(),
)

/** Collects the [TraversalOutcome] of a schema while its subschemas are visited. */
internal class TraversalTracker {
    private var coverage = Coverage.COMPLETE
    private var height = 0
    private val references = mutableSetOf<String>()

    /** Adds the reference of [schema] to [visitedRefs]. Returns false if it was visited before and the schema must be left out. */
    fun enter(schema: Schema<*>, visitedRefs: MutableSet<String>): Boolean {
        val ref = schema.`$ref` ?: return true
        references += ref
        val unvisited = visitedRefs.add(ref)
        if (!unvisited) coverage = Coverage.CUT_BY_PATH
        return unvisited
    }

    /** Takes into account that [visitedRefs] decide which subschemas of [schema] are used. */
    fun noteSubschemaRefs(schema: Schema<*>, visitedRefs: Set<String>) {
        val refs = subschemasOf(schema).mapNotNull { it.`$ref` }
        references += refs
        if (refs.any { it in visitedRefs }) coverage = Coverage.CUT_BY_PATH
    }

    /** Adds the outcome of a schema that is [levels] deeper than this one and returns its value. */
    fun <T> include(outcome: TraversalOutcome<T>, levels: Int = 1): T {
        coverage = maxOf(coverage, outcome.coverage)
        height = maxOf(height, outcome.height + levels)
        references += outcome.references
        return outcome.value
    }

    fun <T> outcome(value: T): TraversalOutcome<T> = TraversalOutcome(value, coverage, height, references)
}

/** Outcomes that can be used again when the same schema instance is reached another time. */
internal class TraversalMemo<T>(private val maxDepth: Int) {
    private val complete = IdentityHashMap<Schema<*>, TraversalOutcome<T>>()
    private val cutByDepth = IdentityHashMap<Schema<*>, MutableMap<Int, TraversalOutcome<T>>>()

    fun lookup(schema: Schema<*>, depth: Int, visitedRefs: Set<String>): TraversalOutcome<T>? {
        fun usable(outcome: TraversalOutcome<T>) = outcome.references.none { it in visitedRefs }
        return complete[schema]?.takeIf { depth + it.height <= maxDepth && usable(it) }
            ?: cutByDepth[schema]?.get(depth)?.takeIf(::usable)
    }

    fun record(schema: Schema<*>, depth: Int, outcome: TraversalOutcome<T>) {
        when (outcome.coverage) {
            Coverage.COMPLETE -> complete[schema] = outcome
            Coverage.CUT_BY_DEPTH -> cutByDepth.getOrPut(schema) { HashMap() }[depth] = outcome
            Coverage.CUT_BY_PATH -> Unit
        }
    }
}

internal fun <T> newIdentitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
