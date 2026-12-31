package art.galushko.openapi.testgen.rules.auth

import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.logging.TestLogCapture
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
@Feature("Insufficient scopes Auth Rule")
@Suppress("LongMethod")
class InsufficientScopesAuthValidationRuleTest {
    private val rule = InsufficientScopesAuthValidationRule()

    private val oauthFixtures = SecurityValueProvider(
        mapOf(
            "oauth" to "Bearer full-token",
            "oauth[]" to "Bearer no-scope-token",
            "oauth[read]" to "Bearer read-token",
            "oauth[write]" to "Bearer write-token",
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
    @DisplayName("decide should return true only when scoped auth schemes exist and security is enforced")
    @Description("Validates rule activation is driven by scoped authentication requirements")
    fun decideShouldMatchScopedSecurity(
        scenario: String,
        operation: Operation,
        openAPI: OpenAPI,
        expected: Boolean,
    ) {
        val result = step("Call decide") { rule.decide(createTestContext(createBasicTestCase(), operation, openAPI)) }
        assertThat(result).`as`("decide should return %s for %s", expected, scenario).isEqualTo(expected)
    }

    @Test
    @DisplayName("apply should generate one case per reduced scope set using the configured scoped tokens")
    @Description("Every subset of the required scopes gets a 403 case whose Authorization header carries the fixture for exactly those scopes")
    fun applyShouldGenerateMissingScopeCombinationsFromFixtures() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read", "write")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read", "write"))))
        val validCase = createBasicTestCase(
            headers = listOf(AUTHORIZATION_HEADER with "Bearer full-token"),
            securityValues = SecurityValues(headers = listOf(AUTHORIZATION_HEADER with "Bearer full-token")),
        )

        val testCases = step("Call apply") {
            rule.apply(createTestContext(validCase, operation, openAPI, securityValueProvider = oauthFixtures)).toList()
        }

        val base = createBasicTestCase(expectedStatusCode = 403, rule = InsufficientScopesAuthValidationRule::class.java.name)
        fun expected(name: String, token: String, scopes: List<String>) = base.copy(
            name = name,
            headers = listOf(AUTHORIZATION_HEADER with token),
            securityValues = SecurityValues(
                headers = listOf(AUTHORIZATION_HEADER with token),
                other = mapOf("authorizationScopes" to listOf(mapOf("name" to "oauth", "type" to "oauth2", "scopes" to scopes))),
            ),
        )
        assertThat(testCases).containsExactlyInAnyOrder(
            expected("Missing [read,write] scopes of oauth in security", "Bearer no-scope-token", emptyList()),
            expected("Missing [write] scopes of oauth in security", "Bearer read-token", listOf("read")),
            expected("Missing [read] scopes of oauth in security", "Bearer write-token", listOf("write")),
        )
    }

    @Test
    @DisplayName("apply should skip reduced scope sets without a configured token")
    @Description("A placeholder token cannot prove a scope rejection, so only fixture-backed subsets are emitted")
    fun applyShouldSkipSubsetsWithoutFixtures() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read", "write")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read", "write"))))
        val partialFixtures = SecurityValueProvider(mapOf("oauth[read]" to "Bearer read-token"))

        val testCases = step("Call apply") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = partialFixtures)).toList()
        }

        assertThat(testCases.map { it.name }).containsExactly("Missing [write] scopes of oauth in security")
        assertThat(testCases.single().headers).containsExactly(AUTHORIZATION_HEADER with "Bearer read-token")
    }

    @Test
    @DisplayName("apply should return empty sequence when no scoped token is configured")
    fun applyShouldReturnEmptyWithoutFixtures() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read"))))

        val testCases = step("Call apply") { rule.apply(createTestContext(createBasicTestCase(), operation, openAPI)).toList() }

        assertThat(testCases).isEmpty()
    }

    @Test
    @DisplayName("apply should return empty sequence when no scoped schemes exist")
    @Description("Ensures rule skips generation when requirements lack scopes")
    fun applyShouldReturnEmptyWithoutScopedSchemes() {
        val openAPI = openApiWithSchemes(mapOf("api_key" to apiKeyScheme(SecurityScheme.In.HEADER)))
        val operation = Operation().security(listOf(securityRequirementOf("api_key" to emptyList())))

        val testCases = step("Call apply without scoped schemes") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = oauthFixtures)).toList()
        }

        assertThat(testCases).isEmpty()
    }

    @Test
    @DisplayName("apply should rebuild the complete AND requirement and keep the API key valid")
    @Description("Other credentials of the same requirement stay valid; credentials from the valid case are not reused")
    fun applyShouldKeepApiKeyOfSameRequirement() {
        val openAPI = openApiWithSchemes(
            mapOf("api_key" to apiKeyScheme(SecurityScheme.In.HEADER), "oauth" to oauthSchemeWithScopes("read"))
        )
        val operation = Operation().security(listOf(securityRequirementOf("api_key" to emptyList(), "oauth" to listOf("read"))))
        val fixtures = SecurityValueProvider(mapOf("api_key" to "configured-key", "oauth[]" to "Bearer no-scope-token"))
        val staleHeader = "X-Stale" with "stale"
        val validCase = createBasicTestCase(
            headers = listOf(staleHeader, API_KEY_HEADER_NAME with "old-key"),
            securityValues = SecurityValues(headers = listOf(staleHeader, API_KEY_HEADER_NAME with "old-key")),
        )

        val testCases = step("Call apply") {
            rule.apply(createTestContext(validCase, operation, openAPI, securityValueProvider = fixtures)).toList()
        }

        val expectedHeaders = listOf(API_KEY_HEADER_NAME with "configured-key", AUTHORIZATION_HEADER with "Bearer no-scope-token")
        assertThat(testCases).containsExactly(
            createBasicTestCase(
                name = "Missing [read] scopes of oauth in security",
                expectedStatusCode = 403,
                rule = InsufficientScopesAuthValidationRule::class.java.name,
                headers = expectedHeaders,
                securityValues = SecurityValues(
                    headers = expectedHeaders,
                    other = mapOf("authorizationScopes" to listOf(mapOf("name" to "oauth", "type" to "oauth2", "scopes" to emptyList<String>()))),
                ),
            )
        )
    }

    @Test
    @DisplayName("apply should drop reduced scope sets that still satisfy another OR alternative")
    @Description("With alternatives oauth[read,write] OR oauth[read], holding only 'read' is still authorized and must not expect 403")
    fun applyShouldDropCasesAuthorizedByOtherAlternative() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read", "write")))
        val operation = Operation().security(
            listOf(
                securityRequirementOf("oauth" to listOf("read", "write")),
                securityRequirementOf("oauth" to listOf("read")),
            )
        )

        val testCases = step("Call apply") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = oauthFixtures)).toList()
        }

        assertThat(testCases.map { it.name to it.headers.single().value }).containsExactly(
            "Missing [read,write] scopes of oauth in security" to "Bearer no-scope-token",
            "Missing [read] scopes of oauth in security" to "Bearer write-token",
            "Missing [read] scopes of oauth in security" to "Bearer no-scope-token",
        )
    }

    @Test
    @DisplayName("apply should skip requirements with several Authorization-header schemes")
    @Description("One Authorization header cannot carry two tokens, so an AND of OAuth2 and OpenID Connect is not representable")
    fun applyShouldSkipMultipleAuthorizationSchemes() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read"), "openid" to openIdScheme()))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read"), "openid" to listOf("email"))))
        val fixtures = SecurityValueProvider(mapOf("oauth[]" to "Bearer a", "openid[]" to "Bearer b"))

        val testCases = step("Call apply") {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)).toList()
        }

        assertThat(testCases).isEmpty()
    }

    @Test
    @DisplayName("apply should emit configured strict subset case for 17 and 183 required scopes without throwing")
    fun applyShouldHandleLargeScopeListsWithConfiguredFixture() {
        for (scopeCount in listOf(17, 183)) {
            val scopes = (0 until scopeCount).map { index -> "scope_%03d".format(index) }
            val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes(*scopes.toTypedArray())))
            val operation = Operation()
                .operationId("op_$scopeCount")
                .security(listOf(securityRequirementOf("oauth" to scopes)))
            val fixtures = SecurityValueProvider(mapOf("oauth[]" to "Bearer no-scope-token"))

            val (testCases, logs) = TestLogCapture.capture {
                rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)).toList()
            }

            assertThat(testCases).hasSize(1)
            assertThat(testCases.single().headers).containsExactly(AUTHORIZATION_HEADER with "Bearer no-scope-token")
            assertThat(testCases.single().expectedStatusCode).isEqualTo(403)
            val logLines = logs.lineSequence().filter { it.isNotBlank() }.toList()
            assertThat(logLines).hasSize(1)
            assertThat(logLines.single()).contains("op_$scopeCount").contains("matched 1 configured strict scope subset(s)")
        }
    }

    @Test
    @DisplayName("apply should return empty with a single summary log for 16+ scopes when no fixtures are configured")
    fun applyShouldAvoidLogBombWhenNoFixturesConfiguredForManyScopes() {
        val scopes = (1..20).map { "scope_$it" }
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes(*scopes.toTypedArray())))
        val operation = Operation()
            .operationId("manyScopesOp")
            .security(listOf(securityRequirementOf("oauth" to scopes)))

        val (testCases, logs) = TestLogCapture.capture {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI)).toList()
        }

        assertThat(testCases).isEmpty()
        val logLines = logs.lineSequence().filter { it.isNotBlank() }.toList()
        assertThat(logLines).hasSize(1)
        assertThat(logLines.single()).contains("Scope-negative case skipped for operation manyScopesOp").contains("oauth[]")
    }

    @Test
    @DisplayName("apply should deduplicate required scopes so duplicate entries do not treat full scope set as insufficient")
    fun applyShouldDeduplicateRequiredScopes() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read", "read"))))
        val fixtures = SecurityValueProvider(
            mapOf(
                "oauth[read]" to "Bearer read-token",
                "oauth[]" to "Bearer empty-token",
            )
        )

        val testCases = rule.apply(
            createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)
        ).toList()

        assertThat(testCases).hasSize(1)
        assertThat(testCases.single().name).isEqualTo("Missing [read] scopes of oauth in security")
        assertThat(testCases.single().headers).containsExactly(AUTHORIZATION_HEADER with "Bearer empty-token")
    }

    @Test
    @DisplayName("apply should emit cases in exact bitmask order for [write, read, admin] and ignore non-canonical keys")
    fun applyShouldEmitCasesInExactBitmaskOrderAndIgnoreNonCanonicalKeys() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("write", "read", "admin")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("write", "read", "admin"))))
        val fixtures = SecurityValueProvider(
            mapOf(
                "oauth[admin]" to "Bearer admin-token",
                "oauth[write,read]" to "Bearer non-canonical",
                "oauth[read,write]" to "Bearer read-write-token",
                "oauth[read]" to "Bearer read-token",
                "oauth[write]" to "Bearer write-token",
                "oauth[]" to "Bearer empty-token",
            )
        )

        val testCases = rule.apply(
            createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)
        ).toList()

        assertThat(testCases.map { it.name to it.headers.single().value }).containsExactly(
            "Missing [admin,read,write] scopes of oauth in security" to "Bearer empty-token",
            "Missing [admin,read] scopes of oauth in security" to "Bearer write-token",
            "Missing [admin,write] scopes of oauth in security" to "Bearer read-token",
            "Missing [admin] scopes of oauth in security" to "Bearer read-write-token",
            "Missing [read,write] scopes of oauth in security" to "Bearer admin-token",
        )
    }

    @Test
    @DisplayName("apply should handle comma-containing scope names accurately")
    fun applyShouldHandleCommaContainingScopeNames() {
        val openAPI = openApiWithSchemes(mapOf("oauth" to oauthSchemeWithScopes("read,basic", "write")))
        val operation = Operation().security(listOf(securityRequirementOf("oauth" to listOf("read,basic", "write"))))
        val fixtures = SecurityValueProvider(
            mapOf(
                "oauth[read]" to "Bearer unrelated-partial",
                "oauth[read,basic]" to "Bearer comma-scope-token",
            )
        )

        val testCases = rule.apply(
            createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)
        ).toList()

        assertThat(testCases).hasSize(1)
        assertThat(testCases.single().name).isEqualTo("Missing [write] scopes of oauth in security")
        assertThat(testCases.single().headers).containsExactly(AUTHORIZATION_HEADER with "Bearer comma-scope-token")
    }

    @Test
    @DisplayName("apply should return early with one summary log for multi-auth group with 17+ scopes")
    fun applyShouldReturnEarlyForMultiAuthGroupWithManyScopes() {
        val scopes = (1..20).map { "scope_$it" }
        val openAPI = openApiWithSchemes(
            mapOf(
                "oauth" to oauthSchemeWithScopes(*scopes.toTypedArray()),
                "openid" to openIdScheme(),
            )
        )
        val operation = Operation()
            .operationId("multiAuthManyScopes")
            .security(listOf(securityRequirementOf("oauth" to scopes, "openid" to listOf("email"))))
        val fixtures = SecurityValueProvider(mapOf("oauth[]" to "Bearer a", "openid[]" to "Bearer b"))

        val (testCases, logs) = TestLogCapture.capture {
            rule.apply(createTestContext(createBasicTestCase(), operation, openAPI, securityValueProvider = fixtures)).toList()
        }

        assertThat(testCases).isEmpty()
        val logLines = logs.lineSequence().filter { it.isNotBlank() }.toList()
        assertThat(logLines).hasSize(1)
        assertThat(logLines.single())
            .contains("Scope-negative case skipped for operation multiAuthManyScopes")
            .contains("multiple Authorization-header schemes")
    }
}
