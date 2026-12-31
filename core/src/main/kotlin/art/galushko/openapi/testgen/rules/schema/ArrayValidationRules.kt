package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isArray
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SimpleSchemaValidationRule
import art.galushko.openapi.testgen.testdata.tryGetExample
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.Schema
import kotlin.math.max

/**
 * Produces an array with fewer items than `minItems`.
 *
 * Inputs: array schema with `minItems > 0` and items schema.
 * Output: single [RuleValue] containing an array of size `minItems - 1`.
 * Constraints: returns empty when schema is not an array or lacks `minItems`/items.
 * Determinism: deterministic for identical schema/context.
 * Settings: example generation follows `TestGenerationSettings.exampleValues`.
 */
@Suppress("ComplexCondition")
internal class BelowMinItemsArraySchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "Below Min Items Array"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val s = tryGetSchemaFromRef(schema, context.openAPI)
        if (!(isArray(s) && s.minItems != null && s.minItems > 0 && s.items != null)) return emptySequence()
        val min = s.minItems
        val arr = tryGetExample(context, schema, s) {
            context.schemaExampleValueGenerator.getExampleArrayValues("array", s, context.openAPI).take(min - 1)
        }
        return listOf(RuleValue(getRuleName(), arr)).asSequence()
    }
}

/**
 * Produces an array with more items than `maxItems`.
 *
 * Inputs: array schema with `maxItems` and items schema.
 * Output: single [RuleValue] containing an array of size `maxItems + 1`.
 * Constraints: returns empty when schema is not an array, lacks `maxItems`/items, or `maxItems + 1` exceeds
 * `exampleValues.maxArrayItems` (reported as unrepresentable).
 * Determinism: deterministic for identical schema/context.
 * Settings: example generation follows `TestGenerationSettings.exampleValues`; `exampleValues.maxArrayItems` bounds allocation.
 */
internal class AboveMaxItemsArraySchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "Above Max Items Array"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val s = tryGetSchemaFromRef(schema, context.openAPI)
        if (!(isArray(s) && s.maxItems != null && s.items != null)) return emptySequence()
        val max = s.maxItems
        if (max < 0) return emptySequence()
        val targetCount = max.toLong() + 1L
        val limit = context.schemaExampleValueGenerator.options.maxArrayItems
        if (targetCount > limit) {
            logUnrepresentable(context, "an array of $targetCount items exceeds exampleValues.maxArrayItems $limit")
            return emptySequence()
        }
        // Generated like a valid array of that size, so that only `maxItems` is violated whenever the item type allows it.
        val oversized = ArraySchema().minItems(targetCount.toInt()).uniqueItems(s.uniqueItems)
        val values = tryGetExample(context, schema, s) {
            // The items are one level below the array, and there they start at 0 like the items of the other array rules.
            context.schemaExampleValueGenerator.getExampleArrayValuesByItem("arrayItem", oversized, s.items, context.openAPI, depth = -1)
        }
        return listOf(RuleValue(getRuleName(), values)).asSequence()
    }
}

/**
 * Produces an array with duplicate items when `uniqueItems = true`.
 *
 * Inputs: array schema with `uniqueItems = true` and items schema.
 * Output: single [RuleValue] containing a list with duplicated elements.
 * Constraints: returns empty when schema is not an array, lacks items, or `maxItems <= 1`.
 * Determinism: deterministic for identical schema/context.
 * Settings: example generation follows `TestGenerationSettings.exampleValues`.
 */
@Suppress("ComplexCondition")
internal class NonUniqueItemsArraySchemaValidationRule : SimpleSchemaValidationRule {
    override fun getRuleName(): String = "Non Unique Items Array"
    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        val s = tryGetSchemaFromRef(schema, context.openAPI)
        val singleItemArray = s.maxItems != null && s.maxItems <= 1
        if (!isArray(s) || s.uniqueItems != true || singleItemArray || s.items == null) return emptySequence()
        val targetSize = max(2, s.minItems ?: 2)
        val limit = context.schemaExampleValueGenerator.options.maxArrayItems
        if (targetSize > limit) {
            logUnrepresentable(context, "an array of $targetSize items exceeds exampleValues.maxArrayItems $limit")
            return emptySequence()
        }
        // The first two items are equal, the others differ from them whenever the item type allows it.
        val values = List(targetSize) { index ->
            tryGetExample(context, schema, s) {
                context.schemaExampleValueGenerator.getExampleValue("arrayItem", s.items, context.openAPI, variationIndex = if (index < 2) 0 else index)
            }
        }
        return listOf(RuleValue(getRuleName(), values)).asSequence()
    }
}
