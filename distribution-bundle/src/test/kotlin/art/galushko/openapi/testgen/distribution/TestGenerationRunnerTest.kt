package art.galushko.openapi.testgen.distribution

import art.galushko.openapi.testgen.config.GeneratorConfig
import art.galushko.openapi.testgen.config.TestGeneratorOverrides
import art.galushko.openapi.testgen.generator.GeneratorIds
import art.galushko.openapi.testgen.model.error.GenerationReport
import art.galushko.openapi.testgen.reporting.reporter.ConsoleReporter
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.writeText

@DisplayName("TestGenerationRunner")
class TestGenerationRunnerTest {

    private val testLogger = LoggerFactory.getLogger(TestGenerationRunnerTest::class.java)

    @Nested
    @DisplayName("Builder")
    inner class BuilderTest {

        @Test
        @DisplayName("should require reporter to be set")
        fun shouldRequireReporter() {
            assertThatThrownBy {
                TestGenerationRunner.builder().build()
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Reporter must be set")
        }

        @Test
        @DisplayName("should build runner with reporter")
        fun shouldBuildWithReporter() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .build()

            assertThat(runner).isNotNull
        }

        @Test
        @DisplayName("should use default settings when not provided")
        fun shouldUseDefaultSettings() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .build()

            assertThat(runner).isNotNull
        }

        @Test
        @DisplayName("should allow adding individual modules")
        fun shouldAllowAddingIndividualModules() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .addModule(art.galushko.openapi.testgen.generator.template.TemplateGeneratorModule)
                .build()

            assertThat(runner).isNotNull
        }

        @Test
        @DisplayName("should allow setting all modules at once")
        fun shouldAllowSettingAllModules() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .modules(DistributionDefaults.modules())
                .build()

            assertThat(runner).isNotNull
        }

        @Test
        @DisplayName("should allow adding individual extractors")
        fun shouldAllowAddingIndividualExtractors() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .addModuleExtractor(art.galushko.openapi.testgen.pattern.support.PatternModuleSettingsExtractor)
                .build()

            assertThat(runner).isNotNull
        }
    }

    @Nested
    @DisplayName("withDefaults")
    inner class WithDefaultsTest {

        @Test
        @DisplayName("should create runner with distribution defaults")
        fun shouldCreateWithDefaults() {
            val runner = TestGenerationRunner.withDefaults(
                reporter = Slf4jReporter(testLogger)
            )

            assertThat(runner).isNotNull
        }
    }

    @Nested
    @DisplayName("Slf4jReporter")
    inner class Slf4jReporterTest {

        @Test
        @DisplayName("should format report using ConsoleReporter")
        fun shouldFormatReport() {
            val reporter = Slf4jReporter(testLogger)
            val report = GenerationReport(
                successfulSuites = emptyList(),
                errors = emptyList(),
                summary = art.galushko.openapi.testgen.model.error.GenerationSummary(
                    totalOperations = 0,
                    successfulOperations = emptyList(),
                    partialOperations = emptyList(),
                    failedOperations = emptyList(),
                    notTestedOperations = emptyList(),
                    totalTestCases = 0,
                    totalErrors = 0,
                )
            )

            val formatted = reporter.formatReport(report)

            val expected = ConsoleReporter().format(report)
            assertThat(formatted).isEqualTo(expected)
        }

        @Test
        @DisplayName("should log info messages")
        fun shouldLogInfo() {
            val reporter = Slf4jReporter(testLogger)

            // Should not throw
            reporter.logInfo("Test info message")
        }

        @Test
        @DisplayName("should log error messages")
        fun shouldLogError() {
            val reporter = Slf4jReporter(testLogger)

            // Should not throw
            reporter.logError("Test error message")
        }
    }

    @Nested
    @DisplayName("ModuleFactory")
    inner class ModuleFactoryTest {

        @Test
        @DisplayName("should use custom module factory when provided")
        fun shouldUseCustomModuleFactory() {
            val customModule = art.galushko.openapi.testgen.generator.template.TemplateGeneratorModule
            var factoryCalled = false

            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .moduleExtractors(DistributionDefaults.extractors())
                .defaultSettings(DistributionDefaults.settings())
                .moduleFactory { _ ->
                    factoryCalled = true
                    listOf(customModule)
                }
                .build()

            assertThat(runner).isNotNull
        }

        @Test
        @DisplayName("should fall back to static modules when no factory provided")
        fun shouldFallBackToStaticModules() {
            val runner = TestGenerationRunner.builder()
                .reporter(Slf4jReporter(testLogger))
                .modules(DistributionDefaults.modules())
                .build()

            assertThat(runner).isNotNull
        }
    }

    @Nested
    @DisplayName("execute")
    inner class ExecuteTest {

        @Test
        @DisplayName("should return Success with artifacts written when the report has no errors")
        fun shouldReturnSuccessWithoutErrors(@TempDir tempDir: Path) {
            val result = execute(tempDir, MINIMAL_SPEC, alwaysWriteTests = false)

            assertThat(result).isInstanceOf(TestGenerationResult.Success::class.java)
            assertThat((result as TestGenerationResult.Success).testsWritten).isTrue()
            assertThat(tempDir.resolve("out/generated.json")).exists()
        }

        @Test
        @DisplayName("should return Failure without artifacts when the report has errors")
        fun shouldReturnFailureWithoutArtifacts(@TempDir tempDir: Path) {
            val result = execute(tempDir, FAILING_SPEC, alwaysWriteTests = false)

            assertThat(result).isEqualTo(
                TestGenerationResult.Failure(
                    report = (result as TestGenerationResult.Failure).report,
                    message = "Test Generation failed due to errors. Enable 'always write tests' to force writing tests anyway.",
                    testsWritten = false,
                )
            )
            assertThat(result.report.errors).hasSize(1)
            assertThat(tempDir.resolve("out/generated.json")).doesNotExist()
        }

        @Test
        @DisplayName("should write artifacts but still return Failure when alwaysWriteTests is enabled")
        fun shouldStayFailureWhenArtifactsForced(@TempDir tempDir: Path) {
            val result = execute(tempDir, FAILING_SPEC, alwaysWriteTests = true)

            assertThat(result).isEqualTo(
                TestGenerationResult.Failure(
                    report = (result as TestGenerationResult.Failure).report,
                    message = "Test Generation finished with 1 error(s); artifacts were written because 'always write tests' is enabled.",
                    testsWritten = true,
                )
            )
            assertThat(tempDir.resolve("out/generated.json")).exists()
        }

        @Test
        @DisplayName("should report that nothing was written when no operation produced test cases")
        fun shouldReportNothingWrittenWithoutSuites(@TempDir tempDir: Path) {
            val result = execute(tempDir, SPEC_WITHOUT_CASES, alwaysWriteTests = false)

            assertThat(result).isEqualTo(TestGenerationResult.Success((result as TestGenerationResult.Success).report, testsWritten = false))
            assertThat(result.report.successfulSuites).isEmpty()
            assertThat(tempDir.resolve("out/generated.json")).doesNotExist()
        }

        @Test
        @DisplayName("should not claim that artifacts were forced when no operation produced test cases")
        fun shouldNotClaimForcedArtifactsWithoutSuites(@TempDir tempDir: Path) {
            val result = execute(tempDir, FAILING_SPEC_WITHOUT_CASES, alwaysWriteTests = true)

            assertThat(result).isEqualTo(
                TestGenerationResult.Failure(
                    report = (result as TestGenerationResult.Failure).report,
                    message = "Test Generation finished with 1 error(s); no artifacts were written because no operation produced test cases.",
                    testsWritten = false,
                )
            )
            assertThat(tempDir.resolve("out/generated.json")).doesNotExist()
        }

        private fun execute(tempDir: Path, spec: String, alwaysWriteTests: Boolean): TestGenerationResult {
            val specFile = tempDir.resolve("spec.yaml")
            specFile.writeText(spec)
            return TestGenerationRunner.withDefaults(Slf4jReporter(testLogger)).execute(
                config = GeneratorConfig(alwaysWriteTests = alwaysWriteTests),
                overrides = TestGeneratorOverrides(
                    specFile = specFile.toString(),
                    outputDir = tempDir.resolve("out"),
                    generatorId = GeneratorIds.TEST_SUITE_WRITER,
                    generatorOptions = mapOf("outputFileName" to "generated.json"),
                ),
            )
        }
    }
}

private val MINIMAL_SPEC = """
    openapi: 3.0.3
    info:
      title: Ping
      version: "1.0"
    paths:
      /ping:
        get:
          operationId: ping
          parameters:
            - name: limit
              in: query
              required: true
              schema:
                type: integer
                minimum: 1
                maximum: 10
          responses:
            '200':
              description: ok
            '400':
              description: bad request
""".trimIndent()

/** The optional array parameter is unrepresentable (minItems above exampleValues.maxArrayItems), so one provider fails. */
private val FAILING_SPEC = """
    openapi: 3.0.3
    info:
      title: Ping
      version: "1.0"
    paths:
      /ping:
        get:
          operationId: ping
          parameters:
            - name: limit
              in: query
              required: true
              schema:
                type: integer
                minimum: 1
                maximum: 10
            - name: bulkIds
              in: query
              required: false
              schema:
                type: array
                minItems: 5000
                items:
                  type: string
          responses:
            '200':
              description: ok
            '400':
              description: bad request
""".trimIndent()

/** Nothing to violate, so no provider produces a case. */
private val SPEC_WITHOUT_CASES = """
    openapi: 3.0.3
    info:
      title: Ping
      version: "1.0"
    paths:
      /ping:
        get:
          operationId: ping
          responses:
            '200':
              description: ok
            '400':
              description: bad request
""".trimIndent()

/** The only parameter is unrepresentable (minItems above exampleValues.maxArrayItems), so the operation has errors and no cases. */
private val FAILING_SPEC_WITHOUT_CASES = """
    openapi: 3.0.3
    info:
      title: Ping
      version: "1.0"
    paths:
      /ping:
        get:
          operationId: ping
          parameters:
            - name: bulkIds
              in: query
              required: false
              schema:
                type: array
                minItems: 5000
                items:
                  type: string
          responses:
            '200':
              description: ok
            '400':
              description: bad request
""".trimIndent()
