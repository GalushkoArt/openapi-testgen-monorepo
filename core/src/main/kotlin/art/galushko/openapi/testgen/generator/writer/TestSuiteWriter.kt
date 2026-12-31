package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.spi.ArtifactGenerator
import org.slf4j.LoggerFactory
import java.io.File
import java.util.TreeMap

/**
 * Writes test suites as JSON or YAML files; in MERGE mode it adds them to the files of earlier runs.
 *
 * An instance keeps the suites it has seen, so create a new one for each generation run. It is not thread-safe.
 *
 * The file format only grows: root shapes, field names, and field meanings stay as they are, and new information arrives as
 * optional fields that are written only when they differ from their default ([TestCase.expectedBodyKind] is the first one).
 */
internal class TestSuiteWriter(
    private val outputDir: File,
    optionMap: Map<String, Any?>,
) : ArtifactGenerator {

    private val options = transformAndValidateWriterOptions(optionMap)
    private val store: TestSuiteStore = when (options.outputMode) {
        OutputMode.SINGLE_FILE -> SingleFileStore(outputDir, options)
        OutputMode.MULTIPLE_FILES -> MultipleFilesStore(outputDir, options)
    }

    /** Sorted by operation name, so the file does not depend on the order of the operations. */
    private val suites: MutableMap<String, TestSuite> by lazy(LazyThreadSafetyMode.NONE) {
        if (!outputDir.exists() && !outputDir.mkdirs()) {
            log.warn("Failed to create output directory: {}", outputDir.absolutePath)
        }
        TreeMap(if (options.writeMode == WriteMode.MERGE) store.load() else emptyMap())
    }

    override fun generateTests(testSuite: TestSuite) {
        addSuite(testSuite)?.let { name -> store.save(suites, changed = setOf(name)) }
    }

    override fun generateTests(testSuites: List<TestSuite>) {
        if (testSuites.isEmpty()) return
        store.save(suites, changed = testSuites.mapNotNullTo(LinkedHashSet(), ::addSuite))
    }

    private fun addSuite(suite: TestSuite): String? {
        val name = suite.operationName
        if (name.isNullOrBlank()) {
            log.warn("TestSuite has no operationName; skipping: path={}, method={}", suite.path, suite.method)
            return null
        }
        val existing = suites[name]
        suites[name] = if (existing == null || options.writeMode == WriteMode.OVERWRITE) {
            suite.copy(testCases = suite.testCases.sortedBy { it.name })
        } else {
            warnIfOperationChanged(existing, suite)
            mergeSuites(existing, suite, options)
        }
        return name
    }

    /** Suites are matched by name alone, so kept cases may belong to another operation: a moved one, or one that had the name before. */
    private fun warnIfOperationChanged(existing: TestSuite, suite: TestSuite) {
        if (existing.method == suite.method && existing.path == suite.path) return
        log.warn(
            "Suite '{}' was generated for {} {} before and is now for {} {}; the cases that MERGE keeps still call the former operation",
            suite.operationName, existing.method, existing.path, suite.method, suite.path,
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(TestSuiteWriter::class.java)
    }
}
