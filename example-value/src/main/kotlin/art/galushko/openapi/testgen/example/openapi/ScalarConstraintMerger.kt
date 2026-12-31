package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.Schema
import java.math.BigDecimal
import kotlin.math.abs

/** Narrows the scalar constraints of a schema to what another schema allows as well. */
internal object ScalarConstraintMerger {
    private const val MAX_MULTIPLE_OF_SCALE = 10_000L

    fun meet(target: Schema<*>, incoming: Schema<*>) {
        meetMinimum(target, incoming)
        meetMaximum(target, incoming)
        target.exclusiveMinimumValue = highest(target.exclusiveMinimumValue, incoming.exclusiveMinimumValue)
        target.exclusiveMaximumValue = lowest(target.exclusiveMaximumValue, incoming.exclusiveMaximumValue)
        target.multipleOf = commonMultiple(target.multipleOf, incoming.multipleOf)

        target.minLength = highest(target.minLength, incoming.minLength)
        target.maxLength = lowest(target.maxLength, incoming.maxLength)
        target.minItems = highest(target.minItems, incoming.minItems)
        target.maxItems = lowest(target.maxItems, incoming.maxItems)
        target.minContains = highest(target.minContains, incoming.minContains)
        target.maxContains = lowest(target.maxContains, incoming.maxContains)
        target.minProperties = highest(target.minProperties, incoming.minProperties)
        target.maxProperties = lowest(target.maxProperties, incoming.maxProperties)

        // Two patterns or formats cannot be combined, so the first one wins.
        target.pattern = target.pattern ?: incoming.pattern
        target.format = target.format ?: incoming.format
        if (target.specVersion == SpecVersion.V30) target.type = target.type ?: incoming.type

        if (incoming.readOnly == true) target.readOnly = true
        if (incoming.writeOnly == true) target.writeOnly = true
    }

    private fun <T : Comparable<T>> lowest(a: T?, b: T?): T? = if (a == null || b == null) a ?: b else minOf(a, b)

    private fun <T : Comparable<T>> highest(a: T?, b: T?): T? = if (a == null || b == null) a ?: b else maxOf(a, b)

    private fun meetMinimum(target: Schema<*>, incoming: Schema<*>) {
        val minimum = incoming.minimum ?: return
        val current = target.minimum
        if (current == null || minimum > current) {
            target.minimum = minimum
            target.exclusiveMinimum = incoming.exclusiveMinimum
        } else if (minimum.compareTo(current) == 0 && incoming.exclusiveMinimum == true) {
            target.exclusiveMinimum = true
        }
    }

    private fun meetMaximum(target: Schema<*>, incoming: Schema<*>) {
        val maximum = incoming.maximum ?: return
        val current = target.maximum
        if (current == null || maximum < current) {
            target.maximum = maximum
            target.exclusiveMaximum = incoming.exclusiveMaximum
        } else if (maximum.compareTo(current) == 0 && incoming.exclusiveMaximum == true) {
            target.exclusiveMaximum = true
        }
    }

    /** Least common multiple. Keeps [a] when the scales are too large to calculate it in reasonable time. */
    private fun commonMultiple(a: BigDecimal?, b: BigDecimal?): BigDecimal? {
        val positiveB = b?.takeIf { it.signum() > 0 }
        val positiveA = a?.takeIf { it.signum() > 0 } ?: return positiveB
        if (positiveB == null || positiveA.compareTo(positiveB) == 0) return positiveA

        val first = positiveA.stripTrailingZeros()
        val second = positiveB.stripTrailingZeros()
        val scale = maxOf(first.scale(), second.scale())
        val scaleDifference = abs(first.scale().toLong() - second.scale())
        if (abs(scale.toLong()) > MAX_MULTIPLE_OF_SCALE || scaleDifference > MAX_MULTIPLE_OF_SCALE) return positiveA

        val firstUnits = first.movePointRight(scale).toBigIntegerExact()
        val secondUnits = second.movePointRight(scale).toBigIntegerExact()
        val multiple = firstUnits / firstUnits.gcd(secondUnits) * secondUnits
        return NumericConstraints.normalize(BigDecimal(multiple, scale))
    }
}
