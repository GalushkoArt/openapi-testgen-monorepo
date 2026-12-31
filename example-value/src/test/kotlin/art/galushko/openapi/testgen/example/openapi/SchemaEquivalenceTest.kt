package art.galushko.openapi.testgen.example.openapi

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.BigIntegerNode
import com.fasterxml.jackson.databind.node.BinaryNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.DecimalNode
import com.fasterxml.jackson.databind.node.DoubleNode
import com.fasterxml.jackson.databind.node.FloatNode
import com.fasterxml.jackson.databind.node.IntNode
import com.fasterxml.jackson.databind.node.LongNode
import com.fasterxml.jackson.databind.node.MissingNode
import com.fasterxml.jackson.databind.node.NullNode
import com.fasterxml.jackson.databind.node.POJONode
import com.fasterxml.jackson.databind.node.TextNode
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.ExternalDocumentation
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.Discriminator
import io.swagger.v3.oas.models.media.JsonSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.media.XML
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.lang.reflect.Modifier
import java.math.BigDecimal
import java.math.BigInteger
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

@Epic("Example Value Generation")
@Feature("Schema Equivalence")
@DisplayName("SchemaEquivalence")
class SchemaEquivalenceTest {

    private val objectMapper = ObjectMapper()

    @Test
    @DisplayName("should cover every non-static Schema field: ignore JsonIgnore fields and compare all visible fields")
    fun shouldRespectEveryDeclaredSchemaField() {
        val ignoredFields = setOf("name", "specVersion", "exampleSetFlag", "defaultSetFlag")
        val nonStaticFields = Schema::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) }
            .sortedBy { it.name }
        assertThat(nonStaticFields).isNotEmpty()

        val fieldMutations = buildFieldMutationFixtures()
        assertThat(fieldMutations.keys)
            .withFailMessage("Missing field mutation fixtures for: ${nonStaticFields.map { it.name }.toSet() - fieldMutations.keys}")
            .containsExactlyInAnyOrderElementsOf(nonStaticFields.map { it.name })

        for (field in nonStaticFields) {
            val base = Schema<Any>()
            val mutated = Schema<Any>()
            field.isAccessible = true
            field.set(mutated, fieldMutations.getValue(field.name))

            val equivalent = SchemaEquivalence.areEquivalent(base, mutated)
            if (field.name in ignoredFields) {
                assertThat(equivalent)
                    .withFailMessage("Ignored field '${field.name}' should not affect equivalence")
                    .isTrue()
            } else {
                assertThat(equivalent)
                    .withFailMessage("Jackson-visible field '${field.name}' must distinguish schemas")
                    .isFalse()
            }
        }
    }

    @Test
    @DisplayName("should match Jackson numeric semantics: equate integral types and distinguish 1, 1.0, 1.00, 0.0, -0.0")
    fun shouldMatchJacksonNumericSemantics() {
        val integralOnes: List<Any> = listOf(
            1.toByte(),
            1.toShort(),
            1,
            1L,
            BigInteger.ONE,
            BigDecimal("1"),
            IntNode(1),
            LongNode(1L),
            BigIntegerNode(BigInteger.ONE),
            DecimalNode(BigDecimal("1")),
        )
        for (a in integralOnes) {
            for (b in integralOnes) {
                assertThat(SchemaEquivalence.valuesAreEquivalent(a, b))
                    .withFailMessage("Expected $a (${a.javaClass.simpleName}) == $b (${b.javaClass.simpleName})")
                    .isTrue()
            }
        }

        // Exact JSON representations must stay distinct
        assertThat(SchemaEquivalence.valuesAreEquivalent(1, 1.0)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(1, BigDecimal("1.0"))).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(BigDecimal("1.0"), BigDecimal("1.00"))).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(DecimalNode(BigDecimal("1.0")), DecimalNode(BigDecimal("1.00")))).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(0.0, -0.0)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(0.0f, -0.0f)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(DoubleNode(0.0), DoubleNode(-0.0))).isFalse()

        // Floating representations with identical JSON text equate
        assertThat(SchemaEquivalence.valuesAreEquivalent(1.0, BigDecimal("1.0"))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(1.0, 1.0f)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(FloatNode(1.0f), DoubleNode(1.0))).isTrue()

        // Numbers never equate to strings or booleans
        assertThat(SchemaEquivalence.valuesAreEquivalent(1, "1")).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent("1", 1)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(1, true)).isFalse()
    }

    @Test
    @DisplayName("should equate JsonNode wrappers, ByteArray by content, and preserve nulls in maps and lists")
    fun shouldHandleJsonNodesByteArraysAndNullContainers() {
        assertThat(SchemaEquivalence.valuesAreEquivalent("x", TextNode("x"))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent("x", POJONode(TextNode("x")))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(true, BooleanNode.TRUE)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(false, BooleanNode.TRUE)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(null, NullNode.instance)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(null, MissingNode.getInstance())).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(null, POJONode(null))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent("x", NullNode.instance)).isFalse()

        // Cyclic POJONode terminates safely without equating to null
        val cyclicHolder = arrayOfNulls<Any>(1)
        val cyclicPojo = POJONode(null)
        val cyclicField = POJONode::class.java.getDeclaredField("_value").apply { isAccessible = true }
        cyclicField.set(cyclicPojo, cyclicPojo)
        assertThat(SchemaEquivalence.valuesAreEquivalent(cyclicPojo, null)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(cyclicPojo, cyclicPojo)).isTrue()
        assertThat(cyclicHolder).hasSize(1)

        // ByteArray content equality
        assertThat(SchemaEquivalence.valuesAreEquivalent(byteArrayOf(1, 2), byteArrayOf(1, 2))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(byteArrayOf(1, 2), BinaryNode(byteArrayOf(1, 2)))).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(byteArrayOf(1, 2), byteArrayOf(1, 3))).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(byteArrayOf(1, 2), "AQI=")).isFalse()

        // Preserve explicit null values inside maps and lists
        val mapWithNull = linkedMapOf<String, Any?>("a" to 1, "b" to null)
        val mapWithoutNull = linkedMapOf<String, Any?>("a" to 1)
        val objectNodeWithNull = objectMapper.createObjectNode().put("a", 1).putNull("b")
        val objectNodeReordered = objectMapper.createObjectNode().putNull("b").put("a", 1)

        assertThat(SchemaEquivalence.valuesAreEquivalent(mapWithNull, mapWithoutNull)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(mapWithNull, objectNodeWithNull)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(objectNodeWithNull, mapWithNull)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(objectNodeWithNull, objectNodeWithNull.deepCopy())).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(mapWithNull, objectNodeReordered)).isFalse()

        val listWithNull = listOf<Any?>(1, null)
        val listWithoutNull = listOf<Any?>(1)
        val arrayNodeWithNull = objectMapper.createArrayNode().add(1).addNull()
        val arrayWithNull = arrayOf<Any?>(1L, null)
        assertThat(SchemaEquivalence.valuesAreEquivalent(listWithNull, listWithoutNull)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(listWithNull, arrayNodeWithNull)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(listWithNull, arrayWithNull)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(listWithNull, mapWithNull)).isFalse()
    }

    @Test
    @DisplayName("should preserve property map insertion order and compare Discriminator, XML, ExternalDocs, and additionalProperties")
    fun shouldCompareMapOrderModelTypesAndAdditionalProperties() {
        val ab = ObjectSchema().apply {
            properties = linkedMapOf("a" to StringSchema(), "b" to StringSchema())
        }
        val ba = ObjectSchema().apply {
            properties = linkedMapOf("b" to StringSchema(), "a" to StringSchema())
        }
        assertThat(SchemaEquivalence.areEquivalent(ab, ba)).isFalse()

        val d1 = Discriminator().propertyName("type").mapping(linkedMapOf("a" to "#/A", "b" to "#/B"))
        val d2 = Discriminator().propertyName("type").mapping(linkedMapOf("a" to "#/A", "b" to "#/B"))
        val d3 = Discriminator().propertyName("type").mapping(linkedMapOf("b" to "#/B", "a" to "#/A"))
        val d4 = Discriminator().propertyName("kind").mapping(linkedMapOf("a" to "#/A", "b" to "#/B"))
        assertThat(SchemaEquivalence.valuesAreEquivalent(d1, d2)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(d1, d3)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(d1, d4)).isFalse()

        val x1 = XML().name("n").namespace("ns").prefix("p").attribute(true).wrapped(false)
        val x2 = XML().name("n").namespace("ns").prefix("p").attribute(true).wrapped(false)
        val x3 = XML().name("n").namespace("ns").prefix("p").attribute(false).wrapped(false)
        assertThat(SchemaEquivalence.valuesAreEquivalent(x1, x2)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(x1, x3)).isFalse()

        val e1 = ExternalDocumentation().description("d").url("https://a.test")
        val e2 = ExternalDocumentation().description("d").url("https://a.test")
        val e3 = ExternalDocumentation().description("d").url("https://b.test")
        assertThat(SchemaEquivalence.valuesAreEquivalent(e1, e2)).isTrue()
        assertThat(SchemaEquivalence.valuesAreEquivalent(e1, e3)).isFalse()

        // Cross-type mismatches
        assertThat(SchemaEquivalence.valuesAreEquivalent(d1, x1)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(x1, e1)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(e1, ab)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(ab, true)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(SpecVersion.V30, SpecVersion.V31)).isFalse()
        assertThat(SchemaEquivalence.valuesAreEquivalent(SpecVersion.V30, SpecVersion.V30)).isTrue()
        assertThat(
            SchemaEquivalence.valuesAreEquivalent(
                OffsetDateTime.parse("2024-01-01T00:00:00Z"),
                OffsetDateTime.parse("2024-01-01T00:00:00Z"),
            ),
        ).isTrue()
        assertThat(
            SchemaEquivalence.valuesAreEquivalent(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
            ),
        ).isFalse()

        // All 4 additionalProperties states pairwise distinct
        val apStates = listOf(
            ObjectSchema(),
            ObjectSchema().apply { additionalProperties = true },
            ObjectSchema().apply { additionalProperties = false },
            ObjectSchema().apply { additionalProperties = StringSchema() },
        )
        for (i in apStates.indices) {
            for (j in apStates.indices) {
                assertThat(SchemaEquivalence.areEquivalent(apStates[i], apStates[j])).isEqualTo(i == j)
            }
        }
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("should handle deep chains, 30-level shared diamond DAGs, and cyclic schemas without StackOverflowError")
    fun shouldHandleDeepChainsSharedDagsAndCycles() {
        // 30-level shared diamond DAG
        fun buildDiamond(leafMinLen: Int): Schema<*> {
            var current: Schema<*> = StringSchema().minLength(leafMinLen)
            repeat(30) {
                val next = ObjectSchema()
                next.properties = linkedMapOf("left" to current, "right" to current)
                current = next
            }
            return current
        }

        val dagA1 = buildDiamond(1)
        val dagA2 = buildDiamond(1)
        val dagB = buildDiamond(2)
        assertThat(SchemaEquivalence.areEquivalent(dagA1, dagA2)).isTrue()
        assertThat(SchemaEquivalence.areEquivalent(dagA1, dagB)).isFalse()

        // Bisimilar 1-cycle vs 2-cycle
        val selfA = ObjectSchema().apply { minProperties = 1 }
        selfA.properties = linkedMapOf("next" to selfA)
        val cycleB1 = ObjectSchema().apply { minProperties = 1 }
        val cycleB2 = ObjectSchema().apply { minProperties = 1 }
        cycleB1.properties = linkedMapOf("next" to cycleB2)
        cycleB2.properties = linkedMapOf("next" to cycleB1)
        assertThat(SchemaEquivalence.areEquivalent(selfA, cycleB1)).isTrue()

        // Non-equivalent cycle
        val cycleDiff = ObjectSchema().apply { minProperties = 2 }
        cycleDiff.properties = linkedMapOf("next" to cycleDiff)
        assertThat(SchemaEquivalence.areEquivalent(selfA, cycleDiff)).isFalse()

        // 5,000-level deep linear chain (proves iterative traversal, no stack overflow)
        fun buildChain(depth: Int, leafMinLen: Int): Schema<*> {
            var current: Schema<*> = StringSchema().minLength(leafMinLen)
            repeat(depth) {
                val wrapper = ObjectSchema()
                wrapper.properties = linkedMapOf("child" to current)
                current = wrapper
            }
            return current
        }

        assertThat(SchemaEquivalence.areEquivalent(buildChain(5_000, 1), buildChain(5_000, 1))).isTrue()
        assertThat(SchemaEquivalence.areEquivalent(buildChain(5_000, 1), buildChain(5_000, 2))).isFalse()
    }

    @Test
    @DisplayName("distinctSchemas should preserve original encounter order and handle bucket collisions")
    fun distinctSchemasShouldPreserveEncounterOrderAndHandleCollisions() {
        val a1 = StringSchema().minLength(1).description("first")
        val b = StringSchema().minLength(2).description("second")
        val a1Dup = StringSchema().minLength(1).description("first")
        val a2SameBucket = StringSchema().minLength(1).description("colliding-bucket")
        val bDup = StringSchema().minLength(2).description("second")
        val a2Dup = StringSchema().minLength(1).description("colliding-bucket")

        val distinct = SchemaEquivalence.distinctSchemas(listOf(a1, b, a1Dup, a2SameBucket, bDup, a2Dup))

        // Encounter order MUST be [a1, b, a2SameBucket], NOT bucket-grouped [a1, a2SameBucket, b]
        assertThat(distinct).containsExactly(a1, b, a2SameBucket)
        assertThat(SchemaEquivalence.distinctSchemas(listOf(a1))).containsExactly(a1)
    }

    @Test
    @DisplayName("distinctValues and intersectValues should apply value equivalence for ByteArray, numbers, and JsonNodes")
    fun distinctAndIntersectValuesShouldUseValueEquivalence() {
        val values = listOf<Any?>(byteArrayOf(1, 2), byteArrayOf(1, 2), 1, 1L, "x", TextNode("x"), null, NullNode.instance)
        val distinct = SchemaEquivalence.distinctValues(values)
        assertThat(distinct).hasSize(4)

        val intersected = SchemaEquivalence.intersectValues(
            distinct,
            listOf<Any?>(byteArrayOf(1, 2), LongNode(1L), "other"),
        )
        assertThat(intersected).hasSize(2)
        assertThat(intersected[0]).isInstanceOf(ByteArray::class.java)
        assertThat(intersected[0] as ByteArray).containsExactly(1, 2)
        assertThat(intersected[1]).isEqualTo(1)
    }

    @Test
    @DisplayName("should find an equal copy of every Schema field value through its bucket")
    fun shouldFindEqualCopyOfEverySchemaFieldThroughBucket() {
        fun schemaWith(fieldName: String, value: Any): Schema<*> {
            val schema = Schema<Any>()
            Schema::class.java.getDeclaredField(fieldName).apply { isAccessible = true }.set(schema, value)
            return schema
        }

        val copies = buildFieldMutationFixtures()
        for ((fieldName, value) in buildFieldMutationFixtures()) {
            val buckets = SchemaEquivalence.indexByBucket(listOf(schemaWith(fieldName, value)))
            assertThat(SchemaEquivalence.containsEquivalent(buckets, schemaWith(fieldName, copies.getValue(fieldName))))
                .describedAs(fieldName)
                .isTrue()
        }
    }

    @Test
    @DisplayName("should ignore the order of types, also when schemas are looked up by bucket")
    fun shouldIgnoreOrderOfTypes() {
        val stringOrNull = Schema<Any>().apply { types = linkedSetOf("string", "null") }
        val nullOrString = Schema<Any>().apply { types = linkedSetOf("null", "string") }

        assertThat(SchemaEquivalence.areEquivalent(stringOrNull, nullOrString)).isTrue()
        assertThat(SchemaEquivalence.distinctSchemas(listOf(stringOrNull, nullOrString)).single()).isSameAs(stringOrNull)
    }

    @Test
    @DisplayName("should compare a shared schema with each of its counterparts")
    fun shouldCompareSharedSchemaWithEachCounterpart() {
        fun pairOf(first: Schema<*>, second: Schema<*>): Schema<*> =
            ObjectSchema().apply { properties = linkedMapOf("first" to first, "second" to second) }

        val shared = StringSchema().minLength(1)
        val sharedTwice = pairOf(shared, shared)

        assertThat(SchemaEquivalence.areEquivalent(sharedTwice, pairOf(StringSchema().minLength(1), StringSchema().minLength(1)))).isTrue()
        assertThat(SchemaEquivalence.areEquivalent(sharedTwice, pairOf(StringSchema().minLength(1), StringSchema().minLength(2)))).isFalse()
        assertThat(SchemaEquivalence.areEquivalent(sharedTwice, pairOf(StringSchema().minLength(2), StringSchema().minLength(1)))).isFalse()
    }

    private fun buildFieldMutationFixtures(): Map<String, Any> {
        val child = StringSchema().minLength(1)
        return buildOas30FieldMutations(child) + buildOas31FieldMutations(child)
    }

    private fun buildOas30FieldMutations(child: Schema<*>): Map<String, Any> = mapOf(
        "_default" to "def",
        "name" to "ignored-name",
        "title" to "title",
        "multipleOf" to BigDecimal("2"),
        "maximum" to BigDecimal("10"),
        "exclusiveMaximum" to true,
        "minimum" to BigDecimal("1"),
        "exclusiveMinimum" to true,
        "maxLength" to 10,
        "minLength" to 1,
        "pattern" to "^a$",
        "maxItems" to 5,
        "minItems" to 1,
        "uniqueItems" to true,
        "maxProperties" to 5,
        "minProperties" to 1,
        "required" to listOf("a"),
        "type" to "string",
        "not" to child,
        "properties" to linkedMapOf("a" to child),
        "additionalProperties" to false,
        "description" to "desc",
        "format" to "email",
        "\$ref" to "#/components/schemas/A",
        "nullable" to true,
        "readOnly" to true,
        "writeOnly" to true,
        "example" to "ex",
        "externalDocs" to ExternalDocumentation().url("https://example.com"),
        "deprecated" to true,
        "xml" to XML().name("x"),
        "extensions" to linkedMapOf("x-k" to "v"),
        "_enum" to listOf("a"),
        "discriminator" to Discriminator().propertyName("kind"),
        "exampleSetFlag" to true,
        "defaultSetFlag" to true,
    )

    private fun buildOas31FieldMutations(child: Schema<*>): Map<String, Any> = mapOf(
        "prefixItems" to listOf(child),
        "allOf" to listOf(child),
        "anyOf" to listOf(child),
        "oneOf" to listOf(child),
        "items" to child,
        "_const" to "c",
        "specVersion" to SpecVersion.V31,
        "types" to linkedSetOf("string"),
        "patternProperties" to linkedMapOf("^a" to child),
        "exclusiveMaximumValue" to BigDecimal("9"),
        "exclusiveMinimumValue" to BigDecimal("2"),
        "contains" to child,
        "\$id" to "https://example.com/id",
        "\$schema" to "https://json-schema.org/draft/2020-12/schema",
        "\$anchor" to "anc",
        "\$vocabulary" to "voc",
        "\$dynamicAnchor" to "da",
        "\$dynamicRef" to "#da",
        "contentEncoding" to "base64",
        "contentMediaType" to "text/plain",
        "contentSchema" to child,
        "propertyNames" to child,
        "unevaluatedProperties" to child,
        "maxContains" to 3,
        "minContains" to 1,
        "additionalItems" to child,
        "unevaluatedItems" to child,
        "_if" to child,
        "_else" to child,
        "then" to child,
        "dependentSchemas" to linkedMapOf("a" to child),
        "dependentRequired" to linkedMapOf("a" to listOf("b")),
        "\$comment" to "cmt",
        "examples" to listOf("e1"),
        "booleanSchemaValue" to false,
        "jsonSchema" to linkedMapOf("k" to "v"),
        "jsonSchemaImpl" to "impl",
    )

    @Test
    @DisplayName("should treat different subclasses with identical Jackson-visible fields as equivalent")
    fun shouldIgnoreSubclassIdentityWhenFieldsMatch() {
        val stringSchema = StringSchema().minLength(3)
        val plainSchema = Schema<Any>().apply {
            type = "string"
            types = linkedSetOf("string")
            minLength = 3
        }
        val jsonSchema = JsonSchema().apply {
            type = "string"
            types = linkedSetOf("string")
            minLength = 3
        }
        val plainWithoutTypes = Schema<Any>().apply {
            type = "string"
            minLength = 3
        }
        assertThat(SchemaEquivalence.areEquivalent(stringSchema, plainSchema)).isTrue()
        assertThat(SchemaEquivalence.areEquivalent(stringSchema, jsonSchema)).isTrue()
        assertThat(SchemaEquivalence.areEquivalent(stringSchema, plainWithoutTypes)).isFalse()
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("distinctValues and intersectValues should scale linearly on large enums while preserving scalar and composite equivalence")
    fun shouldScaleLinearlyOnLargeEnums() {
        val largeStrings = (0 until 5_000).map { "AWS::Service::Resource$it" }
        val withDuplicates = largeStrings + listOf(
            "AWS::Service::Resource0",
            TextNode("AWS::Service::Resource1"),
            1,
            1L,
            BigDecimal("1.0"),
            byteArrayOf(1, 2),
            byteArrayOf(1, 2),
            null,
            NullNode.instance,
            mapOf("k" to 1),
            mapOf("k" to 1L),
            mapOf("k" to 2),
        )

        val distinct = SchemaEquivalence.distinctValues(withDuplicates)
        assertThat(distinct).hasSize(5_000 + 6)
        assertThat(distinct.take(3)).containsExactly(
            "AWS::Service::Resource0",
            "AWS::Service::Resource1",
            "AWS::Service::Resource2",
        )

        val incoming = (4_995 until 5_000).map { "AWS::Service::Resource$it" } + listOf(
            LongNode(1L),
            BinaryNode(byteArrayOf(1, 2)),
            MissingNode.getInstance(),
            mapOf("k" to 1L),
        )
        val intersected = SchemaEquivalence.intersectValues(distinct, incoming)
        assertThat(intersected).hasSize(9)
        assertThat(SchemaEquivalence.intersectValues(emptyList(), incoming)).isEmpty()
        assertThat(SchemaEquivalence.intersectValues(distinct, emptyList())).isEmpty()
    }
}
