package art.galushko.openapi.testgen.example.generator.internal

import art.galushko.openapi.testgen.example.openapi.SchemaShallowCopy
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isString
import art.galushko.openapi.testgen.example.providers.ConstValueProvider
import art.galushko.openapi.testgen.example.providers.DateTimeValueProvider
import art.galushko.openapi.testgen.example.providers.DateValueProvider
import art.galushko.openapi.testgen.example.providers.EmailValueProvider
import art.galushko.openapi.testgen.example.providers.EnumValueProvider
import art.galushko.openapi.testgen.example.providers.UuidValueProvider
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.media.Schema

internal fun checkMinLengthFits(schema: Schema<*>, maxStringLength: Int) {
    val minLength = schema.minLength ?: return
    check(!isString(schema) || minLength <= maxStringLength) {
        "String is unrepresentable: minLength $minLength exceeds exampleValues.maxStringLength $maxStringLength"
    }
}

/**
 * Asks [provider] for a value, and once more with a lower `maxLength` when its value for a `pattern` exceeds `maxStringLength`.
 *
 * @throws IllegalStateException if the second value does not fit either
 */
internal fun provideWithinStringLimit(provider: SchemaValueProvider, schema: Schema<*>, ctx: ExampleGenerationContext): Any? {
    val limit = ctx.options.maxStringLength
    val value = provider.provide(schema, ctx.variationIndex)
    val mayBeShortened = leavesLengthToPattern(schema, limit) && !hasFixedValues(provider)
    if (value !is String || value.length <= limit || !mayBeShortened) return value

    val shorterValue = provider.provide(SchemaShallowCopy.copy(schema).also { it.maxLength = limit }, ctx.variationIndex)
    if (shorterValue is String && shorterValue.length <= limit) return shorterValue
    error(
        "String ${ctx.name} is unrepresentable: pattern '${schema.pattern}' requires length " +
            "${value.length} exceeding exampleValues.maxStringLength $limit"
    )
}

/** Whether only the `pattern` decides the length: a `maxLength` within the [limit] has already asked for a short enough value. */
private fun leavesLengthToPattern(schema: Schema<*>, limit: Int): Boolean =
    isString(schema) && schema.pattern != null && (schema.maxLength == null || schema.maxLength > limit)

/** The values of these providers do not come from `pattern` and are never cut. */
private fun hasFixedValues(provider: SchemaValueProvider): Boolean =
    provider is EnumValueProvider || provider is ConstValueProvider || provider is UuidValueProvider ||
        provider is EmailValueProvider || provider is DateValueProvider || provider is DateTimeValueProvider
