package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.SecurityValues
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.with
import art.galushko.openapi.testgen.spi.SecuritySchemeToScope
import art.galushko.openapi.testgen.testdata.extractExpectedResponseExampleWithMediaType
import art.galushko.openapi.testgen.util.Consts.UNAUTHORIZED_CODE
import art.galushko.openapi.testgen.util.addOrReplace
import art.galushko.openapi.testgen.util.remove
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY
import io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2
import io.swagger.v3.oas.models.security.SecurityScheme.Type.OPENIDCONNECT

/**
 * Helpers for OpenAPI security requirements.
 *
 * A list of requirements holds alternatives (OR). Each alternative is a list of schemes that the request needs together (AND).
 */
@Suppress("TooManyFunctions")
internal object SecurityHelpers {
    const val AUTHORIZATION_HEADER: String = "authorization"
    const val AUTHORIZATION_SCOPES_KEY: String = "authorizationScopes"

    /** Resolves the security of the [operation], or the global security when the operation does not define its own. */
    fun getSecurityRequirementSchemas(operation: Operation, openAPI: OpenAPI): List<List<SecuritySchemeToScope>> =
        getSecurityRequirementSchemas(operation.security ?: openAPI.security.orEmpty(), openAPI)

    fun getSecurityRequirementSchemas(security: List<SecurityRequirement>, openAPI: OpenAPI): List<List<SecuritySchemeToScope>> {
        val schemes = openAPI.components?.securitySchemes.orEmpty()
        val unknown = security.flatMap { it.keys }.filter { schemes[it] == null }.distinct()
        require(unknown.isEmpty()) { "Unknown security schemes: $unknown" }
        return security.map { it.map { (name, scopes) -> SecuritySchemeToScope(schemes.getValue(name), name, scopes) } }
    }

    fun requirementAlternatives(context: TestGenerationContext): List<List<SecuritySchemeToScope>> =
        getSecurityRequirementSchemas(context.operation, context.openAPI)

    fun dedupedRequirementSets(context: TestGenerationContext): List<List<SecuritySchemeToScope>> =
        reduceAuthorizationHeaderSecuritySchemesDuplication(requirementAlternatives(context))

    /** Keeps one scheme per place in the request, and one alternative per combination of places. */
    fun reduceAuthorizationHeaderSecuritySchemesDuplication(input: List<List<SecuritySchemeToScope>>): List<List<SecuritySchemeToScope>> =
        input.map { it.distinctBy(::credentialPlace) }.distinctBy { it.map(::credentialPlace) }

    /** All schemes except API keys share the Authorization header. */
    private fun credentialPlace(requirement: SecuritySchemeToScope): String =
        if (isApiKeySecurity(requirement)) requirement.scheme.name + requirement.scheme.`in` else AUTHORIZATION_HEADER

    /**
     * Whether the operation rejects a request without valid credentials. An empty alternative (`security: [{}]`) makes
     * credentials optional, so no negative auth case can be asserted.
     */
    fun hasAnySecurity(context: TestGenerationContext): Boolean {
        val alternatives = requirementAlternatives(context)
        return alternatives.isNotEmpty() && alternatives.none { it.isEmpty() }
    }

    fun isApiKeySecurity(requirement: SecuritySchemeToScope): Boolean = requirement.scheme.type == APIKEY

    /** Whether the scheme type defines scopes. */
    fun supportsScopes(requirement: SecuritySchemeToScope): Boolean =
        requirement.scheme.type == OAUTH2 || requirement.scheme.type == OPENIDCONNECT

    fun isAuthSchemeWithScope(requirement: SecuritySchemeToScope): Boolean = supportsScopes(requirement) && requirement.scopes.isNotEmpty()

    fun hasScopedAuthScheme(alternative: List<SecuritySchemeToScope>): Boolean = alternative.any(::isAuthSchemeWithScope)

    /** The alternatives that a server could accept instead of [target]. */
    fun otherAlternativesForTarget(context: TestGenerationContext, target: List<SecuritySchemeToScope>): List<List<SecuritySchemeToScope>> {
        val targetSignature = signature(target)
        return requirementAlternatives(context).filter { it.isNotEmpty() && signature(it) != targetSignature }
    }

    private fun signature(alternative: List<SecuritySchemeToScope>): Set<Pair<String, List<String>>> =
        alternative.distinctBy(::credentialPlace).map { it.name to it.scopes.sorted() }.toSet()

    /**
     * Whether the credentials that stay valid in a negative case still satisfy one of [otherAlternatives].
     * A compliant server would authorize such a case, so it must not be emitted.
     */
    fun isAuthorizedByAny(validCredentials: List<SecuritySchemeToScope>, otherAlternatives: List<List<SecuritySchemeToScope>>): Boolean =
        otherAlternatives.any { alternative ->
            alternative.all { required -> validCredentials.any { it.name == required.name && it.scopes.containsAll(required.scopes) } }
        }

    fun describeSecurityRequirements(requirements: List<SecuritySchemeToScope>): String =
        requirements.joinToString(" and ") { if (isApiKeySecurity(it)) "${it.scheme.name} API key" else "Authorization header" }

    /** Describes the scopes of OAuth2 and OpenID Connect schemes for `securityValues.other`; `null` when there are no such schemes. */
    fun buildAuthorizationScopes(requirements: List<SecuritySchemeToScope>): List<Map<String, Any>>? =
        requirements
            .filter(::supportsScopes)
            .sortedBy { it.name }
            .map { mapOf("name" to it.name, "type" to it.scheme.type.toString().lowercase(), "scopes" to it.scopes.toList()) }
            .takeIf { it.isNotEmpty() }

    /** Copies the valid case without its credentials and expects [statusCode] with the matching response example. */
    fun testCaseWithoutSecurityValues(context: TestGenerationContext, statusCode: Int = UNAUTHORIZED_CODE): TestCase {
        val validCase = context.validCase
        val credentials = validCase.securityValues
        val expectedResponse = context.responseExampleExtractor.extractExpectedResponseExampleWithMediaType(context, statusCode)
        return validCase.copy(
            queryParams = validCase.queryParams - credentials.queryParams.keys,
            headers = validCase.headers.remove(credentials.headers.map { it.key }),
            cookie = validCase.cookie.remove(credentials.cookie.map { it.key }),
            securityValues = SecurityValues(),
            expectedStatusCode = statusCode,
            expectedBody = expectedResponse.body,
            responseBodyMediaType = expectedResponse.mediaType,
        )
    }

    /** Adds the credentials for [requirements] to the request and to `securityValues`, replacing those in the same place. */
    fun applySecurityRequirementToTestCase(
        testCase: TestCase,
        requirements: List<SecuritySchemeToScope>,
        apiKeyValueProvider: (SecuritySchemeToScope) -> String,
        authHeaderValueProvider: (List<SecuritySchemeToScope>) -> String,
    ): TestCase {
        val headers = mutableListOf<KeyValuePair<String, Any>>()
        val cookies = mutableListOf<KeyValuePair<String, Any>>()
        val queryParams = mutableMapOf<String, Any>()
        val (apiKeys, authorizationSchemes) = requirements.partition(::isApiKeySecurity)
        for (apiKey in apiKeys) {
            val (location, parameterName) = resolveValidApiKeyScheme(apiKey)
            val value = apiKeyValueProvider(apiKey)
            when (location) {
                SecurityScheme.In.HEADER -> headers.add(parameterName with value)
                SecurityScheme.In.COOKIE -> cookies.add(parameterName with value)
                SecurityScheme.In.QUERY -> queryParams[parameterName] = value
            }
        }
        if (authorizationSchemes.isNotEmpty()) {
            headers.add(AUTHORIZATION_HEADER with authHeaderValueProvider(authorizationSchemes))
        }

        val securityValues = testCase.securityValues
        val scopes = buildAuthorizationScopes(requirements)
        val other = securityValues.other
        return testCase.copy(
            headers = testCase.headers.addOrReplace(headers, ignoringCase = true),
            cookie = testCase.cookie.addOrReplace(cookies),
            queryParams = testCase.queryParams + queryParams,
            securityValues = securityValues.copy(
                headers = securityValues.headers.addOrReplace(headers, ignoringCase = true),
                cookie = securityValues.cookie.addOrReplace(cookies),
                queryParams = securityValues.queryParams + queryParams,
                other = if (scopes == null) other - AUTHORIZATION_SCOPES_KEY else other + (AUTHORIZATION_SCOPES_KEY to scopes),
            ),
        )
    }

    /**
     * Returns the parameter name and location of an API key scheme.
     *
     * @param reference the operation to name in the error message
     * @throws IllegalStateException if the scheme has no name or no supported location
     */
    fun resolveValidApiKeyScheme(requirement: SecuritySchemeToScope, reference: String? = null): ValidatedApiKeyScheme {
        val prefix = reference?.let { "$it " }.orEmpty()
        val parameterName = requirement.scheme.name
        check(!parameterName.isNullOrBlank()) {
            "${prefix}API-KEY security scheme '${requirement.name}' is missing a valid 'name' field"
        }
        val location = checkNotNull(requirement.scheme.`in`) {
            "${prefix}Unsupported API-KEY security scheme location 'null' for scheme '${requirement.name}'"
        }
        return ValidatedApiKeyScheme(location, parameterName)
    }

    data class ValidatedApiKeyScheme(val location: SecurityScheme.In, val parameterName: String)
}
