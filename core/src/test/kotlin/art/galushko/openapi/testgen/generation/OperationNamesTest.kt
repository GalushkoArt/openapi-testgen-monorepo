package art.galushko.openapi.testgen.generation

import art.galushko.openapi.testgen.config.GeneratorConfig
import art.galushko.openapi.testgen.config.TestGenerationEngine.generateReport
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptionsFactory
import art.galushko.openapi.testgen.generator.writer.TestSuiteWriter
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("Suite names of operations that share a name")
class OperationNamesTest {

    @Test
    @DisplayName("every operation keeps its own suite when operation names repeat")
    fun repeatedNamesGetDistinctSuites(@TempDir tmp: Path) {
        val names = suiteNames(tmp, includeOperations = emptyMap())

        assertThat(names).isEqualTo(
            mapOf(
                "GET /a" to "get /a",
                "GET /b" to "get /b #2",
                "GET /c" to "get /c",
                "POST /d" to "post /d #2",
                "GET /e" to "get /b",
                "GET /f" to "get /f",
            )
        )
    }

    @Test
    @DisplayName("a name does not depend on which operations are included")
    fun namesDoNotDependOnFilters(@TempDir tmp: Path) {
        assertThat(suiteNames(tmp, includeOperations = mapOf("/b" to listOf("GET")))).isEqualTo(mapOf("GET /b" to "get /b #2"))
    }

    @Test
    @DisplayName("merging keeps suites apart when a new operation repeats an operationId")
    fun mergeDoesNotMixOperations(@TempDir tmp: Path) {
        val second = operation("/v2", "get", "list")

        assertThat(mergedSuites(tmp, listOf(second), listOf(operation("/v1", "get", "list"), second)))
            .isEqualTo(mapOf("list" to listOf("GET /v2"), "get /v1" to listOf("GET /v1"), "get /v2" to listOf("GET /v2")))
    }

    @Test
    @DisplayName("merging keeps suites apart when the default name of a new operation is an existing operationId")
    fun mergeDoesNotReuseSharedName(@TempDir tmp: Path) {
        val named = operation("/c", "get", "post /d")

        assertThat(mergedSuites(tmp, listOf(named), listOf(named, operation("/d", "post", null))))
            .isEqualTo(mapOf("post /d" to listOf("GET /c"), "get /c" to listOf("GET /c"), "post /d #2" to listOf("POST /d")))
    }

    /** Writes the suites of each specification in turn with MERGE and returns the operations found in every written suite. */
    private fun mergedSuites(tmp: Path, vararg specs: List<String>): Map<String, List<String>> {
        for (operations in specs) {
            TestSuiteWriter(tmp.toFile(), mapOf("outputFileName" to "suites.json", "writeMode" to "MERGE"))
                .generateTests(suites(tmp, operations = operations))
        }
        return ObjectMapper().readTree(tmp.resolve("suites.json").toFile()).properties().associate { (name, suite) ->
            name to suite["testCases"].map { "${it["method"].asText()} ${it["path"].asText()}" }.distinct()
        }
    }

    private fun suiteNames(tmp: Path, includeOperations: Map<String, List<String>>): Map<String, String?> =
        suites(tmp, includeOperations).associate { "${it.method.uppercase()} ${it.path}" to it.operationName }

    private fun suites(
        tmp: Path,
        includeOperations: Map<String, List<String>> = emptyMap(),
        operations: List<String> = OPERATIONS,
    ): List<TestSuite> = generateReport(
        TestGeneratorExecutionOptionsFactory.fromConfig(
            GeneratorConfig(
                specFile = Files.writeString(tmp.resolve("spec.yaml"), (HEADER + operations).joinToString("\n")).toString(),
                outputDir = tmp.resolve("out").toString(),
                generator = "test-suite-writer",
                generatorOptions = mapOf("outputFileName" to "suites.json"),
                testGenerationSettings = mapOf("includeOperations" to includeOperations),
            )
        )
    ).successfulSuites

    private companion object {
        private fun operation(path: String, method: String, operationId: String?): String = """
            |  $path:
            |    $method:
            |      ${operationId?.let { "operationId: \"$it\"" } ?: "summary: no id"}
            |      parameters:
            |        - { name: page, in: query, schema: { type: integer, minimum: 1 } }
            |      responses: { "200": { description: ok }, "400": { description: bad } }
        """.trimMargin()

        private val HEADER = listOf("openapi: 3.0.3", "info: { title: t, version: \"1\" }", "paths:")

        private val OPERATIONS = listOf(
            operation("/a", "get", "list"),
            operation("/b", "get", "list"),
            operation("/c", "get", "post /d"),
            operation("/d", "post", null),
            operation("/e", "get", "get /b"),
            operation("/f", "get", ""),
        )
    }
}
