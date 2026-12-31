package art.galushko.openapi.testgen.generator.template

private val RESERVED_CLASS_NAMES: Set<String> = setOf(
    // Simple names imported or referenced unqualified by built-in Java/Kotlin templates
    "Test", "DisplayName", "Disabled", "BeforeAll", "BeforeEach", "Assertions",
    "RestAssured", "RequestSpecification", "Response",
    "ObjectMapper", "JsonMapper", "JsonNode", "JsonProcessingException", "JacksonException",
    "SpringBootTest", "Autowired",
    "String", "StringBuilder",
)

private val RESERVED_METHOD_NAMES: Set<String> = setOf(
    // Java & Kotlin reserved keywords and literals
    "_", "abstract", "as", "assert", "boolean", "break", "byte", "case", "catch", "char",
    "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
    "false", "final", "finally", "float", "for", "fun", "goto", "if", "implements", "import",
    "in", "instanceof", "int", "interface", "is", "long", "native", "new", "null", "object",
    "package", "private", "protected", "public", "return", "short", "static", "strictfp",
    "super", "switch", "synchronized", "this", "throw", "throws", "transient", "true", "try",
    "typealias", "typeof", "val", "var", "void", "volatile", "when", "while", "yield",
    // Built-in generated class members and java.lang.Object / kotlin.Any methods
    "setup", "assertExpectedJsonBody", "getObjectMapper",
    "getClass", "wait", "notify", "notifyAll", "hashCode", "toString", "equals", "clone", "finalize",
)

internal fun camelCaseName(input: String?, capitalizeFirst: Boolean): String {
    val fallback = if (capitalizeFirst) "Test" else "test"
    if (input.isNullOrBlank()) return fallback
    val result = StringBuilder(input.length)
    var capitalizeNext = capitalizeFirst

    for (i in input.indices) {
        val c = input[i]
        if (!c.isLetterOrDigit()) {
            capitalizeNext = true
        } else if (capitalizeNext) {
            result.append(c.uppercaseChar())
            capitalizeNext = false
        } else {
            result.append(c)
        }
    }

    if (result.isEmpty()) return fallback

    if (!capitalizeFirst) {
        result.setCharAt(0, result[0].lowercaseChar())
    }

    return result.toString()
}

private fun sanitizeIdentifierPreservingUnderscores(
    input: String,
    capitalizeAfterLeadingSeparator: Boolean,
): String {
    if (input.isEmpty()) return ""
    val result = StringBuilder(input.length)
    var capitalizeNext = false
    for (c in input) {
        when {
            c.isLetterOrDigit() -> {
                result.append(if (capitalizeNext) c.uppercaseChar() else c)
                capitalizeNext = false
            }
            c == '_' -> {
                result.append('_')
                capitalizeNext = false
            }
            else -> {
                capitalizeNext = capitalizeAfterLeadingSeparator || result.isNotEmpty()
            }
        }
    }
    return result.toString()
}

internal fun sanitizeClassName(baseName: String, classSuffix: String): String {
    val sanitizedSuffix = sanitizeIdentifierPreservingUnderscores(classSuffix, capitalizeAfterLeadingSeparator = true)
    val candidate = camelCaseName(baseName, true) + sanitizedSuffix
    return if (candidate[0].isDigit() || candidate == "_" || candidate in RESERVED_CLASS_NAMES) {
        "Op$candidate"
    } else {
        candidate
    }
}

internal fun sanitizeMethodName(candidate: String): String {
    val sanitized = sanitizeIdentifierPreservingUnderscores(candidate, capitalizeAfterLeadingSeparator = false)
    return when {
        sanitized.isEmpty() -> "test"
        sanitized[0].isDigit() -> "test$sanitized"
        sanitized in RESERVED_METHOD_NAMES -> "test${sanitized.replaceFirstChar { it.uppercaseChar() }}"
        else -> sanitized
    }
}
