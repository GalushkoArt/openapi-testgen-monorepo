package art.galushko.openapi.testgen.testdata

import art.galushko.openapi.testgen.openapi.SecurityHelpers
import art.galushko.openapi.testgen.spi.SecuritySchemeToScope
import io.swagger.v3.oas.models.security.SecurityScheme
import java.math.BigInteger

/**
 * Provides valid security values for API key and authorization schemes.
 *
 * Inputs: a map of scheme name to credential value. Scoped credentials for OAuth2/OpenID Connect
 * schemes use the key `<scheme>[<scope1>,<scope2>]` (scopes sorted, comma-separated; `<scheme>[]` for a
 * token without scopes) so that scope-negative cases can send a real token that lacks the required scopes.
 * Output: deterministic values (configured or placeholders) used by [ValidCaseBuilder] and auth rules.
 *
 * @param validSecurityValues a map where the key represents the security scheme name (optionally with a
 *   bracketed scope list) and the value is the corresponding credential or parameter
 */
public class SecurityValueProvider(
    private val validSecurityValues: Map<String, String> = emptyMap()
) {
    /**
     * Retrieves a valid API key value for the given security scheme.
     *
     * @param scheme the security scheme for which the valid API key value is needed
     * @return the valid API key value as a string if available; otherwise, a placeholder string
     */
    public fun getValidApiKeyValue(scheme: SecuritySchemeToScope): String =
        validSecurityValues[scheme.name] ?: "<valid_${scheme.name}_api_key_placeholder>"

    /**
     * Generates the value of the Authorization header based on the provided scheme requirements.
     *
     * - If an HTTP scheme is present, uses the configured value or a placeholder for that scheme.
     * - Otherwise, for OAuth2/OpenID Connect schemes uses the scoped fixture (`<scheme>[<scopes>]`), then the
     *   plain scheme fixture, and finally a deterministic placeholder rendered as `<scheme:[scope1,scope2]>`;
     *   several schemes are sorted by name and joined with `&`.
     *
     * @param authorizeHeaderRequirements list of security scheme requirements and scopes
     * @return authorization header value to use in a valid test case
     * @throws IllegalArgumentException if the provided list of requirements is empty
     */
    public fun getAuthorizationSchemaValue(authorizeHeaderRequirements: List<SecuritySchemeToScope>): String {
        require(authorizeHeaderRequirements.isNotEmpty()) {
            "Authorization schemes should not be empty"
        }
        val httpAuthorizationRequirement = authorizeHeaderRequirements.find { it.scheme.type == SecurityScheme.Type.HTTP }
        if (httpAuthorizationRequirement != null) {
            val securitySchemaName = httpAuthorizationRequirement.name
            val headerValue = validSecurityValues[securitySchemaName]
            return headerValue ?: "<valid_${securitySchemaName}_placeholder>"
        }
        val scoped = authorizeHeaderRequirements
            .filter(SecurityHelpers::supportsScopes)
            .sortedBy { it.name }
        return if (scoped.size == 1) {
            scopedCredential(scoped.single()) ?: validSecurityValues[scoped.single().name] ?: placeholder(scoped)
        } else {
            placeholder(scoped)
        }
    }

    /**
     * Whether a credential is configured for exactly this scheme and scope set (`<scheme>[<scopes>]`).
     * Scope-negative rules only emit cases when such a fixture exists, because a placeholder token cannot
     * prove that a server rejects insufficient scopes.
     */
    public fun hasScopedCredential(scheme: SecuritySchemeToScope): Boolean = scopedCredential(scheme) != null

    /**
     * Finds the subsets of [uniqueRequiredScopes] that lack at least one scope and have a configured credential for [scheme].
     *
     * Scopes keep the order of [uniqueRequiredScopes]. Subsets come in ascending order of their bit mask over that list,
     * like the result of `getSubsetsOfValues`.
     */
    internal fun findMatchingStrictScopeSubsets(
        scheme: SecuritySchemeToScope,
        uniqueRequiredScopes: List<String>,
    ): List<List<String>> {
        val prefix = "${scheme.name}["
        return validSecurityValues.keys
            .filter { it.startsWith(prefix) && it.endsWith(']') }
            .mapNotNull { key ->
                // Commas on both sides match whole names only, also names that contain a comma themselves
                val configured = ",${key.removeSurrounding(prefix, "]")},"
                uniqueRequiredScopes
                    .filter { scope -> ",$scope," in configured }
                    .takeIf { it.size < uniqueRequiredScopes.size && scopedKey(scheme.name, it) == key }
            }
            .sortedBy { subset -> subset.sumOf { scope -> BigInteger.TWO.pow(uniqueRequiredScopes.indexOf(scope)) } }
    }

    private fun scopedCredential(scheme: SecuritySchemeToScope): String? =
        validSecurityValues[scopedKey(scheme.name, scheme.scopes)]

    private fun placeholder(scoped: List<SecuritySchemeToScope>): String =
        scoped.joinToString(prefix = "<", separator = "&", postfix = ">") { "${it.name}:[${it.scopes.joinToString(",")}]" }

    public companion object {
        /** Builds the `validSecurityValues` key of a scoped credential: `<scheme>[<scope1>,<scope2>]`. */
        @JvmStatic
        public fun scopedKey(schemeName: String, scopes: Collection<String>): String =
            "$schemeName[${scopes.distinct().sorted().joinToString(",")}]"
    }
}
