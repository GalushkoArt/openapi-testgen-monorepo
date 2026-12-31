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
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.stream.Stream

class MultipleOfBreakingSchemaValidationRuleTest : ValidationRuleTest() {
    private val rule = MultipleOfBreakingSchemaValidationRule()

    @Suppress("LongMethod")
    fun schemaProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Integer schema with multipleOf (baseline 5, next non-multiple 6)",
            IntegerSchema().multipleOf(BigDecimal.valueOf(5)),
            sequenceOf(BigDecimal.valueOf(6))
        ),
        Arguments.of(
            "Integer schema with multipleOf and minimum below the first multiple (baseline 5, value 6)",
            IntegerSchema().multipleOf(BigDecimal.valueOf(5)).minimum(BigDecimal.ONE),
            sequenceOf(BigDecimal.valueOf(6))
        ),
        Arguments.of(
            "Integer schema with multipleOf where only a lower non-multiple fits the bounds",
            IntegerSchema().multipleOf(BigDecimal.valueOf(5)).minimum(BigDecimal.ONE).maximum(BigDecimal.valueOf(5)),
            sequenceOf(BigDecimal.valueOf(4))
        ),
        Arguments.of(
            "Integer schema with multipleOf where no non-multiple fits the bounds",
            IntegerSchema().multipleOf(BigDecimal.valueOf(5)).minimum(BigDecimal.valueOf(5)).maximum(BigDecimal.valueOf(5)),
            emptySequence<Any>()
        ),
        Arguments.of(
            "Integer schema with multipleOf 1 (every integer is a multiple)",
            IntegerSchema().multipleOf(BigDecimal.ONE),
            emptySequence<Any>()
        ),
        Arguments.of(
            "Number schema with multipleOf (baseline 2.5 plus half a step)",
            NumberSchema().multipleOf(BigDecimal.valueOf(25, 1)),
            sequenceOf(BigDecimal("3.75"))
        ),
        Arguments.of(
            "Number schema with high precision multipleOf (scale=9)",
            NumberSchema().multipleOf(BigDecimal("0.000000001")),
            sequenceOf(BigDecimal("0.0000000015"))
        ),
        Arguments.of(
            "Number schema with very large minimum and multipleOf",
            NumberSchema()
                .minimum(BigDecimal("999999999999999999.99"))
                .multipleOf(BigDecimal("0.01")),
            sequenceOf(BigDecimal("999999999999999999.995"))
        ),
        Arguments.of(
            "Number schema whose bounds are closer to the baseline than half a step",
            NumberSchema().minimum(BigDecimal.ZERO).maximum(BigDecimal.ONE).multipleOf(BigDecimal(3)),
            sequenceOf(BigDecimal("0.5"))
        ),
        Arguments.of(
            "Number schema whose only room is below the baseline",
            NumberSchema().minimum(BigDecimal("2.5")).maximum(BigDecimal(3)).multipleOf(BigDecimal(3)),
            sequenceOf(BigDecimal("2.75"))
        ),
        Arguments.of(
            "Number schema whose bounds admit a single value",
            NumberSchema().minimum(BigDecimal(3)).maximum(BigDecimal(3)).multipleOf(BigDecimal(3)),
            emptySequence<Any>()
        ),
        Arguments.of("Integer schema without multipleOf", IntegerSchema(), emptySequence<Any>()),
        Arguments.of(
            "String schema with multipleOf",
            StringSchema().multipleOf(BigDecimal.valueOf(5)),
            emptySequence<Any>()
        )
    )

    @ParameterizedTest
    @MethodSource("schemaProvider")
    @DisplayName("Multiple Of Breaking: apply() should return optional with invalid example when applicable")
    @Description("Verifies that the apply method returns a stream with an invalid example value when the rule is applicable or empty Stream")
    fun multipleOfBreakingApplyTest(scenario: String, schema: Schema<*>, expected: Sequence<Any>) {
        val result = step("Call apply") { rule.apply(schema, createTestContext(createBasicTestCase(), Operation(), OpenAPI())) }
        assertThat(result.toList()).`is`(ruleAppliedTo(rule, expected))
    }
}


