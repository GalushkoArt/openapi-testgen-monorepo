package art.galushko.openapi.testgen.providers.body

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetRequestBodyFromRef
import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.error.Outcome
import art.galushko.openapi.testgen.providers.InvalidPatternTransportSafety
import art.galushko.openapi.testgen.spi.SchemaValidationRule
import art.galushko.openapi.testgen.spi.TestCaseProvider
import art.galushko.openapi.testgen.testdata.extractExpectedResponseExampleWithMediaType
import art.galushko.openapi.testgen.util.Consts.BAD_REQUEST_CODE
import art.galushko.openapi.testgen.util.SchemaCombinations
import art.galushko.openapi.testgen.util.buildRequestBodyContext
import art.galushko.openapi.testgen.util.isMediaTypeSupported
import art.galushko.openapi.testgen.util.runProviderSafely
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.parameters.RequestBody
import org.slf4j.LoggerFactory

/**
 * Generates negative test cases by applying [SchemaValidationRule]s to a request body's schema.
 *
 * Inputs: request body content for supported media types and [TestGenerationContext].
 * Output: list of [TestCase]s with invalid body values and `expectedStatusCode` 400; when several supported media
 * types exist, the case name carries the media type (`Incorrect Request Body (<media type>): ...`).
 * Constraints: processes all supported media types (`application/json`, `text/json`, `application/jwt`, XML,
 * form-urlencoded, and `+json` / `+jwt` / `+xml` suffixes), logs unsupported ones as warn, and
 * skips when no supported content. `Invalid Pattern` cases with a request path that cannot reach the application are
 * skipped (see [InvalidPatternTransportSafety]).
 * Determinism: preserves schema-combination order from `SchemaCombinations` and rule order from wiring; duplicate
 * cases are removed by the test suite generator on full request identity.
 * Composition: `allOf` is flattened; multi-branch `oneOf`/`anyOf` constraints are skipped (see [SchemaCombinations]).
 * Settings: rule list is filtered via `TestGenerationSettings.ignoreSchemaValidationRules`; combinations are limited by
 * `maxSchemaCombinations` and `maxMergedSchemaDepth`, while example generation follows `exampleValues`.
 *
 * @param rules the rules to apply to the resolved body schema
 */
internal class RequestBodySchemaValidationTestProvider(private val rules: List<SchemaValidationRule>) : TestCaseProvider<RequestBody> {
    fun isApplicable(requestBody: RequestBody): Boolean {
        return requestBody.content != null && requestBody.content.any { it.value != null && isMediaTypeSupported(it.key) }
    }

    override fun provideTestCases(
        spec: RequestBody,
        context: TestGenerationContext,
    ): Outcome<List<TestCase>> = runProviderSafely(this, { buildRequestBodyContext(context, spec) }) {
        processSpec(spec, context)
    }

    private fun processSpec(spec: RequestBody, context: TestGenerationContext): List<TestCase> {
        val deref = tryGetRequestBodyFromRef(spec, context.openAPI)
        val content = deref.content ?: return emptyList()
        val supported = ArrayList<Pair<String, Schema<*>>>(content.size)
        var supportedCount = 0
        for ((mediaTypeName, rawMediaType) in content) {
            val mediaType: MediaType? = rawMediaType
            if (!isMediaTypeSupported(mediaTypeName)) {
                log.warn("Unsupported request body media type: {}", mediaTypeName)
            } else if (mediaType != null) {
                supportedCount++
                mediaType.schema?.let { schema ->
                    supported.add(mediaTypeName to tryGetSchemaFromRef(schema, context.openAPI))
                }
            }
        }
        if (supported.isEmpty()) return emptyList()

        val result = ArrayList<TestCase>()
        for ((mediaTypeName, schema) in supported) {
            collectCasesForMediaType(mediaTypeName, schema, supportedCount, context, result)
        }
        return result
    }

    private fun collectCasesForMediaType(
        mediaTypeName: String,
        schema: Schema<*>,
        supportedCount: Int,
        context: TestGenerationContext,
        out: MutableList<TestCase>,
    ) {
        val validCase = context.validCase
        val negative = SchemaCombinations.forNegativeCases(schema, context, 1, context.combinationBudget) {
            "request body ($mediaTypeName)"
        }
        for (flat in negative.schemas) {
            for (rule in rules) {
                rule.apply(flat, context).mapNotNull { negative.isolate(flat, it) }.mapNotNullTo(out) { invalidValue ->
                    val expectedResponse = context.responseExampleExtractor.extractExpectedResponseExampleWithMediaType(context, BAD_REQUEST_CODE)
                    validCase.copy(
                        name = caseName(mediaTypeName, supportedCount, invalidValue.buildDescription()),
                        rule = rule::class.java.name,
                        body = invalidValue.value,
                        requestBodyMediaType = mediaTypeName,
                        expectedStatusCode = BAD_REQUEST_CODE,
                        expectedBody = expectedResponse.body,
                        responseBodyMediaType = expectedResponse.mediaType,
                    ).takeIf { InvalidPatternTransportSafety.isSafe(it, invalidValue) }
                }
            }
        }
    }

    /** The media type is part of the case identity, so it is named when the body offers more than one. */
    private fun caseName(mediaType: String, supportedMediaTypes: Int, description: String): String =
        if (supportedMediaTypes > 1) "Incorrect Request Body ($mediaType): $description" else "Incorrect Request Body: $description"

    private companion object {
        private val log = LoggerFactory.getLogger(RequestBodySchemaValidationTestProvider::class.java)
    }
}
