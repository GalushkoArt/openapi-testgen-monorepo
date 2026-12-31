package art.galushko.openapi.testgen.generator.writer

import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.kotlinModule
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.InputStream
import java.nio.file.Path

@Epic("Generator")
@Feature("TestSuiteWriter")
@DisplayName("TestSuiteFileReader Tests")
internal class TestSuiteFileReaderTest {

    @ParameterizedTest(name = "{0}")
    @EnumSource(OutputFormat::class)
    @DisplayName("should close the parser of a file that it rejects")
    fun shouldCloseParserOfRejectedFile(format: OutputFormat, @TempDir tempDir: Path) {
        val file = tempDir.resolve("suites").toFile().apply { writeText("""{"getUser": {"unknown": 1}}""") }
        val parsers = mutableListOf<JsonParser>()
        val mapper = object : ObjectMapper(if (format == OutputFormat.YAML) YAMLFactory() else JsonFactory()) {
            override fun createParser(input: InputStream): JsonParser = super.createParser(input).also { parsers += it }
        }.registerModule(kotlinModule())

        assertThatThrownBy { TestSuiteFileReader(mapper).readSuites(file) }.isInstanceOf(IllegalStateException::class.java)

        assertThat(parsers.map { it.isClosed }).containsExactly(true)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OutputFormat::class)
    @DisplayName("should say that the content is null")
    fun shouldRejectNullContent(format: OutputFormat, @TempDir tempDir: Path) {
        val file = tempDir.resolve("suite").toFile().apply { writeText("null") }
        val options = transformAndValidateWriterOptions(mapOf("outputMode" to "MULTIPLE_FILES", "format" to format))

        assertThatThrownBy { TestSuiteFileReader(testSuiteMapper(options)).readSuite(file) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage(
                "Failed to read existing test-suite file '${file.absolutePath}' in MERGE mode; aborting to avoid overwriting existing content. " +
                    "Expected a single test suite (outputMode MULTIPLE_FILES): the content is null"
            )
    }
}
