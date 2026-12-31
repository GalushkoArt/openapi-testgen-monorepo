package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.generation.Conditions.ruleAppliedTo
import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.rules.ValidationRuleTest
import io.qameta.allure.Description
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorFactory
import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import art.galushko.openapi.testgen.example.openapi.SchemaMerger
import art.galushko.openapi.testgen.example.openapi.SchemaMergerOptions
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.stream.Stream

class AboveMaxItemsArraySchemaValidationRuleTest : ValidationRuleTest() {
    private val rule = AboveMaxItemsArraySchemaValidationRule()

    fun schemaProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Array schema with maxItems = 1",
            ArraySchema().items(StringSchema().example("item")).maxItems(1),
            sequenceOf(listOf("item", "item"))
        ),
        Arguments.of(
            "Array schema with maxItems = 0",
            ArraySchema().items(StringSchema().example("item")).maxItems(0),
            sequenceOf(listOf("item"))
        ),
        Arguments.of(
            "uniqueItems array steps over a generated value that repeats the item example",
            ArraySchema().items(IntegerSchema().example(2)).maxItems(2).uniqueItems(true),
            sequenceOf(listOf<Any>(2, BigDecimal(3), BigDecimal(4)))
        ),
        Arguments.of(
            "Array schema without maxItems",
            ArraySchema().items(StringSchema().example("item")),
            emptySequence<Any>()
        ),
        Arguments.of("Non-array schema with maxItems", StringSchema().maxItems(3), emptySequence<Any>())
    )


    @ParameterizedTest
    @MethodSource("schemaProvider")
    @DisplayName("Above Max Items Array: apply() should return stream with invalid example when applicable")
    @Description("Verifies that the apply method returns a stream with an invalid example value when the rule is applicable or empty Stream")
    fun aboveMaxItemsArrayApplyTest(scenario: String, schema: Schema<*>, expected: Sequence<Any>) {
        val result = step("Call apply") { rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())) }
        assertThat(result.toList()).`is`(ruleAppliedTo(rule, expected))
    }

    @Test
    @DisplayName("Above Max Items Array: skips the case when maxItems + 1 exceeds exampleValues.maxArrayItems")
    fun skipsUnrepresentableBoundary() {
        val generator = SchemaExampleValueGeneratorFactory().create(ExampleValueSettings(maxArrayItems = 2))
        val context = createTestContext(createBasicTestCase(), Operation(), OpenAPI(), schemaExampleValueGenerator = generator)

        assertThat(rule.apply(ArraySchema().items(StringSchema()).maxItems(2), context).toList()).isEmpty()
        assertThat(rule.apply(ArraySchema().items(StringSchema()).maxItems(1), context).toList())
            .`is`(ruleAppliedTo(rule, sequenceOf(listOf("a", "a"))))
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("Above Max Items Array: the array does not use up a level of the depth limits of its items")
    fun itemsGetTheWholeDepthLimit(uniqueItems: Boolean) {
        val merger = SchemaMerger(SchemaMergerOptions(maxMergedSchemaDepth = 1))
        val generator = SchemaExampleValueGeneratorFactory(merger).create(ExampleValueSettings(maxExampleDepth = 1))
        val context = createTestContext(createBasicTestCase(), Operation(), OpenAPI(), schemaExampleValueGenerator = generator, schemaMerger = merger)
        val item = Schema<Any>().addAllOfItem(ObjectSchema().addProperty("id", StringSchema()).required(listOf("id")))

        val result = rule.apply(ArraySchema().items(item).maxItems(1).uniqueItems(uniqueItems), context).toList()

        val secondId = if (uniqueItems) "b" else "a"
        assertThat(result).`is`(ruleAppliedTo(rule, sequenceOf(listOf(mapOf("id" to "a"), mapOf("id" to secondId)))))
    }
}


