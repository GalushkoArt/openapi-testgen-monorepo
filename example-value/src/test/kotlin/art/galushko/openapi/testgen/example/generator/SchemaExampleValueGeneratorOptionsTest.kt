package art.galushko.openapi.testgen.example.generator

import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Epic("Example Value Generation")
@Feature("Generator Options")
@DisplayName("SchemaExampleValueGeneratorOptions")
class SchemaExampleValueGeneratorOptionsTest {

    @Test
    @DisplayName("REQUEST_DEFAULTS should equal the all-defaults options")
    fun requestDefaultsShouldEqualAllDefaults() {
        assertThat(SchemaExampleValueGeneratorOptions.REQUEST_DEFAULTS).isEqualTo(
            SchemaExampleValueGeneratorOptions(
                maxExampleDepth = 50,
                includeOptionalExampleProperties = false,
                includeWriteOnly = true,
                useSchemaExampleFallback = false,
                fullExample = false,
            )
        )
    }

    @Test
    @DisplayName("RESPONSE_DEFAULTS should enable optional examples and schema fallback, exclude writeOnly, include readOnly")
    fun responseDefaultsShouldMatchResponseProfile() {
        assertThat(SchemaExampleValueGeneratorOptions.RESPONSE_DEFAULTS).isEqualTo(
            SchemaExampleValueGeneratorOptions(
                maxExampleDepth = 50,
                includeOptionalExampleProperties = true,
                includeWriteOnly = false,
                useSchemaExampleFallback = true,
                fullExample = false,
                includeReadOnly = true,
            )
        )
    }

    @Test
    @DisplayName("positional constructor preserves 0.12.0 parameter order for the first 5 arguments")
    fun positionalConstructorShouldPreserveOriginalFiveParameterOrder() {
        val options = SchemaExampleValueGeneratorOptions(50, false, true, true, false)

        assertThat(options.maxExampleDepth).isEqualTo(50)
        assertThat(options.includeOptionalExampleProperties).isFalse()
        assertThat(options.includeWriteOnly).isTrue()
        assertThat(options.useSchemaExampleFallback).isTrue()
        assertThat(options.fullExample).isFalse()
        assertThat(options.includeReadOnly).isFalse()
        assertThat(options.maxStringLength).isEqualTo(SchemaExampleValueGeneratorOptions.DEFAULT_MAX_STRING_LENGTH)
        assertThat(options.maxArrayItems).isEqualTo(SchemaExampleValueGeneratorOptions.DEFAULT_MAX_ARRAY_ITEMS)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("witherProvider")
    @DisplayName("withers should replace exactly one property")
    fun withersShouldReplaceExactlyOneProperty(
        scenario: String,
        actual: SchemaExampleValueGeneratorOptions,
        expected: SchemaExampleValueGeneratorOptions,
    ) {
        assertThat(actual).isEqualTo(expected)
    }

    companion object {
        @JvmStatic
        fun witherProvider(): Stream<Arguments> {
            val base = SchemaExampleValueGeneratorOptions.REQUEST_DEFAULTS
            return Stream.of(
                Arguments.of(
                    "withMaxExampleDepth",
                    base.withMaxExampleDepth(7),
                    base.copy(maxExampleDepth = 7),
                ),
                Arguments.of(
                    "withIncludeOptionalExampleProperties",
                    base.withIncludeOptionalExampleProperties(true),
                    base.copy(includeOptionalExampleProperties = true),
                ),
                Arguments.of(
                    "withIncludeWriteOnly",
                    base.withIncludeWriteOnly(false),
                    base.copy(includeWriteOnly = false),
                ),
                Arguments.of(
                    "withUseSchemaExampleFallback",
                    base.withUseSchemaExampleFallback(true),
                    base.copy(useSchemaExampleFallback = true),
                ),
                Arguments.of(
                    "withFullExample",
                    base.withFullExample(true),
                    base.copy(fullExample = true),
                ),
                Arguments.of(
                    "withIncludeReadOnly",
                    base.withIncludeReadOnly(true),
                    base.copy(includeReadOnly = true),
                ),
                Arguments.of(
                    "withMaxStringLength",
                    base.withMaxStringLength(256),
                    base.copy(maxStringLength = 256),
                ),
                Arguments.of(
                    "withMaxArrayItems",
                    base.withMaxArrayItems(32),
                    base.copy(maxArrayItems = 32),
                ),
            )
        }
    }
}
