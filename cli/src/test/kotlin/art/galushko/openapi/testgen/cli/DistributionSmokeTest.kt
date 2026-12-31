package art.galushko.openapi.testgen.cli

import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

/**
 * Smoke tests that verify fat JAR and native binary outputs match expected fixtures and each other.
 *
 * These tests require the following environment variables:
 * - `TEST_FATJAR_PATH`: Path to the fat JAR file
 * - `TEST_NATIVE_PATH`: Path to the native binary
 *
 * Run with:
 * - `./gradlew :cli:testFatJar` for fat JAR tests
 * - `./gradlew :cli:testNative` for native binary tests
 * - `./gradlew :cli:testDistributions` for combined validation
 */
internal class DistributionSmokeTest {
    private val objectMapper = jacksonObjectMapper()

    @Tag("fat-jar")
    @ParameterizedTest
    @CsvSource(
        value = [
            "openapi-31.yaml,openapi-31-test-suites.json",
            "openapi-30.yaml,openapi-30-test-suites.json",
            "swagger-20.yaml,swagger-20-test-suites.json",
        ],
    )
    fun `fat JAR produces expected output`(spec: String, expectedResource: String, @TempDir tmp: Path) {
        val outputFile = runGoldenSuiteGeneration(fatJarPrefix(), spec, tmp.resolve("fatjar-out"), "fat JAR")
        assertMatchesExpectedFile(outputFile, expectedResource, "fat JAR")
    }

    @Tag("native-binary")
    @ParameterizedTest
    @CsvSource(
        value = [
            "openapi-31.yaml,openapi-31-test-suites.json",
            "openapi-30.yaml,openapi-30-test-suites.json",
            "swagger-20.yaml,swagger-20-test-suites.json",
        ],
    )
    fun `native binary produces expected output`(spec: String, expectedResource: String, @TempDir tmp: Path) {
        val outputFile = runGoldenSuiteGeneration(nativeBinaryPrefix(), spec, tmp.resolve("native-out"), "native binary")
        assertMatchesExpectedFile(outputFile, expectedResource, "native binary")
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "openapi-31.yaml",
            "swagger-20.yaml",
            "pattern-aws-unicode.yaml",
            "native-parity-oas31.yaml",
            "native-parity-swagger20.yaml",
        ],
    )
    @Tag("fat-jar")
    @Tag("native-binary")
    fun `native and fat JAR produce identical test-suite-writer output`(spec: String, @TempDir tmp: Path) {
        val fatJarFile = runParitySuiteGeneration(fatJarPrefix(), spec, tmp.resolve("fatjar"), "fat JAR")
        val nativeFile = runParitySuiteGeneration(nativeBinaryPrefix(), spec, tmp.resolve("native"), "native binary")

        val fatJarContent = Files.readString(fatJarFile)
        val nativeContent = Files.readString(nativeFile)
        assertEquals(fatJarContent, nativeContent, "Fat JAR and native binary produced different test-suite-writer output for $spec")

        assertIndependentSuiteExpectations(spec, fatJarContent)
        assertIndependentSuiteExpectations(spec, nativeContent)
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "native-parity-oas31.yaml",
            "native-parity-swagger20.yaml",
        ],
    )
    @Tag("fat-jar")
    fun `fat JAR produces expected parity test suites`(spec: String, @TempDir tmp: Path) {
        val outputFile = runParitySuiteGeneration(fatJarPrefix(), spec, tmp.resolve("fatjar-parity"), "fat JAR parity")
        assertIndependentSuiteExpectations(spec, Files.readString(outputFile))
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "native-parity-oas31.yaml",
            "native-parity-swagger20.yaml",
        ],
    )
    @Tag("native-binary")
    fun `native binary produces expected parity test suites`(spec: String, @TempDir tmp: Path) {
        val outputFile = runParitySuiteGeneration(nativeBinaryPrefix(), spec, tmp.resolve("native-parity"), "native binary parity")
        assertIndependentSuiteExpectations(spec, Files.readString(outputFile))
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "native-parity-oas31.yaml,restassured-java",
            "native-parity-oas31.yaml,restassured-kotlin",
            "native-parity-swagger20.yaml,restassured-java",
            "native-parity-swagger20.yaml,restassured-kotlin",
        ],
    )
    @Tag("fat-jar")
    fun `fat JAR produces expected template artifacts`(spec: String, templateSet: String, @TempDir tmp: Path) {
        val outDir = runTemplateGeneration(fatJarPrefix(), spec, templateSet, tmp.resolve("fatjar-tpl"), "fat JAR template")
        assertIndependentTemplateExpectations(spec, templateSet, readGeneratedFiles(outDir))
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "native-parity-oas31.yaml,restassured-java",
            "native-parity-oas31.yaml,restassured-kotlin",
            "native-parity-swagger20.yaml,restassured-java",
            "native-parity-swagger20.yaml,restassured-kotlin",
        ],
    )
    @Tag("native-binary")
    fun `native binary produces expected template artifacts`(spec: String, templateSet: String, @TempDir tmp: Path) {
        val outDir = runTemplateGeneration(nativeBinaryPrefix(), spec, templateSet, tmp.resolve("native-tpl"), "native binary template")
        assertIndependentTemplateExpectations(spec, templateSet, readGeneratedFiles(outDir))
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "native-parity-oas31.yaml,restassured-java",
            "native-parity-oas31.yaml,restassured-kotlin",
            "native-parity-swagger20.yaml,restassured-java",
            "native-parity-swagger20.yaml,restassured-kotlin",
            "openapi-31.yaml,restassured-java",
            "openapi-31.yaml,restassured-kotlin",
            "swagger-20.yaml,restassured-java",
            "swagger-20.yaml,restassured-kotlin",
        ],
    )
    @Tag("fat-jar")
    @Tag("native-binary")
    fun `native and fat JAR produce identical template output`(spec: String, templateSet: String, @TempDir tmp: Path) {
        val fatJarDir = runTemplateGeneration(fatJarPrefix(), spec, templateSet, tmp.resolve("fatjar-tpl"), "fat JAR template")
        val nativeDir = runTemplateGeneration(nativeBinaryPrefix(), spec, templateSet, tmp.resolve("native-tpl"), "native binary template")

        val fatJarFiles = readGeneratedFiles(fatJarDir)
        val nativeFiles = readGeneratedFiles(nativeDir)

        assertTrue(fatJarFiles.isNotEmpty(), "Expected generated template files for $spec ($templateSet)")
        assertEquals(fatJarFiles.keys, nativeFiles.keys, "Generated template file lists differ for $spec ($templateSet)")
        fatJarFiles.forEach { (fileName, expectedContent) ->
            assertEquals(
                expectedContent,
                nativeFiles[fileName],
                "Fat JAR and native binary produced different template content for $fileName ($spec / $templateSet)",
            )
        }
        assertIndependentTemplateExpectations(spec, templateSet, fatJarFiles)
    }

    @Test
    @Tag("fat-jar")
    fun `fat JAR handles AWS ARN and Unicode property patterns deterministically`(@TempDir tmp: Path) {
        val outputFile = runParitySuiteGeneration(fatJarPrefix(), "pattern-aws-unicode.yaml", tmp.resolve("fatjar-pattern"), "fat JAR pattern")
        assertAwsAndUnicodePatternOutput(Files.readString(outputFile))
    }

    @Test
    @Tag("native-binary")
    fun `native binary handles AWS ARN and Unicode property patterns deterministically`(@TempDir tmp: Path) {
        val outputFile = runParitySuiteGeneration(nativeBinaryPrefix(), "pattern-aws-unicode.yaml", tmp.resolve("native-pattern"), "native pattern")
        assertAwsAndUnicodePatternOutput(Files.readString(outputFile))
    }

    @Test
    @Tag("fat-jar")
    fun `fat JAR help and version commands work`() {
        val helpOutput = runProcess(fatJarPrefix() + "--help", "fat JAR --help")
        assertTrue(helpOutput.contains("Usage:"), "Help output should contain 'Usage:'")

        val versionOutput = runProcess(fatJarPrefix() + "--version", "fat JAR --version").trim()
        assertTrue(SEMVER_REGEX.matches(versionOutput), "Expected SemVer from fat JAR --version, got: '$versionOutput'")
    }

    @Test
    @Tag("native-binary")
    fun `native binary help and version commands work`() {
        val helpOutput = runProcess(nativeBinaryPrefix() + "--help", "native binary --help")
        assertTrue(helpOutput.contains("Usage:"), "Help output should contain 'Usage:'")

        val versionOutput = runProcess(nativeBinaryPrefix() + "--version", "native binary --version").trim()
        assertTrue(SEMVER_REGEX.matches(versionOutput), "Expected SemVer from native binary --version, got: '$versionOutput'")
    }

    private fun runGoldenSuiteGeneration(commandPrefix: List<String>, spec: String, outputDir: Path, label: String): Path {
        Files.createDirectories(outputDir)
        runProcess(
            commandPrefix + listOf(
                "--spec-file", resolveTestResource(spec),
                "--output-dir", outputDir.toString(),
                "--generator", "test-suite-writer",
                "--setting", "validSecurityValues.ApiKeyAuth=test-api-key-123",
                "--setting", "ignoreTestCases./orders.post[]=Incorrect Request Body: Missed Required Object Properties paymentMethod",
                "--generator-option", "outputFileName=generated.json",
            ),
            "$label ($spec)",
        )
        val outputFile = outputDir.resolve("generated.json")
        assertTrue(Files.exists(outputFile), "Output file not created at $outputFile")
        return outputFile
    }

    private fun runParitySuiteGeneration(commandPrefix: List<String>, spec: String, outputDir: Path, label: String): Path {
        Files.createDirectories(outputDir)
        val settings = if (spec.startsWith("native-parity-")) {
            "includeValidCase=true;validSecurityValues.ApiKeyAuth=test-api-key;validSecurityValues.BasicAuth=Basic dXNlcjpwYXNz"
        } else {
            "validSecurityValues.ApiKeyAuth=test-key"
        }
        runProcess(
            commandPrefix + listOf(
                "--spec-file", resolveTestResource(spec),
                "--output-dir", outputDir.toString(),
                "--generator", "test-suite-writer",
                "--setting", settings,
                "--generator-option", "outputFileName=result.json",
            ),
            "$label ($spec)",
        )
        val outputFile = outputDir.resolve("result.json")
        assertTrue(Files.exists(outputFile), "Output file not created at $outputFile")
        return outputFile
    }

    private fun runTemplateGeneration(
        commandPrefix: List<String>,
        spec: String,
        templateSet: String,
        outputDir: Path,
        label: String,
    ): Path {
        Files.createDirectories(outputDir)
        runProcess(
            commandPrefix + listOf(
                "--spec-file", resolveTestResource(spec),
                "--output-dir", outputDir.toString(),
                "--generator", "template",
                "--setting", "includeValidCase=true;validSecurityValues.ApiKeyAuth=test-api-key;validSecurityValues.BasicAuth=Basic dXNlcjpwYXNz",
                "--generator-option", "templateSet=$templateSet",
                "--generator-option", "templateVariables.package=com.example.parity",
            ),
            "$label ($spec / $templateSet)",
        )
        return outputDir
    }

    private fun assertIndependentSuiteExpectations(spec: String, content: String) {
        when (spec) {
            "pattern-aws-unicode.yaml" -> assertAwsAndUnicodePatternOutput(content)
            "native-parity-oas31.yaml" -> assertOas31ParitySuites(parseSuites(content))
            "native-parity-swagger20.yaml" -> assertSwagger20ParitySuites(parseSuites(content))
        }
    }

    private fun assertOas31ParitySuites(suites: Map<String, TestSuite>) {
        assertEquals(setOf("123createEvent", "traceAudit"), suites.keys)

        val createEvent = suites.getValue("123createEvent")
        assertEquals(47, createEvent.testCases.size, "Expected 47 test cases for 123createEvent")
        val validEvent = requireNotNull(createEvent.testCases.find { it.name == "Test Valid Case" })
        assertEquals(201, validEvent.expectedStatusCode)
        assertTrue(validEvent.queryParams.containsKey("\$filter"))
        assertTrue(validEvent.pathParams.containsKey("event\$Id"))
        @Suppress("UNCHECKED_CAST")
        val body = assertNotNullMap(validEvent.body)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", body["eventId"])
        assertEquals("aGVsbG8=", body["rawBlob"])
        assertTrue((body["occurredAt"] as? String)?.startsWith("2025-07-01T12:00:00") == true)
        assertTrue((body["eventDate"] as? String)?.startsWith("2025-07-01") == true)
        assertSuiteContainsCaseNames(
            createEvent,
            setOf(
                "Invalid Query \$filter parameter: Out Of Minimum Length String",
                "Invalid Path event\$Id parameter: Out Of Minimum Length String",
                "Incorrect Request Body: Object Property eventId Wrong UUID Format",
                "Incorrect Request Body: Object Property eventDate Zero Month Date",
                "Incorrect Request Body: Object Property occurredAt Twenty Four Hour DateTime",
            ),
        )

        val traceAudit = suites.getValue("traceAudit")
        assertEquals("TRACE", traceAudit.method)
        assertEquals(5, traceAudit.testCases.size, "Expected 5 test cases for traceAudit")
        assertSuiteContainsCaseNames(
            traceAudit,
            setOf("No security values provided", "Invalid Authorization header security", "Missed Required Query Parameter trace\$Key"),
        )
    }

    private fun assertSwagger20ParitySuites(suites: Map<String, TestSuite>) {
        assertEquals(setOf("createRecord", "createRecordBatch", "submitScore"), suites.keys)

        val createRecord = suites.getValue("createRecord")
        assertEquals(36, createRecord.testCases.size, "Expected 36 test cases for createRecord")
        val validRecord = requireNotNull(createRecord.testCases.find { it.name == "Test Valid Case" })
        assertEquals(201, validRecord.expectedStatusCode)
        val recordBody = assertNotNullMap(validRecord.body)
        assertEquals("2025-06-15", recordBody["createdDate"])
        assertEquals("2025-06-15T10:30:00Z", recordBody["updatedAt"])
        assertEquals("123e4567-e89b-12d3-a456-426614174000", recordBody["recordId"])
        assertEquals("dGVzdA==", recordBody["payloadBytes"])
        assertEquals(10, recordBody["score"])
        assertSuiteContainsCaseNames(
            createRecord,
            setOf(
                "No security values provided",
                "Invalid Authorization header security",
                "Incorrect Request Body: Missed Required Object Properties createdDate",
                "Incorrect Request Body: Object Property createdDate Zero Month Date",
                "Incorrect Request Body: Object Property score Out Of Minimum Boundary Number",
            ),
        )

        val submitScore = suites.getValue("submitScore")
        assertEquals(8, submitScore.testCases.size, "Expected 8 test cases for submitScore")
        assertSuiteContainsCaseNames(
            submitScore,
            setOf("Incorrect Request Body: Out Of Minimum Boundary Number", "Incorrect Request Body: Out Of Maximum Boundary Number"),
        )

        val recordBatch = suites.getValue("createRecordBatch")
        assertEquals(37, recordBatch.testCases.size, "Expected 37 test cases for createRecordBatch")
        assertSuiteContainsCaseNames(recordBatch, setOf("Incorrect Request Body: Below Min Items Array"))
    }

    private fun assertIndependentTemplateExpectations(spec: String, templateSet: String, files: Map<String, String>) {
        val ext = if (templateSet == "restassured-kotlin") "kt" else "java"
        when (spec) {
            "native-parity-oas31.yaml" -> {
                val eventFile = "Op123createEventTest.$ext"
                val traceFile = "TraceAuditTest.$ext"
                assertEquals(setOf(eventFile, traceFile), files.keys)

                val eventContent = files.getValue(eventFile)
                assertEquals(47, countOccurrences(eventContent, "@Test"), "Expected 47 @Test methods in $eventFile")
                assertTrue(eventContent.contains("class Op123createEventTest"), "Expected sanitized digit-leading class name in $eventFile")
                assertTrue(eventContent.contains("\\u0024filter"), "Expected escaped \$filter in $eventFile")
                assertTrue(eventContent.contains("event\\u0024Id"), "Expected escaped event\$Id in $eventFile")
                assertFalse(eventContent.contains("\"\$filter\""), "Raw unescaped \$filter string literal must not appear in $eventFile")

                val traceContent = files.getValue(traceFile)
                assertEquals(5, countOccurrences(traceContent, "@Test"), "Expected 5 @Test methods in $traceFile")
                assertTrue(traceContent.contains(".request(\"TRACE\", \"/audit/ping\")"), "Expected TRACE request(...) call in $traceFile")
                assertTrue(traceContent.contains("trace\\u0024Key"), "Expected escaped trace\$Key in $traceFile")
            }
            "native-parity-swagger20.yaml" -> {
                val expectedFiles = setOf("CreateRecordTest.$ext", "CreateRecordBatchTest.$ext", "SubmitScoreTest.$ext")
                assertEquals(expectedFiles, files.keys)
                assertEquals(36, countOccurrences(files.getValue("CreateRecordTest.$ext"), "@Test"))
                assertEquals(37, countOccurrences(files.getValue("CreateRecordBatchTest.$ext"), "@Test"))
                assertEquals(8, countOccurrences(files.getValue("SubmitScoreTest.$ext"), "@Test"))
            }
        }
    }

    private fun assertAwsAndUnicodePatternOutput(content: String) {
        assertTrue(
            content.contains("\"secretArn\" : \"arn:aws:secretsmanager:aa-a-0:000000000000:secret:a-aaaaaa\""),
            "Expected deterministic AWS ARN baseline value in output",
        )
        assertTrue(
            content.contains("\"tagKey\" : \"aaa\""),
            "Expected deterministic Unicode property baseline value in output",
        )
        assertTrue(
            content.contains("\"Incorrect Request Body: Object Property secretArn Invalid Pattern\""),
            "Expected secretArn Invalid Pattern test case in output",
        )
        assertTrue(
            content.contains("\"Incorrect Request Body: Object Property tagKey Invalid Pattern\""),
            "Expected tagKey Invalid Pattern test case in output",
        )
        assertTrue(
            content.contains("\"tagKey\" : \"!\""),
            "Expected deterministic invalid witness for ^[\\\\p{L}\\\\p{N}_-]+$ in output",
        )
    }

    private fun assertSuiteContainsCaseNames(suite: TestSuite, expectedNames: Set<String>) {
        val actualNames = suite.testCases.map { it.name }.toSet()
        val missing = expectedNames - actualNames
        assertEquals(emptySet<String>(), missing, "Missing expected test cases in suite ${suite.operationName}: $missing")
    }

    private fun assertNotNullMap(value: Any?): Map<*, *> {
        assertNotNull(value, "Expected non-null map body")
        assertTrue(value is Map<*, *>, "Expected Map body, got ${value?.javaClass?.name}")
        return value as Map<*, *>
    }

    private fun assertMatchesExpectedFile(outputFile: Path, expectedResource: String, label: String) {
        val expectedText = loadExpectedOutput(expectedResource)
        val actualText = Files.readString(outputFile).trim()
        assertEquals(expectedText.lines(), actualText.lines(), "Output mismatch for $label")
    }

    private fun parseSuites(content: String): Map<String, TestSuite> = objectMapper.readValue(content)

    private fun readGeneratedFiles(dir: Path): Map<String, String> =
        Files.list(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .sorted(Comparator.comparing { it.fileName.toString() })
                .toList()
                .associate { it.fileName.toString() to Files.readString(it) }
        }

    private fun countOccurrences(text: String, token: String): Int {
        var count = 0
        var index = text.indexOf(token)
        while (index >= 0) {
            count++
            index = text.indexOf(token, index + token.length)
        }
        return count
    }

    private fun fatJarPrefix(): List<String> = listOf("java", "-jar", requireEnv("TEST_FATJAR_PATH"))

    private fun nativeBinaryPrefix(): List<String> = listOf(requireEnv("TEST_NATIVE_PATH"))

    private fun requireEnv(name: String): String =
        requireNotNull(System.getenv(name)?.takeIf { it.isNotBlank() }) {
            "Environment variable $name must be set"
        }

    private fun runProcess(command: List<String>, description: String): String {
        // A file instead of a pipe, so that everything the process wrote before a timeout is in the failure message.
        val outputFile = Files.createTempFile("distribution-smoke-", ".log").toFile()
        try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(outputFile)
                .start()

            val completed = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly().waitFor()
            }
            val output = outputFile.readText()

            assertTrue(completed, "$description execution timed out. Partial output:\n$output")
            assertEquals(0, process.exitValue(), "$description failed with exit code ${process.exitValue()}:\n$output")
            return output
        } finally {
            outputFile.delete()
        }
    }

    private fun resolveTestResource(name: String): String {
        val url = requireNotNull(this::class.java.classLoader.getResource(name)) {
            "Test resource not found: $name"
        }
        // Use Paths.get(URI) for proper cross-platform path handling (Windows compatibility)
        return Paths.get(url.toURI()).toString()
    }

    private fun loadExpectedOutput(expectedResource: String): String =
        requireNotNull(this::class.java.classLoader.getResourceAsStream(expectedResource)) {
            "Expected output resource not found: $expectedResource"
        }.bufferedReader().readText().trim()

    private companion object {
        const val TIMEOUT_SECONDS = 60L
        val SEMVER_REGEX = Regex("""^\d+\.\d+\.\d+([.-][0-9A-Za-z.-]+)?$""")
    }
}
