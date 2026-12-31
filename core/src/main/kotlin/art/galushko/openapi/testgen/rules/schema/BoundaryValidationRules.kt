package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.example.openapi.NumericConstraints
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isInteger
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isNumber
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SimpleSchemaValidationRule
import art.galushko.openapi.testgen.testdata.tryGetExample
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Produces an invalid number below the lower bound of numeric schemas.
 *
 * Inputs: numeric schema with `minimum` and optional boolean `exclusiveMinimum` (OpenAPI 3.0) or with a numeric
 * `exclusiveMinimum` (OpenAPI 3.1), and optional `multipleOf`.
 * Output: single [RuleValue] with the closest value outside the lower bound that keeps the type and `multipleOf`, so an
 *   exclusive bound itself when it does; a number without `multipleOf` moves by one from an inclusive bound.
 * Constraints: returns empty when schema is not numeric or lacks a lower bound.
 * Determinism: deterministic for identical schema/context.
 * Settings: none.
 */
internal class OutOfMinimumBoundaryNumberSchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "Out Of Minimum Boundary Number"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> = outsideBound(schema, context) { s ->
        val constraints = NumericConstraints.of(
            numericSchemaLike(s).also {
                it.minimum = s.minimum
                it.exclusiveMinimum = s.exclusiveMinimum
                it.exclusiveMinimumValue = s.exclusiveMinimumValue
            }
        )
        constraints.lowest?.let { asDeclared(it.subtract(constraints.step), constraints.lowerBound) }
    }
}

/**
 * Produces an invalid number above the upper bound of numeric schemas.
 *
 * Inputs: numeric schema with `maximum` and optional boolean `exclusiveMaximum` (OpenAPI 3.0) or with a numeric
 * `exclusiveMaximum` (OpenAPI 3.1), and optional `multipleOf`.
 * Output: single [RuleValue] with the closest value outside the upper bound that keeps the type and `multipleOf`, so an
 *   exclusive bound itself when it does; a number without `multipleOf` moves by one from an inclusive bound.
 * Constraints: returns empty when schema is not numeric or lacks an upper bound.
 * Determinism: deterministic for identical schema/context.
 * Settings: none.
 */
internal class OutOfMaximumBoundaryNumberSchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "Out Of Maximum Boundary Number"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> = outsideBound(schema, context) { s ->
        val constraints = NumericConstraints.of(
            numericSchemaLike(s).also {
                it.maximum = s.maximum
                it.exclusiveMaximum = s.exclusiveMaximum
                it.exclusiveMaximumValue = s.exclusiveMaximumValue
            }
        )
        constraints.highest?.let { asDeclared(it.add(constraints.step), constraints.upperBound) }
    }
}

/**
 * Produces an invalid number that violates the `multipleOf` constraint.
 *
 * Inputs: numeric schema with `multipleOf` and optional bounds.
 * Output: single [RuleValue] with a value that is not a multiple of the constraint but stays inside the
 * schema's bounds, so only `multipleOf` is violated. Starts from the baseline example value (which is a
 * feasible multiple) and moves by half a step for numbers or by one for integers. When half a step leaves the
 * bounds, a number moves half the way to a bound instead.
 * Constraints: returns empty when schema is not numeric, lacks `multipleOf`, or when every integer is a
 * multiple (integer schema with `multipleOf` dividing 1) or no non-multiple fits inside the bounds.
 * Determinism: deterministic for identical schema/context.
 * Settings: baseline generation follows `TestGenerationSettings.exampleValues`.
 */
internal class MultipleOfBreakingSchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "MultipleOf Breaking"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val s = tryGetSchemaFromRef(schema, context.openAPI)
        val multipleOf = s.multipleOf
        if (multipleOf == null || multipleOf.signum() <= 0 || !isNumber(s)) return emptySequence()
        val constraints = NumericConstraints.of(s)
        val delta = if (isInteger(s)) {
            if (BigDecimal.ONE.remainder(multipleOf).signum() == 0) return emptySequence()
            BigDecimal.ONE
        } else {
            multipleOf.divide(BigDecimal(2), multipleOf.scale() + 1, RoundingMode.HALF_DOWN)
        }
        val baseline = baselineValue(schema, s, context)
        NumericConstraints.checkSupportedScale(baseline, "example")
        val towardsBounds = if (isInteger(s)) emptyList() else listOfNotNull(constraints.upperBound, constraints.lowerBound)
        val candidates = listOf(baseline.add(delta), baseline.subtract(delta)) +
            towardsBounds.map { it.value.add(baseline).divide(BigDecimal(2)) }
        val value = candidates.asSequence()
            .map(NumericConstraints::normalize)
            .firstOrNull { candidate -> !constraints.isMultiple(candidate) && constraints.withinBounds(candidate) }
        if (value == null) {
            log.info(
                "MultipleOf Breaking case not generated for operation {}: no non-multiple of {} fits inside the bounds [{}, {}]",
                context.operation.operationId ?: "unknown",
                multipleOf,
                constraints.lowerBound,
                constraints.upperBound,
            )
            return emptySequence()
        }
        return listOf(RuleValue(getRuleName(), value)).asSequence()
    }

    private fun baselineValue(schema: Schema<*>, deref: Schema<*>, context: TestGenerationContext): BigDecimal {
        val example = tryGetExample(context, schema, deref) {
            context.schemaExampleValueGenerator.getExampleValue("number", schema, context.openAPI)
        }
        return example as? BigDecimal ?: BigDecimal(example.toString())
    }

    private companion object {
        private val log = LoggerFactory.getLogger(MultipleOfBreakingSchemaValidationRule::class.java)
    }
}

/** The single value that [closestOutside] finds for a numeric schema, or nothing when the schema lacks the bound. */
private fun SimpleSchemaValidationRule.outsideBound(
    schema: Schema<*>,
    context: TestGenerationContext,
    closestOutside: (Schema<*>) -> BigDecimal?,
): Sequence<RuleValue> {
    val s = tryGetSchemaFromRef(schema, context.openAPI)
    if (!isNumber(s)) return emptySequence()
    val value = closestOutside(s) ?: return emptySequence()
    return listOf(RuleValue(getRuleName(), value)).asSequence()
}

/** Without bounds: a rule adds only the one that it breaks, because contradicting bounds admit no value at all. */
private fun numericSchemaLike(source: Schema<*>): Schema<Any> = Schema<Any>().also {
    it.type = source.type
    it.types = source.types
    it.multipleOf = source.multipleOf
}

/** An exclusive bound keeps the spelling of the specification: `10`, not `10.00` after arithmetic with a step of `0.01`. */
private fun asDeclared(value: BigDecimal, bound: NumericConstraints.Bound?): BigDecimal =
    bound?.value?.takeIf { it.compareTo(value) == 0 } ?: value
