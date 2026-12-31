package art.galushko.openapi.testgen.example.providers

import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorOptions
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isString
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.media.Schema

/**
 * Provides plain string values for string schemas without specific format.
 *
 * The baseline is the shortest valid string (`minLength`, at least one character); varied values encode
 * `variationIndex` in base-N over [validCharsString], growing the string only as far as `maxLength` allows.
 *
 * @param validCharsString characters used to build values
 * @param maxStringLength largest string that may be allocated; a `minLength` above it fails fast
 */
public class PlainStringValueProvider @JvmOverloads constructor(
    public val validCharsString: String = DEFAULT_VALID_CHARS_STRING,
    private val maxStringLength: Int = SchemaExampleValueGeneratorOptions.DEFAULT_MAX_STRING_LENGTH,
) : SchemaValueProvider {
    /** Without repeated characters, which would make different variations equal. */
    private val alphabet: String = validCharsString.toSet().joinToString("")
    private val singleCharBaseline: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        alphabet.substring(0, 1)
    }

    override fun provide(schema: Schema<*>, variationIndex: Int): Any? {
        if (!isString(schema)) {
            return null
        }
        return getVariedPlainString(schema, variationIndex)
    }

    private fun getVariedPlainString(schema: Schema<*>, variationIndex: Int): String {
        require(validCharsString.isNotEmpty()) { "validCharsString must not be empty" }
        val minLength = schema.minLength ?: 0
        check(minLength <= maxStringLength) {
            "String is unrepresentable: minLength $minLength exceeds exampleValues.maxStringLength $maxStringLength"
        }
        val base = alphabet.length
        val baseLength = resolveBaseLength(schema, minLength, variationIndex, base)
        if (baseLength <= 0) {
            return ""
        }
        if (variationIndex <= 0 || base == 1) {
            return if (baseLength == 1) singleCharBaseline else singleCharBaseline.repeat(baseLength)
        }
        return encodeVariation(baseLength, variationIndex, base)
    }

    private fun resolveBaseLength(schema: Schema<*>, minLength: Int, variationIndex: Int, base: Int): Int {
        val rawLength = if (base == 1) {
            val minValidLength = maxOf(minLength, 1)
            if (variationIndex > 0) {
                (minValidLength.toLong() + variationIndex.toLong()).coerceAtMost(maxStringLength.toLong()).toInt()
            } else {
                minValidLength
            }
        } else {
            maxOf(minLength, 1, digits(variationIndex, base))
        }
        val clampedToMax = schema.maxLength?.let { minOf(rawLength, it) } ?: rawLength
        return clampedToMax.coerceAtMost(maxStringLength)
    }

    private fun encodeVariation(baseLength: Int, variationIndex: Int, base: Int): String {
        val result = CharArray(baseLength)
        result.fill(alphabet[0])
        var remaining = variationIndex
        var position = baseLength - 1
        while (remaining > 0 && position >= 0) {
            result[position] = alphabet[remaining % base]
            remaining /= base
            position--
        }
        return String(result)
    }

    private fun digits(value: Int, base: Int): Int {
        if (value <= 0) return 1
        if (base == 1) return (value.toLong() + 1L).coerceAtMost(maxStringLength.toLong()).toInt()
        var digits = 1
        var remaining = value / base
        while (remaining > 0) {
            digits++
            remaining /= base
        }
        return digits
    }

    public companion object {
        public const val DEFAULT_VALID_CHARS_STRING: String = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    }
}
