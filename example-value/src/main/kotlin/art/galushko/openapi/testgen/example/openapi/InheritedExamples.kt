package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema

/**
 * Finds the `allOf` conjunct whose `example` or `examples` also describe the whole composition.
 *
 * An example written on a conjunct is only known to satisfy that conjunct. It is taken over when nothing else in the
 * composition adds a constraint, which covers the usual `allOf: [{$ref: ...}, {description: ...}]` wrapper.
 */
internal object InheritedExamples {

    fun copyMissing(target: Schema<Any?>, source: Schema<*>, inputs: List<Schema<*>>) {
        if (hasExample(source) || !source.oneOf.isNullOrEmpty() || !source.anyOf.isNullOrEmpty()) return
        // Fewer inputs than conjuncts means a reference cycle was cut, so the remaining constraints are unknown.
        if (inputs.isEmpty() || inputs.size != source.allOf?.size) return
        val donor = inputs.firstOrNull { hasExample(it) && isAnnotationOnly(it) }
            ?: inputs.firstOrNull { hasExample(it) && isOnlyConstraint(it, inputs + source) }
            ?: return

        if (donor.example != null) target.example = donor.example
        if (donor.examples != null) target.examples = donor.examples
    }

    private fun hasExample(schema: Schema<*>): Boolean =
        schema.example != null || !schema.examples.isNullOrEmpty()

    private fun isOnlyConstraint(candidate: Schema<*>, members: List<Schema<*>>): Boolean =
        members.all { it === candidate || (!constrainsBeyondType(it) && (typesOf(it).isEmpty() || typesOf(it) == typesOf(candidate))) }

    private fun isAnnotationOnly(schema: Schema<*>): Boolean = typesOf(schema).isEmpty() && !constrainsBeyondType(schema)

    private fun typesOf(schema: Schema<*>): Set<String> = schema.types?.takeIf { it.isNotEmpty() } ?: setOfNotNull(schema.type)

    private fun constrainsBeyondType(schema: Schema<*>): Boolean =
        hasScalarConstraint(schema) || hasNumericConstraint(schema) || hasStructuralConstraint(schema)

    private fun hasScalarConstraint(schema: Schema<*>): Boolean = listOf(
        schema.`$ref`, schema.format, schema.pattern, schema.minLength, schema.maxLength, schema.enum, schema.const, schema.not,
        schema.`if`, schema.contentEncoding, schema.contentMediaType, schema.contentSchema,
    ).any { it != null }

    private fun hasNumericConstraint(schema: Schema<*>): Boolean = listOf(
        schema.minimum, schema.maximum, schema.exclusiveMinimumValue, schema.exclusiveMaximumValue, schema.multipleOf,
    ).any { it != null }

    private fun hasStructuralConstraint(schema: Schema<*>): Boolean = listOf(
        schema.properties, schema.required, schema.additionalProperties, schema.minProperties, schema.maxProperties,
        schema.patternProperties, schema.propertyNames, schema.unevaluatedProperties, schema.dependentRequired, schema.dependentSchemas,
        schema.items, schema.prefixItems, schema.minItems, schema.maxItems, schema.uniqueItems, schema.contains, schema.unevaluatedItems,
    ).any { it != null }
}
