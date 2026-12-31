package art.galushko.openapi.testgen.rules.auth

import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.openapi.SecurityHelpers.applySecurityRequirementToTestCase
import art.galushko.openapi.testgen.openapi.SecurityHelpers.dedupedRequirementSets
import art.galushko.openapi.testgen.openapi.SecurityHelpers.describeSecurityRequirements
import art.galushko.openapi.testgen.openapi.SecurityHelpers.hasAnySecurity
import art.galushko.openapi.testgen.openapi.SecurityHelpers.hasScopedAuthScheme
import art.galushko.openapi.testgen.openapi.SecurityHelpers.isApiKeySecurity
import art.galushko.openapi.testgen.openapi.SecurityHelpers.isAuthSchemeWithScope
import art.galushko.openapi.testgen.openapi.SecurityHelpers.isAuthorizedByAny
import art.galushko.openapi.testgen.openapi.SecurityHelpers.otherAlternativesForTarget
import art.galushko.openapi.testgen.openapi.SecurityHelpers.requirementAlternatives
import art.galushko.openapi.testgen.openapi.SecurityHelpers.testCaseWithoutSecurityValues
import art.galushko.openapi.testgen.spi.AuthValidationRule
import art.galushko.openapi.testgen.spi.SecuritySchemeToScope
import art.galushko.openapi.testgen.testdata.SecurityValueProvider
import art.galushko.openapi.testgen.util.Consts.FORBIDDEN_CODE
import art.galushko.openapi.testgen.util.subsetSequence
import org.slf4j.LoggerFactory

/**
 * Adds valid credentials for [requirement] to a case without credentials.
 *
 * Starting without credentials keeps the ones of other OR alternatives, which the valid case may carry, out of the request.
 */
private fun TestCase.withValidCredentials(context: TestGenerationContext, requirement: List<SecuritySchemeToScope>): TestCase =
    applySecurityRequirementToTestCase(
        this,
        requirement,
        context.securityValueProvider::getValidApiKeyValue,
        context.securityValueProvider::getAuthorizationSchemaValue,
    )

/**
 * Generates negative cases where a multi-scheme requirement is only partially satisfied.
 *
 * Inputs: security requirement sets and [TestGenerationContext].
 * Output: [TestCase]s missing one or more schemes with `expectedStatusCode` 401.
 * Constraints: applies only when a requirement set contains more than one scheme and no alternative allows
 * anonymous access; a subset that still satisfies another OR alternative is not emitted.
 * Determinism: preserves requirement and subset order from `dedupedRequirementSets`/`subsetSequence`.
 * Settings: uses `validSecurityValues` via `SecurityValueProvider` and response examples via `exampleValues`.
 */
internal class MissingSecurityValuesAuthValidationRule : AuthValidationRule {
    override fun getRuleName(): String = "Missing Security Values"

    override fun decide(context: TestGenerationContext): Boolean =
        hasAnySecurity(context) && dedupedRequirementSets(context).any { it.size > 1 }

    override fun apply(context: TestGenerationContext): Sequence<TestCase> {
        val caseWithoutCredentials = testCaseWithoutSecurityValues(context)
        return dedupedRequirementSets(context)
            .asSequence()
            .filter { it.size > 1 }
            .flatMap { requirement ->
                val otherAlternatives = otherAlternativesForTarget(context, requirement)
                subsetSequence(requirement)
                    .filterNot { provided -> isAuthorizedByAny(provided, otherAlternatives) }
                    .map { provided ->
                        caseWithoutCredentials.withValidCredentials(context, provided).copy(
                            name = "Missing ${describeSecurityRequirements(requirement - provided.toSet())} security",
                            rule = MissingSecurityValuesAuthValidationRule::class.java.name,
                        )
                    }
            }
    }
}

/**
 * Generates a negative case with all security values removed.
 *
 * Inputs: operation or global security requirements and [TestGenerationContext].
 * Output: single [TestCase] with `expectedStatusCode` 401 and no security values.
 * Constraints: applies only when security is enforced (`security: [{}]` allows anonymous access and is skipped).
 * Determinism: deterministic for identical context.
 * Settings: expected response examples follow `TestGenerationSettings.exampleValues`.
 */
internal class AllSecurityMissedAuthValidationRule : AuthValidationRule {
    override fun getRuleName(): String = "All Security Missed"

    override fun decide(context: TestGenerationContext): Boolean = hasAnySecurity(context)

    override fun apply(context: TestGenerationContext): Sequence<TestCase> {
        return listOf(
            testCaseWithoutSecurityValues(context).copy(
                name = "No security values provided",
                rule = AllSecurityMissedAuthValidationRule::class.java.name,
            )
        ).asSequence()
    }
}

/**
 * Generates negative cases by supplying invalid security values for required schemes.
 *
 * Inputs: security requirement sets and [TestGenerationContext].
 * Output: [TestCase]s with invalid values and `expectedStatusCode` 401.
 * Constraints: applies only when security is enforced. Each case rebuilds the complete requirement with
 * valid values and then invalidates a subset; a case whose remaining valid credentials satisfy another OR
 * alternative is not emitted.
 * Determinism: preserves requirement and subset order from `dedupedRequirementSets`/`subsetSequence`.
 * Settings: invalid values come from `TestGenerationSettings.overrideBasicTestData`;
 * response examples follow `TestGenerationSettings.exampleValues`.
 */
internal class InvalidSecurityValuesAuthValidationRule : AuthValidationRule {
    override fun getRuleName(): String = "Invalid Security Values"

    override fun decide(context: TestGenerationContext): Boolean = hasAnySecurity(context)

    override fun apply(context: TestGenerationContext): Sequence<TestCase> {
        return dedupedRequirementSets(context)
            .asSequence()
            .flatMap { requirement ->
                val validCase = testCaseWithoutSecurityValues(context).withValidCredentials(context, requirement)
                val otherAlternatives = otherAlternativesForTarget(context, requirement)
                subsetSequence(requirement, includeCompleteSet = true)
                    .filterNot { invalidated -> isAuthorizedByAny(requirement - invalidated.toSet(), otherAlternatives) }
                    .map { invalidated ->
                        val mutated = applySecurityRequirementToTestCase(
                            validCase,
                            invalidated,
                            { context.basicTestData.invalidApiKey() },
                            { context.basicTestData.invalidAuthorizationHeader() },
                        )
                        mutated.copy(
                            name = "Invalid ${describeSecurityRequirements(invalidated)} security",
                            rule = InvalidSecurityValuesAuthValidationRule::class.java.name,
                            securityValues = mutated.securityValues.copy(other = validCase.securityValues.other),
                        )
                    }
            }
    }
}

/**
 * Generates negative cases with missing OAuth2/OpenID scopes (403 Forbidden).
 *
 * Inputs: scoped security requirement groups and [TestGenerationContext].
 * Output: [TestCase]s with reduced scope sets and `expectedStatusCode` 403.
 * Constraints: applies only when a requirement group contains scoped auth schemes and security is enforced.
 * A case is emitted only when a scoped credential fixture (`validSecurityValues["<scheme>[<scopes>]"]`)
 * exists for the reduced scope set and the group carries a single Authorization-header scheme, because a
 * placeholder token cannot demonstrate a scope rejection. Cases whose reduced scopes still satisfy another
 * OR alternative are not emitted.
 * Determinism: preserves requirement order and ascending bitmask subset order for configured fixtures.
 * Settings: uses `validSecurityValues` via `SecurityValueProvider`; response examples follow `exampleValues`.
 */
internal class InsufficientScopesAuthValidationRule : AuthValidationRule {
    override fun getRuleName(): String = "Insufficient Scopes"

    override fun decide(context: TestGenerationContext): Boolean = requiresScopes(context)

    override fun apply(context: TestGenerationContext): Sequence<TestCase> =
        requirementAlternatives(context)
            .asSequence()
            .filter(::hasScopedAuthScheme)
            .flatMap { group -> generateTestCasesForGroup(group, context) }

    private fun generateTestCasesForGroup(group: List<SecuritySchemeToScope>, context: TestGenerationContext): List<TestCase> {
        val operationId = context.operation.operationId ?: "unknown"
        if (!hasSingleAuthorizationScheme(group)) {
            log.info(
                "Scope-negative case skipped for operation {}: requirement group has multiple Authorization-header schemes {}",
                operationId,
                group.filterNot(::isApiKeySecurity).map { it.name },
            )
            return emptyList()
        }

        val scopedScheme = group.single(::isAuthSchemeWithScope)
        val requiredScopes = scopedScheme.scopes.distinct()
        val configuredSubsets = context.securityValueProvider.findMatchingStrictScopeSubsets(scopedScheme, requiredScopes)
        if (configuredSubsets.isEmpty()) {
            log.info(
                "Scope-negative case skipped for operation {}: configure testGenerationSettings.validSecurityValues " +
                    "for scheme '{}' (e.g. '{}') with a token holding a strict subset of {} required scopes",
                operationId,
                scopedScheme.name,
                SecurityValueProvider.scopedKey(scopedScheme.name, emptyList()),
                requiredScopes.size,
            )
            return emptyList()
        }
        // 2^32 already exceeds any list size, so the shift does not have to go further
        val strictSubsetCount = (1L shl requiredScopes.size.coerceAtMost(Int.SIZE_BITS)) - 1
        if (configuredSubsets.size < strictSubsetCount) {
            log.info(
                "Scope-negative case skipped for operation {}: matched {} configured strict scope subset(s) " +
                    "for scheme '{}' out of {} required scopes; configure additional '{}[<scopes>]' fixtures in " +
                    "testGenerationSettings.validSecurityValues to cover more subsets",
                operationId,
                configuredSubsets.size,
                scopedScheme.name,
                requiredScopes.size,
                scopedScheme.name,
            )
        }

        return configuredSubsets.mapNotNull { scopes ->
            val missingScopes = (requiredScopes - scopes.toSet()).sorted().joinToString(",")
            forbiddenCase(context, group, scopedScheme, scopes)?.copy(
                name = "Missing [$missingScopes] scopes of ${scopedScheme.name} in security",
                rule = InsufficientScopesAuthValidationRule::class.java.name,
            )
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(InsufficientScopesAuthValidationRule::class.java)
    }
}

/**
 * Generates negative cases with invalid OAuth2/OpenID scopes (403 Forbidden).
 *
 * Inputs: scoped security requirement groups and [TestGenerationContext].
 * Output: [TestCase]s with invalid scope values and `expectedStatusCode` 403.
 * Constraints: applies only when scoped auth schemes are present and security is enforced. A case is
 * emitted only when a credential fixture for the invalid scope (`validSecurityValues["<scheme>[<invalidScope>]"]`)
 * exists and the group carries a single Authorization-header scheme. The complete requirement is rebuilt
 * with valid values before the scope is replaced, so credentials of other OR alternatives never leak in.
 * Determinism: preserves requirement order from the OpenAPI spec.
 * Settings: invalid scope values come from `TestGenerationSettings.overrideBasicTestData`;
 * response examples follow `TestGenerationSettings.exampleValues`.
 */
internal class IncorrectScopesAuthValidationRule : AuthValidationRule {
    override fun getRuleName(): String = "Incorrect Scopes"

    override fun decide(context: TestGenerationContext): Boolean = requiresScopes(context)

    override fun apply(context: TestGenerationContext): Sequence<TestCase> =
        requirementAlternatives(context)
            .asSequence()
            .flatMap { group -> group.filter(::isAuthSchemeWithScope).mapNotNull { invalidScopeCase(context, group, it) } }

    private fun invalidScopeCase(
        context: TestGenerationContext,
        group: List<SecuritySchemeToScope>,
        scopedScheme: SecuritySchemeToScope,
    ): TestCase? {
        val invalidScopes = listOf(context.basicTestData.invalidSecurityScope())
        if (invalidScopes.containsAll(scopedScheme.scopes)) return null
        if (!hasSingleAuthorizationScheme(group) || !context.securityValueProvider.hasScopedCredential(scopedScheme.copy(scopes = invalidScopes))) {
            log.info(
                "Scope-negative case skipped for operation {}: configure testGenerationSettings.validSecurityValues {} " +
                    "with a token holding exactly those scopes",
                context.operation.operationId ?: "unknown",
                listOf(SecurityValueProvider.scopedKey(scopedScheme.name, invalidScopes)),
            )
            return null
        }
        return forbiddenCase(context, group, scopedScheme, invalidScopes)?.copy(
            name = "${scopedScheme.name} security scheme has invalid scope",
            rule = IncorrectScopesAuthValidationRule::class.java.name,
        )
    }

    private companion object {
        private val log = LoggerFactory.getLogger(IncorrectScopesAuthValidationRule::class.java)
    }
}

private fun requiresScopes(context: TestGenerationContext): Boolean =
    hasAnySecurity(context) && requirementAlternatives(context).any(::hasScopedAuthScheme)

/** A single Authorization-header scheme per requirement is needed for a scoped fixture to be sent verbatim. */
private fun hasSingleAuthorizationScheme(group: List<SecuritySchemeToScope>): Boolean =
    group.count { !isApiKeySecurity(it) } == 1

/**
 * Builds a case with valid credentials for [group], except that the token of [scopedScheme] holds [heldScopes].
 * Returns `null` when these credentials still satisfy another alternative.
 */
private fun forbiddenCase(
    context: TestGenerationContext,
    group: List<SecuritySchemeToScope>,
    scopedScheme: SecuritySchemeToScope,
    heldScopes: List<String>,
): TestCase? {
    val credentials = group.map { if (it == scopedScheme) it.copy(scopes = heldScopes) else it }
    if (isAuthorizedByAny(credentials, otherAlternativesForTarget(context, group))) return null
    return testCaseWithoutSecurityValues(context, FORBIDDEN_CODE).withValidCredentials(context, credentials)
}
