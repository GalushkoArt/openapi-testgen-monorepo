package art.galushko.openapi.testgen.providers.parameter

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetParametersFromRef
import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.error.Outcome
import art.galushko.openapi.testgen.model.with
import art.galushko.openapi.testgen.providers.InvalidPatternTransportSafety
import art.galushko.openapi.testgen.spi.SchemaValidationRule
import art.galushko.openapi.testgen.spi.TestCaseProvider
import art.galushko.openapi.testgen.testdata.extractExpectedResponseExampleWithMediaType
import art.galushko.openapi.testgen.util.Consts.BAD_REQUEST_CODE
import art.galushko.openapi.testgen.util.SchemaCombinations
import art.galushko.openapi.testgen.util.addOrReplace
import art.galushko.openapi.testgen.util.buildParameterContext
import art.galushko.openapi.testgen.util.exceptions.UnsupportedParameterType
import art.galushko.openapi.testgen.util.resolveParameterSchema
import art.galushko.openapi.testgen.util.runProviderSafely
import io.swagger.v3.oas.models.parameters.CookieParameter
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.Parameter
import io.swagger.v3.oas.models.parameters.PathParameter
import io.swagger.v3.oas.models.parameters.QueryParameter
import org.slf4j.LoggerFactory

/**
 * Generates negative test cases by applying [SchemaValidationRule]s to parameter schemas.
 *
 * Inputs: parameter (dereferenced) and [TestGenerationContext] with a valid baseline.
 * Output: list of [TestCase]s with invalid parameter values and `expectedStatusCode` 400.
 * Constraints: supports query/path/header/cookie parameters; unsupported parameter types raise
 * [UnsupportedParameterType] and are handled by `runProviderSafely`. Parameter schema resolution
 * prefers `schema`, then falls back to `content`; when both exist, `schema` is used and a warning is logged.
 * `Invalid Pattern` cases that cannot reach the application are skipped (see [InvalidPatternTransportSafety]).
 * Determinism: preserves schema-combination order from `SchemaCombinations` and rule order from wiring.
 * Composition: `allOf` is flattened; multi-branch `oneOf`/`anyOf` constraints are skipped (see [SchemaCombinations]).
 * Settings: rule list is filtered via `TestGenerationSettings.ignoreSchemaValidationRules`; combinations are limited by
 * `maxSchemaCombinations` and `maxMergedSchemaDepth`, while example generation follows `exampleValues`.
 *
 * @param rules the rules to apply against the resolved parameter schema
 */
internal class ParameterSchemaValidationTestProvider(private val rules: List<SchemaValidationRule>) : TestCaseProvider<Parameter> {
    override fun provideTestCases(
        spec: Parameter,
        context: TestGenerationContext,
    ): Outcome<List<TestCase>> = runProviderSafely(this, { buildParameterContext(context, spec) }) {
        processSpec(spec, context)
    }

    fun processSpec(spec: Parameter, context: TestGenerationContext): List<TestCase> {
        val deref = tryGetParametersFromRef(spec, context.openAPI)
        val resolved = resolveParameterSchema(deref, context.openAPI)
        if (resolved.hasBothSchemaAndContent) {
            log.warn(
                "Parameter '{}' in '{}' defines both schema and content. Content is ignored and schema is used.",
                deref.name,
                deref.`in`,
            )
        }
        val schema = resolved.schema ?: return emptyList()
        val negative = SchemaCombinations.forNegativeCases(schema, context, 1, context.combinationBudget) {
            "${deref.`in`} parameter '${deref.name}'"
        }
        return negative.schemas.flatMap { flat ->
            rules.asSequence().flatMap { rule ->
                rule.apply(flat, context).mapNotNull { negative.isolate(flat, it) }.mapNotNull { invalidValue ->
                    val expectedResponse = context.responseExampleExtractor.extractExpectedResponseExampleWithMediaType(context, BAD_REQUEST_CODE)
                    withParameterValue(context.validCase, deref, invalidValue.value, invalidValue.buildDescription())
                        .copy(
                            rule = rule::class.java.name,
                            expectedStatusCode = BAD_REQUEST_CODE,
                            expectedBody = expectedResponse.body,
                            responseBodyMediaType = expectedResponse.mediaType,
                        )
                        .takeIf { InvalidPatternTransportSafety.isSafe(it, invalidValue, deref) }
                }
            }.toList()
        }
    }

    private fun withParameterValue(case: TestCase, parameter: Parameter, value: Any, description: String): TestCase {
        val name = parameter.name
        return when (parameter) {
            is QueryParameter -> case.copy(
                name = "Invalid Query $name parameter: $description",
                queryParams = case.queryParams.addOrReplace(name to value),
            )
            is PathParameter -> case.copy(
                name = "Invalid Path $name parameter: $description",
                pathParams = case.pathParams.addOrReplace(name to value),
            )
            is HeaderParameter -> case.copy(
                name = "Invalid Header $name parameter: $description",
                headers = case.headers.addOrReplace(name with value, true),
            )
            is CookieParameter -> case.copy(
                name = "Invalid Cookie $name parameter: $description",
                cookie = case.cookie.addOrReplace(name with value),
            )
            else -> throw UnsupportedParameterType(parameter)
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(ParameterSchemaValidationTestProvider::class.java)
    }
}


