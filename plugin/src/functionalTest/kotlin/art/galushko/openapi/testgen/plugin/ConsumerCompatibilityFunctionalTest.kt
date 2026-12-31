package art.galushko.openapi.testgen.plugin

import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path

/**
 * Consumer-facing compatibility checks. Unlike [OpenApiTestGeneratorFunctionalTest], the plugin
 * and its whole dependency stack are consumed from Maven Local as real published artifacts (no
 * TestKit classpath injection), which exercises:
 *  - consumer projects running different Gradle versions, and
 *  - consumer buildscript classpaths that request or force different Jackson versions
 *    (for example another build plugin such as openapi-generator dragging in its own Jackson).
 *
 * Prerequisite: `./gradlew publishAllToMavenLocal` at the repository root. These tests only run
 * from the dedicated `compatibilityTest` task (tagged "compat", excluded from `functionalTest`);
 * `scripts/compat-check.sh` runs the whole sequence.
 */
@Tag("compat")
@DisplayName("Consumer compatibility checks against published artifacts")
class ConsumerCompatibilityFunctionalTest {

    @TempDir
    lateinit var projectDir: Path

    private val pluginVersion: String = System.getProperty("compat.plugin.version")
        ?: error("System property compat.plugin.version is not set; run via the compatibilityTest task")

    private fun writeConsumerProject(buildscriptBlock: String = "") {
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            pluginManagement {
                repositories {
                    mavenLocal()
                    gradlePluginPortal()
                    mavenCentral()
                }
            }

            rootProject.name = "consumer-compat-test"
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            $buildscriptBlock
            plugins {
                id("art.galushko.openapi-test-generator") version "$pluginVersion"
            }

            openApiTestGenerator {
                specFile.set("openapi.yaml")
                outputDir.set(layout.buildDirectory.dir("generated-tests"))
                generator.set("test-suite-writer")
                generatorOptions.put("format", "json")
                generatorOptions.put("outputMode", "MULTIPLE_FILES")
            }
            """.trimIndent(),
        )
        projectDir.resolve("openapi.yaml").toFile().writeText(MINIMAL_SPEC)
    }

    private fun runGeneration(gradleVersion: String? = null): org.gradle.testkit.runner.BuildResult {
        val runner = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withArguments("generateOpenApiTests")
        if (gradleVersion != null) {
            runner.withGradleVersion(gradleVersion)
        }
        return runner.build()
    }

    private fun assertGenerationSucceeded(result: org.gradle.testkit.runner.BuildResult) {
        assertThat(result.task(":generateOpenApiTests")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        val generatedFiles = projectDir.resolve("build/generated-tests").toFile().listFiles()
        assertThat(generatedFiles).isNotEmpty()
        val combinedJson = generatedFiles!!.sortedBy { it.name }.joinToString("\n") { it.readText() }
        assertThat(combinedJson)
            .contains("\"Invalid Query code parameter: Invalid Pattern\"")
            .contains("\"code\" : \"AA-000\"")
            .contains("\"code\" : \"aaaaaa\"")
            .contains("\"note\" : \"$\"")
    }

    @ParameterizedTest(name = "Gradle {0}")
    @MethodSource("gradleVersions")
    @DisplayName("generates test suites in consumer projects across Gradle versions")
    fun worksAcrossGradleVersions(gradleVersion: String) {
        writeConsumerProject()

        assertGenerationSucceeded(runGeneration(gradleVersion))
    }

    @Test
    @DisplayName("tolerates another buildscript dependency requesting an older Jackson")
    fun toleratesOlderJacksonRequestOnClasspath() {
        // Simulates a consumer whose other build plugins pull an older Jackson onto the same
        // classpath (like openapi-generator in the samples); Gradle resolves to the highest.
        writeConsumerProject(
            """
            buildscript {
                repositories {
                    mavenLocal()
                    mavenCentral()
                }
                dependencies {
                    classpath("com.fasterxml.jackson.core:jackson-databind:2.17.2")
                }
            }
            """.trimIndent(),
        )

        assertGenerationSucceeded(runGeneration())
    }

    @Test
    @DisplayName("works when the consumer forces Jackson down to the swagger-parser build version")
    fun worksWithJacksonForcedToSwaggerFloor() {
        // swagger-parser builds against this Jackson line (see its parent POM); a consumer pinning
        // both Jackson modules and jackson-annotations to 2.21 must not break the plugin. Guards
        // the tolerated floor of our supported Jackson range.
        writeConsumerProject(
            """
            buildscript {
                configurations.all {
                    resolutionStrategy.eachDependency {
                        if (requested.group == "com.fasterxml.jackson.core" && requested.name == "jackson-annotations") {
                            useVersion("2.21")
                        } else if (requested.group.startsWith("com.fasterxml.jackson")) {
                            useVersion("2.21.1")
                        }
                    }
                }
            }
            """.trimIndent(),
        )

        assertGenerationSucceeded(runGeneration())
    }

    @Test
    @DisplayName("works when consumed as a library from a Kotlin 2.2 project")
    fun worksWithKotlin22LibraryConsumer() {
        // Guards that published bytecode metadata (mv=2.2.0) and the kotlin-stdlib constraint floor
        // remain readable and runnable by Kotlin 2.2 consumers upgrading from the previous release.
        // Pinned to Gradle 8.14.9 so future wrapper upgrades do not break KGP 2.2.21 independently.
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            rootProject.name = "kotlin-22-consumer-compat"
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                id("org.jetbrains.kotlin.jvm") version "2.2.21"
                application
            }

            repositories {
                mavenLocal()
                mavenCentral()
            }

            dependencies {
                implementation("art.galushko.openapi.testgen:core:$pluginVersion")
                implementation("art.galushko.openapi.testgen:distribution-bundle:$pluginVersion")
            }

            application {
                mainClass.set("ConsumerSmokeKt")
            }

            kotlin {
                jvmToolchain(21)
            }
            """.trimIndent(),
        )
        projectDir.resolve("openapi.yaml").toFile().writeText(MINIMAL_SPEC)
        val sourceFile = projectDir.resolve("src/main/kotlin/ConsumerSmoke.kt").toFile()
        sourceFile.parentFile.mkdirs()
        sourceFile.writeText(
            """
            import art.galushko.openapi.testgen.config.TestGeneratorOverrides
            import art.galushko.openapi.testgen.distribution.TestGenerationReporter
            import art.galushko.openapi.testgen.distribution.TestGenerationResult
            import art.galushko.openapi.testgen.distribution.TestGenerationRunner
            import art.galushko.openapi.testgen.model.error.GenerationReport
            import java.nio.file.Path

            fun main() {
                val reporter = object : TestGenerationReporter {
                    override fun logInfo(message: String) = Unit
                    override fun logError(message: String) = Unit
                    override fun formatReport(report: GenerationReport): String = report.toString()
                }
                val outputDir = Path.of("build/generated-lib-tests")
                val overrides = TestGeneratorOverrides(
                    specFile = "openapi.yaml",
                    outputDir = outputDir,
                    generatorId = "test-suite-writer",
                    generatorOptions = mapOf("format" to "json", "outputMode" to "MULTIPLE_FILES"),
                )
                val result = TestGenerationRunner.withDefaults(reporter).execute(config = null, overrides = overrides)
                check(result is TestGenerationResult.Success) { "Expected Success, got: ${'$'}result" }
                check(result.report.successfulSuites.isNotEmpty()) { "Expected generated test suites" }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withGradleVersion("8.14.9")
            .withArguments("run")
            .build()

        assertThat(result.task(":run")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        val generatedFiles = projectDir.resolve("build/generated-lib-tests").toFile().listFiles()
        assertThat(generatedFiles).isNotEmpty()
        val combinedJson = generatedFiles!!.sortedBy { it.name }.joinToString("\n") { it.readText() }
        assertThat(combinedJson)
            .contains("\"Invalid Query code parameter: Invalid Pattern\"")
            .contains("\"code\" : \"AA-000\"")
            .contains("\"code\" : \"aaaaaa\"")
            .contains("\"note\" : \"$\"")
    }

    private companion object {
        @JvmStatic
        fun gradleVersions(): List<String> =
            System.getProperty("compat.gradle.versions").orEmpty()
                .split(',')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .ifEmpty { error("System property compat.gradle.versions is not set or empty") }

        val MINIMAL_SPEC = """
            openapi: 3.1.0
            info:
              title: Minimal Test API
              version: 1.0.0
            paths:
              /users:
                get:
                  summary: List users
                  operationId: listUsers
                  parameters:
                    - name: page
                      in: query
                      required: true
                      schema:
                        type: integer
                        minimum: 1
                        maximum: 100
                    - name: code
                      in: query
                      required: true
                      schema:
                        type: string
                        pattern: '^[A-Z]{2}-[0-9]{3}$'
                    # Its first invalid value contains a quote, so this one covers the search for a safer value
                    - name: note
                      in: query
                      schema:
                        type: string
                        pattern: '^[A-Za-z0-9!]*$'
                  responses:
                    '200':
                      description: Users list
                    '400':
                      description: Bad request
        """.trimIndent()
    }
}
