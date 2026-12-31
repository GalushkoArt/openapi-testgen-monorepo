package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import art.galushko.openapi.testgen.example.util.APPLICATION_JSON
import art.galushko.openapi.testgen.example.util.APPLICATION_JSON_SUFFIX
import art.galushko.openapi.testgen.example.util.TEXT_JSON
import art.galushko.openapi.testgen.example.util.normalizeMediaTypeName
import art.galushko.openapi.testgen.model.ExpectedBodyKind
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ValueNode
import java.net.URI
import java.net.URL
import java.time.ZoneId
import java.time.temporal.TemporalAccessor
import java.time.temporal.TemporalAmount
import java.util.Date
import java.util.IdentityHashMap
import java.util.UUID

internal data class RequestBodyPlan(
    val body: GenericBodyContext,
    val manualComment: String? = null,
)

internal data class ResponseBodyPlan(
    val body: GenericBodyContext? = null,
    val assertJson: Boolean = false,
    val manualComment: String? = null,
    val exampleComment: String? = null,
)

/**
 * Decides how the request and response bodies of one generated class are written, and what is left to the reader.
 *
 * Test cases share body instances (the valid request body, the error response of an operation), so each instance is serialized once.
 */
internal class BodyPlanner(private val jsonMapper: ObjectMapper) {
    private val jsonBodies = IdentityHashMap<Any, GenericBodyContext>()
    private val exampleComments = IdentityHashMap<Any, String>()

    fun planRequestBody(body: Any, mediaType: String?): RequestBodyPlan {
        if (isJsonLikeMediaType(mediaType)) return RequestBodyPlan(jsonBody(body))

        val scalarText = formatScalar(body)
        return if (scalarText != null) {
            RequestBodyPlan(GenericBodyContext(rawBody = scalarText, body = body))
        } else {
            RequestBodyPlan(
                body = GenericBodyContext(rawBody = "", body = body),
                manualComment = sanitizeSingleLineComment(
                    "TODO: Manual request body serialization required for media type '${mediaType ?: "unknown"}'. " +
                        "Replace the placeholder body before using this test."
                ),
            )
        }
    }

    fun planResponseBody(body: Any, kind: ExpectedBodyKind, mediaType: String?): ResponseBodyPlan = when {
        kind == ExpectedBodyKind.EXAMPLE -> ResponseBodyPlan(exampleComment = exampleComment(body))
        isJsonLikeMediaType(mediaType) -> ResponseBodyPlan(body = jsonBody(body), assertJson = true)
        else -> ResponseBodyPlan(
            body = GenericBodyContext(rawBody = previewOf(body), body = body),
            manualComment = sanitizeSingleLineComment(
                "TODO: Manual response assertion required for media type '${mediaType ?: "unknown"}'. Expected body preview is provided below."
            ),
        )
    }

    private fun jsonBody(body: Any): GenericBodyContext =
        jsonBodies.getOrPut(body) { GenericBodyContext(rawBody = jsonMapper.writeValueAsString(body), body = body) }

    private fun exampleComment(body: Any): String =
        exampleComments.getOrPut(body) {
            sanitizeSingleLineComment(
                "Expected response body example (not asserted; set responseAssertion=EXACT to assert it): ${previewOf(body)}"
            )
        }

    private fun previewOf(body: Any): String = formatScalar(body) ?: jsonBody(body).rawBody
}

/** Returns [value] as plain text without JSON quotes, or null when it is an object or an array. */
internal fun formatScalar(value: Any): String? = when (value) {
    is String -> value
    is Number, is Boolean, is Char -> value.toString()
    is TemporalAccessor, is TemporalAmount, is ZoneId,
    is Date, is UUID, is URI, is URL, is ByteArray ->
        ExampleValueNormalizer.normalize(value)?.toString()
    is ValueNode -> when (val normalized = ExampleValueNormalizer.normalize(value)) {
        is String, is Number, is Boolean, is Char -> normalized.toString()
        else -> null
    }
    else -> null
}

private fun isJsonLikeMediaType(mediaType: String?): Boolean {
    if (mediaType == null) return true
    val normalized = normalizeMediaTypeName(mediaType)
    return normalized == APPLICATION_JSON || normalized == TEXT_JSON || normalized.endsWith(APPLICATION_JSON_SUFFIX)
}
