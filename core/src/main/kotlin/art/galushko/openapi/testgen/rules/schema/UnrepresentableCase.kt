package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.SchemaValidationRule
import org.slf4j.LoggerFactory

/** Reports that the operation gets no case of this rule, because its value would exceed a limit of `exampleValues`. */
internal fun SchemaValidationRule.logUnrepresentable(context: TestGenerationContext, reason: String) {
    LoggerFactory.getLogger(javaClass).info(
        "Boundary case unrepresentable for operation {}: {}; '{}' is not generated",
        context.operation.operationId ?: "unknown", reason, getRuleName(),
    )
}
