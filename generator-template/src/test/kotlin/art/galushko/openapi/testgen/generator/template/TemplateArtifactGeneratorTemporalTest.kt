package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.config.TestGenerationEngine
import art.galushko.openapi.testgen.config.TestGenerationSettings
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptions
import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.databind.node.BinaryNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.IntNode
import com.fasterxml.jackson.databind.node.MissingNode
import com.fasterxml.jackson.databind.node.NullNode
import com.fasterxml.jackson.databind.node.POJONode
import com.fasterxml.jackson.databind.node.TextNode
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.Period
import java.time.ZonedDateTime
import java.util.Date
import java.util.UUID

@Epic("Template Generator")
@Feature("Temporal and Non-Primitive Scalar Rendering")
@DisplayName("TemplateArtifactGenerator temporal & Issue #27 safety")
class TemplateArtifactGeneratorTemporalTest {

    @Test
    @DisplayName("should generate Java and Kotlin RestAssured suites from Issue #27 spec with date-time/date/uuid/byte examples")
    fun shouldGenerateSuitesFromIssue27Spec(@TempDir tempDir: Path) {
        val specFile = tempDir.resolve("issue-27.yaml")
        Files.writeString(specFile, ISSUE_27_TEMPLATE_SPEC)

        val options = TestGeneratorExecutionOptions(
            specFile = specFile.toString(),
            outputDir = tempDir.resolve("out"),
            generatorId = "template",
            generatorOptions = emptyMap(),
            testGenerationSettings = TestGenerationSettings(includeValidCase = true),
            alwaysWriteTests = true,
        )
        val report = TestGenerationEngine.generateReport(options)
        assertThat(report.hasErrors).isFalse()
        assertThat(report.successfulSuites).hasSize(1)

        val javaOut = tempDir.resolve("java").toFile()
        TemplateArtifactGenerator(javaOut, mapOf("templateSet" to "restassured-java")).generateTests(report.successfulSuites)
        assertGeneratedCodeContainsNormalizedExamples(File(javaOut, "CreateEventTest.java").readText())

        val kotlinOut = tempDir.resolve("kotlin").toFile()
        TemplateArtifactGenerator(kotlinOut, mapOf("templateSet" to "restassured-kotlin")).generateTests(report.successfulSuites)
        assertGeneratedCodeContainsNormalizedExamples(File(kotlinOut, "CreateEventTest.kt").readText())
    }

    @Test
    @DisplayName("should render direct-TestCase scalar values unquoted in params/preview/non-JSON body while preserving JSON quoting")
    fun shouldFormatDirectTestCaseScalarsWithoutBreakingJsonQuoting(@TempDir tempDir: Path) {
        val ts = OffsetDateTime.parse("2023-12-25T10:15:00Z")
        val suite = TestSuite(
            path = "/items/{id}",
            method = "POST",
            operationName = "submitTemporal",
            testCases = listOf(
                buildDirectJsonScalarCase(ts),
                TestCase(
                    name = "Plain Text Scalar Case",
                    method = "POST",
                    path = "/plain",
                    body = ts,
                    requestBodyMediaType = "text/plain",
                    expectedBody = ts,
                    responseBodyMediaType = "text/plain",
                    expectedBodyKind = ExpectedBodyKind.EXAMPLE,
                    expectedStatusCode = 200,
                ),
                TestCase(
                    name = "Plain Text Map Body Case",
                    method = "POST",
                    path = "/plain-map",
                    body = POJONode(mapOf("a" to 1)),
                    requestBodyMediaType = "text/plain",
                    expectedBody = null,
                    expectedStatusCode = 200,
                ),
            ),
        )

        val outDir = tempDir.toFile()
        TemplateArtifactGenerator(outDir, mapOf("templateSet" to "restassured-java")).generateTests(suite)
        val generated = File(outDir, "SubmitTemporalTest.java").readText()

        assertUnquotedParameterRendering(generated)
        assertThat(generated)
            .contains("""String requestBody = "{\"at\":\"2023-12-25T10:15:00Z\",\"date\":\"2023-12-25\"}";""")
            .contains("""String expectedBodyJson = "\"2023-12-25T10:15:00Z\"";""")
            .contains("""String requestBody = "2023-12-25T10:15:00Z";""")
            .contains("Expected response body example (not asserted; set responseAssertion=EXACT to assert it): 2023-12-25T10:15:00Z")
            .contains("Manual request body serialization required for media type 'text/plain'")
    }

    private fun buildDirectJsonScalarCase(ts: OffsetDateTime): TestCase {
        val epochMillis = Instant.parse("2023-12-25T00:00:00Z").toEpochMilli()
        val uuid = UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
        return TestCase(
            name = "Json Scalar Case",
            method = "POST",
            path = "/items/{id}",
            pathParams = mapOf("id" to uuid),
            queryParams = linkedMapOf(
                "ts" to ts,
                "zoned" to ZonedDateTime.parse("2023-12-25T10:15:00+02:00[Europe/Kyiv]"),
                "instant" to Instant.parse("2023-12-25T10:15:30Z"),
                "localDate" to LocalDate.of(2023, 12, 25),
                "localDateTime" to LocalDateTime.of(2023, 12, 25, 10, 15, 0),
                "offsetTime" to OffsetTime.parse("10:15:00+02:00"),
                "localTime" to LocalTime.of(10, 15, 0),
                "duration" to Duration.ofMinutes(5),
                "period" to Period.ofDays(2),
                "utilDate" to Date(epochMillis),
                "sqlDate" to java.sql.Date(epochMillis),
                "uri" to URI.create("https://example.com/a"),
                "url" to URI.create("https://example.com/b").toURL(),
                "bytes" to byteArrayOf(1, 2),
                "textNode" to TextNode("raw-text"),
                "boolNode" to BooleanNode.TRUE,
                "intNode" to IntNode(7),
                "binNode" to BinaryNode(byteArrayOf(1, 2)),
                "pojoTs" to POJONode(ts),
                "nullNode" to NullNode.instance,
                "missingNode" to MissingNode.getInstance(),
                "pojoMap" to POJONode(mapOf("k" to "v")),
            ),
            headers = listOf(KeyValuePair("X-When", ts)),
            cookie = listOf(KeyValuePair("sessionId", uuid)),
            body = linkedMapOf("at" to ts, "date" to LocalDate.of(2023, 12, 25)),
            requestBodyMediaType = "application/json",
            expectedBody = ts,
            responseBodyMediaType = "application/json",
            expectedBodyKind = ExpectedBodyKind.ASSERTION,
            expectedStatusCode = 200,
        )
    }

    private fun assertGeneratedCodeContainsNormalizedExamples(code: String) {
        assertThat(code)
            .contains("550e8400-e29b-41d4-a716-446655440000")
            .contains("2023-12-25T10:15:00Z")
            .contains("2023-12-25")
            .contains("AQI=")
            .contains("2023-12-25T10:15:00+02:00")
    }

    private fun assertUnquotedParameterRendering(generated: String) {
        assertThat(generated)
            .contains(""".pathParam("id", "550e8400-e29b-41d4-a716-446655440000")""")
            .contains(""".queryParam("ts", "2023-12-25T10:15:00Z")""")
            .contains(""".queryParam("zoned", "2023-12-25T10:15:00+02:00")""")
            .contains(""".queryParam("instant", "2023-12-25T10:15:30Z")""")
            .contains(""".queryParam("localDate", "2023-12-25")""")
            .contains(""".queryParam("localDateTime", "2023-12-25T10:15:00")""")
            .contains(""".queryParam("offsetTime", "10:15:00+02:00")""")
            .contains(""".queryParam("localTime", "10:15:00")""")
            .contains(""".queryParam("duration", "PT5M")""")
            .contains(""".queryParam("period", "P2D")""")
            .contains(""".queryParam("utilDate", "2023-12-25T00:00:00Z")""")
            .contains(""".queryParam("sqlDate", "2023-12-25T00:00:00Z")""")
            .contains(""".queryParam("uri", "https://example.com/a")""")
            .contains(""".queryParam("url", "https://example.com/b")""")
            .contains(""".queryParam("bytes", "AQI=")""")
            .contains(""".queryParam("textNode", "raw-text")""")
            .contains(""".queryParam("boolNode", "true")""")
            .contains(""".queryParam("intNode", "7")""")
            .contains(""".queryParam("binNode", "AQI=")""")
            .contains(""".queryParam("pojoTs", "2023-12-25T10:15:00Z")""")
            .contains(""".header("X-When", "2023-12-25T10:15:00Z")""")
            .contains(""".cookie("sessionId", "550e8400-e29b-41d4-a716-446655440000")""")
    }

    private companion object {
        private val ISSUE_27_TEMPLATE_SPEC = """
            openapi: "3.0.3"
            info:
              title: Issue 27 Repro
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
                    - name: checksum
                      in: header
                      required: true
                      schema:
                        type: string
                        format: byte
                        example: "AQI="
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema:
                          type: object
                          required: [occurredAt, scheduledDate]
                          properties:
                            occurredAt:
                              type: string
                              format: date-time
                              example: "2023-12-25T10:15:00+02:00"
                            scheduledDate:
                              type: string
                              format: date
                              example: "2023-12-25"
                  responses:
                    "200":
                      description: ok
                      content:
                        application/json:
                          schema:
                            type: object
                            required: [recordedAt]
                            properties:
                              recordedAt:
                                type: string
                                format: date-time
                                example: "2023-12-25T10:16:00Z"
        """.trimIndent()
    }
}
