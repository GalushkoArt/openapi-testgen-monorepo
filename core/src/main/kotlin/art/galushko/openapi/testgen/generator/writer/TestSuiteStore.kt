package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.TestSuite
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Path

private val log = LoggerFactory.getLogger(TestSuiteWriter::class.java)

/** The files that hold the suites of all operations. */
internal interface TestSuiteStore {
    /** Reads the suites of existing files by operation name. */
    fun load(): Map<String, TestSuite>

    /** Writes the suites named [changed]; a store may write the others too. */
    fun save(suites: Map<String, TestSuite>, changed: Set<String>)
}

/** Keeps all suites in one file, a map of operation names to suites. */
internal class SingleFileStore(outputDir: File, private val options: TestSuiteWriterOptions) : TestSuiteStore {

    private val file = File(outputDir, options.outputFileName)
    private val mapper = testSuiteMapper(options)

    override fun load(): Map<String, TestSuite> {
        if (!file.exists()) return emptyMap()
        val suites = TestSuiteFileReader(mapper).readSuites(file)
        log.info("Loaded {} suites from existing {}", suites.size, file.absolutePath)
        return suites
    }

    override fun save(suites: Map<String, TestSuite>, changed: Set<String>) {
        if (suites.isEmpty()) {
            log.info("No suites to write; skipping file output")
            return
        }
        AtomicFileWriter.write(file) { mapper.writeValue(it, suites) }
        log.info("Wrote aggregated {} to {} ({} suites)", options.format.name.lowercase(), file.absolutePath, suites.size)
    }
}

/** Keeps every suite in its own file, named after the operation. */
internal class MultipleFilesStore(private val outputDir: File, private val options: TestSuiteWriterOptions) : TestSuiteStore {

    private val mapper = testSuiteMapper(options)
    private val extension = ".${options.format.name.lowercase()}"

    /** A suite stays in the file that already holds it, even when that file was renamed. */
    private val fileByOperation = HashMap<String, File>()

    /** Also has the files that hold a suite without a name, because no other suite may replace them. */
    private val operationByPath = HashMap<Path, String>()

    override fun load(): Map<String, TestSuite> {
        val suites = LinkedHashMap<String, TestSuite>()
        val reader = TestSuiteFileReader(mapper)
        for (file in existingFiles()) {
            val suite = reader.readSuite(file)
            val operationName = suite.operationName.orEmpty()
            operationByPath[file.normalizedPath()] = operationName
            if (operationName.isBlank()) continue
            check(operationName !in suites) {
                "Duplicate operationName '$operationName' found across multiple existing test-suite files " +
                    "('${fileByOperation[operationName]?.name}' and '${file.name}') in MERGE mode; " +
                    "aborting to avoid overwriting existing content"
            }
            suites[operationName] = suite
            fileByOperation[operationName] = file
        }
        if (suites.isNotEmpty()) {
            log.info("Loaded {} suites from existing files in {}", suites.size, outputDir.absolutePath)
        }
        return suites
    }

    override fun save(suites: Map<String, TestSuite>, changed: Set<String>) {
        // Choose all files before writing the first one, because this fails when two suites need the same file
        changed.map { name -> fileOf(name) to suites.getValue(name) }
            .parallelStream()
            .forEach { (file, suite) ->
                AtomicFileWriter.write(file) { mapper.writeValue(it, suite) }
                log.debug("Wrote suite {} to {}", suite.operationName, file.absolutePath)
            }
    }

    private fun existingFiles(): List<File> {
        // The prefix may contain folders, so take the folder and the name prefix from a file of an operation without a name
        val unnamedFile = newFile(operationName = "")
        val directory = unnamedFile.parentFile
        val prefix = unnamedFile.name.removeSuffix(extension)
        if (!directory.exists()) return emptyList()

        val files = checkNotNull(directory.listFiles { file -> file.isFile && file.name.startsWith(prefix) && file.name.endsWith(extension) }) {
            "Failed to list existing test-suite files in '${directory.absolutePath}' in MERGE mode; " +
                "aborting to avoid overwriting existing content"
        }
        return files.sortedBy { it.name }
    }

    private fun fileOf(operationName: String): File = fileByOperation.getOrPut(operationName) {
        val file = newFile(operationName)
        val path = file.normalizedPath()
        val otherOperation = operationByPath.putIfAbsent(path, operationName)
        require(otherOperation == null) {
            "Multiple test suites resolve to the same output file '$path': '$otherOperation' and '$operationName'."
        }
        file
    }

    private fun newFile(operationName: String): File =
        File(outputDir, options.fileNamePrefix + sanitizeFileName(operationName) + extension)

    private fun File.normalizedPath(): Path = toPath().toAbsolutePath().normalize()
}

private val UNSAFE_FILENAME_CHARS = Regex("[/\\\\:*?\"<>|\\s]+")

/** Replaces the characters of an operation name that file names cannot have. */
internal fun sanitizeFileName(name: String): String = name.replace(UNSAFE_FILENAME_CHARS, "_").trim('_')
