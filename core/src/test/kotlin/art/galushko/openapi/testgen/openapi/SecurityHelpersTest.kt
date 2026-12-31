package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.generation.step
import art.galushko.openapi.testgen.model.SecurityValues
import art.galushko.openapi.testgen.model.with
import art.galushko.openapi.testgen.openapi.SecurityHelpers.getSecurityRequirementSchemas
import art.galushko.openapi.testgen.openapi.SecurityHelpers.reduceAuthorizationHeaderSecuritySchemesDuplication
import art.galushko.openapi.testgen.openapi.SecurityHelpers.testCaseWithoutSecurityValues
import art.galushko.openapi.testgen.spi.SecuritySchemeToScope
import art.galushko.openapi.testgen.util.getSubsetsOfValues
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.SoftAssertions.assertSoftly
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@Epic("Test utils validation")
@Feature("Validation of Security Helpers")
class SecurityHelpersTest {

    @Test
    @DisplayName("getSecurityRequirementSchemas(security, openAPI) maps names to schemes")
    fun getSecurityRequirementSchemas_mapsNamesToSchemes() {
        val apiKey = SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key")
        val bearer = SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
        val openAPI = OpenAPI().components(Components().addSecuritySchemes("api_key", apiKey).addSecuritySchemes("bearer", bearer))
        val security = listOf(SecurityRequirement().addList("api_key").addList("bearer"))

        val mapped = step("Act: map known schemes") { getSecurityRequirementSchemas(security, openAPI) }
        assertThat(mapped).hasSize(1)
        assertThat(mapped.first().map { it.name }).containsExactlyInAnyOrder("api_key", "bearer")
    }

    @Test
    @DisplayName("getSecurityRequirementSchemas(security, openAPI) throws for unknown schemes")
    fun getSecurityRequirementSchemas_throwsOnUnknown() {
        // Ensure securitySchemes map is non-null to exercise unknown-scheme path instead of NPE
        val openAPI = OpenAPI().components(Components().addSecuritySchemes("dummy", SecurityScheme()))
        val unknownSecurity = listOf(SecurityRequirement().addList("unknown"))

        assertThatThrownBy { getSecurityRequirementSchemas(unknownSecurity, openAPI) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Unknown security schemes")
    }

    @Test
    @DisplayName("getSecurityRequirementSchemas(security, openAPI) throws for unknown schemes when components are absent")
    fun getSecurityRequirementSchemas_throwsOnUnknownWithoutComponents() {
        val unknownSecurity = listOf(SecurityRequirement().addList("unknown"))

        assertThatThrownBy { getSecurityRequirementSchemas(unknownSecurity, OpenAPI()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Unknown security schemes: [unknown]")
    }

    @Test
    @DisplayName("getSecurityRequirementSchemas(security, openAPI) names every unknown scheme once")
    fun getSecurityRequirementSchemas_namesAllUnknownSchemes() {
        val openAPI = OpenAPI().components(Components().addSecuritySchemes("known", SecurityScheme()))
        val security = listOf(
            SecurityRequirement().addList("first").addList("known"),
            SecurityRequirement().addList("second").addList("first"),
        )

        assertThatThrownBy { getSecurityRequirementSchemas(security, openAPI) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unknown security schemes: [first, second]")
    }

    @Test
    @DisplayName("getSecurityRequirementSchemas(operation, openAPI) returns empty when none defined")
    fun getSecurityRequirementSchemas_operationVariant_empty() {
        val result = step("Act: no op or root security") { getSecurityRequirementSchemas(Operation(), OpenAPI()) }
        assertThat(result).isEmpty()
    }

    @Test
    @DisplayName("getSecurityRequirementSchemas(operation, openAPI) resolves operation-level entries")
    fun getSecurityRequirementSchemas_operationVariant_maps() {
        val apiKey = SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key")
        val openAPI = OpenAPI().components(Components().addSecuritySchemes("api_key", apiKey))
        val operation = Operation().security(listOf(SecurityRequirement().addList("api_key")))

        val mapped = step("Act: map op security") { getSecurityRequirementSchemas(operation, openAPI) }
        assertThat(mapped).hasSize(1)
        assertThat(mapped.first().map { it.name }).containsExactly("api_key")
    }

    @Test
    @DisplayName("reduceAuthorizationHeaderSecuritySchemesDuplication dedups identical groups by treating non-APIKEY as Authorization")
    fun reduceAuthorizationHeaderSecuritySchemesDuplication_dedupsAuthorizationGroups() {
        val apiKey = SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key")
        val oauth = SecurityScheme().type(SecurityScheme.Type.OAUTH2)
        val bearer = SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
        val group = listOf(
            SecuritySchemeToScope(apiKey, "api_key", emptyList()),
            SecuritySchemeToScope(oauth, "oauth", emptyList()),
            SecuritySchemeToScope(bearer, "bearer", emptyList())
        )
        val input = listOf(group, group)

        val reduced = step("Act: reduce duplicates") { reduceAuthorizationHeaderSecuritySchemesDuplication(input) }
        assertThat(reduced).hasSize(1)
        assertThat(reduced.first().map { it.name }).containsExactlyInAnyOrder("api_key", "oauth")
    }

    @Test
    @DisplayName("reduceAuthorizationHeaderSecuritySchemesDuplication considers API key name in distinctness")
    fun reduceAuthorizationHeaderSecuritySchemesDuplication_distinctByApiKeyName() {
        val k1 = SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key")
        val k2 = SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-OTHER")
        val oauth = SecurityScheme().type(SecurityScheme.Type.OAUTH2)
        val group1 = listOf(SecuritySchemeToScope(k1, "api_key", emptyList()), SecuritySchemeToScope(oauth, "oauth", emptyList()))
        val group2 = listOf(SecuritySchemeToScope(k1, "api_key", emptyList()), SecuritySchemeToScope(oauth, "oauth", emptyList()))
        val group3 = listOf(SecuritySchemeToScope(k2, "api_key2", emptyList()), SecuritySchemeToScope(oauth, "oauth", emptyList()))

        val reduced = step("Act: reduce with different API key names") { reduceAuthorizationHeaderSecuritySchemesDuplication(listOf(group1, group2, group3)) }
        assertThat(reduced).hasSize(2)
    }

    @Test
    @DisplayName("getSubsetsOfValues returns all non-empty subsets in stable order for two security elements")
    fun securitySchemeCombination_subsetsStableOrder_twoElements() {
        val e1 = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList(),
        )
        val e2 = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            emptyList(),
        )

        val subsets = step("Act: generate subsets") { getSubsetsOfValues(listOf(e1, e2), includeCompleteSet = true).toList() }
        assertThat(subsets).hasSize(3)
        assertThat(subsets[0]).containsExactly(e1)
        assertThat(subsets[1]).containsExactly(e2)
        assertThat(subsets[2]).containsExactly(e1, e2)
    }

    @Test
    @DisplayName("testCaseName formats API key only")
    fun describeSecurityRequirements_apiKeyOnly() {
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList(),
        )
        assertThat(SecurityHelpers.describeSecurityRequirements(listOf(apiKey))).isEqualTo("X-API-Key API key")
    }

    @Test
    @DisplayName("testCaseName formats Authorization header for non-APIKEY")
    fun describeSecurityRequirements_authorizationOnly() {
        val oauth = SecuritySchemeToScope(SecurityScheme().type(SecurityScheme.Type.OAUTH2), "oauth", emptyList())
        assertThat(SecurityHelpers.describeSecurityRequirements(listOf(oauth))).isEqualTo("Authorization header")
    }

    @Test
    @DisplayName("testCaseName formats mixed API key and Authorization header")
    fun describeSecurityRequirements_mixed() {
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList(),
        )
        val oauth = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            emptyList(),
        )
        assertThat(SecurityHelpers.describeSecurityRequirements(listOf(apiKey, oauth))).isEqualTo("X-API-Key API key and Authorization header")
    }

    @Test
    @DisplayName("testCaseWithoutSecurityValues sets 401 and removes only security-bearing entries")
    fun testCaseWithoutSecurityValues_removesSecurityAndSets401() {
        val case = createBasicTestCase(
            headers = listOf("authorization" with "Bearer valid", "X-Other" with "v"),
            cookie = listOf("X-API-Key" with "valid"),
            queryParams = mapOf("X-API-Key" to "valid", "other" to "v"),
            securityValues = SecurityValues(
                headers = listOf("authorization" with "Bearer valid"),
                cookie = listOf("X-API-Key" with "valid"),
                queryParams = mapOf("X-API-Key" to "valid")
            )
        )
        val result = step("Act: strip security values") { testCaseWithoutSecurityValues(createTestContext(case, Operation(), OpenAPI())) }

        assertSoftly { softly ->
            softly.assertThat(result.expectedStatusCode).isEqualTo(401)
            softly.assertThat(result.headers.map { it.key.lowercase() }).doesNotContain("authorization").contains("x-other")
            softly.assertThat(result.cookie.map { it.key }).doesNotContain("X-API-Key")
            softly.assertThat(result.queryParams.keys).doesNotContain("X-API-Key").contains("other")
            softly.assertThat(result.securityValues.headers).isEmpty()
        }
    }

    @Test
    @DisplayName("buildAuthorizationScopes returns OAuth2 with scopes metadata")
    fun buildAuthorizationScopes_oauth2WithScopes() {
        val oauth = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            listOf("read", "write")
        )

        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(listOf(oauth)) }

        assertThat(result).isNotNull
        assertThat(result).hasSize(1)
        assertThat(result!![0]).isEqualTo(
            mapOf(
                "name" to "oauth",
                "type" to "oauth2",
                "scopes" to listOf("read", "write")
            )
        )
    }

    @Test
    @DisplayName("buildAuthorizationScopes returns OpenID Connect with empty scopes")
    fun buildAuthorizationScopes_openIdWithEmptyScopes() {
        val openid = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OPENIDCONNECT),
            "openid",
            emptyList()
        )

        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(listOf(openid)) }

        assertThat(result).isNotNull
        assertThat(result).hasSize(1)
        assertThat(result!![0]).isEqualTo(
            mapOf(
                "name" to "openid",
                "type" to "openidconnect",
                "scopes" to emptyList<String>()
            )
        )
    }

    @Test
    @DisplayName("buildAuthorizationScopes sorts entries by name")
    fun buildAuthorizationScopes_sortedByName() {
        val zulu = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "zulu_oauth",
            listOf("write")
        )
        val alpha = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OPENIDCONNECT),
            "alpha_openid",
            listOf("profile")
        )

        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(listOf(zulu, alpha)) }

        assertThat(result).isNotNull
        assertThat(result).hasSize(2)
        assertThat(result!![0]["name"]).isEqualTo("alpha_openid")
        assertThat(result[1]["name"]).isEqualTo("zulu_oauth")
    }

    @Test
    @DisplayName("buildAuthorizationScopes returns null for API key only")
    fun buildAuthorizationScopes_apiKeyOnly() {
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList()
        )

        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(listOf(apiKey)) }

        assertThat(result).isNull()
    }

    @Test
    @DisplayName("buildAuthorizationScopes returns null for empty requirements list")
    fun buildAuthorizationScopes_emptyRequirements() {
        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(emptyList()) }

        assertThat(result).isNull()
    }

    @Test
    @DisplayName("buildAuthorizationScopes includes only OAuth2/OpenID when mixed with API key")
    fun buildAuthorizationScopes_mixedOauthAndApiKey() {
        val oauth = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            listOf("read")
        )
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList()
        )

        val result = step("Act: build authorization scopes") { SecurityHelpers.buildAuthorizationScopes(listOf(oauth, apiKey)) }

        assertThat(result).isNotNull
        assertThat(result).hasSize(1)
        assertThat(result!![0]["name"]).isEqualTo("oauth")
    }

    @Test
    @DisplayName("applySecurityRequirementToTestCase populates authorizationScopes in other for OAuth2")
    fun applySecurityRequirementToTestCase_populatesAuthorizationScopes() {
        val oauth = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            listOf("read", "write")
        )
        val testCase = createBasicTestCase()

        val result = step("Act: apply security requirement") {
            SecurityHelpers.applySecurityRequirementToTestCase(
                testCase,
                listOf(oauth),
                { "<valid_api_key>" },
                { "<oauth:[read,write]>" }
            )
        }

        assertThat(result.securityValues.other).containsKey(SecurityHelpers.AUTHORIZATION_SCOPES_KEY)
        @Suppress("UNCHECKED_CAST")
        val scopes = result.securityValues.other[SecurityHelpers.AUTHORIZATION_SCOPES_KEY] as List<Map<String, Any>>
        assertThat(scopes).hasSize(1)
        assertThat(scopes[0]).isEqualTo(
            mapOf(
                "name" to "oauth",
                "type" to "oauth2",
                "scopes" to listOf("read", "write")
            )
        )
    }

    @Test
    @DisplayName("applySecurityRequirementToTestCase replaces authorizationScopes when already present")
    fun applySecurityRequirementToTestCase_replacesAuthorizationScopes() {
        val oauth = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.OAUTH2),
            "oauth",
            listOf("read")
        )
        val existingScopes = listOf(
            mapOf(
                "name" to "oauth",
                "type" to "oauth2",
                "scopes" to listOf("legacy")
            )
        )
        val testCase = createBasicTestCase(
            securityValues = SecurityValues(
                other = mapOf(
                    SecurityHelpers.AUTHORIZATION_SCOPES_KEY to existingScopes,
                    "note" to "keep"
                )
            )
        )

        val result = step("Act: apply security requirement") {
            SecurityHelpers.applySecurityRequirementToTestCase(
                testCase,
                listOf(oauth),
                { "<valid_api_key>" },
                { "<oauth:[read]>" }
            )
        }

        assertThat(result.securityValues.other).containsKey(SecurityHelpers.AUTHORIZATION_SCOPES_KEY)
        assertThat(result.securityValues.other).containsEntry("note", "keep")
        @Suppress("UNCHECKED_CAST")
        val scopes = result.securityValues.other[SecurityHelpers.AUTHORIZATION_SCOPES_KEY] as List<Map<String, Any>>
        assertThat(scopes).hasSize(1)
        assertThat(scopes[0]).isEqualTo(
            mapOf(
                "name" to "oauth",
                "type" to "oauth2",
                "scopes" to listOf("read")
            )
        )
    }

    @Test
    @DisplayName("applySecurityRequirementToTestCase removes authorizationScopes for API key only")
    fun applySecurityRequirementToTestCase_removesAuthorizationScopesForApiKeyOnly() {
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name("X-API-Key"),
            "api_key",
            emptyList()
        )
        val testCase = createBasicTestCase(
            securityValues = SecurityValues(
                other = mapOf(
                    SecurityHelpers.AUTHORIZATION_SCOPES_KEY to listOf(
                        mapOf(
                            "name" to "oauth",
                            "type" to "oauth2",
                            "scopes" to listOf("read")
                        )
                    ),
                    "note" to "keep"
                )
            )
        )

        val result = step("Act: apply security requirement") {
            SecurityHelpers.applySecurityRequirementToTestCase(
                testCase,
                listOf(apiKey),
                { "<valid_api_key>" },
                { "<oauth:[]>" }
            )
        }

        assertThat(result.securityValues.other).doesNotContainKey(SecurityHelpers.AUTHORIZATION_SCOPES_KEY)
        assertThat(result.securityValues.other).containsEntry("note", "keep")
    }

    @Test
    @DisplayName("applySecurityRequirementToTestCase throws for API-KEY scheme with missing or blank name")
    fun applySecurityRequirementToTestCase_throwsForMissingOrBlankApiKeyName() {
        for (invalidName in listOf(null, "", "   ")) {
            val apiKey = SecuritySchemeToScope(
                SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(SecurityScheme.In.HEADER).name(invalidName),
                "api_key",
                emptyList(),
            )

            assertThatThrownBy {
                SecurityHelpers.applySecurityRequirementToTestCase(
                    createBasicTestCase(),
                    listOf(apiKey),
                    { "<valid_api_key>" },
                    { "<auth>" },
                )
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("API-KEY security scheme 'api_key' is missing a valid 'name' field")
        }
    }

    @Test
    @DisplayName("applySecurityRequirementToTestCase throws for API-KEY scheme with unsupported location")
    fun applySecurityRequirementToTestCase_throwsForUnsupportedApiKeyLocation() {
        val apiKey = SecuritySchemeToScope(
            SecurityScheme().type(SecurityScheme.Type.APIKEY).`in`(null).name("X-API-Key"),
            "api_key",
            emptyList(),
        )

        assertThatThrownBy {
            SecurityHelpers.applySecurityRequirementToTestCase(
                createBasicTestCase(),
                listOf(apiKey),
                { "<valid_api_key>" },
                { "<auth>" },
            )
        }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Unsupported API-KEY security scheme location 'null' for scheme 'api_key'")
    }
}


