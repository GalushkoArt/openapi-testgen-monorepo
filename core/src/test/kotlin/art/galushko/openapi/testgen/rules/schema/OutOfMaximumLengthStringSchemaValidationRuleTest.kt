package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.generation.Conditions.ruleAppliedTo
import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.rules.ValidationRuleTest
import io.qameta.allure.Description
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorFactory
import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

class OutOfMaximumLengthStringSchemaValidationRuleTest : ValidationRuleTest() {
    private val rule = OutOfMaximumLengthStringSchemaValidationRule()

    fun schemaProvider(): Stream<Arguments> = Stream.of(
        Arguments.of("String schema with 6 maxLength", StringSchema().maxLength(5), sequenceOf("aaaaaa")),
        Arguments.of("String schema with 1 maxLength", StringSchema().maxLength(1), sequenceOf("aa")),
        Arguments.of("String schema with 0 maxLength", StringSchema().maxLength(0), sequenceOf("a")),
        Arguments.of("String schema without maxLength", StringSchema(), emptySequence<Any>()),
        Arguments.of("Integer schema with maxLength", IntegerSchema().maxLength(5), emptySequence<Any>())
    )

    @ParameterizedTest
    @MethodSource("schemaProvider")
    @DisplayName("Out Of Maximum Length String: apply() should return optional with invalid example when applicable")
    @Description("Verifies that the apply method returns a stream with an invalid example value when the rule is applicable or empty Stream")
    fun outOfMaximumLengthStringApplyTest(scenario: String, schema: Schema<*>, expected: Sequence<Any>) {
        val result = step("Call apply") { rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())) }
        assertThat(result.toList()).`is`(ruleAppliedTo(rule, expected))
    }

    @Test
    @DisplayName("Out Of Maximum Length String: skips the case when maxLength + 1 exceeds exampleValues.maxStringLength")
    fun skipsUnrepresentableBoundary() {
        val generator = SchemaExampleValueGeneratorFactory().create(ExampleValueSettings(maxStringLength = 5))
        val context = createTestContext(createBasicTestCase(), Operation(), OpenAPI(), schemaExampleValueGenerator = generator)

        assertThat(rule.apply(StringSchema().maxLength(5), context).toList()).isEmpty()
        assertThat(rule.apply(StringSchema().maxLength(4), context).toList()).`is`(ruleAppliedTo(rule, sequenceOf("aaaaa")))
    }
}


