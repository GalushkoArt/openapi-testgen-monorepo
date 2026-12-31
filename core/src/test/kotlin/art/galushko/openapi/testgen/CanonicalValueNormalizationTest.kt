package art.galushko.openapi.testgen

import art.galushko.openapi.testgen.config.TestGenerationEngine
import art.galushko.openapi.testgen.config.TestGenerationSettings
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptions
import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import art.galushko.openapi.testgen.generator.writer.TestSuiteWriter
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.model.error.ErrorContext
import art.galushko.openapi.testgen.model.error.GenerationError
import art.galushko.openapi.testgen.model.error.GenerationReport
import art.galushko.openapi.testgen.model.error.GenerationSummary
import art.galushko.openapi.testgen.reporting.reporter.JsonErrorReporter
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

@Epic("Test Generation")
@Feature("Canonical Value Normalization")
@DisplayName("Canonical form of temporal, binary, and null values")
class CanonicalValueNormalizationTest {

    @Test
    @DisplayName("should normalize date-time, date, uuid, byte provenance, mixed null enums, and container nulls end-to-end")
    fun shouldNormalizeEndToEndAcrossJsonAndYamlWriters(@TempDir tempDir: Path) {
        val specFile = tempDir.resolve("canonical-values.yaml")
        Files.writeString(specFile, CANONICAL_VALUES_SPEC)

        val options = TestGeneratorExecutionOptions(
            specFile = specFile.toString(),
            outputDir = tempDir.resolve("out"),
            generatorId = "test-suite-writer",
            generatorOptions = emptyMap(),
            testGenerationSettings = TestGenerationSettings(
                includeValidCase = true,
                exampleValues = ExampleValueSettings(useSchemaExampleFallback = true),
            ),
            alwaysWriteTests = true,
        )

        val report = TestGenerationEngine.generateReport(options)
        assertThat(report.hasErrors).isFalse()
        assertThat(report.successfulSuites).hasSize(1)

        val validCase = report.successfulSuites.single().testCases.single { it.name == "Test Valid Case" }
        assertValidCaseNormalized(validCase)
        assertJsonAndYamlWriterOutput(tempDir, report.successfulSuites)
    }

    private fun assertValidCaseNormalized(validCase: TestCase) {
        assertThat(validCase.pathParams).containsEntry("eventId", "550e8400-e29b-41d4-a716-446655440000")
        assertThat(validCase.queryParams).containsExactlyEntriesOf(
            linkedMapOf(
                "since" to "2023-12-25T10:15:00Z",
                "onDate" to "2023-12-25",
                "byteEx" to "AQI=",
                "byteDef" to "AQI=",
                "byteEnum" to "AQI=",
                "mixedEnum" to "zeta",
            )
        )
        assertThat(validCase.body).isEqualTo(
            linkedMapOf<String, Any?>(
                "occurredAt" to "2023-12-25T10:15:00+02:00",
                "payloadWithNull" to linkedMapOf<String, Any?>("a" to 1, "b" to null),
                "scheduledDate" to "2023-12-25",
            )
        )
        assertThat(validCase.expectedBody).isEqualTo(
            linkedMapOf<String, Any?>(
                "estimatedDate" to "2023-12-25",
                "recordedAt" to "2023-12-25T10:16:00Z",
            )
        )
    }

    private fun assertJsonAndYamlWriterOutput(tempDir: Path, suites: List<TestSuite>) {
        val jsonOut = tempDir.resolve("json").toFile()
        TestSuiteWriter(jsonOut, mapOf("format" to "JSON", "outputMode" to "SINGLE_FILE", "outputFileName" to "suites.json"))
            .generateTests(suites)
        assertThat(jsonOut.resolve("suites.json").readText())
            .contains("\"since\" : \"2023-12-25T10:15:00Z\"")
            .contains("\"byteEx\" : \"AQI=\"")
            .contains("\"byteDef\" : \"AQI=\"")
            .contains("\"byteEnum\" : \"AQI=\"")
            .contains("\"mixedEnum\" : \"zeta\"")
            .contains("\"b\" : null")
            .contains("\"estimatedDate\" : \"2023-12-25\"")

        val yamlOut = tempDir.resolve("yaml").toFile()
        TestSuiteWriter(yamlOut, mapOf("format" to "YAML", "outputMode" to "SINGLE_FILE", "outputFileName" to "suites.yaml"))
            .generateTests(suites)
        assertThat(yamlOut.resolve("suites.yaml").readText())
            .contains("since: \"2023-12-25T10:15:00Z\"")
            .contains("estimatedDate: \"2023-12-25\"")
    }

    @Test
    @DisplayName("should fail cleanly on exclusively-null enum instead of emitting fallback string")
    fun shouldFailOnExclusivelyNullEnum(@TempDir tempDir: Path) {
        val specFile = tempDir.resolve("null-only-enum.yaml")
        Files.writeString(
            specFile,
            """
            openapi: "3.0.3"
            info:
              title: Null Enum Test
              version: "1.0.0"
            paths:
              /only-null:
                get:
                  operationId: getNullOnly
                  parameters:
                    - name: badEnum
                      in: query
                      required: true
                      schema:
                        type: string
                        nullable: true
                        enum:
                          - null
                  responses:
                    "200":
                      description: ok
            """.trimIndent(),
        )

        val options = TestGeneratorExecutionOptions(
            specFile = specFile.toString(),
            outputDir = tempDir.resolve("out"),
            generatorId = "test-suite-writer",
            generatorOptions = emptyMap(),
            testGenerationSettings = TestGenerationSettings(includeValidCase = true),
            alwaysWriteTests = false,
        )

        val report = TestGenerationEngine.generateReport(options)
        assertThat(report.hasErrors).isTrue()
        assertThat(report.errors.map { it.message })
            .anyMatch { it.contains("Enum for badEnum contains only null values and cannot produce a non-null example") }
    }

    @Test
    @DisplayName("TestSuiteWriter and JsonErrorReporter should serialize raw java.time values as ISO-8601 strings")
    fun writersAndErrorReporterShouldSerializeRawJavaTime(@TempDir tempDir: Path) {
        val rawCase = TestCase(
            name = "Direct Temporal Case",
            method = "POST",
            path = "/temporal",
            queryParams = mapOf(
                "at" to OffsetDateTime.parse("2023-12-25T10:15:00Z"),
                "day" to LocalDate.of(2023, 12, 25),
            ),
            body = mapOf("instant" to Instant.parse("2023-12-25T10:15:30Z")),
            expectedStatusCode = 200,
        )
        val suite = TestSuite(
            path = "/temporal",
            method = "POST",
            operationName = "submitTemporal",
            testCases = listOf(rawCase),
        )

        val jsonDir = tempDir.resolve("direct-json").toFile()
        TestSuiteWriter(jsonDir, mapOf("format" to "JSON", "outputMode" to "SINGLE_FILE", "outputFileName" to "suites.json"))
            .generateTests(suite)
        assertThat(jsonDir.resolve("suites.json").readText())
            .contains("\"at\" : \"2023-12-25T10:15:00Z\"")
            .contains("\"day\" : \"2023-12-25\"")
            .contains("\"instant\" : \"2023-12-25T10:15:30Z\"")

        val yamlDir = tempDir.resolve("direct-yaml").toFile()
        TestSuiteWriter(yamlDir, mapOf("format" to "YAML", "outputMode" to "SINGLE_FILE", "outputFileName" to "suites.yaml"))
            .generateTests(suite)
        assertThat(yamlDir.resolve("suites.yaml").readText())
            .contains("at: \"2023-12-25T10:15:00Z\"")
            .contains("day: \"2023-12-25\"")

        val report = GenerationReport(
            successfulSuites = listOf(suite),
            errors = listOf(
                GenerationError(
                    providerClass = "TestProvider",
                    message = "sample error",
                    context = ErrorContext.Operation("/temporal", "POST", "submitTemporal"),
                )
            ),
            summary = GenerationSummary(
                totalOperations = 1,
                successfulOperations = emptyList(),
                partialOperations = emptyList(),
                failedOperations = emptyList(),
                notTestedOperations = emptyList(),
                totalTestCases = 1,
                totalErrors = 1,
            ),
        )
        val reportJson = JsonErrorReporter().format(report)
        assertThat(reportJson)
            .contains("\"at\" : \"2023-12-25T10:15:00Z\"")
            .contains("\"day\" : \"2023-12-25\"")
    }

    @Test
    @DisplayName("should not double-Base64-encode OAS 3.0 composed format: byte and format: binary across default, example, and array items")
    fun shouldNotDoubleEncodeComposedOas30ByteAndBinarySchemas(@TempDir tempDir: Path) {
        val specFile = tempDir.resolve("oas30-composed-byte.yaml")
        Files.writeString(specFile, OAS_30_COMPOSED_BINARY_SPEC)

        val options = TestGeneratorExecutionOptions(
            specFile = specFile.toString(),
            outputDir = tempDir.resolve("out"),
            generatorId = "test-suite-writer",
            generatorOptions = emptyMap(),
            testGenerationSettings = TestGenerationSettings(
                includeValidCase = true,
                exampleValues = ExampleValueSettings(useSchemaExampleFallback = true),
            ),
            alwaysWriteTests = true,
        )

        val report = TestGenerationEngine.generateReport(options)
        assertThat(report.hasErrors).isFalse()
        val suite = report.successfulSuites.single()
        val validCase = suite.testCases.single { it.name == "Test Valid Case" }
        assertThat(validCase.body).isEqualTo(
            linkedMapOf<String, Any?>(
                "arrayUniqueByte" to listOf("AQI=", "b"),
                "composedBinaryDefault" to "AQI=",
                "composedByteDefault" to "AQI=",
                "composedByteExample" to "AQI=",
            )
        )
    }

    private companion object {
        private val OAS_30_COMPOSED_BINARY_SPEC = """
            openapi: "3.0.3"
            info:
              title: Composed Binary Test
              version: "1.0.0"
            paths:
              /binary:
                post:
                  operationId: postComposedBinary
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema:
                          type: object
                          required: [composedByteDefault, composedByteExample, composedBinaryDefault, arrayUniqueByte]
                          properties:
                            composedByteDefault:
                              type: string
                              format: byte
                              default: "AQI="
                              allOf:
                                - description: composed byte default
                            composedByteExample:
                              type: string
                              format: byte
                              example: "AQI="
                              allOf:
                                - description: composed byte example
                            composedBinaryDefault:
                              type: string
                              format: binary
                              default: "AQI="
                              allOf:
                                - description: composed binary default
                            arrayUniqueByte:
                              type: array
                              minItems: 2
                              uniqueItems: true
                              items:
                                type: string
                                format: byte
                                default: "AQI="
                                allOf:
                                  - description: item
                  responses:
                    "200":
                      description: ok
        """.trimIndent()

        private val CANONICAL_VALUES_SPEC = """
            openapi: "3.0.3"
            info:
              title: Canonical Values Test
              version: "1.0.0"
            paths:
              /events/{eventId}:
                post:
                  operationId: createEvent
                  parameters:
                    - name: eventId
                      in: path
                      required: true
                      schema:
                        type: string
                        format: uuid
                        example: "550e8400-e29b-41d4-a716-446655440000"
                    - name: since
                      in: query
                      required: true
                      schema:
                        type: string
                        format: date-time
                        example: "2023-12-25T10:15:00Z"
                    - name: onDate
                      in: query
                      required: true
                      schema:
                        type: string
                        format: date
                        example: "2023-12-25"
                    - name: byteEx
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        example: "AQI="
                    - name: byteDef
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        default: "AQI="
                    - name: byteEnum
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        enum:
                          - "AQI="
                    - name: mixedEnum
                      in: query
                      required: true
                      schema:
                        type: string
                        nullable: true
                        enum:
                          - null
                          - "zeta"
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema:
                          type: object
                          required: [occurredAt, scheduledDate, payloadWithNull]
                          properties:
                            occurredAt:
                              type: string
                              format: date-time
                              example: "2023-12-25T10:15:00+02:00"
                            scheduledDate:
                              type: string
                              format: date
                              example: "2023-12-25"
                            payloadWithNull:
                              type: object
                              example:
                                a: 1
                                b: null
                  responses:
                    "200":
                      description: ok
                      content:
                        application/json:
                          schema:
                            type: object
                            required: [recordedAt, estimatedDate]
                            properties:
                              recordedAt:
                                type: string
                                format: date-time
                                example: "2023-12-25T10:16:00Z"
                              estimatedDate:
                                type: string
                                format: date
                                example: "2023-12-25"
        """.trimIndent()
    }
}
