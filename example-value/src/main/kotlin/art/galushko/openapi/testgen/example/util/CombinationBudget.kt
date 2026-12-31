package art.galushko.openapi.testgen.example.util

import art.galushko.openapi.testgen.model.error.BudgetExceededException
import art.galushko.openapi.testgen.model.error.ErrorContext

/**
 * Tracks and enforces budget limits during schema combination generation.
 *
 * Prevents combinatorial explosion by failing fast when the number of schema
 * combinations exceeds the configured limit. This protects against OOM errors
 * when processing OpenAPI specs with deeply nested oneOf/anyOf/allOf structures.
 */
public class CombinationBudget(
    private val limit: Int,
    private val errorContext: ErrorContext,
) {
    private var used: Long = 0L

    /**
     * Current number of combinations generated.
     */
    public val combinationsUsed: Int
        get() = used.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /**
     * Records additional combinations and throws if the budget exceeded.
     *
     * @param count Number of new combinations to add (must be non-negative)
     * @throws IllegalArgumentException if [count] is negative
     * @throws BudgetExceededException if adding these combinations would exceed the limit
     */
    public fun consume(count: Int) {
        require(count >= 0) { "Combination count must be non-negative, was $count" }
        val next = used + count.toLong()
        if (next > limit.toLong()) {
            // Latch exhausted state while avoiding 32-bit signed overflow wrap-around
            used = next.coerceAtMost(Int.MAX_VALUE.toLong())
            throw BudgetExceededException(
                budgetType = BudgetExceededException.BudgetType.SCHEMA_COMBINATIONS,
                context = errorContext,
                used = combinationsUsed,
                limit = limit,
            )
        }
        used = next
    }
}
