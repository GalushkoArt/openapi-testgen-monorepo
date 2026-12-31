package art.galushko.openapi.testgen.generator.writer

/** Options of the `test-suite-writer` generator, described in `docs/how-to/generators.md`. */
internal data class TestSuiteWriterOptions(
    val outputFileName: String,
    val writeMode: WriteMode,
    val preventOverwriteSuites: Boolean,
    val preventOverwriteCases: Boolean,
    val protectedTestCaseFields: Set<String>,
    val format: OutputFormat,
    val indent: String,
    val outputMode: OutputMode,
    val fileNamePrefix: String,
)

internal enum class WriteMode {
    MERGE,
    OVERWRITE,
}

internal enum class OutputFormat {
    JSON,
    YAML,
}

internal enum class OutputMode {
    /** All suites in one file, a map of operation names to suites. */
    SINGLE_FILE,

    /** One file per suite, named after its operation. */
    MULTIPLE_FILES,
}

/** Fields of [art.galushko.openapi.testgen.model.TestCase] that [TestSuiteWriterOptions.protectedTestCaseFields] can name. */
internal val VALID_TEST_CASE_FIELDS: Set<String> = setOf(
    "name",
    "method",
    "path",
    "queryParams",
    "pathParams",
    "headers",
    "cookie",
    "securityValues",
    "body",
    "requestBodyMediaType",
    "expectedBody",
    "responseBodyMediaType",
    "needToComplete",
    "expectedStatusCode",
    "rule",
    "expectedBodyKind",
)

/** Option keys understood by the `test-suite-writer` generator; any other key is rejected. */
internal val KNOWN_WRITER_OPTIONS: Set<String> = setOf(
    "outputFileName",
    "writeMode",
    "preventOverwriteSuites",
    "preventOverwriteCases",
    "protectedTestCaseFields",
    "format",
    "indent",
    "outputMode",
    "fileNamePrefix",
)

internal fun transformAndValidateWriterOptions(map: Map<String, Any?>): TestSuiteWriterOptions {
    val unknownOptions = map.keys - KNOWN_WRITER_OPTIONS
    require(unknownOptions.isEmpty()) {
        "Unknown generatorOptions for test-suite-writer: ${unknownOptions.sorted()}. Known options: ${KNOWN_WRITER_OPTIONS.sorted()}"
    }

    val outputMode = map.enumOption("outputMode", default = OutputMode.SINGLE_FILE)
    val outputFileName = map.stringOption("outputFileName", default = "")
    require(outputMode != OutputMode.SINGLE_FILE || outputFileName.isNotBlank()) {
        "generatorOptions['outputFileName'] is required for SINGLE_FILE mode but was not provided."
    }

    return TestSuiteWriterOptions(
        outputMode = outputMode,
        outputFileName = outputFileName,
        writeMode = map.enumOption("writeMode", default = WriteMode.MERGE),
        preventOverwriteSuites = map.booleanOption("preventOverwriteSuites", default = false),
        preventOverwriteCases = map.booleanOption("preventOverwriteCases", default = true),
        protectedTestCaseFields = map.testCaseFieldsOption("protectedTestCaseFields"),
        format = map.enumOption("format", default = OutputFormat.JSON),
        indent = map.indentOption("indent", default = "    "),
        fileNamePrefix = map.stringOption("fileNamePrefix", default = ""),
    )
}

private inline fun <reified E : Enum<E>> Map<String, Any?>.enumOption(option: String, default: E): E = when (val raw = this[option]) {
    null -> default
    is E -> raw
    is String -> requireNotNull(enumValues<E>().firstOrNull { it.name.equals(raw, ignoreCase = true) }) {
        "Invalid '$option' option: '$raw'. Supported values: ${enumValues<E>().joinToString { it.name }}"
    }
    else -> throw IllegalArgumentException("Invalid '$option' option: '$raw'. Expected enum name or string.")
}

private fun Map<String, Any?>.booleanOption(option: String, default: Boolean): Boolean = when (val raw = this[option]) {
    null -> default
    is Boolean -> raw
    is String -> requireNotNull(raw.toBooleanStrictOrNull()) { "Invalid '$option' option: '$raw'. Supported values: true, false" }
    else -> throw IllegalArgumentException("Invalid '$option' option: '$raw'. Expected boolean or string.")
}

private fun Map<String, Any?>.stringOption(option: String, default: String): String = when (val raw = this[option]) {
    null -> default
    is String -> raw
    else -> throw IllegalArgumentException("Invalid '$option' option: '$raw'. Expected string.")
}

private fun Map<String, Any?>.indentOption(option: String, default: String): String {
    val indent = stringOption(option, default)
    require(indent.all { it == ' ' || it == '\t' }) { "Invalid '$option' option: '$indent'. Expected spaces or tabs." }
    return indent
}

private fun Map<String, Any?>.testCaseFieldsOption(option: String): Set<String> {
    val names = when (val raw = this[option]) {
        null -> emptyList()
        is String -> listOf(raw)
        is Collection<*> -> raw.map { name ->
            requireNotNull(name as? String) { "Invalid '$option' option: '$raw'. Expected list of strings or comma-separated string." }
        }
        else -> throw IllegalArgumentException("Invalid '$option' option: '$raw'. Expected list or comma-separated string.")
    }
    val fields = names.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    val invalidFields = fields - VALID_TEST_CASE_FIELDS
    require(invalidFields.isEmpty()) {
        "Invalid field name(s) in '$option': ${invalidFields.sorted()}. Valid fields are: ${VALID_TEST_CASE_FIELDS.sorted()}."
    }
    return fields
}
