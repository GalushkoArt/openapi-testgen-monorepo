package art.galushko.openapi.testgen.rules.composed

import art.galushko.openapi.testgen.generation.Conditions.ruleAppliedTo
import art.galushko.openapi.testgen.generation.TestGeneratorConfigurer
import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.logging.TestLogCapture
import art.galushko.openapi.testgen.rules.ValidationRuleTest
import art.galushko.openapi.testgen.spi.RuleValue
import io.qameta.allure.Description
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.*
import java.util.stream.Stream

class ObjectItemSchemaValidationRuleTest : ValidationRuleTest() {
    private val rule: ObjectItemSchemaValidationRule = TestGeneratorConfigurer.getSchemaValidationRules()
        .firstOrNull { it is ObjectItemSchemaValidationRule } as? ObjectItemSchemaValidationRule
        ?: error("ObjectItemSchemaValidationRule not found")

    @Suppress("LongMethod")
    fun schemaProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Nested Object schema with enum in element of Array schema in property of Object schema",
            ObjectSchema().properties(
                mapOf(
                    "prop" to ArraySchema().items(
                        ObjectSchema().properties(
                            mapOf("prop2" to StringSchema()._enum(listOf("enum_1")))
                        )
                    )
                )
            ),
            sequenceOf(
                RuleValue(
                    ArrayDeque(
                        listOf(
                            "Object Property prop ",
                            "Array Item ",
                            "Object Property prop2 ",
                            "Invalid Enum Value"
                        )
                    ),
                    mapOf("prop" to listOf(mapOf("prop2" to "invalid_enum1")))
                )
            )
        ),
        Arguments.of(
            "Object schema with required properties",
            ObjectSchema().properties(
                mapOf(
                    "prop" to StringSchema().minLength(3).example("value"),
                    "prop2" to NumberSchema().example(BigDecimal.TEN)
                )
            ).required(listOf("prop2")),
            sequenceOf(
                RuleValue(
                    ArrayDeque(listOf("Object Property prop2 ", "Invalid Type")),
                    mapOf("prop2" to "abc")
                ),
                RuleValue(
                    ArrayDeque(listOf("Object Property prop ", "Out Of Minimum Length String")),
                    mapOf("prop" to "aa", "prop2" to BigDecimal.TEN)
                )
            )
        ),
        Arguments.of(
            "Object schema that allows one property: the mutated property replaces the optional one of the example",
            ObjectSchema().addProperty("a", StringSchema()).addProperty("b", StringSchema().minLength(3)).minProperties(1).maxProperties(1),
            sequenceOf(RuleValue(ArrayDeque(listOf("Object Property b ", "Out Of Minimum Length String")), mapOf("b" to "aa")))
        ),
        Arguments.of(
            "Non-object schema",
            StringSchema().example("value"),
            emptySequence<Any>()
        ),
        Arguments.of(
            "Object schema with no properties",
            ObjectSchema(),
            emptySequence<Any>()
        ),
        Arguments.of(
            "Object schema with empty properties",
            ObjectSchema().properties(mapOf()),
            emptySequence<Any>()
        )
    )

    @ParameterizedTest
    @MethodSource("schemaProvider")
    @DisplayName("Object Item Schema: apply() should return stream with invalid example when applicable")
    @Description("Verifies that the apply method returns a stream with an invalid example value " +
        "when the rule is applicable to object properties or empty Stream")
    fun objectItemSchemaApplyTest(scenario: String, schema: Schema<*>, expected: Sequence<RuleValue>) {
        val resultList = step("Call apply") { rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())).toList() }
        assertThat(resultList).`is`(ruleAppliedTo(expected))
    }

    @Test
    @DisplayName("Object Item Schema: allOf wrappers should not trigger false cycle detection")
    fun shouldHandleAllOfWrappedReferencesWithoutFalseCycleDetection() {
        val openApi = OpenAPI().components(
            Components().schemas(
                mapOf(
                    "Plan" to ObjectSchema().addProperty("Stages", allOfRef("StagesList", "stages"))
                        .addProperty("RotationIds", allOfRef("RotationIdsList", "rotationIds")),
                    "StagesList" to ArraySchema().items(StringSchema().minLength(3).example("stage")),
                    "RotationIdsList" to ArraySchema().items(StringSchema().minLength(3).example("rotation")),
                )
            )
        )
        val rootSchema = ObjectSchema().addProperty("Plan", allOfRef("Plan", "plan"))
        val context = createTestContext(
            validCase = createBasicTestCase(),
            operation = Operation().operationId("CreateContact"),
            openAPI = openApi,
        )

        val (result, logs) = TestLogCapture.capture {
            rule.apply(rootSchema, context).toList()
        }
        val descriptions = result.map { it.buildDescription() }

        assertThat(logs).doesNotContain("Skipping nested property 'Stages'")
        assertThat(logs).doesNotContain("Skipping nested property 'RotationIds'")
        assertThat(descriptions).anyMatch { it.contains("Object Property Plan Object Property Stages") }
        assertThat(descriptions).anyMatch { it.contains("Object Property Plan Object Property RotationIds") }
    }

    private fun allOfRef(schemaName: String, description: String): Schema<Any> =
        Schema<Any>().allOf(
            listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/$schemaName" },
                Schema<Any>().apply { this.description = description },
            )
        )

    @Test
    @DisplayName("readOnly properties are not mutated because they are not part of a request")
    fun readOnlyPropertiesAreNotMutated() {
        val schema = ObjectSchema().properties(
            mapOf(
                "id" to StringSchema().example("42").readOnly(true)._enum(listOf("42")),
                "etag" to Schema<Any>().allOf(listOf(StringSchema()._enum(listOf("v1")), Schema<Any>().readOnly(true))),
                "name" to StringSchema().example("n")._enum(listOf("n")),
            )
        )

        val result = step("Call apply") { rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())).toList() }

        assertThat(result).isNotEmpty
        assertThat(result.map { it.buildDescription() }).allMatch { it.startsWith("Object Property name ") }
        assertThat(result.map { it.value }).allMatch { (it as Map<*, *>).keys == setOf("name") }
    }
}

