package art.galushko.openapi.testgen.generation

import art.galushko.openapi.testgen.generation.TestGeneratorConfigurer.DEFAULT_MAX_SCHEMA_COMBINATIONS
import art.galushko.openapi.testgen.generation.TestGeneratorConfigurer.DEFAULT_MAX_SCHEMA_DEPTH
import art.galushko.openapi.testgen.config.ResponseAssertion
import art.galushko.openapi.testgen.generation.budget.TestCaseBudgetValidator
import art.galushko.openapi.testgen.generation.orchestration.AggregatedResult
import art.galushko.openapi.testgen.generation.orchestration.OutcomeAggregator
import art.galushko.openapi.testgen.generation.orchestration.ProviderOrchestrator
import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.model.error.BudgetExceededException
import art.galushko.openapi.testgen.model.error.ErrorContext
import art.galushko.openapi.testgen.model.error.GenerationError
import art.galushko.openapi.testgen.model.error.Outcome
import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGenerator
import art.galushko.openapi.testgen.example.openapi.SchemaMerger
import art.galushko.openapi.testgen.example.response.ResponseExampleExtractor
import art.galushko.openapi.testgen.example.util.CombinationBudget
import art.galushko.openapi.testgen.testdata.BasicTestDataProvider
import art.galushko.openapi.testgen.testdata.SecurityValueProvider
import art.galushko.openapi.testgen.testdata.ValidCaseBuilder
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation

internal data class DefaultTestSuiteGeneratorComponents(
    val providerOrchestrator: ProviderOrchestrator,
    val outcomeAggregator: OutcomeAggregator,
    val budgetValidator: TestCaseBudgetValidator,
    val securityValueProvider: SecurityValueProvider,
    val basicTestDataProvider: BasicTestDataProvider,
    val schemaExampleValueGenerator: SchemaExampleValueGenerator,
    val responseExampleExtractor: ResponseExampleExtractor,
    val schemaMerger: SchemaMerger,
)

/**
 * Default implementation of [TestSuiteGenerator].
 *
 * This class orchestrates test suite generation by delegating to focused components:
 * - [ValidCaseBuilder] for creating baseline test cases
 * - [ProviderOrchestrator] for executing test case providers
 * - [OutcomeAggregator] for aggregating provider results
 * - [TestCaseBudgetValidator] for enforcing test case limits
 *
 * @param components pre-wired components used by this generator (wired by [TestGeneratorConfigurer])
 * @param maxSchemaDepth maximum depth for schema validation traversal
 * @param maxSchemaCombinations maximum schema combinations per parameter/property (prevents combinatorial explosion)
 * @param includeValidCase include baseline valid case in output suites when enabled
 * @param responseAssertion response assertion policy; `EXACT` marks expected bodies as assertions
 */
internal class DefaultTestSuiteGenerator(
    private val components: DefaultTestSuiteGeneratorComponents,
    private val maxSchemaDepth: Int = DEFAULT_MAX_SCHEMA_DEPTH,
    private val maxSchemaCombinations: Int = DEFAULT_MAX_SCHEMA_COMBINATIONS,
    private val includeValidCase: Boolean = false,
    private val responseAssertion: ResponseAssertion = ResponseAssertion.STATUS,
) : TestSuiteGenerator {

    override fun generateTestSuite(openAPI: OpenAPI, path: String, method: String, operation: Operation): Outcome<TestSuite> {
        val operationName = operation.operationId.takeUnless { it.isNullOrBlank() } ?: "${method.lowercase()} $path"

        val operationContext = ErrorContext.Operation(
            path = path,
            method = method,
            operationId = operation.operationId,
        )
        val combinationBudget = CombinationBudget(
            limit = maxSchemaCombinations,
            errorContext = operationContext,
        )

        // 1. Build valid case baseline
        val validCaseBuilder = ValidCaseBuilder(
            path = path,
            method = method,
            operation = operation,
            openAPI = openAPI,
            securityValueProvider = components.securityValueProvider,
            schemaExampleValueGenerator = components.schemaExampleValueGenerator,
            responseExampleExtractor = components.responseExampleExtractor,
            schemaMerger = components.schemaMerger,
        )
        val validTest = when (val validTestOutcome = validCaseBuilder.generateValidCase()) {
            is Outcome.Success -> validTestOutcome.value
            is Outcome.Failure -> return Outcome.Failure(validTestOutcome.errors)
            is Outcome.PartialSuccess -> return Outcome.Failure(validTestOutcome.errors)
        }

        // 2. Create context for providers
        val context: TestGenerationContext = DefaultTestGenerationContext(
            openAPI = openAPI,
            operation = operation,
            validCase = validTest,
            basicTestData = components.basicTestDataProvider,
            securityValueProvider = components.securityValueProvider,
            schemaExampleValueGenerator = components.schemaExampleValueGenerator,
            responseExampleExtractor = components.responseExampleExtractor,
            schemaMerger = components.schemaMerger,
            maxDepth = maxSchemaDepth,
            combinationBudget = combinationBudget,
        )

        // 3. Execute providers and aggregate results inside the operation-level error boundary
        val aggregated = components.outcomeAggregator.createEmptyResult()
        val budgetError = runProviders(operation, context, aggregated, operationContext)
        if (budgetError != null) {
            return Outcome.Failure(aggregated.errors + budgetError)
        }

        // 4. Normalize identity (dedupe, unique names), apply response policy, build final outcome
        val deduped = TestCaseIdentity.normalize(aggregated.testCases)
        val normalized = if (responseAssertion == ResponseAssertion.EXACT) {
            deduped.map(::applyResponseAssertion)
        } else {
            deduped
        }
        aggregated.testCases.clear()
        aggregated.testCases.addAll(normalized)
        return components.outcomeAggregator.buildOutcome(
            path = path,
            method = method,
            operationName = operationName,
            aggregated = aggregated,
            validCase = if (includeValidCase) applyResponseAssertion(validTest.copy(needToComplete = true)) else null,
        )
    }

    private fun applyResponseAssertion(testCase: TestCase): TestCase =
        if (responseAssertion == ResponseAssertion.EXACT && testCase.expectedBody != null) {
            testCase.copy(expectedBodyKind = ExpectedBodyKind.ASSERTION)
        } else {
            testCase
        }

    /**
     * Runs every provider, enforcing the per-operation test case budget after each one.
     *
     * @return a structured error when the budget is exceeded (the operation is reported as failed and later
     *   operations continue according to the configured error mode), or null when all providers finished
     */
    private fun runProviders(
        operation: Operation,
        context: TestGenerationContext,
        aggregated: AggregatedResult,
        operationContext: ErrorContext.Operation,
    ): GenerationError? {
        try {
            for (providerResult in components.providerOrchestrator.executeProviders(operation, context)) {
                components.outcomeAggregator.addProviderResult(aggregated, providerResult)
                components.budgetValidator.validateCount(aggregated.testCases.size, operationContext)
            }
            if (includeValidCase) {
                components.budgetValidator.validateCount(aggregated.testCases.size + 1, operationContext)
            }
        } catch (e: BudgetExceededException) {
            return GenerationError(
                providerClass = DefaultTestSuiteGenerator::class.java.name,
                message = e.message ?: "Budget exceeded",
                context = operationContext,
                exceptionText = null,
            )
        }
        return null
    }
}
