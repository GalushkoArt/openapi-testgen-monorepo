package art.galushko.openapi.testgen.generator.writer

import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.qameta.allure.Story
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Epic("Generator")
@Feature("TestSuiteWriter")
@Story("Options Validation")
@DisplayName("transformAndValidateWriterOptions")
internal class TestSuiteWriterOptionsTest {

    fun validEnumProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "OutputMode enum directly",
            mapOf("outputMode" to OutputMode.MULTIPLE_FILES, "outputFileName" to ""),
            { opts: TestSuiteWriterOptions -> assertThat(opts.outputMode).isEqualTo(OutputMode.MULTIPLE_FILES) }
        ),
        Arguments.of(
            "WriteMode enum directly",
            mapOf("outputFileName" to "test.json", "writeMode" to WriteMode.OVERWRITE),
            { opts: TestSuiteWriterOptions -> assertThat(opts.writeMode).isEqualTo(WriteMode.OVERWRITE) }
        ),
        Arguments.of(
            "OutputFormat enum directly",
            mapOf("outputFileName" to "test.yaml", "format" to OutputFormat.YAML),
            { opts: TestSuiteWriterOptions -> assertThat(opts.format).isEqualTo(OutputFormat.YAML) }
        ),
        Arguments.of(
            "OutputMode from string (case-insensitive)",
            mapOf("outputFileName" to "test.json", "outputMode" to "single_file"),
            { opts: TestSuiteWriterOptions -> assertThat(opts.outputMode).isEqualTo(OutputMode.SINGLE_FILE) }
        ),
        Arguments.of(
            "OutputFormat from string (case-insensitive)",
            mapOf("outputFileName" to "test.json", "format" to "yaml"),
            { opts: TestSuiteWriterOptions -> assertThat(opts.format).isEqualTo(OutputFormat.YAML) }
        )
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("validEnumProvider")
    @DisplayName("should accept and parse valid enum values")
    fun shouldAcceptValidEnumValues(
        scenario: String,
        options: Map<String, Any?>,
        validator: (TestSuiteWriterOptions) -> Unit,
    ) {
        val result = transformAndValidateWriterOptions(options)
        validator(result)
    }

    fun invalidEnumProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Invalid WriteMode string",
            mapOf("outputFileName" to "test.json", "writeMode" to "INVALID_MODE"),
            "Invalid 'writeMode' option: 'INVALID_MODE'. Supported values: MERGE, OVERWRITE",
        ),
        Arguments.of(
            "Invalid OutputMode string",
            mapOf("outputFileName" to "test.json", "outputMode" to "INVALID_MODE"),
            "Invalid 'outputMode' option: 'INVALID_MODE'. Supported values: SINGLE_FILE, MULTIPLE_FILES",
        ),
        Arguments.of(
            "Invalid OutputFormat string",
            mapOf("outputFileName" to "test.json", "format" to "INVALID_FORMAT"),
            "Invalid 'format' option: 'INVALID_FORMAT'. Supported values: JSON, YAML",
        ),
        Arguments.of(
            "Non-string, non-enum OutputMode",
            mapOf("outputFileName" to "test.json", "outputMode" to 123),
            "Invalid 'outputMode' option: '123'. Expected enum name or string.",
        ),
        Arguments.of(
            "Non-string, non-enum format",
            mapOf("outputFileName" to "test.json", "format" to listOf("json")),
            "Invalid 'format' option: '[json]'. Expected enum name or string.",
        ),
        Arguments.of(
            "Unknown option key",
            mapOf("outputFileName" to "test.json", "wirteMode" to "MERGE"),
            "Unknown generatorOptions for test-suite-writer: [wirteMode]. Known options: " +
                "[fileNamePrefix, format, indent, outputFileName, outputMode, preventOverwriteCases, preventOverwriteSuites, " +
                "protectedTestCaseFields, writeMode]",
        ),
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidEnumProvider")
    @DisplayName("should reject invalid enum values and unknown option keys")
    fun shouldRejectInvalidEnums(
        scenario: String,
        options: Map<String, Any?>,
        expectedMessage: String,
    ) {
        assertThatThrownBy { transformAndValidateWriterOptions(options) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage(expectedMessage)
    }

    fun nullEnumProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Null WriteMode",
            mapOf("outputFileName" to "test.json", "writeMode" to null),
            { opts: TestSuiteWriterOptions -> assertThat(opts.writeMode).isEqualTo(WriteMode.MERGE) }
        ),
        Arguments.of(
            "Null OutputMode",
            mapOf("outputFileName" to "test.json", "outputMode" to null),
            { opts: TestSuiteWriterOptions -> assertThat(opts.outputMode).isEqualTo(OutputMode.SINGLE_FILE) }
        ),
        Arguments.of(
            "Null format",
            mapOf("outputFileName" to "test.json", "format" to null),
            { opts: TestSuiteWriterOptions -> assertThat(opts.format).isEqualTo(OutputFormat.JSON) }
        )
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullEnumProvider")
    @DisplayName("should use defaults for null enum values")
    fun shouldUseDefaultsForNullEnums(
        scenario: String,
        options: Map<String, Any?>,
        validator: (TestSuiteWriterOptions) -> Unit,
    ) {
        val result = transformAndValidateWriterOptions(options)
        validator(result)
    }

    fun validBooleanProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "preventOverwriteSuites=true from string",
            mapOf("outputFileName" to "test.json", "preventOverwriteSuites" to "true"),
            { opts: TestSuiteWriterOptions -> assertThat(opts.preventOverwriteSuites).isTrue() }
        ),
        Arguments.of(
            "preventOverwriteSuites=false from string",
            mapOf("outputFileName" to "test.json", "preventOverwriteSuites" to "false"),
            { opts: TestSuiteWriterOptions -> assertThat(opts.preventOverwriteSuites).isFalse() }
        )
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("validBooleanProvider")
    @DisplayName("should parse valid boolean values")
    fun shouldParseValidBooleanValues(
        scenario: String,
        options: Map<String, Any?>,
        validator: (TestSuiteWriterOptions) -> Unit,
    ) {
        val result = transformAndValidateWriterOptions(options)
        validator(result)
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource("preventOverwriteSuites, yes", "preventOverwriteCases, no", "preventOverwriteCases, True", "preventOverwriteSuites, ''")
    @DisplayName("should reject strings other than true and false for boolean options")
    fun shouldRejectInvalidBooleanStrings(option: String, value: String) {
        assertThatThrownBy { transformAndValidateWriterOptions(mapOf("outputFileName" to "test.json", option to value)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Invalid '$option' option: '$value'. Supported values: true, false")
    }

    fun nullBooleanProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Null preventOverwriteSuites",
            mapOf("outputFileName" to "test.json", "preventOverwriteSuites" to null),
            { opts: TestSuiteWriterOptions -> assertThat(opts.preventOverwriteSuites).isFalse() }
        ),
        Arguments.of(
            "Null preventOverwriteCases",
            mapOf("outputFileName" to "test.json", "preventOverwriteCases" to null),
            { opts: TestSuiteWriterOptions -> assertThat(opts.preventOverwriteCases).isTrue() }
        )
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullBooleanProvider")
    @DisplayName("should use defaults for null boolean values")
    fun shouldUseDefaultsForNullBooleans(
        scenario: String,
        options: Map<String, Any?>,
        validator: (TestSuiteWriterOptions) -> Unit,
    ) {
        val result = transformAndValidateWriterOptions(options)
        validator(result)
    }

    @Test
    @DisplayName("should require outputFileName for SINGLE_FILE mode")
    @Description("Verifies outputFileName validation for SINGLE_FILE mode")
    fun shouldRequireOutputFileNameForSingleFileMode() {
        assertThatThrownBy {
            transformAndValidateWriterOptions(mapOf("outputMode" to "SINGLE_FILE"))
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("generatorOptions['outputFileName'] is required for SINGLE_FILE mode but was not provided.")

        assertThatThrownBy {
            transformAndValidateWriterOptions(mapOf("outputMode" to "SINGLE_FILE", "outputFileName" to "   "))
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("generatorOptions['outputFileName'] is required for SINGLE_FILE mode but was not provided.")
    }

    @Test
    @DisplayName("should allow empty outputFileName for MULTIPLE_FILES mode")
    fun shouldAllowEmptyOutputFileNameForMultipleFilesMode() {
        val options = transformAndValidateWriterOptions(
            mapOf(
                "outputMode" to "MULTIPLE_FILES",
                "outputFileName" to "",
            )
        )

        assertThat(options.outputFileName).isEmpty()
        assertThat(options.outputMode).isEqualTo(OutputMode.MULTIPLE_FILES)
    }

    fun invalidTypeProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Invalid writeMode type (integer)",
            mapOf("outputFileName" to "test.json", "writeMode" to 123),
            "Invalid 'writeMode' option: '123'. Expected enum name or string."
        ),
        Arguments.of(
            "Invalid preventOverwriteSuites type (list)",
            mapOf("outputFileName" to "test.json", "preventOverwriteSuites" to listOf("invalid")),
            "Invalid 'preventOverwriteSuites' option: '[invalid]'. Expected boolean or string."
        ),
        Arguments.of(
            "Invalid preventOverwriteCases type (map)",
            mapOf("outputFileName" to "test.json", "preventOverwriteCases" to mapOf("invalid" to true)),
            "Invalid 'preventOverwriteCases' option: '{invalid=true}'. Expected boolean or string."
        ),
        Arguments.of(
            "Invalid protectedTestCaseFields type (integer)",
            mapOf("outputFileName" to "test.json", "protectedTestCaseFields" to 12345),
            "Invalid 'protectedTestCaseFields' option: '12345'. Expected list or comma-separated string."
        ),
        Arguments.of(
            "Invalid outputFileName type (list)",
            mapOf("outputFileName" to listOf("test.json")),
            "Invalid 'outputFileName' option: '[test.json]'. Expected string."
        ),
        Arguments.of(
            "Invalid indent type (integer)",
            mapOf("outputFileName" to "test.json", "indent" to 2),
            "Invalid 'indent' option: '2'. Expected string."
        ),
        Arguments.of(
            "Invalid fileNamePrefix type (integer)",
            mapOf("outputMode" to "MULTIPLE_FILES", "fileNamePrefix" to 7),
            "Invalid 'fileNamePrefix' option: '7'. Expected string."
        ),
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTypeProvider")
    @DisplayName("should throw for invalid option types")
    fun shouldThrowForInvalidTypes(
        scenario: String,
        options: Map<String, Any?>,
        expectedMessage: String,
    ) {
        assertThatThrownBy {
            transformAndValidateWriterOptions(options)
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage(expectedMessage)
    }

    fun protectedFieldsParsingProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Collection with comma-separated values",
            listOf("name", "method,path", "  queryParams  "),
            setOf("name", "method", "path", "queryParams")
        ),
        Arguments.of(
            "Comma-separated string",
            "body, expectedBody , expectedStatusCode",
            setOf("body", "expectedBody", "expectedStatusCode")
        ),
        Arguments.of(
            "String with empty values filtered",
            "headers,,  ,cookie",
            setOf("headers", "cookie")
        )
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("protectedFieldsParsingProvider")
    @DisplayName("should parse protectedTestCaseFields correctly")
    fun shouldParseProtectedTestCaseFields(
        scenario: String,
        input: Any?,
        expected: Set<String>,
    ) {
        val options = transformAndValidateWriterOptions(
            mapOf(
                "outputFileName" to "test.json",
                "protectedTestCaseFields" to input,
            )
        )

        assertThat(options.protectedTestCaseFields).containsExactlyInAnyOrderElementsOf(expected)
    }

    @Test
    @DisplayName("should handle indent configuration")
    fun shouldHandleIndentConfiguration() {
        // Custom indent
        val customIndent = transformAndValidateWriterOptions(
            mapOf("outputFileName" to "test.json", "indent" to "\t")
        )
        assertThat(customIndent.indent).isEqualTo("\t")

        // Default indent when not provided
        val defaultIndent = transformAndValidateWriterOptions(
            mapOf("outputFileName" to "test.json")
        )
        assertThat(defaultIndent.indent).isEqualTo("    ")

        // Default indent when null
        val nullIndent = transformAndValidateWriterOptions(
            mapOf("outputFileName" to "test.json", "indent" to null)
        )
        assertThat(nullIndent.indent).isEqualTo("    ")
    }

    @Test
    @DisplayName("should reject invalid field names in protectedTestCaseFields")
    @Description("Invalid field names should throw IllegalArgumentException with helpful message")
    fun shouldRejectInvalidFieldNamesInProtectedTestCaseFields() {
        assertThatThrownBy {
            transformAndValidateWriterOptions(
                mapOf(
                    "outputFileName" to "test.json",
                    "protectedTestCaseFields" to "invalidField",
                )
            )
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Invalid field name(s) in 'protectedTestCaseFields': [invalidField]")
            .hasMessageContaining("Valid fields are:")
    }

    @Test
    @DisplayName("should reject multiple invalid field names")
    @Description("Multiple invalid field names should all be reported")
    fun shouldRejectMultipleInvalidFieldNames() {
        assertThatThrownBy {
            transformAndValidateWriterOptions(
                mapOf(
                    "outputFileName" to "test.json",
                    "protectedTestCaseFields" to "foo, bar, name, baz",
                )
            )
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("[bar, baz, foo]")
    }

    @Test
    @DisplayName("should accept all valid TestCase field names")
    @Description("All TestCase fields should be accepted")
    fun shouldAcceptAllValidTestCaseFieldNames() {
        val allFields = listOf(
            "name", "method", "path", "queryParams", "pathParams", "headers",
            "cookie", "securityValues", "body", "requestBodyMediaType",
            "expectedBody", "responseBodyMediaType", "needToComplete",
            "expectedStatusCode", "rule", "expectedBodyKind",
        )

        val options = transformAndValidateWriterOptions(
            mapOf(
                "outputFileName" to "test.json",
                "protectedTestCaseFields" to allFields,
            )
        )

        assertThat(options.protectedTestCaseFields).containsExactlyInAnyOrderElementsOf(allFields.toSet())
    }

    @Test
    @DisplayName("should accept empty protectedTestCaseFields")
    @Description("Empty list should be valid")
    fun shouldAcceptEmptyProtectedTestCaseFields() {
        val options = transformAndValidateWriterOptions(
            mapOf(
                "outputFileName" to "test.json",
                "protectedTestCaseFields" to emptyList<String>(),
            )
        )

        assertThat(options.protectedTestCaseFields).isEmpty()
    }
}
