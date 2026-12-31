package art.galushko.openapi.testgen.example.providers

import art.galushko.openapi.testgen.example.openapi.NumericConstraints
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isNumber
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.media.Schema
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Provides number values for numeric schemas.
 *
 * The baseline (variation 0) is the smallest value of the feasible set defined by `minimum`/`maximum`
 * (inclusive or exclusive, OpenAPI 3.0 and 3.1 forms) and `multipleOf`; when only an upper bound exists the
 * baseline is the largest feasible value. Later variations step through the feasible set and wrap around
 * when it is bounded on both sides.
 *
 * @throws IllegalStateException if the constraints admit no value
 */
public class NumberValueProvider : SchemaValueProvider {
    override fun provide(schema: Schema<*>, variationIndex: Int): Any? {
        if (!isNumber(schema)) {
            return null
        }
        return getGenericExampleNumberValue(schema, variationIndex)
    }

    private fun getGenericExampleNumberValue(schema: Schema<*>, variationIndex: Int): BigDecimal {
        if (isUnconstrained(schema)) {
            return if (variationIndex == 0) BigDecimal.ONE else BigDecimal.valueOf(variationIndex.toLong() + 1L)
        }

        val constraints = NumericConstraints.of(schema)
        val step = constraints.step
        val lower = constraints.lowest
        val upper = constraints.highest
        if (variationIndex == 0) {
            return NumericConstraints.normalize(lower ?: upper ?: step)
        }

        val value = computeVariedValue(step, lower, upper, variationIndex)
        return NumericConstraints.normalize(value)
    }

    private fun isUnconstrained(schema: Schema<*>): Boolean =
        schema.minimum == null &&
            schema.maximum == null &&
            schema.exclusiveMinimumValue == null &&
            schema.exclusiveMaximumValue == null &&
            schema.multipleOf == null

    private fun computeVariedValue(step: BigDecimal, lower: BigDecimal?, upper: BigDecimal?, variationIndex: Int): BigDecimal =
        when {
            lower != null && upper != null -> {
                val count = upper.subtract(lower).divideToIntegralValue(step).toBigInteger().add(BigInteger.ONE)
                val offset = BigInteger.valueOf(variationIndex.toLong()).remainder(count)
                lower.add(step.multiply(BigDecimal(offset)))
            }
            lower != null -> lower.add(step.multiply(BigDecimal.valueOf(variationIndex.toLong())))
            upper != null -> upper.subtract(step.multiply(BigDecimal.valueOf(variationIndex.toLong())))
            else -> step.multiply(BigDecimal.valueOf(variationIndex.toLong() + 1L))
        }
}
