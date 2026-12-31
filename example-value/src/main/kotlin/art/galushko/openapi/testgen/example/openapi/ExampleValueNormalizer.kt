package art.galushko.openapi.testgen.example.openapi

import art.galushko.openapi.testgen.example.util.FormatConsts
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.BinaryNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.MissingNode
import com.fasterxml.jackson.databind.node.NullNode
import com.fasterxml.jackson.databind.node.NumericNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.POJONode
import com.fasterxml.jackson.databind.node.TextNode
import com.fasterxml.jackson.databind.node.ValueNode
import io.swagger.v3.oas.models.media.DateSchema
import io.swagger.v3.oas.models.media.Schema
import java.math.BigDecimal
import java.math.BigInteger
import java.net.URI
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.Period
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Normalizes schema-derived and OpenAPI-parsed example values into canonical, serialization-safe Kotlin/JDK types.
 *
 * Swagger parsers frequently materialize temporal, binary, identifier, and Jackson tree types
 * (`OffsetDateTime`, `java.util.Date`, `UUID`, `ByteArray`, `JsonNode`) on parsed OpenAPI models.
 * Normalizing these values at the example-extraction boundary ensures deterministic, timezone-safe
 * string and plain-container representations across JSON, YAML, and code-template generators.
 *
 * Notes:
 * - Raw [ByteArray] values are always Base64-encoded verbatim without guessing input encoding;
 *   `OpenApiSpecParser` preserves string provenance for `format: byte` / `format: binary` during spec parsing.
 * - Top-level `null`, [NullNode], and [MissingNode] normalize to `null`; explicit `null` entries inside
 *   maps, lists, [ObjectNode], and [ArrayNode] are preserved.
 * - Active-path reference cycles, nesting beyond [MAX_DEPTH], and graphs visiting more than [MAX_VISITED_NODES]
 *   nodes fail fast with [IllegalStateException].
 */
public object ExampleValueNormalizer {
    private const val MAX_DEPTH: Int = 64
    private const val MAX_VISITED_NODES: Int = 100_000
    private const val ISO_DATE_PATTERN: String = "yyyy-MM-dd"
    private const val UTC_ZONE_ID: String = "UTC"

    /**
     * Normalizes [value] into a canonical representation suitable for test cases and artifact generators.
     *
     * @param value raw value extracted from an OpenAPI schema, media example, or provider
     * @param schema optional OpenAPI schema providing formatting context (for example, `format: date`)
     * @return canonical value, or `null` if [value] is `null`, [NullNode], [MissingNode], or a null-wrapping [POJONode]
     * @throws IllegalStateException if a reference cycle, excessive nesting depth, or node-visit limit is encountered
     */
    @JvmStatic
    @JvmOverloads
    public fun normalize(value: Any?, schema: Schema<*>? = null): Any? {
        if (isCanonicalScalar(value)) {
            return value
        }
        if (value is NullNode || value is MissingNode) {
            return null
        }
        normalizeSimpleScalar(value, schema)?.let { return it }
        return normalizeWithState(value, schema, NormalizationState(), depth = 0)
    }

    internal fun isNullLike(value: Any?): Boolean {
        var current = value
        var depth = 0
        var activePojos: IdentityHashMap<Any, Boolean>? = null
        while (true) {
            when (current) {
                null, is NullNode, is MissingNode -> return true
                is POJONode -> {
                    depth++
                    check(depth <= MAX_DEPTH) {
                        "Example value exceeds maximum normalization nesting depth of $MAX_DEPTH"
                    }
                    val seen = activePojos ?: IdentityHashMap<Any, Boolean>().also { activePojos = it }
                    check(seen.put(current, true) == null) {
                        "Cyclic reference detected while normalizing example value"
                    }
                    current = current.pojo
                }
                else -> return false
            }
        }
    }

    @Suppress("ReturnCount")
    private fun normalizeWithState(
        value: Any?,
        schema: Schema<*>?,
        state: NormalizationState,
        depth: Int,
    ): Any? {
        state.visitedNodes++
        check(state.visitedNodes <= MAX_VISITED_NODES) {
            "Example value exceeds maximum normalization node limit of $MAX_VISITED_NODES"
        }
        if (isCanonicalScalar(value)) {
            return value
        }
        if (value is NullNode || value is MissingNode) {
            return null
        }
        normalizeSimpleScalar(value, schema)?.let { return it }

        return when (value) {
            is POJONode -> normalizeContainer(value, state, depth) {
                normalizeWithState(value.pojo, schema, state, depth + 1)
            }
            is ArrayNode -> normalizeContainer(value, state, depth) {
                normalizeElements(value.iterator(), schema, state, depth, initialCapacity = value.size())
            }
            is ObjectNode -> normalizeContainer(value, state, depth) {
                normalizeObjectNode(value, schema, state, depth)
            }
            is ValueNode -> value.asText()
            is List<*> -> normalizeContainer(value, state, depth) {
                normalizeList(value, schema, state, depth)
            }
            is Map<*, *> -> normalizeContainer(value, state, depth) {
                normalizeMap(value, schema, state, depth)
            }
            is Iterable<*> -> normalizeContainer(value, state, depth) {
                normalizeElements(value.iterator(), schema, state, depth)
            }
            is Array<*> -> normalizeContainer(value, state, depth) {
                normalizeElements(value.iterator(), schema, state, depth, initialCapacity = value.size)
            }
            else -> value
        }
    }

    private inline fun <T> normalizeContainer(
        container: Any,
        state: NormalizationState,
        depth: Int,
        block: () -> T,
    ): T {
        check(depth <= MAX_DEPTH) {
            "Example value exceeds maximum normalization nesting depth of $MAX_DEPTH"
        }
        check(state.activeContainers.put(container, true) == null) {
            "Cyclic reference detected while normalizing example value"
        }
        try {
            return block()
        } finally {
            state.activeContainers.remove(container)
        }
    }

    private fun normalizeElements(
        iterator: Iterator<Any?>,
        schema: Schema<*>?,
        state: NormalizationState,
        depth: Int,
        initialCapacity: Int? = null,
    ): List<Any?> {
        val itemSchema = schema?.items
        val result = if (initialCapacity != null) ArrayList<Any?>(initialCapacity) else ArrayList()
        while (iterator.hasNext()) {
            result.add(normalizeWithState(iterator.next(), itemSchema, state, depth + 1))
        }
        return result
    }

    private fun normalizeObjectNode(
        objectNode: ObjectNode,
        schema: Schema<*>?,
        state: NormalizationState,
        depth: Int,
    ): Map<String, Any?> {
        val result = LinkedHashMap.newLinkedHashMap<String, Any?>(objectNode.size())
        val fieldNames = objectNode.fieldNames()
        while (fieldNames.hasNext()) {
            val fieldName = fieldNames.next()
            val childSchema = resolvePropertySchema(schema, fieldName)
            result[fieldName] = normalizeWithState(objectNode[fieldName], childSchema, state, depth + 1)
        }
        return result
    }

    private fun normalizeList(
        list: List<*>,
        schema: Schema<*>?,
        state: NormalizationState,
        depth: Int,
    ): List<Any?> {
        val itemSchema = schema?.items
        var copy: ArrayList<Any?>? = null
        for (index in list.indices) {
            val item = list[index]
            val normalized = normalizeWithState(item, itemSchema, state, depth + 1)
            if (copy == null && normalized !== item) {
                copy = ArrayList<Any?>(list.size).apply {
                    addAll(list.subList(0, index))
                }
            }
            copy?.add(normalized)
        }
        return copy ?: list
    }

    private fun normalizeMap(
        map: Map<*, *>,
        schema: Schema<*>?,
        state: NormalizationState,
        depth: Int,
    ): Map<*, *> {
        var copy: LinkedHashMap<Any?, Any?>? = null
        var index = 0
        for ((key, entryValue) in map) {
            val normalizedKey = normalizeWithState(key, null, state, depth + 1)
            val childSchema = resolvePropertySchema(schema, normalizedKey)
            val normalizedValue = normalizeWithState(entryValue, childSchema, state, depth + 1)
            if (copy == null && (normalizedKey !== key || normalizedValue !== entryValue)) {
                copy = map.entries.asSequence()
                    .take(index)
                    .associateTo(LinkedHashMap.newLinkedHashMap(map.size)) { it.key to it.value }
            }
            copy?.put(normalizedKey, normalizedValue)
            index++
        }
        return copy ?: map
    }

    private fun normalizeSimpleScalar(value: Any?, schema: Schema<*>?): Any? = when (value) {
        is Date -> normalizeDate(value, schema)
        is ByteArray -> Base64.getEncoder().encodeToString(value)
        is TextNode -> value.textValue()
        is BooleanNode -> value.booleanValue()
        is NumericNode -> value.numberValue()
        is BinaryNode -> Base64.getEncoder().encodeToString(value.binaryValue())
        else -> normalizeTemporalOrIdentifier(value)
    }

    private fun normalizeTemporalOrIdentifier(value: Any?): String? = when (value) {
        is OffsetDateTime -> DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value)
        is ZonedDateTime -> DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value)
        is Instant -> DateTimeFormatter.ISO_INSTANT.format(value)
        is LocalDate -> DateTimeFormatter.ISO_LOCAL_DATE.format(value)
        is LocalDateTime -> DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(value)
        is OffsetTime -> DateTimeFormatter.ISO_OFFSET_TIME.format(value)
        is LocalTime -> DateTimeFormatter.ISO_LOCAL_TIME.format(value)
        is Duration, is Period, is Year, is YearMonth, is MonthDay,
        is ZoneOffset, is ZoneId, is UUID, is URI, is URL -> value.toString()
        else -> null
    }

    private fun normalizeDate(date: Date, schema: Schema<*>?): String {
        val isDateOnly = schema is DateSchema || schema?.format == FormatConsts.DATE
        if (!isDateOnly) {
            return DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(date.time))
        }
        val utcZone = TimeZone.getTimeZone(UTC_ZONE_ID)
        tryRoundTripDate(date, utcZone)?.let { return it }

        val defaultZone = TimeZone.getDefault()
        if (defaultZone != utcZone) {
            tryRoundTripDate(date, defaultZone)?.let { return it }
        }

        return SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT).apply {
            timeZone = utcZone
            isLenient = false
        }.format(date)
    }

    private fun tryRoundTripDate(date: Date, timeZone: TimeZone): String? {
        val formatter = SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT).apply {
            this.timeZone = timeZone
            isLenient = false
        }
        val formatted = formatter.format(date)
        val parsePosition = ParsePosition(0)
        val parsed = formatter.parse(formatted, parsePosition) ?: return null
        if (parsePosition.errorIndex != -1 || parsePosition.index != formatted.length) {
            return null
        }
        return if (parsed.time == date.time) formatted else null
    }

    private class NormalizationState {
        val activeContainers: IdentityHashMap<Any, Boolean> = IdentityHashMap()
        var visitedNodes: Int = 0
    }
}

/** The scalar types that normalization keeps as they are. All are immutable, so one value can be shared. */
internal fun isCanonicalScalar(value: Any?): Boolean = when (value) {
    null, is String, is Boolean, is Char,
    is Byte, is Short, is Int, is Long, is Float, is Double,
    is BigInteger, is BigDecimal -> true
    else -> false
}

private fun resolvePropertySchema(schema: Schema<*>?, key: Any?): Schema<*>? {
    if (schema == null || key !is String) return null
    schema.properties?.get(key)?.let { return it }
    return schema.additionalProperties as? Schema<*>
}
