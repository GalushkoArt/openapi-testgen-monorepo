package art.galushko.openapi.testgen.rules.composed

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isObject
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleContainer
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SchemaValidationRule
import art.galushko.openapi.testgen.testdata.tryGetExample
import art.galushko.openapi.testgen.util.SchemaCombinations
import art.galushko.openapi.testgen.util.isReadOnlyProperty
import io.swagger.v3.oas.models.media.Schema
import org.slf4j.LoggerFactory

/**
 * Applies nested property validation rules to object schemas, producing invalid object examples.
 *
 * Inputs: object schema (dereferenced) and [TestGenerationContext].
 * Output: [RuleValue]s whose descriptions are prefixed with "Object Property <name> " and whose values are objects
 * with an invalid property value.
 * Constraints: applies only to object schemas with properties; `readOnly` properties are not mutated
 * because they are not part of a request payload; skips when recursion depth exceeds
 * `TestGenerationSettings.maxSchemaDepth` or when schema cycles are detected via `$ref` or identity-based checks.
 * Determinism: preserves rule order from [RuleContainer] and schema-combination order from `SchemaCombinations`
 * (multi-branch `oneOf`/`anyOf` constraints of a property are skipped).
 * Settings: `maxSchemaDepth` controls recursion limit (default 10); `maxSchemaCombinations` limits composed-schema
 * expansion; example generation follows `exampleValues` provider order.
 *
 * @param ruleContainer container providing access to all validation rules for recursive application
 */
internal class ObjectItemSchemaValidationRule(
    private val ruleContainer: RuleContainer,
) : SchemaValidationRule {
    override fun getRuleName(): String = "Object Property "

    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val deref = tryGetSchemaFromRef(schema, context.openAPI)
        if (!isObject(deref) || deref.properties.isNullOrEmpty()) return emptySequence()
        val baseObject = tryGetExample(context, schema, deref) {
            context.schemaExampleValueGenerator.getExampleObject("object", schema, context.openAPI)
        }
        return deref.properties.entries
            .asSequence()
            .filterNot { (_, propertySchema) -> isReadOnlyProperty(propertySchema, context.openAPI) }
            .flatMap { (propertyName, propertySchema) -> processProperty(propertyName, propertySchema, roomFor(propertyName, baseObject, deref), context) }
    }

    /** Drops an optional property from [baseObject] when adding [propertyName] would exceed `maxProperties`. */
    private fun roomFor(propertyName: String, baseObject: Map<String, Any>, schema: Schema<*>): Map<String, Any> {
        val limit = schema.maxProperties ?: return baseObject
        if (propertyName in baseObject || baseObject.size < limit) return baseObject
        val spare = baseObject.keys.firstOrNull { it !in schema.required.orEmpty() } ?: return baseObject
        return baseObject - spare
    }

    private fun processProperty(
        propName: String,
        propertySchema: Schema<*>,
        baseObject: Map<String, Any>,
        context: TestGenerationContext,
    ): Sequence<RuleValue> {
        val propSchema = tryGetSchemaFromRef(propertySchema, context.openAPI)

        val updated = context.withVisitedSchema(propSchema, propName)
        if (updated == null) {
            val reason = context.checkSkip(propSchema)
            val path = (context.schemaPath + propName).joinToString(" -> ")
            log.warn(
                "Skipping nested property '{}' for operation {}. Reason: {}. Path: {}. " +
                    $$"Suggestion: Use $ref to break the cycle or simplify the schema structure.",
                propName,
                context.operation.operationId ?: "unknown",
                reason,
                path,
            )
            return emptySequence()
        }

        val prefix = "${getRuleName()}$propName "
        val negative = SchemaCombinations.forNegativeCases(propSchema, context, context.depth, updated.combinationBudget) {
            (context.schemaPath + propName).joinToString(" -> ")
        }
        return negative.schemas.asSequence().flatMap { flat ->
            ruleContainer.getAllRules().asSequence().flatMap { rule ->
                rule.apply(flat, updated).mapNotNull { negative.isolate(flat, it) }.map { rv ->
                    val value = LinkedHashMap<String, Any>(baseObject.size + 1)
                    value.putAll(baseObject)
                    value[propName] = rv.value
                    rv.grow(prefix, value)
                }
            }
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(ObjectItemSchemaValidationRule::class.java)
    }
}


