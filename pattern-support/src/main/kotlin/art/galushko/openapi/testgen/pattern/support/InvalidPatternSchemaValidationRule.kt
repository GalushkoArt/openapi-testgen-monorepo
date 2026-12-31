package art.galushko.openapi.testgen.pattern.support

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SimpleSchemaValidationRule
import art.galushko.openapi.testgen.pattern.value.PatternValueGenerator
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory

/**
 * Produces a string that does NOT match the schema pattern.
 *
 * Applies to string schemas with `pattern`. Returns a single [RuleValue] with rule name
 * "Invalid Pattern" when generation succeeds.
 *
 * Delegates to [PatternValueGenerator] to synthesize a deterministic, HTTP-transport-safe
 * non-matching string. If generation fails (for example, the pattern accepts all transport-safe
 * strings or uses an unsupported regex construct), returns an empty sequence (skips the rule).
 *
 * ## Supported Pattern Limits
 * - Backreferences and unpinned/nested multi-character lookarounds are unsupported
 * - Patterns that match all HTTP-transport-safe strings (e.g., `.*`) cannot produce a safe witness
 * - Patterns exceeding resource limits, and schemas whose `minLength` or shortest non-matching string
 *   exceeds `exampleValues.maxStringLength`, are skipped
 */
internal class InvalidPatternSchemaValidationRule(
    private val patternValueGenerator: PatternValueGenerator,
) : SimpleSchemaValidationRule {

    override fun getRuleName(): String = "Invalid Pattern"

    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val s = SchemaTypeHelpers.tryGetSchemaFromRef(schema, context.openAPI)
        if (s.pattern == null || !SchemaTypeHelpers.isString(s)) return emptySequence()

        val limit = context.schemaExampleValueGenerator.options.maxStringLength
        val minLength = s.minLength
        if (minLength != null && minLength > limit) {
            log.info(
                "Boundary case unrepresentable for operation {}: minLength {} exceeds exampleValues.maxStringLength {}; " +
                    "'Invalid Pattern' is not generated",
                context.operation.operationId ?: "unknown",
                minLength,
                limit,
            )
            return emptySequence()
        }
        val firstValue = patternValueGenerator.generateInvalidValue(s.pattern, minLength, s.maxLength?.coerceAtMost(limit))
        if (firstValue == null) {
            log.info("Failed to generate invalid value for pattern '{}' - skipping rule", s.pattern)
            return emptySequence()
        }
        // Without maxLength the shortest invalid value may exceed the limit, so ask again with the limit as the bound.
        val invalidValue = if (firstValue.length <= limit) firstValue else patternValueGenerator.generateInvalidValue(s.pattern, minLength, limit)
        if (invalidValue == null) {
            log.info(
                "Boundary case unrepresentable for operation {}: invalid pattern string of {} characters exceeds " +
                    "exampleValues.maxStringLength {}; 'Invalid Pattern' is not generated",
                context.operation.operationId ?: "unknown",
                firstValue.length,
                limit,
            )
            return emptySequence()
        }
        return listOf(RuleValue(getRuleName(), invalidValue)).asSequence()
    }

    private companion object {
        private val log = LoggerFactory.getLogger(InvalidPatternSchemaValidationRule::class.java)
    }
}
