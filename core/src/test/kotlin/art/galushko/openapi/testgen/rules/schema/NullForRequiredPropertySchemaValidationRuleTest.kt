package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.generation.Conditions.correctAppliedTo
import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.rules.ValidationRuleTest
import art.galushko.openapi.testgen.spi.RuleValue
import io.qameta.allure.Description
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Suppress("UNCHECKED_CAST")
class NullForRequiredPropertySchemaValidationRuleTest : ValidationRuleTest() {
    private val rule = NullForRequiredPropertySchemaValidationRule()

    private fun propertiesWith(prop2: Schema<*>): Map<String, Schema<*>> = mapOf(
        "prop1" to StringSchema().example("value1"),
        "prop2" to prop2
    )

    private fun typed31(vararg types: String): Schema<Any> = Schema<Any>(SpecVersion.V31).apply { this.types = types.toSet() }

    /** The shape in which the 3.0 parser delivers an `enum` without a type: `type` is that of the values, `types` stays empty. */
    private fun untypedEnum30(vararg values: String?): Schema<Any> = Schema<Any>().type("string").apply { enum = values.toList() }

    /** All "skipped" scenarios share the same expectation: only `prop1` is nulled out. */
    private fun skippedProp2Case(scenario: String, prop2: Schema<*>): Arguments = Arguments.of(
        scenario,
        ObjectSchema().properties(propertiesWith(prop2)).required(listOf("prop1", "prop2")),
        sequenceOf(
            RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2"))
        )
    )

    private fun mutatedProp2Case(scenario: String, prop2: Schema<*>): Arguments = Arguments.of(
        scenario,
        ObjectSchema().properties(propertiesWith(prop2)).required(listOf("prop1", "prop2")),
        sequenceOf(
            RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
            RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
        )
    )

    @Suppress("LongMethod")
    fun schemaProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Object schema with required non-nullable properties",
            ObjectSchema()
                .properties(propertiesWith(StringSchema().example("value2")))
                .required(listOf("prop1", "prop2")),
            sequenceOf(
                RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
            )
        ),
        skippedProp2Case(
            "Nullable (3.0) required property is skipped",
            StringSchema().example("value2").nullable(true)
        ),
        skippedProp2Case(
            "Nullable (3.1 type array) required property is skipped",
            StringSchema().example("value2").apply { types = setOf("string", "null") }
        ),
        skippedProp2Case(
            "Nullable via oneOf null-type branch (3.1) required property is skipped",
            Schema<Any>().example("value2").oneOf(listOf(StringSchema(), Schema<Any>().apply { types = setOf("null") }))
        ),
        skippedProp2Case(
            "Nullable via anyOf nullable branch (3.0) required property is skipped",
            Schema<Any>().example("value2").anyOf(listOf(StringSchema(), StringSchema().nullable(true)))
        ),
        skippedProp2Case(
            "Nullable via allOf nullable branch required property is skipped",
            Schema<Any>().example("value2").allOf(listOf(StringSchema().nullable(true)))
        ),
        Arguments.of(
            "Object schema without required properties",
            ObjectSchema().properties(propertiesWith(StringSchema().example("value2"))),
            emptySequence<RuleValue>()
        ),
        Arguments.of(
            "readOnly required property is skipped and left out of the request",
            ObjectSchema()
                .properties(propertiesWith(StringSchema().example("value2").readOnly(true)))
                .required(listOf("prop1", "prop2")),
            sequenceOf(RuleValue("Null For Required Property prop1", mapOf("prop1" to null)))
        ),
        skippedProp2Case(
            "allOf whose conjuncts are all nullable is skipped",
            Schema<Any>().example("value2").allOf(listOf(StringSchema().nullable(true), Schema<Any>().nullable(true)))
        ),
        skippedProp2Case(
            "allOf conjuncts without a type do not reject null and are ignored",
            Schema<Any>().example("value2").allOf(
                listOf(
                    StringSchema().nullable(true),
                    Schema<Any>().description("docs only"),
                    Schema<Any>().maxLength(10),
                )
            )
        ),
        Arguments.of(
            "allOf without any nullable conjunct is mutated even when another conjunct has no type",
            ObjectSchema()
                .properties(propertiesWith(Schema<Any>().example("value2").allOf(listOf(StringSchema(), Schema<Any>().description("docs only")))))
                .required(listOf("prop1", "prop2")),
            sequenceOf(
                RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
            )
        ),
        Arguments.of(
            "property whose own 3.1 type excludes null is mutated even when its allOf accepts null",
            ObjectSchema()
                .properties(
                    propertiesWith(
                        Schema<Any>().example("value2").apply { types = setOf("string") }.allOf(
                            listOf(Schema<Any>().apply { types = setOf("string", "null") }, Schema<Any>().description("docs only"))
                        )
                    )
                )
                .required(listOf("prop1", "prop2")),
            sequenceOf(
                RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
            )
        ),
        mutatedProp2Case(
            "property with a 3.0 type is mutated when its allOf says nothing about null",
            // The 3.0 parser sets only `type`, while `StringSchema()` also fills `types`.
            Schema<Any>().type("string").example("value2").allOf(listOf(Schema<Any>().minLength(3), Schema<Any>().description("docs only")))
        ),
        mutatedProp2Case(
            "property with an untyped enum is mutated when its allOf says nothing about null",
            Schema<Any>().example("value2").apply { enum = listOf("value2") }.allOf(listOf(Schema<Any>().description("docs only")))
        ),
        skippedProp2Case(
            "nullable property is skipped when its allOf says nothing about null",
            Schema<Any>().type("string").example("value2").nullable(true).allOf(listOf(Schema<Any>().minLength(3)))
        ),
        mutatedProp2Case(
            "property whose own 3.1 object type excludes null is mutated even when its allOf accepts null",
            Schema<Any>().example("value2").apply { types = setOf("object") }.allOf(
                listOf(Schema<Any>().apply { types = setOf("object", "null") }, Schema<Any>().description("docs only"))
            )
        ),
        skippedProp2Case(
            "documentation-only allOf nested in another allOf does not reject null",
            Schema<Any>().example("value2").allOf(
                listOf(StringSchema().nullable(true), Schema<Any>().allOf(listOf(Schema<Any>().description("docs only"))))
            )
        ),
        mutatedProp2Case(
            "type constraint nested in the allOf of a conjunct rejects null",
            Schema<Any>().example("value2").allOf(
                listOf(StringSchema().nullable(true), Schema<Any>().allOf(listOf(StringSchema())))
            )
        ),
        skippedProp2Case(
            "3.1 property without a type accepts null and is skipped",
            Schema<Any>(SpecVersion.V31).example("value2").description("anything")
        ),
        skippedProp2Case(
            "3.1 property that negates another type accepts null and is skipped",
            Schema<Any>(SpecVersion.V31).example("value2").not(typed31("integer"))
        ),
        skippedProp2Case(
            "3.1 property that negates another type is skipped when its allOf says nothing about null",
            Schema<Any>(SpecVersion.V31).example("value2").not(typed31("integer")).allOf(listOf(Schema<Any>(SpecVersion.V31).minLength(3)))
        ),
        skippedProp2Case(
            "allOf conjunct that negates another type does not reject null",
            Schema<Any>().example("value2").allOf(listOf(StringSchema().nullable(true), Schema<Any>().not(StringSchema().maxLength(2))))
        ),
        skippedProp2Case(
            "union whose branches only list required properties does not reject null next to a nullable conjunct",
            Schema<Any>().example("value2").allOf(
                listOf(
                    StringSchema().nullable(true),
                    Schema<Any>().anyOf(listOf(Schema<Any>().required(listOf("a")), Schema<Any>().required(listOf("b")))),
                )
            )
        ),
        mutatedProp2Case(
            "union whose branches all have a type rejects null next to a nullable conjunct",
            Schema<Any>().example("value2").allOf(
                listOf(StringSchema().nullable(true), Schema<Any>().anyOf(listOf(StringSchema().minLength(1), StringSchema().maxLength(9))))
            )
        ),
        skippedProp2Case(
            "nullable branch next to an untyped branch is honored behind an allOf wrapper",
            Schema<Any>().example("value2").allOf(
                listOf(Schema<Any>().anyOf(listOf(StringSchema().nullable(true), Schema<Any>().required(listOf("a")))))
            )
        ),
        mutatedProp2Case(
            "3.1 union without a type does not outweigh another union whose branches all reject null",
            Schema<Any>(SpecVersion.V31).example("value2")
                .oneOf(listOf(typed31("string"), typed31("integer")))
                .anyOf(listOf(typed31("string"), Schema<Any>(SpecVersion.V31).not(Schema<Any>(SpecVersion.V31).required(listOf("a")))))
        ),
        skippedProp2Case(
            "nullable 3.1 property that negates some values of a nullable enum is skipped",
            typed31("string", "null").example("value2").not(typed31("string", "null").apply { enum = listOf("reserved") })
        ),
        mutatedProp2Case(
            "3.1 property that negates the null type rejects null and is mutated",
            Schema<Any>(SpecVersion.V31).example("value2").not(typed31("null"))
        ),
        mutatedProp2Case(
            "allOf conjunct that negates the null type rejects null next to a nullable conjunct",
            Schema<Any>(SpecVersion.V31).example("value2")
                .allOf(listOf(typed31("string", "null"), Schema<Any>(SpecVersion.V31).not(typed31("null"))))
        ),
        mutatedProp2Case(
            "3.0 property without a type is not nullable and is mutated",
            Schema<Any>().example("value2").description("anything")
        ),
        skippedProp2Case(
            "allOf with an untyped enum conjunct that lists null is skipped next to a nullable conjunct",
            Schema<Any>().example("value2").allOf(
                listOf(StringSchema().nullable(true), untypedEnum30("value2", null))
            )
        ),
        mutatedProp2Case(
            "3.0 enum that lists null is mutated without `nullable`",
            untypedEnum30("value2", null).example("value2")
        ),
        Arguments.of(
            "allOf with an untyped enum conjunct that excludes null is mutated",
            ObjectSchema()
                .properties(
                    propertiesWith(
                        Schema<Any>().example("value2").allOf(
                            listOf(StringSchema().nullable(true), Schema<Any>().apply { setEnum(listOf("value2")) })
                        )
                    )
                )
                .required(listOf("prop1", "prop2")),
            sequenceOf(
                RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
            )
        ),
        Arguments.of(
            "allOf with one non-nullable conjunct rejects null and is mutated",
            ObjectSchema()
                .properties(propertiesWith(Schema<Any>().example("value2").allOf(listOf(StringSchema().nullable(true), StringSchema()))))
                .required(listOf("prop1", "prop2")),
            sequenceOf(
                RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null))
            )
        ),
        Arguments.of("Object schema with no properties", ObjectSchema(), emptySequence<RuleValue>()),
        Arguments.of("Non-object schema", StringSchema(), emptySequence<RuleValue>())
    )

    @ParameterizedTest
    @MethodSource("schemaProvider")
    @DisplayName("Null For Required Property: apply() should null out each required non-nullable property")
    @Description("Verifies that the apply method emits one object per required non-nullable property with that property set to null")
    fun nullForRequiredPropertyApplyTest(
        scenario: String,
        schema: Schema<*>,
        expected: Sequence<RuleValue>
    ) {
        // Act
        val result = step("Call apply") {
            rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI()))
        }

        // Assert
        assertThat(result.toList()).`is`(correctAppliedTo(expected))
    }

    @Test
    @DisplayName("Null For Required Property: nullability declared behind a \$ref branch is honored")
    @Description("Verifies that a required property whose oneOf branch references a null-type component schema is skipped")
    fun nullableViaRefBranchIsSkippedTest() {
        // Arrange
        val openAPI = OpenAPI().components(
            Components().schemas(mapOf("NullType" to Schema<Any>().apply { types = setOf("null") }))
        )
        val schema = ObjectSchema().properties(
            mapOf(
                "prop1" to StringSchema().example("value1"),
                "prop2" to Schema<Any>().example("value2")
                    .oneOf(listOf(StringSchema(), Schema<Any>().`$ref`("#/components/schemas/NullType")))
            )
        ).required(listOf("prop1", "prop2"))

        // Act
        val result = step("Call apply") {
            rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), openAPI))
        }

        // Assert
        assertThat(result.toList()).`is`(
            correctAppliedTo(
                sequenceOf(
                    RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2"))
                )
            )
        )
    }

    @Test
    @DisplayName("Null For Required Property: repeated shared nullable schema under allOf is treated as nullable")
    fun repeatedSharedNullableSchemaUnderAllOfIsSkipped() {
        val sharedNullable = StringSchema().nullable(true)
        val schema = ObjectSchema().properties(
            propertiesWith(Schema<Any>().example("value2").allOf(listOf(sharedNullable, sharedNullable)))
        ).required(listOf("prop1", "prop2"))

        val result = rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI()))

        assertThat(result.toList()).`is`(
            correctAppliedTo(
                sequenceOf(
                    RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2"))
                )
            )
        )
    }

    @Test
    @DisplayName("Null For Required Property: cyclic self-referencing schema terminates safely without StackOverflowError")
    fun cyclicSchemaTerminatesSafely() {
        val cyclic = ObjectSchema()
        cyclic.properties = mapOf("self" to cyclic)
        cyclic.allOf = listOf(cyclic)
        val schema = ObjectSchema().properties(
            mapOf(
                "prop1" to StringSchema().example("value1"),
                "prop2" to cyclic.example(mapOf<String, Any>()),
            )
        ).required(listOf("prop1", "prop2"))

        val result = rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI()))

        assertThat(result.toList()).hasSize(2)
    }

    @Test
    @DisplayName("Null For Required Property: a non-nullable type below the maximum schema depth still rejects null")
    fun nonNullableTypeBelowMaximumDepthIsMutated() {
        val nested = (1..5).fold<Int, Schema<*>>(StringSchema()) { inner, _ -> Schema<Any>().anyOf(listOf(inner)) }
        val schema = ObjectSchema().properties(propertiesWith(nested.example("value2"))).required(listOf("prop1", "prop2"))

        val result = rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI(), maxDepth = 3))

        assertThat(result.toList()).`is`(
            correctAppliedTo(
                sequenceOf(
                    RuleValue("Null For Required Property prop1", mapOf("prop1" to null, "prop2" to "value2")),
                    RuleValue("Null For Required Property prop2", mapOf("prop1" to "value1", "prop2" to null)),
                )
            )
        )
    }

    @Test
    @DisplayName("Null For Required Property: shared diamond DAG terminates in linear time")
    fun sharedDiamondDagTerminatesInLinearTime() {
        var node: Schema<Any> = StringSchema().example("leaf")
        repeat(24) {
            node = Schema<Any>().anyOf(listOf(node, node)).example("leaf")
        }
        val schema = ObjectSchema().properties(
            mapOf(
                "prop1" to StringSchema().example("value1"),
                "prop2" to node,
            )
        ).required(listOf("prop1", "prop2"))

        val result = rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())).toList()

        assertThat(result).hasSize(2)
    }
}
