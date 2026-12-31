package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.core.util.JsonParserDelegate
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLParser
import java.io.File
import java.io.InputStream

/** Reads the files that MERGE is about to overwrite, and aborts when a file holds anything that would get lost. */
internal class TestSuiteFileReader(private val mapper: ObjectMapper) {

    fun readSuites(file: File): Map<String, TestSuite> =
        readOrAbort(file, SUITES_BY_NAME, "a map of operation names to test suites (outputMode SINGLE_FILE)") { suites ->
            // Jackson does not enforce Kotlin nullability inside collections, so null suites and cases reach the result
            for ((name, suite: TestSuite?) in suites) {
                requireNoNullCases(name, requireNotNull(suite) { "suite '$name' is null" })
            }
        }

    fun readSuite(file: File): TestSuite =
        readOrAbort(file, SUITE, "a single test suite (outputMode MULTIPLE_FILES)") { suite ->
            requireNoNullCases(suite.operationName, suite)
        }

    private fun requireNoNullCases(name: String?, suite: TestSuite) {
        val testCases: List<TestCase?> = suite.testCases
        require(testCases.none { it == null }) { "suite '$name' contains a null test case" }
    }

    private fun <T : Any> readOrAbort(file: File, type: TypeReference<T>, expected: String, validate: (T) -> Unit): T {
        check(file.isFile && file.canRead()) {
            "Cannot read existing test-suite file '${file.absolutePath}' in MERGE mode; aborting to avoid overwriting existing content"
        }
        return try {
            file.inputStream().buffered().use { input ->
                parserOf(input).use { parser -> requireNotNull(mapper.readValue(parser, type)) { "the content is null" } }
            }.also(validate)
        } catch (e: Exception) {
            throw IllegalStateException(
                "Failed to read existing test-suite file '${file.absolutePath}' in MERGE mode; " +
                    "aborting to avoid overwriting existing content. Expected $expected: ${e.message}",
                e,
            )
        }
    }

    private fun parserOf(input: InputStream): JsonParser {
        val parser = mapper.createParser(input)
        return if (parser is YAMLParser) AliasRejectingParser(parser) else parser
    }

    /** Jackson reads a YAML alias (`*name`) as the string `name`, and MERGE would write that string back. */
    private class AliasRejectingParser(private val yaml: YAMLParser) : JsonParserDelegate(yaml) {
        override fun nextToken(): JsonToken? = super.nextToken().also {
            check(!yaml.isCurrentAlias) { "YAML alias '*${yaml.text}' is not supported; replace it with the value it refers to" }
        }
    }

    private companion object {
        val SUITE = object : TypeReference<TestSuite>() {}
        val SUITES_BY_NAME = object : TypeReference<LinkedHashMap<String, TestSuite>>() {}
    }
}
