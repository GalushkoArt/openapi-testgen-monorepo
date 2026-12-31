package art.galushko.openapi.testgen.generator.template

import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.qameta.allure.Story
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.net.URI

@Epic("Generator")
@Feature("Template Context Data Classes")
@DisplayName("Template Context Data Classes")
class TemplateContextsTest {

    @Nested
    @Story("GenericClassTemplateContext")
    @DisplayName("GenericClassTemplateContext")
    inner class ClassTemplateContextTests {

        @Test
        @DisplayName("escapeString() should escape string values like escapeStringLiteral")
        @Description("Mustache lambda exposed on the class context escapes Java/JSON string literal chars")
        fun shouldEscapeStringValuesOnClassContext() {
            val context = GenericClassTemplateContext(
                className = "FooTest",
                operationName = "foo",
                operationPath = "/foo",
                methods = emptyList(),
                customVariables = emptyMap(),
                fileHeaderComment = null,
            )

            val result = context.escapeString().apply("line1\nline2")

            assertThat(result).isEqualTo("line1\\nline2")
        }

        @Test
        @DisplayName("escapeString() should pass non-string values through unchanged")
        @Description("Non-String inputs are returned as-is by the Mustache lambda")
        fun shouldPassNonStringValuesThroughOnClassContext() {
            val context = GenericClassTemplateContext(
                className = "FooTest",
                operationName = "foo",
                operationPath = "/foo",
                methods = emptyList(),
                customVariables = emptyMap(),
                fileHeaderComment = null,
            )

            val result = context.escapeString().apply(42)

            assertThat(result).isEqualTo(42)
        }

        @Test
        @DisplayName("escapedOperationName and escapedBaseUrl should escape special literal characters and handle missing baseUrl")
        fun shouldExposeEscapedOperationNameAndBaseUrl() {
            val withBaseUrl = GenericClassTemplateContext(
                className = "FooTest",
                operationName = "op \"\$top\"\\n\n&",
                operationPath = "/\$metadata",
                methods = emptyList(),
                customVariables = mapOf("baseUrl" to "https://example.com/\$v1/\"a\"\\b"),
                fileHeaderComment = null,
            )
            assertThat(withBaseUrl.escapedOperationName).isEqualTo("op \\\"\\u0024top\\\"\\\\n\\n&")
            assertThat(withBaseUrl.escapedBaseUrl).isEqualTo("https://example.com/\\u0024v1/\\\"a\\\"\\\\b")

            val missingBaseUrl = withBaseUrl.copy(customVariables = emptyMap())
            assertThat(missingBaseUrl.escapedBaseUrl).isEqualTo("")

            val nullBaseUrl = withBaseUrl.copy(customVariables = mapOf("baseUrl" to null))
            assertThat(nullBaseUrl.escapedBaseUrl).isEqualTo("")

            val uriBaseUrl = withBaseUrl.copy(customVariables = mapOf("baseUrl" to URI.create("https://example.com/\$api")))
            assertThat(uriBaseUrl.escapedBaseUrl).isEqualTo("https://example.com/\\u0024api")
        }
    }

    @Nested
    @Story("GenericMethodTemplateContext")
    @DisplayName("GenericMethodTemplateContext")
    inner class MethodTemplateContextTests {

        @Test
        @DisplayName("escapeString() should escape string values like escapeStringLiteral")
        @Description("Mustache lambda exposed on the method context escapes Java/JSON string literal chars")
        fun shouldEscapeStringValuesOnMethodContext() {
            val context = newMethodContext()

            val result = context.escapeString().apply("a\"b")

            assertThat(result).isEqualTo("a\\\"b")
        }

        @Test
        @DisplayName("escapeString() should pass non-string values through unchanged")
        @Description("Non-String inputs are returned as-is by the Mustache lambda")
        fun shouldPassNonStringValuesThroughOnMethodContext() {
            val context = newMethodContext()

            val result = context.escapeString().apply(true)

            assertThat(result).isEqualTo(true)
        }

        @Test
        @DisplayName("shouldHaveBody should be true for POST, PUT, PATCH")
        @Description("Verifies the default derived shouldHaveBody flag for body-carrying methods")
        fun shouldComputeShouldHaveBodyForBodyCarryingMethods() {
            assertThat(newMethodContext(httpMethod = "post").shouldHaveBody).isTrue
            assertThat(newMethodContext(httpMethod = "PUT").shouldHaveBody).isTrue
            assertThat(newMethodContext(httpMethod = "patch").shouldHaveBody).isTrue
        }

        @Test
        @DisplayName("shouldHaveBody should be false for GET and DELETE")
        @Description("Verifies the default derived shouldHaveBody flag for non-body methods")
        fun shouldComputeShouldHaveBodyForNonBodyMethods() {
            assertThat(newMethodContext(httpMethod = "get").shouldHaveBody).isFalse
            assertThat(newMethodContext(httpMethod = "DELETE").shouldHaveBody).isFalse
        }

        @Test
        @DisplayName("useRequestMethod and httpMethodUpper should flag non-standard RestAssured methods like TRACE")
        fun shouldFlagNonStandardHttpMethodsForRequestInvocation() {
            for (standard in listOf("get", "POST", "put", "delete", "head", "patch", "OPTIONS")) {
                val ctx = newMethodContext(httpMethod = standard)
                assertThat(ctx.useRequestMethod).isFalse
                assertThat(ctx.httpMethodUpper).isEqualTo(standard.uppercase())
                assertThat(ctx.escapedHttpMethodUpper).isEqualTo(standard.uppercase())
            }

            val traceCtx = newMethodContext(httpMethod = "trace")
            assertThat(traceCtx.useRequestMethod).isTrue
            assertThat(traceCtx.httpMethodUpper).isEqualTo("TRACE")
            assertThat(traceCtx.escapedHttpMethodUpper).isEqualTo("TRACE")

            val customCtx = newMethodContext(httpMethod = "query")
            assertThat(customCtx.useRequestMethod).isTrue
            assertThat(customCtx.httpMethodUpper).isEqualTo("QUERY")
        }

        @Test
        @DisplayName("escaped method fields should escape testCaseName, path, and nullable media types")
        fun shouldExposeEscapedMethodFields() {
            val ctx = newMethodContext(
                testCaseName = "Case \"\$filter\"\\line\n2",
                path = "/\$metadata/\"item\"\\1",
                requestBodyMediaType = "multipart/form-data; boundary=\"\$abc\"",
                responseBodyMediaType = "application/json; ext=\"\$res\"",
            )
            assertThat(ctx.escapedTestCaseName).isEqualTo("Case \\\"\\u0024filter\\\"\\\\line\\n2")
            assertThat(ctx.escapedPath).isEqualTo("/\\u0024metadata/\\\"item\\\"\\\\1")
            assertThat(ctx.escapedRequestBodyMediaType).isEqualTo("multipart/form-data; boundary=\\\"\\u0024abc\\\"")
            assertThat(ctx.escapedResponseBodyMediaType).isEqualTo("application/json; ext=\\\"\\u0024res\\\"")

            val nullMediaTypes = newMethodContext()
            assertThat(nullMediaTypes.escapedRequestBodyMediaType).isNull()
            assertThat(nullMediaTypes.escapedResponseBodyMediaType).isNull()
        }

        private fun newMethodContext(
            httpMethod: String = "GET",
            testCaseName: String = "Foo Test",
            path: String = "/foo",
            requestBodyMediaType: String? = null,
            responseBodyMediaType: String? = null,
        ): GenericMethodTemplateContext =
            GenericMethodTemplateContext(
                methodName = "fooTest",
                testCaseName = testCaseName,
                description = "desc",
                httpMethod = httpMethod,
                path = path,
                expectedStatusCode = 200,
                headers = emptyList(),
                pathParams = emptyList(),
                queryParams = emptyList(),
                cookies = emptyList(),
                requestBody = null,
                requestBodyMediaType = requestBodyMediaType,
                expectedResponseBody = null,
                responseBodyMediaType = responseBodyMediaType,
                assertJsonResponseBody = false,
                requestBodyTodoComment = null,
                responseAssertionTodoComment = null,
                needToComplete = false,
                notes = emptyList(),
                customVariables = emptyMap(),
            )
    }

    @Nested
    @Story("GenericParamContext / GenericBodyContext escaped fields")
    @DisplayName("Derived escaped fields")
    inner class DerivedEscapedFieldTests {

        @Test
        @DisplayName("GenericParamContext should expose both escapedKey and escapedValue")
        fun shouldEscapeParamKeyAndValue() {
            val context = GenericParamContext(key = "\$top\"\\k", value = "a\tb\$1")

            assertThat(context.escapedKey).isEqualTo("\\u0024top\\\"\\\\k")
            assertThat(context.escapedValue).isEqualTo("a\\tb\\u00241")
        }

        @Test
        @DisplayName("GenericBodyContext should leave bodies at or below threshold unchunked")
        fun shouldKeepBodiesUpToThresholdUnchunked() {
            val small = GenericBodyContext(rawBody = "line1\nline2", body = Unit)
            assertThat(small.isChunked).isFalse
            assertThat(small.escapedRawBody).isEqualTo("line1\\nline2")
            assertThat(small.escapedRawBodyChunks).containsExactly("line1\\nline2")

            val atLimit = GenericBodyContext(rawBody = "a".repeat(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS), body = Unit)
            assertThat(atLimit.isChunked).isFalse
            assertThat(atLimit.escapedRawBodyChunks).containsExactly("a".repeat(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS))
        }

        @Test
        @DisplayName("GenericBodyContext should chunk bodies exceeding threshold and never split surrogate pairs")
        fun shouldChunkLargeBodiesWithoutSplittingSurrogatePairs() {
            val emoji = "\uD83D\uDE00"
            val straddlingPayload = "a".repeat(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1) + emoji + "tail\$1"
            val context = GenericBodyContext(rawBody = straddlingPayload, body = Unit)

            assertThat(context.isChunked).isTrue
            assertThat(context.escapedRawBodyChunks).hasSize(2)
            assertThat(context.escapedRawBodyChunks[0]).isEqualTo("a".repeat(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1))
            assertThat(context.escapedRawBodyChunks[1]).isEqualTo("${emoji}tail\\u00241")

            // Unpaired high surrogate followed by non-low-surrogate char does not decrement end
            val unpairedHigh = "b".repeat(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1) + "\uD83D" + "z"
            val unpairedChunks = chunkForJavaStringLiterals(unpairedHigh)
            assertThat(unpairedChunks).hasSize(2)
            assertThat(unpairedChunks[0]).hasSize(MAX_JAVA_STRING_LITERAL_CHUNK_CHARS)
            assertThat(unpairedChunks[1]).isEqualTo("z")

            // Direct call with <= maxChunkChars returns single escaped chunk
            assertThat(chunkForJavaStringLiterals("a\$b", maxChunkChars = 10)).containsExactly("a\\u0024b")

            // Invalid maxChunkChars rejected
            assertThatThrownBy { chunkForJavaStringLiterals("abc", maxChunkChars = 1) }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("maxChunkChars must be at least 2 to preserve surrogate pairs, got 1")
        }
    }
}
