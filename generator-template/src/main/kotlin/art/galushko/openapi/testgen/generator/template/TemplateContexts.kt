package art.galushko.openapi.testgen.generator.template

import java.util.function.Function

/**
 * Maximum number of UTF-16 code units per Java string literal chunk before escaping.
 *
 * JVM `CONSTANT_Utf8` entries are capped at 65,535 bytes in Modified UTF-8, where each UTF-16
 * code unit encodes to at most 3 bytes (including each half of a supplementary surrogate pair).
 * `16_384 * 3 = 49_152 < 65_535`, guaranteeing every chunk compiles under `javac` even for
 * worst-case Unicode payloads.
 */
internal const val MAX_JAVA_STRING_LITERAL_CHUNK_CHARS: Int = 16_384

private val STANDARD_REST_ASSURED_METHODS: Set<String> = setOf(
    "get",
    "post",
    "put",
    "delete",
    "head",
    "patch",
    "options",
)

// Generic template context data classes
internal data class GenericClassTemplateContext(
    val className: String,
    val operationName: String,
    val operationPath: String,
    val methods: List<GenericMethodTemplateContext>,
    val customVariables: Map<String, Any?>,
    val fileHeaderComment: String?,
    val springBootTest: Boolean = false,
    val useJackson3: Boolean = false,
) {
    val escapedOperationName: String = escapeStringLiteral(operationName)
    val escapedBaseUrl: String = escapeStringLiteral(customVariables["baseUrl"]?.toString().orEmpty())

    fun escapeString(): Function<Any, Any> = ESCAPE_STRING_FUNCTION
}

internal data class GenericMethodTemplateContext(
    val methodName: String,
    val testCaseName: String,
    val description: String,
    val httpMethod: String,
    val path: String,
    val expectedStatusCode: Int,
    val headers: List<GenericParamContext>,
    val pathParams: List<GenericParamContext>,
    val queryParams: List<GenericParamContext>,
    val cookies: List<GenericParamContext>,
    val requestBody: GenericBodyContext?,
    val requestBodyMediaType: String?,
    val expectedResponseBody: GenericBodyContext?,
    val responseBodyMediaType: String?,
    val assertJsonResponseBody: Boolean,
    val requestBodyTodoComment: String?,
    val responseAssertionTodoComment: String?,
    val needToComplete: Boolean,
    val notes: List<String>,
    val customVariables: Map<String, Any?>,
    val shouldHaveBody: Boolean = isDefaultJsonBodyMethod(httpMethod),
    /** When non-null the method is emitted as `@Disabled(reason)`: its request cannot be rendered faithfully. */
    val disabledReason: String? = null,
) {
    val escapedTestCaseName: String = escapeStringLiteral(testCaseName)
    val escapedPath: String = escapeStringLiteral(path)
    val escapedRequestBodyMediaType: String? = requestBodyMediaType?.let(::escapeStringLiteral)
    val escapedResponseBodyMediaType: String? = responseBodyMediaType?.let(::escapeStringLiteral)
    val httpMethodUpper: String = httpMethod.uppercase()
    val escapedHttpMethodUpper: String = escapeStringLiteral(httpMethodUpper)
    val useRequestMethod: Boolean = !isStandardRestAssuredMethod(httpMethod)

    fun escapeString(): Function<Any, Any> = ESCAPE_STRING_FUNCTION
}

internal data class GenericParamContext(
    val key: String,
    val value: String,
) {
    val escapedKey: String = escapeStringLiteral(key)
    val escapedValue: String = escapeStringLiteral(value)
    val isChunked: Boolean = value.length > MAX_JAVA_STRING_LITERAL_CHUNK_CHARS
    val escapedValueChunks: List<String> by lazy(LazyThreadSafetyMode.NONE) { chunkForJavaStringLiterals(value) }
}

internal data class GenericBodyContext(
    val rawBody: String,
    val body: Any,
) {
    val isChunked: Boolean = rawBody.length > MAX_JAVA_STRING_LITERAL_CHUNK_CHARS
    val escapedRawBody: String by lazy(LazyThreadSafetyMode.NONE) { escapeStringLiteral(rawBody) }
    val escapedRawBodyChunks: List<String> by lazy(LazyThreadSafetyMode.NONE) {
        if (isChunked) {
            chunkForJavaStringLiterals(rawBody)
        } else {
            listOf(escapedRawBody)
        }
    }
}

internal fun isDefaultJsonBodyMethod(method: String): Boolean =
    method.equals("POST", ignoreCase = true) ||
        method.equals("PUT", ignoreCase = true) ||
        method.equals("PATCH", ignoreCase = true)

internal fun isStandardRestAssuredMethod(method: String): Boolean =
    method.lowercase() in STANDARD_REST_ASSURED_METHODS

internal fun chunkForJavaStringLiterals(
    rawBody: String,
    maxChunkChars: Int = MAX_JAVA_STRING_LITERAL_CHUNK_CHARS,
): List<String> {
    require(maxChunkChars >= 2) {
        "maxChunkChars must be at least 2 to preserve surrogate pairs, got $maxChunkChars"
    }
    if (rawBody.length <= maxChunkChars) {
        return listOf(escapeStringLiteral(rawBody))
    }

    val chunks = ArrayList<String>((rawBody.length + maxChunkChars - 1) / maxChunkChars)
    var start = 0
    while (start < rawBody.length) {
        var end = minOf(start + maxChunkChars, rawBody.length)
        if (end < rawBody.length &&
            Character.isHighSurrogate(rawBody[end - 1]) &&
            Character.isLowSurrogate(rawBody[end])
        ) {
            end--
        }
        chunks.add(escapeStringLiteral(rawBody.substring(start, end)))
        start = end
    }
    return chunks
}
