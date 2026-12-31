package art.galushko.openapi.testgen.rules.auth

import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.model.SecurityValues
import art.galushko.openapi.testgen.model.with
import art.galushko.openapi.testgen.openapi.SecurityHelpers.AUTHORIZATION_HEADER
import art.galushko.openapi.testgen.rules.auth.fixtures.API_KEY_HEADER_NAME
import art.galushko.openapi.testgen.rules.auth.fixtures.apiKeyScheme
import art.galushko.openapi.testgen.rules.auth.fixtures.oauthScheme
import art.galushko.openapi.testgen.rules.auth.fixtures.oauthSchemeWithScopes
import art.galushko.openapi.testgen.rules.auth.fixtures.openApiWithGlobalSecurity
import art.galushko.openapi.testgen.rules.auth.fixtures.openApiWithSchemes
import art.galushko.openapi.testgen.rules.auth.fixtures.openIdScheme
import art.galushko.openapi.testgen.rules.auth.fixtures.securityRequirementOf
import art.galushko.openapi.testgen.testdata.SecurityValueProvider
import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Epic("Auth Rules")
@Feature("Incorrect scopes Auth Rule")
@Suppress("LongMethod")
class IncorrectScopesAuthValidationRuleTest {
    private val rule = IncorrectScopesAuthValidationRule()

    private val invalidScopeFixtures = SecurityValueProvider(
        mapOf(
            "oauth[some_invalid_scope]" to "Bearer wrong-scope-token",
            "openid[some_invalid_scope]" to "Bearer wrong-openid-token",
        )
    )

    fun decideProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Operation with scoped OAuth2 requirement",
            Operation().security(listOf(securityRequirementOf("oauth" to listOf("read")))),
            openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read"))),
            true,
        ),
        Arguments.of(
            "Operation with OAuth2 requirement without scopes",
            Operation().security(listOf(securityRequirementOf("oauth" to emptyList()))),
            openApiWithSchemes(mapOf("oauth" to oauthScheme())),
            false,
        ),
        Arguments.of(
            "Operation with API key requirement only",
            Operation().security(listOf(securityRequirementOf("api_key" to emptyList()))),
            openApiWithSchemes(mapOf("api_key" to apiKeyScheme(SecurityScheme.In.HEADER))),
            false,
        ),
        Arguments.of(
            "Operation with empty security array overriding global scoped security",
            Operation().security(listOf()),
            openApiWithGlobalSecurity("oauth", oauthSchemeWithScopes("read")),
            false,
        ),
        Arguments.of(
            "Operation allowing anonymous access next to a scoped requirement",
            Operation().security(listOf(securityRequirementOf("oauth" to listOf("read")), SecurityRequirement())),
            openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read"))),
            false,
        ),
    )

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("decideProvider")
    @DisplayName("decide should return true only when scoped schemes exist and security is enforced")
    fun decideShouldMatchScopedSecurity(
        scenario: String,
        operation: Operation,
        openAPI: OpenAPI,
        expected: Boolean,
    ) {
        val result = step("Call decide") { rule.decide(createTestContext(createBasicTestCase(), operation, openAPI)) }
        assertThat(result).`as`("decide should be %s for %s", expected, scenario).isEqualTo(expected)
    }

    @Test
    @DisplayName("apply should inject the invalid-scope token for a scoped scheme")
    @Description("Ensures one 403 case for the scoped scheme whose Authorization header carries the configured invalid-scope token")
    fun applyShouldInjectInvalidScopeToken() {
        val openApi = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read", "write")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read", "write"))))
        val validCase = createBasicTestCase(
            headers = listOf(AUTHORIZATION_HEADER with "Bearer full-token"),
            securityValues = SecurityValues(headers = listOf(AUTHORIZATION_HEADER with "Bearer full-token")),
        )

        val testCases = step("Call apply") {
            rule.apply(createTestContext(validCase, operation, openApi, securityValueProvider = invalidScopeFixtures)).toList()
        }

        val expectedAuthorization = AUTHORIZATION_HEADER with "Bearer wrong-scope-token"
        assertThat(testCases).containsExactly(
            createBasicTestCase(
                name = "oauth security scheme has invalid scope",
                expectedStatusCode = 403,
                rule = IncorrectScopesAuthValidationRule::class.java.name,
                headers = listOf(expectedAuthorization),
                securityValues = SecurityValues(
                    headers = listOf(expectedAuthorization),
                    other = mapOf(
                        "authorizationScopes" to listOf(mapOf("name" to "oauth", "type" to "oauth2", "scopes" to listOf("some_invalid_scope")))
                    ),
                ),
            )
        )
    }

    @Test
    @DisplayName("apply should return empty when no invalid-scope token is configured")
    fun applyShouldReturnEmptyWithoutFixture() {
        val openApi = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read"))))

        val testCases = step("Call apply") { rule.apply(createTestContext(createBasicTestCase(), operation, openApi)).toList() }

        assertThat(testCases).isEmpty()
    }

    @Test
    @DisplayName("apply should rebuild the requirement: API key of the same requirement stays valid, other credentials are dropped")
    fun applyShouldRebuildRequirement() {
        val openAPI = openApiWithSchemes(
            mapOf("api_key" to apiKeyScheme(SecurityScheme.In.QUERY), "oauth" to oauthSchemeWithScopes("email"))
        )
        val operation = Operation().security(listOf(securityRequirementOf("api_key" to emptyList(), "oauth" to listOf("email"))))
        val fixtures = SecurityValueProvider(mapOf("api_key" to "configured-key", "oauth[some_invalid_scope]" to "Bearer wrong-scope-token"))
        val validCase = createBasicTestCase(
            headers = listOf("X-Other" with "leaked"),
            queryParams = mapOf(API_KEY_HEADER_NAME to "old-key"),
            securityValues = SecurityValues(headers = listOf("X-Other" with "leaked"), queryParams = mapOf(API_KEY_HEADER_NAME to "old-key")),
        )

        val testCases = step("Call apply") {
            rule.apply(createTestContext(validCase, operation, openAPI, securityValueProvider = fixtures)).toList()
        }

        val expectedAuthorization = AUTHORIZATION_HEADER with "Bearer wrong-scope-token"
        assertThat(testCases).containsExactly(
            createBasicTestCase(
                name = "oauth security scheme has invalid scope",
                expectedStatusCode = 403,
                rule = IncorrectScopesAuthValidationRule::class.java.name,
                headers = listOf(expectedAuthorization),
                queryParams = mapOf(API_KEY_HEADER_NAME to "configured-key"),
                securityValues = SecurityValues(
                    headers = listOf(expectedAuthorization),
                    queryParams = mapOf(API_KEY_HEADER_NAME to "configured-key"),
                    other = mapOf(
                        "authorizationScopes" to listOf(mapOf("name" to "oauth", "type" to "oauth2", "scopes" to listOf("some_invalid_scope")))
                    ),
                ),
            )
        )
    }

    @Test
    @DisplayName("apply should return empty when no scoped requirement exists")
    fun applyShouldReturnEmptyWithoutScopes() {
        val openAPI = openApiWithSchemes(mapOf("api_key" to apiKeyScheme(SecurityScheme.In.HEADER)))
        val operation = Operation().security(listOf(securityRequirementOf("api_key" to emptyList())))

        val result = step("Call apply without scoped requirements") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = invalidScopeFixtures)).toList()
        }

        assertThat(result).isEmpty()
    }

    @Test
    @DisplayName("apply should skip requirements with several Authorization-header schemes")
    fun applyShouldSkipMultipleAuthorizationSchemes() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read", "write"), "openid" to openIdScheme()))
        val operation = Operation().security(
            listOf(securityRequirementOf("oauth" to listOf("read", "write"), "openid" to listOf("profile")))
        )

        val testCases = step("Call apply for multi-scoped-scheme requirement") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = invalidScopeFixtures)).toList()
        }

        assertThat(testCases).isEmpty()
    }

    @Test
    @DisplayName("apply should handle OpenID Connect with invalid scope")
    fun applyShouldHandleOpenIDConnectWithInvalidScope() {
        val openAPI = openApiWithSchemes(mapOf("openid" to openIdScheme()))
        val operation = Operation().security(listOf(securityRequirementOf("openid" to listOf("email", "profile"))))

        val testCases = step("Call apply for OpenID Connect") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = invalidScopeFixtures)).toList()
        }

        val expectedAuthorization = AUTHORIZATION_HEADER with "Bearer wrong-openid-token"
        assertThat(testCases).containsExactly(
            createBasicTestCase(
                name = "openid security scheme has invalid scope",
                expectedStatusCode = 403,
                rule = IncorrectScopesAuthValidationRule::class.java.name,
                headers = listOf(expectedAuthorization),
                securityValues = SecurityValues(
                    headers = listOf(expectedAuthorization),
                    other = mapOf(
                        "authorizationScopes" to listOf(mapOf("name" to "openid", "type" to "openidconnect", "scopes" to listOf("some_invalid_scope")))
                    ),
                ),
            )
        )
    }

    @Test
    @DisplayName("apply should skip invalid-scope case when another OR alternative accepts the token without scopes")
    fun applyShouldSkipWhenSatisfiedByUnscopedAlternative() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read")))
        val operation = Operation().security(
            listOf(
                securityRequirementOf("oauth" to listOf("read")),
                securityRequirementOf("oauth" to emptyList()),
            )
        )

        val testCases = rule.apply(
            createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = invalidScopeFixtures)
        ).toList()

        assertThat(testCases).isEmpty()
    }
}
