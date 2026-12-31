package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.logging.TestLogCapture

import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.SecurityValues
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.qameta.allure.Story
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.math.BigDecimal
import java.nio.file.Path
import java.util.stream.Stream

@Epic("Generator")
@Feature("TestSuiteWriter")
@DisplayName("TestSuiteWriter Integration Tests")
internal class TestSuiteWriterTest {

    private val jsonMapper: ObjectMapper = jacksonObjectMapper()

    private val yamlMapper: ObjectMapper = ObjectMapper(YAMLFactory())
        .registerModule(KotlinModule.Builder().build())

    private val createUserSuite = TestSuite(
        path = "/users",
        method = "POST",
        operationName = "createUser",
        testCases = listOf(
            TestCase(
                name = "Valid Case",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
                body = mapOf("name" to "John Doe", "email" to "john@example.com"),
            ),
            TestCase(
                name = "Invalid Body: Missing Required Field email",
                method = "POST",
                path = "/users",
                expectedStatusCode = 400,
                body = mapOf("name" to "John Doe"),
                rule = "RequiredFieldRule",
            ),
        )
    )

    private val getUserSuite = TestSuite(
        path = "/users/{userId}",
        method = "GET",
        operationName = "getUser",
        testCases = listOf(
            TestCase(
                name = "Valid Case",
                method = "GET",
                path = "/users/{userId}",
                expectedStatusCode = 200,
                pathParams = mapOf("userId" to "123"),
            ),
            TestCase(
                name = "Invalid Path Param: userId Empty",
                method = "GET",
                path = "/users/{userId}",
                expectedStatusCode = 400,
                pathParams = mapOf("userId" to ""),
                rule = "EmptyValueRule",
            ),
        )
    )

    @Nested
    @Story("Single File Output")
    @DisplayName("SINGLE_FILE Mode")
    inner class SingleFileModeTests {
        fun outputFormatProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("JSON format", OutputFormat.JSON, "expected-single-file.json"),
            Arguments.of("YAML format", OutputFormat.YAML, "expected-single-file.yaml"),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("outputFormatProvider")
        @DisplayName("should write aggregated suites to single file")
        @Description("Verifies that SINGLE_FILE mode aggregates all suites into one file keyed by operationName")
        fun shouldWriteAggregatedSuitesToSingleFile(
            scenario: String,
            format: OutputFormat,
            expectedFileName: String,
            @TempDir tempDir: Path,
        ) {
            val outputFileName = "test-suites.${format.name.lowercase()}"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to format.name,
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write test suites using TestSuiteWriter") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                    writer.generateTests(getUserSuite)
                }
            }

            step("Verify output matches expected") {
                val producedFile = tempDir.resolve(outputFileName).toFile()
                assertThat(producedFile).exists()

                val produced: Map<String, TestSuite> = readAggregatedFile(producedFile, format)
                val expected: Map<String, TestSuite> = loadExpectedAggregatedResource(expectedFileName)

                assertThat(produced)
                    .usingRecursiveComparison()
                    .isEqualTo(expected)
            }
        }
    }

    @Nested
    @Story("Multiple Files Output")
    @DisplayName("MULTIPLE_FILES Mode")
    inner class MultipleFilesModeTests {
        fun multipleFilesFormatProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("JSON format", OutputFormat.JSON, "json"),
            Arguments.of("YAML format", OutputFormat.YAML, "yaml"),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("multipleFilesFormatProvider")
        @DisplayName("should write each suite to separate file")
        @Description("Verifies that MULTIPLE_FILES mode writes one file per suite with prefix + operationName")
        fun shouldWriteEachSuiteToSeparateFile(
            scenario: String,
            format: OutputFormat,
            extension: String,
            @TempDir tempDir: Path,
        ) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "", // Not required for MULTIPLE_FILES
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to format.name,
                "fileNamePrefix" to fileNamePrefix,
            )

            step("Write test suites using TestSuiteWriter") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                    writer.generateTests(getUserSuite)
                }
            }

            step("Verify individual files exist") {
                val createUserFile = tempDir.resolve("${fileNamePrefix}createUser.$extension").toFile()
                val getUserFile = tempDir.resolve("${fileNamePrefix}getUser.$extension").toFile()

                assertThat(createUserFile).exists()
                assertThat(getUserFile).exists()

                val producedCreateUser: TestSuite = readSuiteFile(createUserFile, format)
                val producedGetUser: TestSuite = readSuiteFile(getUserFile, format)

                val expectedCreateUser: TestSuite = loadExpectedSuiteResource(
                    "expected-multiple-files/${fileNamePrefix}createUser.$extension"
                )
                val expectedGetUser: TestSuite = loadExpectedSuiteResource(
                    "expected-multiple-files/${fileNamePrefix}getUser.$extension"
                )

                assertThat(producedCreateUser)
                    .usingRecursiveComparison()
                    .isEqualTo(expectedCreateUser)

                assertThat(producedGetUser)
                    .usingRecursiveComparison()
                    .isEqualTo(expectedGetUser)
            }
        }

        @Test
        @DisplayName("should write immediately in MULTIPLE_FILES mode")
        @Description("Verifies that in MULTIPLE_FILES mode, files are written immediately per suite")
        fun shouldWriteImmediatelyInMultipleFilesMode(@TempDir tempDir: Path) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to fileNamePrefix,
            )

            val createUserFile = tempDir.resolve("${fileNamePrefix}createUser.json").toFile()

            val writer = TestSuiteWriter(tempDir.toFile(), options)

            step("Verify file does not exist before generation") {
                assertThat(createUserFile).doesNotExist()
            }

            step("Generate first suite") {
                writer.generateTests(createUserSuite)
            }

            step("Verify file exists immediately after generation (before close)") {
                assertThat(createUserFile).exists()
            }
        }

        @Test
        @DisplayName("should write duplicate operationName only once in batch mode")
        @Description("Verifies that duplicate operationName entries resolve to one output file with the final suite content")
        fun shouldWriteDuplicateOperationNameOnlyOnceInBatchMode(@TempDir tempDir: Path) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to fileNamePrefix,
            )

            val firstSuite = getUserSuite.copy(
                testCases = listOf(
                    TestCase(
                        name = "Old Case",
                        method = "GET",
                        path = "/users/{userId}",
                        expectedStatusCode = 200,
                    )
                )
            )
            val secondSuite = getUserSuite.copy(
                testCases = listOf(
                    TestCase(
                        name = "New Case",
                        method = "GET",
                        path = "/users/{userId}",
                        expectedStatusCode = 201,
                    )
                )
            )

            step("Write duplicate operationName entries in one batch") {
                TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(firstSuite, secondSuite))
            }

            step("Verify only one output file exists with the final suite content") {
                val producedFile = tempDir.resolve("${fileNamePrefix}getUser.json").toFile()
                assertThat(producedFile).exists()
                assertThat(tempDir.toFile().listFiles().orEmpty().map { it.name }.sorted())
                    .containsExactly("${fileNamePrefix}getUser.json")

                val produced: TestSuite = readSuiteFile(producedFile, OutputFormat.JSON)
                assertThat(produced.testCases.map { it.name }).containsExactly("New Case")
                assertThat(produced.testCases.single().expectedStatusCode).isEqualTo(201)
            }
        }
    }

    @Nested
    @Story("Merge Mode")
    @DisplayName("MERGE WriteMode - Suite and Case Level")
    inner class MergeModeTests {

        @Test
        @DisplayName("should merge new suites with existing file in SINGLE_FILE mode")
        @Description("Verifies that MERGE mode preserves existing suites and adds new ones")
        fun shouldMergeNewSuitesWithExistingFile(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            step("Copy existing file to temp directory") {
                val existingContent = loadResourceAsString("merge-existing-single-file.json")
                outputFile.writeText(existingContent)
            }

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write new suite using TestSuiteWriter with MERGE mode") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                }
            }

            step("Verify output contains both existing and new suites") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val expected: Map<String, TestSuite> = loadExpectedAggregatedResource("expected-merged-single-file.json")

                assertThat(produced)
                    .usingRecursiveComparison()
                    .isEqualTo(expected)
            }
        }

        fun mergeFormatProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("JSON format", OutputFormat.JSON),
            Arguments.of("YAML format", OutputFormat.YAML),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("mergeFormatProvider")
        @DisplayName("should merge in MULTIPLE_FILES mode")
        @Description("Verifies that MERGE mode merges cases in MULTIPLE_FILES output (case merge is independent of suite overwrite)")
        fun shouldMergeInMultipleFilesMode(
            scenario: String,
            format: OutputFormat,
            @TempDir tempDir: Path,
        ) {
            val extension = format.name.lowercase()
            val mapper = if (format == OutputFormat.YAML) yamlMapper else jsonMapper

            val originalCase = TestCase(
                name = "Original Case",
                method = "GET",
                path = "/users/{userId}",
                expectedStatusCode = 200,
                pathParams = mapOf("userId" to "original"),
            )
            val originalSuite = getUserSuite.copy(testCases = listOf(originalCase))

            step("Write original suite file") {
                val originalFile = tempDir.resolve("tests-getUser.$extension").toFile()
                mapper.writeValue(originalFile, originalSuite)
            }

            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "MERGE",
                "format" to format.name,
                "fileNamePrefix" to "tests-",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write new suite with same operationName") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(getUserSuite)
                }
            }

            step("Verify cases were merged (original kept, new added, sorted by name)") {
                val producedFile = tempDir.resolve("tests-getUser.$extension").toFile()
                assertThat(producedFile).exists()

                val produced: TestSuite = readSuiteFile(producedFile, format)
                assertThat(produced.testCases).hasSize(3)
                assertThat(produced.testCases.map { it.name }).containsExactly(
                    "Invalid Path Param: userId Empty",
                    "Original Case",
                    "Valid Case",
                )
            }
        }

        @Test
        @DisplayName("should add new suites during merge")
        @Description("Verifies that new suites with different operationNames are added alongside existing ones")
        fun shouldAddNewSuitesDuringMerge(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            step("Write existing suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to createUserSuite)))
            }

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write new suite with different operationName") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(getUserSuite)
                }
            }

            step("Verify both suites exist") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).hasSize(2)
                assertThat(produced.keys).containsExactlyInAnyOrder("createUser", "getUser")
            }
        }
    }

    @Nested
    @Story("File Name Sanitization")
    @DisplayName("File Name Sanitization")
    inner class FileNameSanitizationTests {

        @Test
        @DisplayName("should sanitize operationName for safe filename")
        @Description("Verifies that unsafe characters in operationName are replaced with underscores")
        fun shouldSanitizeOperationNameForSafeFilename(@TempDir tempDir: Path) {
            val unsafeSuite = TestSuite(
                path = "/test",
                method = "GET",
                operationName = "get/user:by<id>with spaces",
                testCases = listOf(
                    TestCase(
                        name = "Test",
                        method = "GET",
                        path = "/test",
                        expectedStatusCode = 200,
                    )
                )
            )

            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to "",
            )

            step("Write suite with unsafe operationName") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(unsafeSuite)
                }
            }

            step("Verify sanitized filename exists") {
                val sanitizedFile = tempDir.resolve("get_user_by_id_with_spaces.json").toFile()
                assertThat(sanitizedFile).exists()
            }
        }

        @Test
        @DisplayName("should use sanitizeFileName correctly")
        fun shouldSanitizeFileNameCorrectly() {
            assertThat(sanitizeFileName("simple")).isEqualTo("simple")
            assertThat(sanitizeFileName("get/user")).isEqualTo("get_user")
            assertThat(sanitizeFileName("a:b*c?d")).isEqualTo("a_b_c_d")
            assertThat(sanitizeFileName("with spaces")).isEqualTo("with_spaces")
            assertThat(sanitizeFileName("  trimmed  ")).isEqualTo("trimmed")
        }

        @Test
        @DisplayName("should fail fast on sanitization collision in batch mode")
        @Description("Different operation names that sanitize to the same output path should be rejected before writing files")
        fun shouldFailFastOnSanitizationCollisionInBatchMode(@TempDir tempDir: Path) {
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to "tests-",
            )
            val firstSuite = TestSuite(
                path = "/users/first",
                method = "GET",
                operationName = "get/user",
                testCases = listOf(
                    TestCase(
                        name = "First Case",
                        method = "GET",
                        path = "/users/first",
                        expectedStatusCode = 200,
                    )
                )
            )
            val secondSuite = TestSuite(
                path = "/users/second",
                method = "GET",
                operationName = "get user",
                testCases = listOf(
                    TestCase(
                        name = "Second Case",
                        method = "GET",
                        path = "/users/second",
                        expectedStatusCode = 200,
                    )
                )
            )

            step("Write colliding operation names in one batch") {
                assertThatThrownBy {
                    TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(firstSuite, secondSuite))
                }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessageContaining("same output file")
                    .hasMessageContaining("get/user")
                    .hasMessageContaining("get user")
            }

            step("Verify no files were written") {
                assertThat(tempDir.toFile().listFiles().orEmpty()).isEmpty()
            }
        }

        @Test
        @DisplayName("should fail fast on sanitization collision across sequential writes")
        @Description("Sequential MULTIPLE_FILES writes should reject later suites that collapse to an existing output path")
        fun shouldFailFastOnSanitizationCollisionAcrossSequentialWrites(@TempDir tempDir: Path) {
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to "tests-",
            )
            val firstSuite = TestSuite(
                path = "/users/first",
                method = "GET",
                operationName = "get/user",
                testCases = listOf(
                    TestCase(
                        name = "First Case",
                        method = "GET",
                        path = "/users/first",
                        expectedStatusCode = 200,
                    )
                )
            )
            val secondSuite = TestSuite(
                path = "/users/second",
                method = "GET",
                operationName = "get user",
                testCases = listOf(
                    TestCase(
                        name = "Second Case",
                        method = "GET",
                        path = "/users/second",
                        expectedStatusCode = 200,
                    )
                )
            )

            val writer = TestSuiteWriter(tempDir.toFile(), options)

            step("Write the first suite successfully") {
                writer.generateTests(firstSuite)
                assertThat(tempDir.resolve("tests-get_user.json").toFile()).exists()
            }

            step("Reject the second suite because it resolves to the same output file") {
                assertThatThrownBy {
                    writer.generateTests(secondSuite)
                }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessageContaining("same output file")
                    .hasMessageContaining("get/user")
                    .hasMessageContaining("get user")
            }

            step("Verify the original file remains the only output") {
                assertThat(tempDir.toFile().listFiles().orEmpty().map { it.name }.sorted())
                    .containsExactly("tests-get_user.json")
            }
        }
    }


    @Nested
    @Story("Case Level Merge")
    @DisplayName("Case Level Merge")
    @Suppress("LargeClass")
    inner class CaseLevelMergeTests {

        @Test
        @DisplayName("should merge new test cases into existing suite")
        @Description("When preventOverwriteSuites=false, new cases are added to existing suite")
        fun shouldMergeNewTestCasesIntoExistingSuite(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Existing Case",
                method = "POST",
                path = "/users",
                expectedStatusCode = 200,
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val newCase = TestCase(
                name = "New Case",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(newCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write suite with new case") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify both cases exist") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced["createUser"]?.testCases).hasSize(2)
                assertThat(produced["createUser"]?.testCases?.map { it.name })
                    .containsExactly("Existing Case", "New Case")
            }
        }

        @Test
        @DisplayName("should replace existing case when preventOverwriteCases=false")
        @Description("When case with same name exists and preventOverwriteCases=false, case is replaced")
        fun shouldReplaceExistingCaseWhenPreventOverwriteCasesFalse(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Same Name",
                method = "POST",
                path = "/original",
                expectedStatusCode = 200,
                body = mapOf("data" to "original"),
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val updatedCase = TestCase(
                name = "Same Name",
                method = "PUT",
                path = "/updated",
                expectedStatusCode = 201,
                body = mapOf("data" to "updated"),
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(updatedCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write suite with updated case") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify case was replaced") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced["createUser"]?.testCases).hasSize(1)
                val resultCase = produced["createUser"]?.testCases?.first()
                assertThat(resultCase?.method).isEqualTo("PUT")
                assertThat(resultCase?.path).isEqualTo("/updated")
                assertThat(resultCase?.expectedStatusCode).isEqualTo(201)
                assertThat(resultCase?.body).isEqualTo(mapOf("data" to "updated"))
            }
        }

        @Test
        @DisplayName("should preserve existing case fields when preventOverwriteCases=true")
        @Description("When preventOverwriteCases=true, existing case is kept (with empty protectedFields)")
        fun shouldPreserveExistingCaseWhenPreventOverwriteCasesTrue(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Same Name",
                method = "POST",
                path = "/original",
                expectedStatusCode = 200,
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val updatedCase = TestCase(
                name = "Same Name",
                method = "PUT",
                path = "/updated",
                expectedStatusCode = 201,
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(updatedCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to true,
            )

            step("Write suite with updated case") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify existing case is preserved") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val resultCase = produced["createUser"]?.testCases?.first()
                assertThat(resultCase?.method).isEqualTo("POST")
                assertThat(resultCase?.path).isEqualTo("/original")
                assertThat(resultCase?.expectedStatusCode).isEqualTo(200)
            }
        }

        @Test
        @DisplayName("should merge with protected fields preserving only specified fields")
        @Description("When protectedTestCaseFields is set, only those fields are preserved during overwrite")
        fun shouldMergeWithProtectedFieldsPreservingOnlySpecified(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Test Case",
                method = "POST",
                path = "/original",
                expectedStatusCode = 200,
                body = mapOf("data" to "original"),
                headers = listOf(KeyValuePair("X-Original", "value")),
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val incomingCase = TestCase(
                name = "Test Case",
                method = "PUT",
                path = "/updated",
                expectedStatusCode = 201,
                body = mapOf("data" to "updated"),
                headers = listOf(KeyValuePair("X-Updated", "value")),
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
                "protectedTestCaseFields" to "expectedStatusCode,body",
            )

            step("Write suite with protected fields") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify protected fields are preserved, others updated") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val resultCase = produced["createUser"]?.testCases?.first()

                // Protected fields - preserved from existing
                assertThat(resultCase?.expectedStatusCode).isEqualTo(200)
                assertThat(resultCase?.body).isEqualTo(mapOf("data" to "original"))

                // Non-protected fields - updated from incoming
                assertThat(resultCase?.method).isEqualTo("PUT")
                assertThat(resultCase?.path).isEqualTo("/updated")
                assertThat(resultCase?.headers).usingRecursiveComparison()
                    .isEqualTo(listOf(KeyValuePair("X-Updated", "value")))
            }
        }

        @Test
        @DisplayName("should protect all TestCase fields when all are listed")
        @Description("All fields can be protected during merge")
        @Suppress("LongMethod")
        fun shouldProtectAllTestCaseFieldsWhenAllAreListed(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingSecurityValues = SecurityValues(
                queryParams = mapOf("apiKey" to "original-key"),
                headers = listOf(KeyValuePair("Authorization", "Bearer original-token")),
                cookie = listOf(KeyValuePair("auth", "original-cookie")),
                other = mapOf("scope" to "original-scope"),
            )
            val existingCase = TestCase(
                name = "Test Case",
                method = "POST",
                path = "/original",
                queryParams = mapOf("q" to "original"),
                pathParams = mapOf("id" to "original"),
                headers = listOf(KeyValuePair("X-Header", "original")),
                cookie = listOf(KeyValuePair("session", "original")),
                securityValues = existingSecurityValues,
                body = mapOf("field" to "original"),
                expectedBody = mapOf("result" to "original"),
                needToComplete = true,
                expectedStatusCode = 200,
                rule = "OriginalRule",
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val incomingSecurityValues = SecurityValues(
                queryParams = mapOf("apiKey" to "updated-key"),
                headers = listOf(KeyValuePair("Authorization", "Bearer updated-token")),
                cookie = listOf(KeyValuePair("auth", "updated-cookie")),
                other = mapOf("scope" to "updated-scope"),
            )
            val incomingCase = TestCase(
                name = "Test Case",
                method = "PUT",
                path = "/updated",
                queryParams = mapOf("q" to "updated"),
                pathParams = mapOf("id" to "updated"),
                headers = listOf(KeyValuePair("X-Header", "updated")),
                cookie = listOf(KeyValuePair("session", "updated")),
                securityValues = incomingSecurityValues,
                body = mapOf("field" to "updated"),
                expectedBody = mapOf("result" to "updated"),
                needToComplete = false,
                expectedStatusCode = 500,
                rule = "UpdatedRule",
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
                "protectedTestCaseFields" to listOf(
                    "name", "method", "path", "queryParams", "pathParams", "headers",
                    "cookie", "securityValues", "body", "requestBodyMediaType",
                    "expectedBody", "responseBodyMediaType", "needToComplete",
                    "expectedStatusCode", "rule",
                ),
            )

            step("Write suite with all protected fields") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify all fields are preserved from existing") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val resultCase = produced["createUser"]?.testCases?.first()

                assertThat(resultCase?.name).isEqualTo("Test Case")
                assertThat(resultCase?.method).isEqualTo("POST")
                assertThat(resultCase?.path).isEqualTo("/original")
                assertThat(resultCase?.queryParams).isEqualTo(mapOf("q" to "original"))
                assertThat(resultCase?.pathParams).isEqualTo(mapOf("id" to "original"))
                assertThat(resultCase?.headers).usingRecursiveComparison()
                    .isEqualTo(listOf(KeyValuePair("X-Header", "original")))
                assertThat(resultCase?.cookie).usingRecursiveComparison()
                    .isEqualTo(listOf(KeyValuePair("session", "original")))
                assertThat(resultCase?.securityValues).usingRecursiveComparison()
                    .isEqualTo(existingSecurityValues)
                assertThat(resultCase?.body).isEqualTo(mapOf("field" to "original"))
                assertThat(resultCase?.expectedBody).isEqualTo(mapOf("result" to "original"))
                assertThat(resultCase?.needToComplete).isTrue()
                assertThat(resultCase?.expectedStatusCode).isEqualTo(200)
                assertThat(resultCase?.rule).isEqualTo("OriginalRule")
            }
        }

        @Test
        @DisplayName("should preserve order when preventOverwriteCases=true")
        @Description("Existing case order is preserved when preventOverwriteCases=true")
        fun shouldPreserveOrderWhenPreventOverwriteCasesTrue(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCases = listOf(
                TestCase(name = "Z Case", method = "GET", path = "/z", expectedStatusCode = 200),
                TestCase(name = "A Case", method = "GET", path = "/a", expectedStatusCode = 200),
                TestCase(name = "M Case", method = "GET", path = "/m", expectedStatusCode = 200),
            )
            val existingSuite = getUserSuite.copy(operationName = "orderedOp", testCases = existingCases)

            step("Write original suite with specific order") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("orderedOp" to existingSuite)))
            }

            val incomingCase = TestCase(
                name = "New Case",
                method = "POST",
                path = "/new",
                expectedStatusCode = 201,
            )
            val incomingSuite = existingSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to true,
            )

            step("Write suite with new case") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify order is preserved (not sorted) with new case appended") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val caseNames = produced["orderedOp"]?.testCases?.map { it.name }
                assertThat(caseNames).containsExactly("Z Case", "A Case", "M Case", "New Case")
            }
        }

        @Test
        @DisplayName("should sort cases when preventOverwriteCases=false")
        @Description("Cases are sorted by name when preventOverwriteCases=false")
        fun shouldSortCasesWhenPreventOverwriteCasesFalse(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCases = listOf(
                TestCase(name = "Z Case", method = "GET", path = "/z", expectedStatusCode = 200),
                TestCase(name = "A Case", method = "GET", path = "/a", expectedStatusCode = 200),
            )
            val existingSuite = getUserSuite.copy(operationName = "orderedOp", testCases = existingCases)

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("orderedOp" to existingSuite)))
            }

            val incomingCase = TestCase(
                name = "M Case",
                method = "POST",
                path = "/m",
                expectedStatusCode = 201,
            )
            val incomingSuite = existingSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Write suite with new case") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify cases are sorted alphabetically") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val caseNames = produced["orderedOp"]?.testCases?.map { it.name }
                assertThat(caseNames).containsExactly("A Case", "M Case", "Z Case")
            }
        }

        @Test
        @DisplayName("should handle empty incoming cases list")
        @Description("Existing cases are preserved when incoming list is empty")
        fun shouldHandleEmptyIncomingCasesList(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Existing Case",
                method = "GET",
                path = "/test",
                expectedStatusCode = 200,
            )
            val existingSuite = getUserSuite.copy(operationName = "testOp", testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("testOp" to existingSuite)))
            }

            val emptySuite = existingSuite.copy(testCases = emptyList())

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to true,
            )

            step("Write suite with empty test cases") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(emptySuite)
                }
            }

            step("Verify existing cases are preserved") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced["testOp"]?.testCases).hasSize(1)
                assertThat(produced["testOp"]?.testCases?.first()?.name).isEqualTo("Existing Case")
            }
        }

        @Test
        @DisplayName("should update suite metadata when preventOverwriteSuites=false")
        @Description("Suite path/method/operationName are updated from incoming suite when overwrite is allowed")
        fun shouldUpdateSuiteMetadataWhenPreventOverwriteSuitesFalse(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingSuite = TestSuite(
                path = "/old-path",
                method = "GET",
                operationName = "testOp",
                testCases = listOf(
                    TestCase(name = "Case", method = "GET", path = "/test", expectedStatusCode = 200)
                )
            )

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("testOp" to existingSuite)))
            }

            val incomingSuite = TestSuite(
                path = "/new-path",
                method = "POST",
                operationName = "testOp",
                testCases = listOf(
                    TestCase(name = "New Case", method = "POST", path = "/new", expectedStatusCode = 201)
                )
            )

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
            )

            step("Write incoming suite") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify suite metadata is updated") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced["testOp"]?.path).isEqualTo("/new-path")
                assertThat(produced["testOp"]?.method).isEqualTo("POST")
            }
        }

        @Test
        @DisplayName("should preserve suite metadata when preventOverwriteSuites=true")
        @Description("Suite path/method/operationName are preserved and cases are not added when overwrite is prevented")
        fun shouldPreserveSuiteMetadataWhenPreventOverwriteSuitesTrue(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingSuite = TestSuite(
                path = "/old-path",
                method = "GET",
                operationName = "testOp",
                testCases = listOf(
                    TestCase(name = "Case", method = "GET", path = "/test", expectedStatusCode = 200)
                )
            )

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("testOp" to existingSuite)))
            }

            val incomingSuite = TestSuite(
                path = "/new-path",
                method = "POST",
                operationName = "testOp",
                testCases = listOf(
                    TestCase(name = "New Case", method = "POST", path = "/new", expectedStatusCode = 201)
                )
            )

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to true,
                "preventOverwriteCases" to false,
            )

            step("Write incoming suite") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify suite metadata is preserved") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced["testOp"]?.path).isEqualTo("/old-path")
                assertThat(produced["testOp"]?.method).isEqualTo("GET")
                assertThat(produced["testOp"]?.testCases).hasSize(1)
                assertThat(produced["testOp"]?.testCases?.first()?.name).isEqualTo("Case")
            }
        }

        @Test
        @DisplayName("should preserve existing cases when preventOverwriteSuites=false and preventOverwriteCases=true")
        @Description("Case-level protection works independently of suite-level protection")
        fun shouldPreserveExistingCasesWhenPreventOverwriteSuitesFalse(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingCase = TestCase(
                name = "Test Case",
                method = "POST",
                path = "/original",
                expectedStatusCode = 200,
                expectedBody = mapOf("result" to "original"),
                body = mapOf("data" to "original"),
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val incomingCase = TestCase(
                name = "Test Case",
                method = "PUT",
                path = "/updated",
                expectedStatusCode = 400,
                expectedBody = mapOf("result" to "updated"),
                body = mapOf("data" to "updated"),
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to true,
            )

            step("Write suite with preventOverwriteSuites=false but preventOverwriteCases=true") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify existing case is preserved despite suite overwrite being allowed") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val resultCase = produced["createUser"]?.testCases?.first()

                // Existing fields preserved
                assertThat(resultCase?.expectedStatusCode).isEqualTo(200)
                assertThat(resultCase?.expectedBody).isEqualTo(mapOf("result" to "original"))
                assertThat(resultCase?.method).isEqualTo("POST")
                assertThat(resultCase?.path).isEqualTo("/original")
                assertThat(resultCase?.body).isEqualTo(mapOf("data" to "original"))
            }
        }

        @Test
        @DisplayName("should preserve securityValues when protected")
        @Description("Verifies that securityValues field can be protected independently during merge")
        fun shouldPreserveSecurityValuesWhenProtected(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            val existingSecurityValues = SecurityValues(
                queryParams = mapOf("apiKey" to "existing-key"),
                headers = listOf(KeyValuePair("Authorization", "Bearer existing-token")),
                cookie = listOf(KeyValuePair("auth", "existing-cookie")),
                other = mapOf("scope" to "read:users"),
            )
            val existingCase = TestCase(
                name = "Test Case",
                method = "POST",
                path = "/original",
                securityValues = existingSecurityValues,
                expectedStatusCode = 200,
            )
            val existingSuite = createUserSuite.copy(testCases = listOf(existingCase))

            step("Write original suite with securityValues") {
                outputFile.writeText(jsonMapper.writeValueAsString(mapOf("createUser" to existingSuite)))
            }

            val incomingSecurityValues = SecurityValues(
                queryParams = mapOf("apiKey" to "updated-key"),
                headers = listOf(KeyValuePair("Authorization", "Bearer updated-token")),
                cookie = listOf(KeyValuePair("auth", "updated-cookie")),
                other = mapOf("scope" to "write:users"),
            )
            val incomingCase = TestCase(
                name = "Test Case",
                method = "PUT",
                path = "/updated",
                securityValues = incomingSecurityValues,
                expectedStatusCode = 400,
            )
            val incomingSuite = createUserSuite.copy(testCases = listOf(incomingCase))

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
                "protectedTestCaseFields" to "securityValues",
            )

            step("Write suite with only securityValues protected") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(incomingSuite)
                }
            }

            step("Verify securityValues is preserved while other fields are updated") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val resultCase = produced["createUser"]?.testCases?.first()

                // securityValues preserved from existing
                assertThat(resultCase?.securityValues).usingRecursiveComparison()
                    .isEqualTo(existingSecurityValues)

                // Other fields updated from incoming
                assertThat(resultCase?.method).isEqualTo("PUT")
                assertThat(resultCase?.path).isEqualTo("/updated")
                assertThat(resultCase?.expectedStatusCode).isEqualTo(400)
            }
        }
    }

    @Nested
    @Story("Edge Cases")
    @DisplayName("Edge Cases")
    inner class EdgeCaseTests {
        fun invalidOperationNameProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("null", null),
            Arguments.of("blank", "   "),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidOperationNameProvider")
        @DisplayName("should skip suite with invalid operationName")
        @Description("Verifies that suites with null or blank operationName are skipped")
        fun shouldSkipSuiteWithInvalidOperationName(
            scenario: String,
            operationName: String?,
            @TempDir tempDir: Path,
        ) {
            val suite = TestSuite(
                path = "/test",
                method = "GET",
                operationName = operationName,
                testCases = listOf(
                    TestCase(
                        name = "Test",
                        method = "GET",
                        path = "/test",
                        expectedStatusCode = 200,
                    )
                )
            )

            val options = mapOf(
                "outputFileName" to "test.json",
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write suite with $scenario operationName") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(suite)
                }
            }

            step("Verify no file is written") {
                val outputFile = tempDir.resolve("test.json").toFile()
                assertThat(outputFile).doesNotExist()
            }
        }

        fun malformedFileProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(CorruptFileCase("SINGLE_FILE JSON", "SINGLE_FILE", OutputFormat.JSON, "", "test-suites.json", "{ invalid json content }")),
            Arguments.of(CorruptFileCase("SINGLE_FILE YAML", "SINGLE_FILE", OutputFormat.YAML, "", "test-suites.yaml", "a: [unclosed")),
            Arguments.of(CorruptFileCase("SINGLE_FILE empty JSON", "SINGLE_FILE", OutputFormat.JSON, "", "test-suites.json", "")),
            Arguments.of(CorruptFileCase("SINGLE_FILE non-object JSON", "SINGLE_FILE", OutputFormat.JSON, "", "test-suites.json", "[1, 2, 3]")),
            singleFileCase("null suite", """{"other": null}"""),
            singleFileCase("null test case", """{"createUser": {"path": "/users", "method": "POST", "testCases": [null]}}"""),
            singleFileCase("single suite", suiteJson()),
            singleFileCase("unknown suite field", """{"getUser": ${suiteJson(suiteFields = """, "owner": "team-a"""")}}"""),
            singleFileCase("unknown test case field", """{"getUser": ${suiteJson(caseFields = """, "manualNotes": "keep me"""")}}"""),
            singleFileCase("unknown body kind", """{"getUser": ${suiteJson(caseFields = """, "expectedBodyKind": "SCHEMA"""")}}"""),
            singleFileCase("numeric body kind", """{"getUser": ${suiteJson(caseFields = """, "expectedBodyKind": 1""")}}"""),
            multipleFilesCase("map of suites", """{"getUser": ${suiteJson()}}"""),
            multipleFilesCase("unrelated document", """{"name": "package"}"""),
            multipleFilesCase("null test case", """{"path": "/users", "method": "GET", "operationName": "getUser", "testCases": [null]}"""),
            multipleFilesCase("unknown suite field", suiteJson(suiteFields = """, "owner": "team-a"""")),
            multipleFilesCase("unknown test case field", suiteJson(caseFields = """, "manualNotes": "keep me"""")),
            Arguments.of(CorruptFileCase("MULTIPLE_FILES JSON", "MULTIPLE_FILES", OutputFormat.JSON, "prefix-", "prefix-malformed.json", "{ invalid json }")),
            Arguments.of(CorruptFileCase("MULTIPLE_FILES YAML", "MULTIPLE_FILES", OutputFormat.YAML, "prefix-", "prefix-malformed.yaml", "a: [unclosed")),
        )

        private fun suiteJson(suiteFields: String = "", caseFields: String = ""): String =
            """{"path": "/users", "method": "GET", "operationName": "getUser", "testCases": """ +
                """[{"name": "Case", "method": "GET", "path": "/users"$caseFields}]$suiteFields}"""

        private fun singleFileCase(scenario: String, content: String): Arguments =
            Arguments.of(CorruptFileCase("SINGLE_FILE $scenario", "SINGLE_FILE", OutputFormat.JSON, "", "test-suites.json", content))

        private fun multipleFilesCase(scenario: String, content: String): Arguments =
            Arguments.of(CorruptFileCase("MULTIPLE_FILES $scenario", "MULTIPLE_FILES", OutputFormat.JSON, "", "getUser.json", content))

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedFileProvider")
        @DisplayName("should abort MERGE on corrupt or structurally invalid existing files without overwriting")
        @Description("Verifies that MERGE mode fails fast with IllegalStateException and leaves corrupt files untouched")
        fun shouldAbortMergeOnCorruptExistingFilesWithoutOverwriting(
            testCase: CorruptFileCase,
            @TempDir tempDir: Path,
        ) {
            val corruptFile = tempDir.resolve(testCase.corruptFileName).toFile()
            step("Setup corrupt existing file") {
                corruptFile.writeText(testCase.corruptContent)
            }

            val options = mapOf(
                "outputFileName" to if (testCase.outputMode == "SINGLE_FILE") testCase.corruptFileName else "",
                "outputMode" to testCase.outputMode,
                "writeMode" to "MERGE",
                "format" to testCase.format.name,
                "fileNamePrefix" to testCase.fileNamePrefix,
            )

            step("Attempt MERGE write - must abort with IllegalStateException") {
                assertThatThrownBy {
                    TestSuiteWriter(tempDir.toFile(), options).generateTests(createUserSuite)
                }
                    .isInstanceOf(IllegalStateException::class.java)
                    .hasMessageContaining("aborting to avoid overwriting existing content")
            }

            step("Verify original corrupt file is untouched and no new files were written") {
                assertThat(corruptFile.readText()).isEqualTo(testCase.corruptContent)
                assertThat(tempDir.toFile().listFiles().orEmpty().map { it.name })
                    .containsExactly(testCase.corruptFileName)
            }
        }

        @Test
        @DisplayName("should maintain deterministic ordering for suites and test cases")
        @Description("Verifies that suites and test cases are always written in alphabetical order")
        fun shouldMaintainDeterministicOrdering(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"

            // Create suites with names that would appear in different order if not sorted
            val zSuite = TestSuite(
                path = "/z",
                method = "GET",
                operationName = "zOperation",
                testCases = listOf(
                    TestCase(name = "Z Test", method = "GET", path = "/z", expectedStatusCode = 200),
                    TestCase(name = "A Test", method = "GET", path = "/z", expectedStatusCode = 200),
                )
            )
            val aSuite = TestSuite(
                path = "/a",
                method = "GET",
                operationName = "aOperation",
                testCases = listOf(
                    TestCase(name = "M Case", method = "GET", path = "/a", expectedStatusCode = 200),
                    TestCase(name = "B Case", method = "GET", path = "/a", expectedStatusCode = 200),
                )
            )
            val mSuite = TestSuite(
                path = "/m",
                method = "GET",
                operationName = "mOperation",
                testCases = listOf(
                    TestCase(name = "Y Test", method = "GET", path = "/m", expectedStatusCode = 200)
                )
            )

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write suites in non-alphabetical order with unsorted test cases") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(zSuite)
                    writer.generateTests(aSuite)
                    writer.generateTests(mSuite)
                }
            }

            step("Verify suites and test cases are ordered alphabetically") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)

                // Verify suite ordering
                assertThat(produced.keys.toList()).containsExactly(
                    "aOperation",
                    "mOperation",
                    "zOperation",
                )

                // Verify test case ordering within each suite
                assertThat(produced["aOperation"]?.testCases?.map { it.name })
                    .containsExactly("B Case", "M Case")
                assertThat(produced["zOperation"]?.testCases?.map { it.name })
                    .containsExactly("A Test", "Z Test")
            }
        }

        @Test
        @DisplayName("should create output directory if it does not exist")
        @Description("Verifies that missing output directory is created automatically")
        fun shouldCreateOutputDirectoryIfNotExists(@TempDir tempDir: Path) {
            val nestedDir = tempDir.resolve("nested/deep/directory").toFile()

            val options = mapOf(
                "outputFileName" to "test.json",
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write to nested directory that doesn't exist") {
                TestSuiteWriter(nestedDir, options).also { writer ->
                    writer.generateTests(createUserSuite)
                }
            }

            step("Verify directory was created and file written") {
                assertThat(nestedDir).exists()
                assertThat(nestedDir.resolve("test.json")).exists()
            }
        }

        @Test
        @DisplayName("should handle empty test cases list")
        @Description("Verifies that suites with empty test cases are written correctly")
        fun shouldHandleEmptyTestCasesList(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val emptySuite = TestSuite(
                path = "/empty",
                method = "GET",
                operationName = "emptyOp",
                testCases = emptyList()
            )

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write suite with empty test cases") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(emptySuite)
                }
            }

            step("Verify suite was written with empty test cases") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).hasSize(1)
                assertThat(produced["emptyOp"]?.testCases).isEmpty()
            }
        }


        @Test
        @DisplayName("should handle non-matching files during load")
        @Description("Verifies that files not matching prefix/extension are ignored")
        fun shouldIgnoreNonMatchingFiles(@TempDir tempDir: Path) {
            step("Create files with wrong prefix/extension") {
                tempDir.resolve("wrong-prefix.json").toFile().writeText("{}")
                tempDir.resolve("prefix-test.txt").toFile().writeText("{}")
                tempDir.resolve("other.yaml").toFile().writeText("{}")
            }

            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "fileNamePrefix" to "prefix-",
            )

            val suite = TestSuite(
                path = "/test",
                method = "GET",
                operationName = "testOp",
                testCases = emptyList()
            )

            step("Write suite - should not fail on non-matching files") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(suite)
                }
            }

            step("Verify output file created") {
                val outputFile = tempDir.resolve("prefix-testOp.json").toFile()
                assertThat(outputFile).exists()
            }
        }

        @Test
        @DisplayName("should load existing multiple files on init in MERGE mode")
        @Description("Verifies that existing suite files are loaded during initialization in MULTIPLE_FILES MERGE mode")
        fun shouldLoadExistingMultipleFilesOnInit(@TempDir tempDir: Path) {
            step("Create existing suite file") {
                val existingSuite = TestSuite(
                    path = "/existing",
                    method = "GET",
                    operationName = "existingOp",
                    testCases = listOf(
                        TestCase(
                            name = "Existing Test",
                            method = "GET",
                            path = "/existing",
                            expectedStatusCode = 200,
                        )
                    )
                )
                val existingFile = tempDir.resolve("prefix-existingOp.json").toFile()
                jsonMapper.writeValue(existingFile, existingSuite)
            }

            val newSuite = TestSuite(
                path = "/new",
                method = "POST",
                operationName = "newOp",
                testCases = listOf(
                    TestCase(
                        name = "New Test",
                        method = "POST",
                        path = "/new",
                        expectedStatusCode = 201,
                    )
                )
            )

            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "fileNamePrefix" to "prefix-",
            )

            step("Write new suite - existing files should be preserved") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(newSuite)
                }
            }

            step("Verify both files exist") {
                val existingFile = tempDir.resolve("prefix-existingOp.json").toFile()
                val newFile = tempDir.resolve("prefix-newOp.json").toFile()

                assertThat(existingFile).exists()
                assertThat(newFile).exists()

                val existingProduced: TestSuite = readSuiteFile(existingFile, OutputFormat.JSON)
                assertThat(existingProduced.operationName).isEqualTo("existingOp")

                val newProduced: TestSuite = readSuiteFile(newFile, OutputFormat.JSON)
                assertThat(newProduced.operationName).isEqualTo("newOp")
            }
        }
    }

    @Nested
    @Story("Lifecycle")
    @DisplayName("Instance Lifecycle and Isolation")
    inner class LifecycleTests {

        @Test
        @DisplayName("should have empty state when freshly created")
        @Description("Verifies that a new TestSuiteWriter instance has no accumulated state")
        fun shouldHaveEmptyStateWhenFreshlyCreated(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Create writer but don't generate any tests") {
                TestSuiteWriter(tempDir.toFile(), options)
            }

            step("Verify no file is created (empty state)") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                assertThat(outputFile).doesNotExist()
            }
        }

        @Test
        @DisplayName("should not leak state between instances in OVERWRITE mode")
        @Description("Verifies that separate instances maintain independent state")
        fun shouldNotLeakStateBetweenInstancesInOverwriteMode(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("First generation with instance 1") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                }
            }

            step("Verify first generation output") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).containsOnlyKeys("createUser")
            }

            step("Second generation with instance 2 (different suite)") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(getUserSuite)
                }
            }

            step("Verify second generation completely replaced first (no leakage)") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).containsOnlyKeys("getUser")
                assertThat(produced).doesNotContainKey("createUser")
            }
        }

        @Test
        @DisplayName("should accumulate state within single instance")
        @Description("Verifies that multiple generateTests calls on same instance accumulate state")
        fun shouldAccumulateStateWithinSingleInstance(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Create single instance and call generateTests multiple times") {
                val writer = TestSuiteWriter(tempDir.toFile(), options)
                writer.generateTests(createUserSuite)
                writer.generateTests(getUserSuite)
            }

            step("Verify both suites are present (state accumulated)") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).containsOnlyKeys("createUser", "getUser")
            }
        }

        @Test
        @DisplayName("factory should create independent instances")
        @Description("Verifies that TestSuiteWriterGeneratorFactory creates independent instances")
        fun factoryShouldCreateIndependentInstances(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Create two instances via factory") {
                val writer1 = TestSuiteWriterGeneratorFactory.create(tempDir.toFile(), options)
                val writer2 = TestSuiteWriterGeneratorFactory.create(tempDir.toFile(), options)

                assertThat(writer1).isNotSameAs(writer2)
            }

            step("Use first instance") {
                val writer1 = TestSuiteWriterGeneratorFactory.create(tempDir.toFile(), options)
                writer1.generateTests(createUserSuite)
            }

            step("Use second instance with different suite") {
                val writer2 = TestSuiteWriterGeneratorFactory.create(tempDir.toFile(), options)
                writer2.generateTests(getUserSuite)
            }

            step("Verify no state leakage between factory-created instances") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).containsOnlyKeys("getUser")
            }
        }
    }

    @Nested
    @Story("Batch Generation")
    @DisplayName("Batch Generation (generateTests(List))")
    inner class BatchGenerationTests {

        @Test
        @DisplayName("batch produces same output as sequential in SINGLE_FILE mode")
        @Description("Verifies that batch call produces identical output to sequential single-suite calls in SINGLE_FILE mode")
        fun batchProducesSameOutputAsSequentialInSingleFile(
            @TempDir sequentialDir: Path,
            @TempDir batchDir: Path,
        ) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write suites sequentially") {
                TestSuiteWriter(sequentialDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                    writer.generateTests(getUserSuite)
                }
            }

            step("Write suites via batch") {
                TestSuiteWriter(batchDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(createUserSuite, getUserSuite))
                }
            }

            step("Verify outputs are identical") {
                val sequential: Map<String, TestSuite> =
                    readAggregatedFile(sequentialDir.resolve(outputFileName).toFile(), OutputFormat.JSON)
                val batch: Map<String, TestSuite> =
                    readAggregatedFile(batchDir.resolve(outputFileName).toFile(), OutputFormat.JSON)

                assertThat(batch)
                    .usingRecursiveComparison()
                    .isEqualTo(sequential)
            }
        }

        @Test
        @DisplayName("batch produces same output as sequential in MULTIPLE_FILES mode")
        @Description("Verifies that batch call produces identical output to sequential single-suite calls in MULTIPLE_FILES mode")
        fun batchProducesSameOutputAsSequentialInMultipleFiles(
            @TempDir sequentialDir: Path,
            @TempDir batchDir: Path,
        ) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to fileNamePrefix,
            )

            step("Write suites sequentially") {
                TestSuiteWriter(sequentialDir.toFile(), options).also { writer ->
                    writer.generateTests(createUserSuite)
                    writer.generateTests(getUserSuite)
                }
            }

            step("Write suites via batch") {
                TestSuiteWriter(batchDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(createUserSuite, getUserSuite))
                }
            }

            step("Verify outputs are identical") {
                val seqCreateUser: TestSuite =
                    readSuiteFile(sequentialDir.resolve("${fileNamePrefix}createUser.json").toFile(), OutputFormat.JSON)
                val seqGetUser: TestSuite =
                    readSuiteFile(sequentialDir.resolve("${fileNamePrefix}getUser.json").toFile(), OutputFormat.JSON)

                val batchCreateUser: TestSuite =
                    readSuiteFile(batchDir.resolve("${fileNamePrefix}createUser.json").toFile(), OutputFormat.JSON)
                val batchGetUser: TestSuite =
                    readSuiteFile(batchDir.resolve("${fileNamePrefix}getUser.json").toFile(), OutputFormat.JSON)

                assertThat(batchCreateUser)
                    .usingRecursiveComparison()
                    .isEqualTo(seqCreateUser)
                assertThat(batchGetUser)
                    .usingRecursiveComparison()
                    .isEqualTo(seqGetUser)
            }
        }

        @Test
        @DisplayName("batch writes aggregated file with all suites")
        @Description("Verifies that a batch call writes a single aggregated file containing all suites")
        fun batchWritesAggregatedFileWithAllSuites(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Write two suites via batch") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(createUserSuite, getUserSuite))
                }
            }

            step("Verify output contains both suites") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                assertThat(outputFile).exists()

                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).hasSize(2)
                assertThat(produced).containsKey("createUser")
                assertThat(produced).containsKey("getUser")
            }
        }

        @Test
        @DisplayName("batch handles empty list without writing")
        @Description("Verifies that an empty list does not create any output file")
        fun batchHandlesEmptyListWithoutWriting(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            step("Call batch with empty list") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(emptyList())
                }
            }

            step("Verify no file is created") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                assertThat(outputFile).doesNotExist()
            }
        }

        @Test
        @DisplayName("batch skips blank operationName suites")
        @Description("Verifies that suites with null or blank operationName are skipped in batch mode")
        fun batchSkipsBlankOperationNameSuites(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            val blankSuite = TestSuite(
                path = "/blank",
                method = "GET",
                operationName = "   ",
                testCases = listOf(
                    TestCase(name = "Test", method = "GET", path = "/blank", expectedStatusCode = 200)
                ),
            )
            val nullSuite = TestSuite(
                path = "/null",
                method = "GET",
                operationName = null,
                testCases = listOf(
                    TestCase(name = "Test", method = "GET", path = "/null", expectedStatusCode = 200)
                ),
            )

            step("Call batch with mix of valid and invalid suites") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(blankSuite, createUserSuite, nullSuite, getUserSuite))
                }
            }

            step("Verify only valid suites in output") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                assertThat(outputFile).exists()

                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                assertThat(produced).hasSize(2)
                assertThat(produced.keys).containsExactly("createUser", "getUser")
            }
        }

        @Test
        @DisplayName("batch merges with existing file in MERGE mode")
        @Description("Verifies that batch call merges with pre-existing file content")
        fun batchMergesWithExistingFileInMergeMode(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val outputFile = tempDir.resolve(outputFileName).toFile()

            step("Pre-populate existing file") {
                val existingContent = loadResourceAsString("merge-existing-single-file.json")
                outputFile.writeText(existingContent)
            }

            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteSuites" to false,
                "preventOverwriteCases" to false,
            )

            step("Batch write new suites with MERGE mode") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(createUserSuite))
                }
            }

            step("Verify output contains both existing and new suites") {
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)
                val expected: Map<String, TestSuite> = loadExpectedAggregatedResource("expected-merged-single-file.json")

                assertThat(produced)
                    .usingRecursiveComparison()
                    .isEqualTo(expected)
            }
        }

        @Test
        @DisplayName("batch maintains deterministic ordering")
        @Description("Verifies that suites written via batch are ordered alphabetically by key")
        fun batchMaintainsDeterministicOrdering(@TempDir tempDir: Path) {
            val outputFileName = "test-suites.json"
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
            )

            val zSuite = TestSuite(
                path = "/z", method = "GET", operationName = "zOperation",
                testCases = listOf(
                    TestCase(name = "Z Test", method = "GET", path = "/z", expectedStatusCode = 200),
                    TestCase(name = "A Test", method = "GET", path = "/z", expectedStatusCode = 200),
                ),
            )
            val aSuite = TestSuite(
                path = "/a", method = "GET", operationName = "aOperation",
                testCases = listOf(
                    TestCase(name = "M Case", method = "GET", path = "/a", expectedStatusCode = 200),
                    TestCase(name = "B Case", method = "GET", path = "/a", expectedStatusCode = 200),
                ),
            )
            val mSuite = TestSuite(
                path = "/m", method = "GET", operationName = "mOperation",
                testCases = listOf(
                    TestCase(name = "Y Test", method = "GET", path = "/m", expectedStatusCode = 200),
                ),
            )

            step("Write suites in non-alphabetical order via batch") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(zSuite, aSuite, mSuite))
                }
            }

            step("Verify suites and test cases are ordered alphabetically") {
                val outputFile = tempDir.resolve(outputFileName).toFile()
                val produced: Map<String, TestSuite> = readAggregatedFile(outputFile, OutputFormat.JSON)

                assertThat(produced.keys.toList()).containsExactly(
                    "aOperation", "mOperation", "zOperation",
                )
                assertThat(produced["aOperation"]?.testCases?.map { it.name })
                    .containsExactly("B Case", "M Case")
                assertThat(produced["zOperation"]?.testCases?.map { it.name })
                    .containsExactly("A Test", "Z Test")
            }
        }

        @Test
        @DisplayName("batch writes individual files in MULTIPLE_FILES mode")
        @Description("Verifies that batch call creates one file per suite in MULTIPLE_FILES mode")
        fun batchWritesIndividualFilesInMultipleFilesMode(@TempDir tempDir: Path) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to fileNamePrefix,
            )

            step("Write suites via batch") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(listOf(createUserSuite, getUserSuite))
                }
            }

            step("Verify individual files created with correct content") {
                val createUserFile = tempDir.resolve("${fileNamePrefix}createUser.json").toFile()
                val getUserFile = tempDir.resolve("${fileNamePrefix}getUser.json").toFile()

                assertThat(createUserFile).exists()
                assertThat(getUserFile).exists()

                val producedCreateUser: TestSuite = readSuiteFile(createUserFile, OutputFormat.JSON)
                val producedGetUser: TestSuite = readSuiteFile(getUserFile, OutputFormat.JSON)

                assertThat(producedCreateUser.operationName).isEqualTo("createUser")
                assertThat(producedGetUser.operationName).isEqualTo("getUser")
                assertThat(producedCreateUser.testCases).hasSize(2)
                assertThat(producedGetUser.testCases).hasSize(2)
            }
        }

        @Test
        @DisplayName("batch parallel writes produce correct output for many suites")
        @Description("Verifies that parallel writes in MULTIPLE_FILES mode produce correct output for 10+ suites")
        fun batchParallelWritesProduceCorrectOutput(@TempDir tempDir: Path) {
            val fileNamePrefix = "tests-"
            val options = mapOf(
                "outputFileName" to "",
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "OVERWRITE",
                "format" to "JSON",
                "fileNamePrefix" to fileNamePrefix,
            )

            val suites = (1..15).map { i ->
                TestSuite(
                    path = "/resource$i",
                    method = "GET",
                    operationName = "operation$i",
                    testCases = listOf(
                        TestCase(
                            name = "Test $i",
                            method = "GET",
                            path = "/resource$i",
                            expectedStatusCode = 200,
                        ),
                    ),
                )
            }

            step("Write 15 suites via batch") {
                TestSuiteWriter(tempDir.toFile(), options).also { writer ->
                    writer.generateTests(suites)
                }
            }

            step("Verify all 15 files created with correct content") {
                for (i in 1..15) {
                    val file = tempDir.resolve("${fileNamePrefix}operation$i.json").toFile()
                    assertThat(file).exists()

                    val produced: TestSuite = readSuiteFile(file, OutputFormat.JSON)
                    assertThat(produced.operationName).isEqualTo("operation$i")
                    assertThat(produced.testCases).hasSize(1)
                    assertThat(produced.testCases.first().name).isEqualTo("Test $i")
                }
            }
        }
    }

    // --- Helper methods ---

    private fun readAggregatedFile(file: File, format: OutputFormat): Map<String, TestSuite> = mapperFor(format).readValue(file)

    private fun readSuiteFile(file: File, format: OutputFormat): TestSuite = mapperFor(format).readValue(file)

    private fun mapperFor(format: OutputFormat): ObjectMapper = if (format == OutputFormat.YAML) yamlMapper else jsonMapper

    private fun loadExpectedAggregatedResource(resourceName: String): Map<String, TestSuite> {
        val resourcePath = "writer/$resourceName"
        val mapper = if (resourceName.endsWith(".yaml")) yamlMapper else jsonMapper
        return javaClass.classLoader.getResourceAsStream(resourcePath)?.use {
            mapper.readValue(it)
        } ?: throw IllegalArgumentException("Resource not found: $resourcePath")
    }

    private fun loadExpectedSuiteResource(resourceName: String): TestSuite {
        val resourcePath = "writer/$resourceName"
        val mapper = if (resourceName.endsWith(".yaml")) yamlMapper else jsonMapper
        return javaClass.classLoader.getResourceAsStream(resourcePath)?.use {
            mapper.readValue(it)
        } ?: throw IllegalArgumentException("Resource not found: $resourcePath")
    }

    private fun loadResourceAsString(resourceName: String): String {
        val resourcePath = "writer/$resourceName"
        val resource = javaClass.classLoader.getResource(resourcePath)
            ?: throw IllegalArgumentException("Resource not found: $resourcePath")
        return resource.readText()
    }

    @Nested
    @Story("File format")
    @DisplayName("File format")
    inner class FileFormatTests {

        private val exampleCase = TestCase(
            name = "Example",
            method = "GET",
            path = "/users",
            expectedBody = mapOf("id" to 1),
            expectedStatusCode = 400,
        )
        private val assertedCase = exampleCase.copy(name = "Asserted", expectedBodyKind = ExpectedBodyKind.ASSERTION)
        private val bodyKindSuite = TestSuite("/users", "GET", "getUser", listOf(exampleCase, assertedCase))

        private fun caseJson(name: String, optionalFields: String = ""): String =
            """{"name":"$name","method":"GET","path":"/users","queryParams":{},"pathParams":{},"headers":[],"cookie":[],""" +
                """"securityValues":{"queryParams":{},"headers":[],"cookie":[],"other":{}},"body":null,"requestBodyMediaType":null,""" +
                """"expectedBody":{"id":1},"responseBodyMediaType":null,"needToComplete":false,"expectedStatusCode":400,"rule":null$optionalFields}"""

        private val bodyKindSuiteJson = """{"path":"/users","method":"GET","operationName":"getUser","testCases":[""" +
            """${caseJson("Asserted", ""","expectedBodyKind":"ASSERTION"""")},${caseJson("Example")}]}"""

        private fun compactJson(file: File): String = jsonMapper.readTree(file).toString()

        @Test
        @DisplayName("SINGLE_FILE is a map of suites and names expectedBodyKind only for asserted bodies")
        fun singleFileShape(@TempDir tempDir: Path) {
            TestSuiteWriter(tempDir.toFile(), mapOf("outputFileName" to "suites.json")).generateTests(listOf(bodyKindSuite))

            assertThat(compactJson(tempDir.resolve("suites.json").toFile())).isEqualTo("""{"getUser":$bodyKindSuiteJson}""")
        }

        @Test
        @DisplayName("MULTIPLE_FILES holds one suite per file and names expectedBodyKind only for asserted bodies")
        fun multipleFilesShape(@TempDir tempDir: Path) {
            TestSuiteWriter(tempDir.toFile(), mapOf("outputMode" to "MULTIPLE_FILES")).generateTests(listOf(bodyKindSuite))

            assertThat(compactJson(tempDir.resolve("getUser.json").toFile())).isEqualTo(bodyKindSuiteJson)
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OutputFormat::class)
        @DisplayName("MERGE reads a missing expectedBodyKind and an explicit EXAMPLE alike and keeps ASSERTION")
        fun mergeKeepsBodyKinds(format: OutputFormat, @TempDir tempDir: Path) {
            val file = tempDir.resolve("suites.${format.name.lowercase()}").toFile()
            // The plain mapper writes every field, including the explicit default.
            mapperFor(format).writeValue(file, mapOf("getUser" to bodyKindSuite))

            TestSuiteWriter(tempDir.toFile(), mergeSingleFileOptions(file.name, format)).generateTests(bodyKindSuite)

            assertThat(mapperFor(format).readTree(file).at("/getUser/testCases").associate { it["name"].asText() to it["expectedBodyKind"]?.asText() })
                .isEqualTo(mapOf("Example" to null, "Asserted" to "ASSERTION"))
            assertThat(readAggregatedFile(file, format)).isEqualTo(mapOf("getUser" to bodyKindSuite))
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OutputFormat::class)
        @DisplayName("MERGE keeps every digit of decimal values")
        fun mergeKeepsDecimalDigits(format: OutputFormat, @TempDir tempDir: Path) {
            val amount = BigDecimal("12345678901234567890.1234567890")
            val file = tempDir.resolve("suites.${format.name.lowercase()}").toFile()
            val suite = getUserSuite.copy(testCases = listOf(exampleCase.copy(body = mapOf("amount" to amount))))

            repeat(2) { TestSuiteWriter(tempDir.toFile(), mergeSingleFileOptions(file.name, format)).generateTests(suite) }

            assertThat(file.readText()).containsOnlyOnce(amount.toPlainString())
        }

        private fun mergeSingleFileOptions(outputFileName: String, format: OutputFormat): Map<String, Any> = mapOf(
            "outputFileName" to outputFileName,
            "outputMode" to "SINGLE_FILE",
            "writeMode" to "MERGE",
            "format" to format.name,
        )

        @Test
        @DisplayName("should handle very large indent strings safely")
        fun shouldHandleLargeIndentSafely(@TempDir tempDir: Path) {
            val largeIndent = " ".repeat(1024)
            val outputFile = tempDir.resolve("indented.json").toFile()
            val options = mapOf("outputFileName" to "indented.json", "indent" to largeIndent)

            TestSuiteWriter(tempDir.toFile(), options).generateTests(getUserSuite)

            assertThat(readAggregatedFile(outputFile, OutputFormat.JSON).keys).containsExactly("getUser")
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OutputFormat::class)
        @DisplayName("should merge a map whose operation names equal TestSuite field names")
        fun shouldMergeOperationsNamedLikeTestSuiteFields(format: OutputFormat, @TempDir tempDir: Path) {
            val outputFile = tempDir.resolve("test-suites.${format.name.lowercase()}").toFile()
            val existing = listOf("method", "operationName", "path", "testCases").associateWith { name ->
                TestSuite("/$name", "GET", name, listOf(TestCase(name = "Edited", method = "GET", path = "/$name", expectedStatusCode = 299)))
            }
            mapperFor(format).writeValue(outputFile, existing)

            TestSuiteWriter(tempDir.toFile(), mergeSingleFileOptions(outputFile.name, format)).generateTests(getUserSuite)

            assertThat(readAggregatedFile(outputFile, format))
                .isEqualTo(existing + ("getUser" to getUserSuite.copy(testCases = getUserSuite.testCases.sortedBy { it.name })))
        }

        @Test
        @DisplayName("should merge YAML suite files larger than SnakeYAML default 3 MiB code point limit on a second run")
        fun shouldMergeLargeYamlFileAboveThreeMibLimit(@TempDir tempDir: Path) {
            val outputFileName = "large-suites.yaml"
            val outputFile = tempDir.resolve(outputFileName).toFile()
            val payload = "x".repeat(40_000)
            val largeCases = (1..90).map { i ->
                TestCase(
                    name = "Large Case $i",
                    method = "POST",
                    path = "/items",
                    body = mapOf("payload" to payload),
                    expectedStatusCode = 400,
                )
            }
            val largeSuite = TestSuite(
                path = "/items",
                method = "POST",
                operationName = "createItem",
                testCases = largeCases,
            )
            val options = mapOf(
                "outputFileName" to outputFileName,
                "outputMode" to "SINGLE_FILE",
                "writeMode" to "MERGE",
                "format" to "YAML",
            )

            TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(largeSuite))
            assertThat(outputFile.length()).isGreaterThan(3_145_728L)

            TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(largeSuite, getUserSuite))

            val merged = TestSuiteWriter(tempDir.toFile(), options)
            assertThat(outputFile.length()).isGreaterThan(3_145_728L)
            merged.generateTests(listOf(getUserSuite))
            assertThat(outputFile.readText()).contains("createItem").contains("getUser")
        }

        @Test
        @DisplayName("should abort MERGE on trailing JSON tokens or multi-document YAML without overwriting")
        fun shouldAbortMergeOnTrailingTokensWithoutOverwriting(@TempDir tempDir: Path) {
            val cases = listOf(
                Triple(
                    "concatenated-json",
                    OutputFormat.JSON,
                    """{"a":{"path":"/a","method":"GET","operationName":"a","testCases":[]}}""" +
                        """{"b":{"path":"/b","method":"GET","operationName":"b","testCases":[]}}""",
                ),
                Triple(
                    "stray-closing-brace-json",
                    OutputFormat.JSON,
                    """{} , "stray": true""",
                ),
                Triple(
                    "multi-document-yaml",
                    OutputFormat.YAML,
                    "---\n{}\n---\nextra:\n  path: /x\n  method: GET\n  operationName: extra\n  testCases: []\n",
                ),
            )

            for ((name, format, content) in cases) {
                val subDir = tempDir.resolve(name).toFile().apply { mkdirs() }
                val ext = format.name.lowercase()
                val fileName = "test-suites.$ext"
                val outputFile = subDir.resolve(fileName)
                outputFile.writeText(content)

                val options = mapOf(
                    "outputFileName" to fileName,
                    "outputMode" to "SINGLE_FILE",
                    "writeMode" to "MERGE",
                    "format" to format.name,
                )

                assertThatThrownBy {
                    TestSuiteWriter(subDir, options).generateTests(getUserSuite)
                }
                    .isInstanceOf(IllegalStateException::class.java)
                    .hasMessageContaining("Failed to read existing test-suite file")

                assertThat(outputFile.readText()).isEqualTo(content)
            }
        }

        @Test
        @DisplayName("should abort MERGE on duplicate JSON or YAML keys at any level")
        fun shouldAbortMergeOnDuplicateKeysWithoutOverwriting(@TempDir tempDir: Path) {
            val cases = listOf(
                Triple(
                    "duplicate-field-json",
                    OutputFormat.JSON,
                    """{"getUser":{"path":"/users","path":"/other","method":"GET","operationName":"getUser","testCases":[]}}""",
                ),
                Triple(
                    "duplicate-operation-json",
                    OutputFormat.JSON,
                    """{"getUser":{"path":"/users","method":"GET","operationName":"getUser","testCases":[]},""" +
                        """"getUser":{"path":"/other","method":"GET","operationName":"getUser","testCases":[]}}""",
                ),
                Triple(
                    "duplicate-operation-yaml",
                    OutputFormat.YAML,
                    "getUser:\n  path: /users\n  method: GET\n  operationName: getUser\n  testCases: []\n" +
                        "getUser:\n  path: /other\n  method: GET\n  operationName: getUser\n  testCases: []\n",
                ),
            )

            for ((name, format, content) in cases) {
                val subDir = tempDir.resolve(name).toFile().apply { mkdirs() }
                val ext = format.name.lowercase()
                val fileName = "test-suites.$ext"
                val outputFile = subDir.resolve(fileName)
                outputFile.writeText(content)

                val options = mapOf(
                    "outputFileName" to fileName,
                    "outputMode" to "SINGLE_FILE",
                    "writeMode" to "MERGE",
                    "format" to format.name,
                    "preventOverwriteSuites" to true,
                )

                assertThatThrownBy {
                    TestSuiteWriter(subDir, options).generateTests(getUserSuite)
                }
                    .isInstanceOf(IllegalStateException::class.java)
                    .hasMessageContaining("Failed to read existing test-suite file")

                assertThat(outputFile.readText()).isEqualTo(content)
            }
        }

        @Test
        @DisplayName("should abort MERGE in MULTIPLE_FILES mode when two existing files own the same operationName")
        fun shouldAbortMergeOnDuplicateOperationOwnershipAcrossFiles(@TempDir tempDir: Path) {
            val editedCase = TestCase(
                name = "User Edited Case",
                method = "GET",
                path = "/users/{id}",
                expectedStatusCode = 200,
            )
            val editedSuite = getUserSuite.copy(testCases = listOf(editedCase))
            val backupSuite = getUserSuite.copy(testCases = emptyList())

            val primaryFile = tempDir.resolve("getUser.json").toFile()
            val backupFile = tempDir.resolve("getUser_backup.json").toFile()
            jsonMapper.writeValue(primaryFile, editedSuite)
            jsonMapper.writeValue(backupFile, backupSuite)
            val primaryBefore = primaryFile.readText()
            val backupBefore = backupFile.readText()

            val options = mapOf(
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "MERGE",
                "format" to "JSON",
                "preventOverwriteCases" to true,
            )

            assertThatThrownBy {
                TestSuiteWriter(tempDir.toFile(), options).generateTests(getUserSuite)
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("Duplicate operationName 'getUser'")
                .hasMessageContaining("getUser.json")
                .hasMessageContaining("getUser_backup.json")

            assertThat(primaryFile.readText()).isEqualTo(primaryBefore)
            assertThat(backupFile.readText()).isEqualTo(backupBefore)
        }

        @Test
        @DisplayName("MULTIPLE_FILES MERGE updates a renamed file in place instead of writing the suite twice")
        fun shouldKeepSuiteInRenamedFile(@TempDir tempDir: Path) {
            val renamedFile = tempDir.resolve("users-get.json").toFile()
            val edited = getUserSuite.copy(testCases = listOf(getUserSuite.testCases.first().copy(name = "Manual case")))
            jsonMapper.writeValue(renamedFile, edited)
            val options = mapOf("outputMode" to "MULTIPLE_FILES", "writeMode" to "MERGE")

            repeat(2) { TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite, getUserSuite)) }

            assertThat(tempDir.toFile().list()).containsExactlyInAnyOrder("createUser.json", "users-get.json")
            assertThat(readSuiteFile(renamedFile, OutputFormat.JSON).testCases.map { it.name })
                .containsExactly("Manual case", *getUserSuite.testCases.map { it.name }.toTypedArray())
        }

        @Test
        @DisplayName("MERGE warns when a suite name now belongs to another operation, because it keeps the cases of the former one")
        fun shouldWarnWhenSuiteNameChangesItsOperation(@TempDir tempDir: Path) {
            val options = mapOf("outputFileName" to "suites.json", "writeMode" to "MERGE")
            val moved = getUserSuite.copy(path = "/v2/users/{userId}", testCases = getUserSuite.testCases.map { it.copy(path = "/v2/users/{userId}") })
            TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite, getUserSuite))

            val (_, logs) = TestLogCapture.capture {
                TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite, moved))
            }

            assertThat(logs.lines().filter { it.startsWith("WARN") }).containsExactly(
                "WARN  art.galushko.openapi.testgen.generator.writer.TestSuiteWriter - Suite 'getUser' was generated for GET /users/{userId} before " +
                    "and is now for GET /v2/users/{userId}; the cases that MERGE keeps still call the former operation"
            )
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["./", "suites/", "suites/v1-"])
        @DisplayName("MULTIPLE_FILES MERGE finds existing files when fileNamePrefix contains folders")
        fun shouldMergeFilesBelowPrefixFolders(prefix: String, @TempDir tempDir: Path) {
            val options = mapOf("outputMode" to "MULTIPLE_FILES", "fileNamePrefix" to prefix)
            val edited = createUserSuite.copy(testCases = listOf(createUserSuite.testCases.first().copy(name = "Added by hand")))
            TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(edited))

            TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite))

            val merged = readSuiteFile(tempDir.resolve("${prefix}createUser.json").toFile(), OutputFormat.JSON)
            assertThat(merged.testCases).containsExactlyInAnyOrderElementsOf(edited.testCases + createUserSuite.testCases)
        }

        @Test
        @DisplayName("MERGE aborts on YAML aliases instead of writing their names as strings")
        fun shouldAbortMergeOnYamlAliases(@TempDir tempDir: Path) {
            val file = tempDir.resolve("suites.yaml").toFile()
            val content = """
                getUser:
                  path: /users
                  method: GET
                  operationName: getUser
                  testCases:
                    - name: Case
                      method: GET
                      path: /users
                      body: &request { k: v }
                      expectedBody: *request
            """.trimIndent()
            file.writeText(content)
            val options = mapOf("outputFileName" to "suites.yaml", "format" to "YAML")

            assertThatThrownBy { TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite)) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("aborting to avoid overwriting existing content")
                .hasMessageContaining("YAML alias '*request' is not supported; replace it with the value it refers to")
            assertThat(file.readText()).isEqualTo(content)
        }

        fun invalidStatusCodes(): List<Arguments> = OutputFormat.entries.flatMap { format ->
            listOf("202.7", "null", "\"0202\"", "\"202\"", "\"\"").map { statusCode -> Arguments.of(format, statusCode) }
        }

        @ParameterizedTest(name = "{0} {1}")
        @MethodSource("invalidStatusCodes")
        @DisplayName("MERGE aborts on status codes that are not integers")
        fun shouldAbortMergeOnInvalidStatusCodes(format: OutputFormat, statusCode: String, @TempDir tempDir: Path) {
            val file = tempDir.resolve("suites.${format.name.lowercase()}").toFile()
            // The YAML reader accepts JSON syntax
            val content = """{"getUser": {"path": "/users", "method": "GET", "operationName": "getUser", "testCases": [""" +
                """{"name": "Case", "method": "GET", "path": "/users", "expectedStatusCode": $statusCode}]}}"""
            file.writeText(content)

            assertThatThrownBy {
                TestSuiteWriter(tempDir.toFile(), mergeSingleFileOptions(file.name, format)).generateTests(listOf(createUserSuite))
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("aborting to avoid overwriting existing content")
            assertThat(file.readText()).isEqualTo(content)
        }

        @Test
        @DisplayName("indent and protectedTestCaseFields reject values that would break the file or its protection")
        fun shouldRejectUnusableOptionValues(@TempDir tempDir: Path) {
            fun writerWith(option: String, value: Any) =
                TestSuiteWriter(tempDir.toFile(), mapOf("outputFileName" to "suites.json", option to value))

            assertThatThrownBy { writerWith("indent", "2") }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("Invalid 'indent' option: '2'. Expected spaces or tabs.")
            assertThatThrownBy { writerWith("protectedTestCaseFields", listOf("body", 1)) }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("Invalid 'protectedTestCaseFields' option: '[body, 1]'. Expected list of strings or comma-separated string.")
        }

        @ParameterizedTest(name = "file holds operation \"{0}\"")
        @ValueSource(strings = ["other", ""])
        @DisplayName("MULTIPLE_FILES MERGE aborts before writing when the target file holds another suite")
        fun shouldAbortMergeWhenTargetFileHoldsAnotherSuite(heldOperation: String, @TempDir tempDir: Path) {
            val targetFile = tempDir.resolve("getUser.json").toFile()
            jsonMapper.writeValue(targetFile, getUserSuite.copy(operationName = heldOperation.ifEmpty { null }))
            val before = targetFile.readText()
            val options = mapOf("outputMode" to "MULTIPLE_FILES", "writeMode" to "MERGE")

            assertThatThrownBy {
                TestSuiteWriter(tempDir.toFile(), options).generateTests(listOf(createUserSuite, getUserSuite))
            }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage(
                    "Multiple test suites resolve to the same output file '${targetFile.absolutePath}': '$heldOperation' and 'getUser'."
                )

            assertThat(targetFile.readText()).isEqualTo(before)
            assertThat(tempDir.toFile().list()).containsExactly("getUser.json")
        }

        @Test
        @DisplayName("should abort MERGE in MULTIPLE_FILES mode when outputDir enumeration returns null")
        fun shouldAbortMergeWhenOutputDirListingFails(@TempDir tempDir: Path) {
            val nonDirectoryPath = tempDir.resolve("not-a-dir").toFile()
            nonDirectoryPath.writeText("occupied")
            val options = mapOf(
                "outputMode" to "MULTIPLE_FILES",
                "writeMode" to "MERGE",
                "format" to "JSON",
            )

            val writer = TestSuiteWriter(nonDirectoryPath, options)
            assertThatThrownBy {
                writer.generateTests(getUserSuite)
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("Failed to list existing test-suite files")

            assertThat(nonDirectoryPath.readText()).isEqualTo("occupied")
        }
    }

    data class CorruptFileCase(
        val label: String,
        val outputMode: String,
        val format: OutputFormat,
        val fileNamePrefix: String,
        val corruptFileName: String,
        val corruptContent: String,
    ) {
        override fun toString(): String = label
    }
}

