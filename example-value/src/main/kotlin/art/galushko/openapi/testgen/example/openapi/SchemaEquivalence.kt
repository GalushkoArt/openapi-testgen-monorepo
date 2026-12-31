package art.galushko.openapi.testgen.example.openapi

import com.fasterxml.jackson.databind.JsonNode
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
import io.swagger.v3.oas.models.ExternalDocumentation
import io.swagger.v3.oas.models.media.Discriminator
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.XML
import java.nio.ByteBuffer
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Compares OpenAPI [Schema] graphs and example values by the JSON they stand for, without serializing them.
 *
 * - The schema subclass and the fields that Jackson ignores (`name`, `specVersion`, `exampleSetFlag`, `defaultSetFlag`) do not count.
 * - The order of map entries and list items counts, and so do explicit `null` values.
 * - Numbers are equal when their text is equal: `1` equals `1L`, but not `1.0`.
 * - A Jackson node equals the plain value it holds, and byte arrays are compared by content.
 */
internal object SchemaEquivalence {

    private val NULL_KEY = Any()

    /** Equivalent schemas have equal keys, so only schemas with the same key need a full comparison. */
    data class SchemaBucketKey(private val scalars: List<Any?>, private val propertyNames: Set<String>?) {
        constructor(schema: Schema<*>) : this(scalarFields(schema).asList(), schema.properties?.keys)
    }

    fun areEquivalent(a: Schema<*>, b: Schema<*>): Boolean = valuesAreEquivalent(a, b)

    fun valuesAreEquivalent(a: Any?, b: Any?): Boolean = a === b || Comparison().run(a, b)

    /** Keeps the first of the schemas that are equivalent to each other, in the original order. */
    fun distinctSchemas(schemas: List<Schema<*>>): List<Schema<*>> {
        if (schemas.size <= 1) return schemas
        val buckets = HashMap<SchemaBucketKey, MutableList<Schema<*>>>()
        return schemas.filter { schema ->
            val bucket = buckets.getOrPut(SchemaBucketKey(schema)) { ArrayList(1) }
            bucket.none { areEquivalent(it, schema) } && bucket.add(schema)
        }
    }

    fun indexByBucket(schemas: List<Schema<*>>): Map<SchemaBucketKey, List<Schema<*>>> = schemas.groupBy { SchemaBucketKey(it) }

    fun containsEquivalent(buckets: Map<SchemaBucketKey, List<Schema<*>>>, candidate: Schema<*>): Boolean =
        buckets[SchemaBucketKey(candidate)].orEmpty().any { areEquivalent(it, candidate) }

    fun distinctValues(values: List<Any?>): List<Any?> {
        val seen = ValueSet()
        return values.filter { seen.add(it) }
    }

    fun intersectValues(current: List<Any?>, incoming: List<Any?>): List<Any?> {
        val allowed = ValueSet()
        incoming.forEach { allowed.add(it) }
        return current.filter { it in allowed }
    }

    /** Finds scalars by key, because an `enum` can have thousands of them. */
    private class ValueSet {
        private val scalarKeys = HashSet<Any>()
        private val containers = ArrayList<Any?>()

        operator fun contains(value: Any?): Boolean {
            val key = scalarKey(unwrap(value)) ?: return containers.any { valuesAreEquivalent(it, value) }
            return key in scalarKeys
        }

        fun add(value: Any?): Boolean {
            val key = scalarKey(unwrap(value)) ?: return value !in this && containers.add(value)
            return scalarKeys.add(key)
        }
    }

    /**
     * One comparison of two values. Containers wait in a list instead of on the call stack, so schemas can be nested to any depth.
     *
     * Each pair of containers is expanded at most once, which ends cycles and keeps shared parts cheap. A container that meets
     * several others is expanded once for each of them.
     */
    private class Comparison {
        private val pending = ArrayDeque<Pair<Any, Any>>()
        private val alreadyMet = IdentityHashMap<Any, MutableSet<Any>>()

        fun run(rootA: Any?, rootB: Any?): Boolean {
            if (!matches(rootA, rootB)) return false
            while (pending.isNotEmpty()) {
                val (a, b) = pending.removeLast()
                if (!membersMatch(a, b)) return false
            }
            return true
        }

        /** Compares scalars at once and leaves containers for later. */
        private fun matches(rawA: Any?, rawB: Any?): Boolean {
            val a = unwrap(rawA)
            val b = unwrap(rawB)
            if (a === b) return true
            if (a == null || b == null) return false
            val keyA = scalarKey(a)
            val keyB = scalarKey(b)
            if (keyA != null || keyB != null) return keyA == keyB
            val met = alreadyMet.getOrPut(a) { Collections.newSetFromMap(IdentityHashMap(1)) }
            if (met.add(b)) pending.addLast(a to b)
            return true
        }

        private fun membersMatch(a: Any, b: Any): Boolean {
            if (a is Schema<*> && b is Schema<*> && !scalarFields(a).contentEquals(scalarFields(b))) return false
            val left = membersOf(a)
            val right = membersOf(b)
            if (left == null || right == null) return a == b
            if (left.kind != right.kind || left.values.size != right.values.size) return false
            return left.values.indices.all { matches(left.values[it], right.values[it]) }
        }
    }

    /** The parts of a container, in the order that counts. Containers of different kinds are never equal. */
    private data class Members(val kind: Class<*>, val values: List<Any?>)

    private fun membersOf(value: Any): Members? = when (value) {
        is Schema<*> -> Members(Schema::class.java, nestedFields(value))
        is Discriminator -> Members(Discriminator::class.java, listOf(value.propertyName, value.mapping, value.extensions))
        is XML -> Members(
            XML::class.java,
            listOf(value.name, value.namespace, value.prefix, value.attribute, value.wrapped, value.extensions),
        )
        is ExternalDocumentation -> Members(ExternalDocumentation::class.java, listOf(value.description, value.url, value.extensions))
        is Map<*, *> -> Members(Map::class.java, listOf(value.values, value.keys))
        is ObjectNode -> membersOf(value.properties().associate { it.key to it.value })
        is Collection<*> -> Members(List::class.java, value.toList())
        is ArrayNode -> membersOf(value.toList())
        is Array<*> -> membersOf(value.asList())
        else -> null
    }

    /** Fields that need only `==`. `types` is a set, so its order does not count. */
    private fun scalarFields(schema: Schema<*>): Array<Any?> = with(schema) {
        arrayOf(
            type, types, format, `$ref`, title, description, nullable, readOnly, writeOnly, deprecated, required,
            multipleOf, minimum, exclusiveMinimum, exclusiveMinimumValue, maximum, exclusiveMaximum, exclusiveMaximumValue,
            pattern, minLength, maxLength, minItems, maxItems, uniqueItems, minContains, maxContains, minProperties, maxProperties,
            `$id`, `$schema`, `$anchor`, `$vocabulary`, `$dynamicAnchor`, `$dynamicRef`, `$comment`,
            contentEncoding, contentMediaType, booleanSchemaValue,
        )
    }

    private fun nestedFields(schema: Schema<*>): List<Any?> = with(schema) {
        listOf(
            items, properties, additionalProperties, allOf, anyOf, oneOf, not, discriminator,
            default, example, examples, enum, const, extensions, xml, externalDocs,
            prefixItems, additionalItems, unevaluatedItems, contains, propertyNames, patternProperties, unevaluatedProperties,
            dependentSchemas, dependentRequired, `if`, then, `else`, contentSchema, jsonSchema, jsonSchemaImpl,
        )
    }

    /** Equal scalars have equal keys. Returns `null` for containers and objects of unknown types. */
    private fun scalarKey(value: Any?): Any? = when (value) {
        null -> NULL_KEY
        is String, is Boolean, is Enum<*> -> value
        is Number -> NumberKey(value.toString())
        is ByteArray -> ByteBuffer.wrap(value)
        else -> null
    }

    private data class NumberKey(val text: String)

    /** Returns the plain value of a Jackson node. Object and array nodes stay as they are. */
    private fun unwrap(value: Any?): Any? = when (value) {
        !is JsonNode -> value
        is NullNode, is MissingNode -> null
        is TextNode -> value.textValue()
        is BooleanNode -> value.booleanValue()
        is NumericNode -> value.numberValue()
        is BinaryNode -> value.binaryValue()
        is POJONode -> unwrapPojo(value)
        is ValueNode -> value.asText()
        else -> value
    }

    /** A node that contains itself has no plain value and is returned as a node. */
    private fun unwrapPojo(node: POJONode): Any? {
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        var value: Any? = node
        while (value is POJONode && visited.add(value)) value = value.pojo
        return if (value is POJONode) value else unwrap(value)
    }
}
