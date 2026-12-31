package art.galushko.openapi.testgen.generator.template

/**
 * Options to configure the template-based artifact generation behavior.
 * This is a generic configuration that can be used with different frameworks and languages
 * through customizable Mustache templates.
 *
 * Placeholders supported in patterns:
 * - `{{templateSet}}` in template paths
 * - `{{className}}` and `{{outputFileExtension}}` in output file names
 */
internal data class TemplateArtifactGeneratorOptions(
    // Template configuration
    val templateSet: String = "restassured-java", // Template set identifier (e.g., "restassured-java", "restassured-kotlin")
    val classTemplatePath: String = "templates/{{templateSet}}/class.mustache",
    val customTemplateDir: String? = null, // Optional filesystem directory for custom templates

    // Template variables - generic key-value pairs that can be used in templates
    val templateVariables: Map<String, Any?> = emptyMap(),

    // Output configuration
    val outputFileExtension: String = "java", // File extension for generated files
    val outputFileNamePattern: String = "{{className}}.{{outputFileExtension}}", // Pattern for output file names
    val writeMode: WriteMode = WriteMode.OVERWRITE,

    // Content customization
    val fileHeaderComment: String? = null,
    // Resolved built-in framework flags derived from templateVariables
    val springBootTest: Boolean = false,
    val useJackson3: Boolean = false,
) {
    init {
        require(templateSet.isNotBlank()) { "templateSet cannot be blank" }
        require(outputFileExtension.isNotBlank()) { "outputFileExtension cannot be blank" }
        require(outputFileNamePattern.isNotBlank()) { "outputFileNamePattern cannot be blank" }

        // Validate template paths contain template set placeholder or are absolute
        require(classTemplatePath.isNotBlank()) { "classTemplatePath cannot be blank" }
    }

    // Helper methods for template processing
    fun resolveClassTemplatePath(): String {
        return if (classTemplatePath.contains("{{templateSet}}")) {
            classTemplatePath.replace("{{templateSet}}", templateSet)
        } else {
            classTemplatePath
        }
    }

    fun resolveOutputFileName(className: String): String {
        return outputFileNamePattern
            .replace("{{className}}", className)
            .replace("{{outputFileExtension}}", outputFileExtension)
    }
}

internal enum class WriteMode {
    OVERWRITE,
    SKIP_IF_EXISTS,
}

/** Option keys understood by the `template` generator; `templateVariables` content stays free-form. */
internal val KNOWN_TEMPLATE_OPTIONS: Set<String> = setOf(
    "templateSet",
    "classTemplatePath",
    "customTemplateDir",
    "templateVariables",
    "outputFileExtension",
    "outputFileNamePattern",
    "writeMode",
    "fileHeaderComment",
)

private fun Map<String, Any?>.stringOption(option: String): String? = when (val raw = this[option]) {
    is String? -> raw
    else -> throw IllegalArgumentException("Invalid '$option' option: '$raw'. Expected string.")
}

@Suppress("CyclomaticComplexMethod")
internal fun transformAndValidateTemplateOptions(map: Map<String, Any?>): TemplateArtifactGeneratorOptions {
    val unknownOptions = map.keys - KNOWN_TEMPLATE_OPTIONS
    require(unknownOptions.isEmpty()) {
        "Unknown generatorOptions for template generator: ${unknownOptions.sorted()}. Known options: ${KNOWN_TEMPLATE_OPTIONS.sorted()}"
    }
    val customClassTemplatePath = map.stringOption("classTemplatePath")
    val templateSet = map.stringOption("templateSet") ?: customClassTemplatePath?.let { "custom" } ?: "restassured-java"
    val customTemplateDir = map.stringOption("customTemplateDir")

    val classTemplatePath = customClassTemplatePath ?: "templates/{{templateSet}}/class.mustache"

    val templateVariables = when (val tv = map["templateVariables"]) {
        is Map<*, *> -> tv.entries.associate { (k, v) -> k.toString() to v }
        null -> emptyMap()
        else -> throw IllegalArgumentException("Invalid 'templateVariables' option: '$tv'. Expected map.")
    }

    val outputFileExtension = map.stringOption("outputFileExtension") ?: when {
        templateSet.contains("kotlin", true) -> "kt"
        templateSet.contains("java", true) -> "java"
        else -> throw IllegalArgumentException("Cannot identify file extension. Please specify 'outputFileExtension' option in generatorOptions")
    }
    val outputFileNamePattern = map.stringOption("outputFileNamePattern") ?: "{{className}}.{{outputFileExtension}}"

    val writeMode = map.stringOption("writeMode")?.let { raw ->
        requireNotNull(WriteMode.entries.find { it.name.equals(raw, ignoreCase = true) }) {
            "Invalid 'writeMode' option: '$raw'. Supported values: " + WriteMode.entries.joinToString { it.name }
        }
    } ?: WriteMode.OVERWRITE

    val fileHeaderComment = map.stringOption("fileHeaderComment")
    val springBootMajor = parseMajorVersion(templateVariables["springBootVersion"], "springBootVersion", SUPPORTED_SPRING_BOOT_VERSIONS)
    val jacksonMajor = parseMajorVersion(templateVariables["jacksonVersion"], "jacksonVersion", SUPPORTED_JACKSON_VERSIONS)
    val explicitSpringBootTest = parseOptionalBoolean(templateVariables["springBootTest"], "springBootTest")
    val springBootTest = explicitSpringBootTest ?: (springBootMajor != null)
    val useJackson3 = when (jacksonMajor) {
        JACKSON_MAJOR_3 -> true
        JACKSON_MAJOR_2 -> false
        else -> springBootMajor == SPRING_BOOT_MAJOR_4
    }

    val options = TemplateArtifactGeneratorOptions(
        templateSet = templateSet,
        classTemplatePath = classTemplatePath,
        customTemplateDir = customTemplateDir,
        templateVariables = templateVariables,
        outputFileExtension = outputFileExtension,
        outputFileNamePattern = outputFileNamePattern,
        writeMode = writeMode,
        fileHeaderComment = fileHeaderComment,
        springBootTest = springBootTest,
        useJackson3 = useJackson3,
    )

    return options
}

private const val SPRING_BOOT_MAJOR_3 = 3
private const val SPRING_BOOT_MAJOR_4 = 4
private const val JACKSON_MAJOR_2 = 2
private const val JACKSON_MAJOR_3 = 3
private val SUPPORTED_SPRING_BOOT_VERSIONS = setOf(SPRING_BOOT_MAJOR_3, SPRING_BOOT_MAJOR_4)
private val SUPPORTED_JACKSON_VERSIONS = setOf(JACKSON_MAJOR_2, JACKSON_MAJOR_3)
private val NUMERIC_VERSION_PATTERN = Regex("""^\d+(\.\d+)*$""")

private fun parseMajorVersion(raw: Any?, variableName: String, supportedMajors: Set<Int>): Int? {
    if (raw == null) return null
    val text = when (raw) {
        is Number, is String -> raw.toString().trim()
        else -> throw IllegalArgumentException(
            "Unsupported '$variableName' template variable: '$raw'. Supported major versions: ${supportedMajors.sorted().joinToString(", ")}."
        )
    }
    val major = text.takeIf { NUMERIC_VERSION_PATTERN.matches(it) }
        ?.substringBefore('.')
        ?.toIntOrNull()
    require(major != null && major in supportedMajors) {
        "Unsupported '$variableName' template variable: '$raw'. Supported major versions: ${supportedMajors.sorted().joinToString(", ")}."
    }
    return major
}

private fun parseOptionalBoolean(raw: Any?, variableName: String): Boolean? {
    return when (raw) {
        null -> null
        is Boolean -> raw
        is String -> when (raw.trim().lowercase()) {
            "true" -> true
            "false", "" -> false
            else -> throw IllegalArgumentException(
                "Invalid '$variableName' template variable: '$raw'. Expected boolean ('true' or 'false')."
            )
        }
        else -> throw IllegalArgumentException(
            "Invalid '$variableName' template variable: '$raw'. Expected boolean ('true' or 'false')."
        )
    }
}
