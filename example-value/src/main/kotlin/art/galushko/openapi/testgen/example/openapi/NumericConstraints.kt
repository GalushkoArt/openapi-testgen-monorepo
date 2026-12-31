package art.galushko.openapi.testgen.example.openapi

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isInteger
import io.swagger.v3.oas.models.media.Schema
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import kotlin.math.abs

/**
 * The values that a numeric schema accepts by its bounds (OpenAPI 3.0 and 3.1 forms), `multipleOf` and integer type.
 *
 * Created only by [of], so the properties always agree with each other and at least one value is accepted.
 *
 * @property step positive distance between accepted values. A number without `multipleOf` accepts every value inside
 *   the bounds; its step is only a convenient distance that fits between them
 * @property lowerBound the stricter of `minimum` and the 3.1 `exclusiveMinimum`, or null when there is none
 * @property upperBound the stricter of `maximum` and the 3.1 `exclusiveMaximum`, or null when there is none
 */
public class NumericConstraints private constructor(
    public val step: BigDecimal,
    public val lowerBound: Bound?,
    public val upperBound: Bound?,
    private val continuous: Boolean,
) {
    /**
     * Accepted value to start from at the lower bound, or null without a lower bound.
     *
     * It is the smallest accepted value, except for a number with an exclusive bound and without `multipleOf`, which has no
     * smallest value: `exclusiveMinimum: 0` gives 1, although 0.5 is accepted too.
     */
    public val lowest: BigDecimal? = lowerBound?.let { closestAccepted(it, RoundingMode.CEILING, step) }

    /** Accepted value to start from at the upper bound, or null without an upper bound. The counterpart of [lowest]. */
    public val highest: BigDecimal? = upperBound?.let { closestAccepted(it, RoundingMode.FLOOR, step.negate()) }

    /** Whether [value] satisfies the bounds, `multipleOf` and the integer type. */
    public fun contains(value: BigDecimal): Boolean = withinBounds(value) && isMultiple(value)

    /** Whether [value] satisfies the bounds alone. */
    public fun withinBounds(value: BigDecimal): Boolean =
        (lowerBound == null || lowerBound.admits(value.compareTo(lowerBound.value))) &&
            (upperBound == null || upperBound.admits(upperBound.value.compareTo(value)))

    /** Whether [value] satisfies `multipleOf` and the integer type alone. */
    public fun isMultiple(value: BigDecimal): Boolean = continuous || value.remainder(step).signum() == 0

    private fun closestAccepted(bound: Bound, rounding: RoundingMode, inwards: BigDecimal): BigDecimal {
        val closest = if (continuous) bound.value else bound.value.divide(step, 0, rounding).multiply(step)
        return if (bound.exclusive && closest.compareTo(bound.value) == 0) closest.add(inwards) else closest
    }

    /** A declared bound; an [exclusive] one is not accepted itself. */
    public class Bound internal constructor(public val value: BigDecimal, public val exclusive: Boolean) {
        /** [side] is the sign of the distance from the bound to a value, positive on the accepted side. */
        internal fun admits(side: Int): Boolean = side > 0 || (side == 0 && !exclusive)

        override fun toString(): String = "Bound(value=$value, exclusive=$exclusive)"
    }

    public companion object {
        /** Arithmetic on numbers like `1e-1000000000` would exhaust the memory. */
        private const val MAX_NUMERIC_SCALE = 10_000
        private val BIG_DECIMAL_TWO: BigDecimal = BigDecimal.valueOf(2L)
        private val BIG_DECIMAL_FOUR: BigDecimal = BigDecimal.valueOf(4L)

        /**
         * Reads the constraints of [schema].
         *
         * @throws IllegalStateException if they accept no value (for example `minimum` above `maximum`, or no multiple of
         *   `multipleOf` inside the bounds) or a number exceeds the supported scale
         */
        @JvmStatic
        public fun of(schema: Schema<*>): NumericConstraints {
            checkSupportedScale(schema.multipleOf, "multipleOf")
            checkSupportedScale(schema.minimum, "minimum")
            checkSupportedScale(schema.maximum, "maximum")
            checkSupportedScale(schema.exclusiveMinimumValue, "exclusiveMinimum")
            checkSupportedScale(schema.exclusiveMaximumValue, "exclusiveMaximum")

            val lower = lowerBound(schema)
            val upper = upperBound(schema)
            val multipleOf = schema.multipleOf?.takeIf { it.signum() > 0 }
            val continuous = multipleOf == null && !isInteger(schema)
            val step = when {
                continuous -> continuousStep(lower, upper)
                multipleOf == null -> BigDecimal.ONE
                isInteger(schema) -> smallestIntegerMultiple(multipleOf)
                else -> multipleOf
            }
            val constraints = NumericConstraints(step, lower, upper, continuous)
            val lowest = constraints.lowest
            val highest = constraints.highest
            check(lowest == null || highest == null || lowest <= highest) {
                "Numeric schema has no feasible value: minimum=${schema.minimum}, maximum=${schema.maximum}, " +
                    "exclusiveMinimum=${schema.exclusiveMinimum ?: schema.exclusiveMinimumValue}, " +
                    "exclusiveMaximum=${schema.exclusiveMaximum ?: schema.exclusiveMaximumValue}, multipleOf=${schema.multipleOf}"
            }
            return constraints
        }

        /** Strips trailing zeros without producing scientific notation (`10` stays `10`, `1.50` becomes `1.5`). */
        @JvmStatic
        public fun normalize(value: BigDecimal): BigDecimal {
            if (value.scale() == 0) return value
            val stripped = value.stripTrailingZeros()
            return if (stripped.scale() < 0) stripped.setScale(0) else stripped
        }

        /**
         * Rejects a number whose scale is too large to calculate with.
         *
         * @throws IllegalStateException if [value], which comes from [fieldName] of the schema, exceeds the supported scale
         */
        @JvmStatic
        public fun checkSupportedScale(value: BigDecimal?, fieldName: String) {
            check(value == null || abs(value.scale().toLong()) <= MAX_NUMERIC_SCALE) {
                "Numeric schema $fieldName scale ${value?.scale()} exceeds supported limit $MAX_NUMERIC_SCALE"
            }
        }

        private fun lowerBound(schema: Schema<*>): Bound? = listOfNotNull(
            schema.exclusiveMinimumValue?.let { Bound(it, exclusive = true) },
            schema.minimum?.let { Bound(it, exclusive = schema.exclusiveMinimum == true) },
        ).maxWithOrNull(compareBy<Bound> { it.value }.thenBy { it.exclusive })

        private fun upperBound(schema: Schema<*>): Bound? = listOfNotNull(
            schema.exclusiveMaximumValue?.let { Bound(it, exclusive = true) },
            schema.maximum?.let { Bound(it, exclusive = schema.exclusiveMaximum == true) },
        ).maxWithOrNull(compareByDescending<Bound> { it.value }.thenBy { it.exclusive })

        /** `1`, or a smaller power of ten when a step of `1` from every exclusive bound does not stay between close bounds. */
        private fun continuousStep(lower: Bound?, upper: Bound?): BigDecimal {
            if (lower == null || upper == null) return BigDecimal.ONE
            val span = upper.value.subtract(lower.value)
            if (span.signum() <= 0) return BigDecimal.ONE
            val unitStepFits = when {
                lower.exclusive && upper.exclusive -> span > BIG_DECIMAL_TWO
                lower.exclusive || upper.exclusive -> span > BigDecimal.ONE
                else -> span >= BigDecimal.ONE
            }
            if (unitStepFits) return BigDecimal.ONE
            val quarter = span.divide(BIG_DECIMAL_FOUR)
            return BigDecimal.ONE.scaleByPowerOfTen(quarter.precision() - quarter.scale() - 1).min(BigDecimal.ONE)
        }

        /** The numerator of [multipleOf] as a reduced fraction: `0.35` is 7/20, so its smallest integer multiple is 7. */
        private fun smallestIntegerMultiple(multipleOf: BigDecimal): BigDecimal {
            if (multipleOf.stripTrailingZeros().scale() <= 0) return multipleOf
            val numerator = multipleOf.unscaledValue()
            return BigDecimal(numerator / numerator.gcd(BigInteger.TEN.pow(multipleOf.scale())))
        }
    }
}
