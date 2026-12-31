package art.galushko.openapi.testgen.providers.parameter

import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.generation.TestGeneratorConfigurer
import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.logging.TestLogCapture
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.error.Outcome
import art.galushko.openapi.testgen.model.with
import art.galushko.openapi.testgen.providers.TestProviderTest
import art.galushko.openapi.testgen.rules.composed.ArrayItemSchemaValidationRule
import art.galushko.openapi.testgen.rules.schema.AboveMaxItemsArraySchemaValidationRule
import art.galushko.openapi.testgen.rules.schema.OutOfMinimumLengthStringSchemaValidationRule
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SchemaValidationRule
import com.fasterxml.jackson.databind.ObjectMapper
import io.qameta.allure.Description
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.parameters.CookieParameter
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.Parameter
import io.swagger.v3.oas.models.parameters.PathParameter
import io.swagger.v3.oas.models.parameters.QueryParameter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Feature("Parameter Schema Validation Test Provider")
class ParameterSchemaValidationTestProviderTest : TestProviderTest() {
    private val provider = ParameterSchemaValidationTestProvider(TestGeneratorConfigurer.getSchemaValidationRules())

    @Suppress("LongMethod")
    fun parameterProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Query parameter with string schema",
            QueryParameter().name("param").schema(StringSchema().minLength(3)),
            createBasicTestCase(queryParams = mapOf("param" to "valid")),
            listOf(
                createBasicTestCase(
                    name = "Invalid Query param parameter: Out Of Minimum Length String",
                    queryParams = mapOf("param" to "aa"),
                    expectedStatusCode = 400,
                    rule = OutOfMinimumLengthStringSchemaValidationRule::class.java.name,
                )
            )
        ),
        Arguments.of(
            "Path parameter with string schema",
            PathParameter().name("param").schema(StringSchema().minLength(3)),
            createBasicTestCase(pathParams = mapOf("param" to "valid")),
            listOf(
                createBasicTestCase(
                    name = "Invalid Path param parameter: Out Of Minimum Length String",
                    pathParams = mapOf("param" to "aa"),
                    expectedStatusCode = 400,
                    rule = OutOfMinimumLengthStringSchemaValidationRule::class.java.name,
                )
            )
        ),
        Arguments.of(
            "Header parameter with string schema",
            HeaderParameter().name("param").schema(StringSchema().minLength(3)),
            createBasicTestCase(headers = listOf("param" with "valid")),
            listOf(
                createBasicTestCase(
                    name = "Invalid Header param parameter: Out Of Minimum Length String",
                    headers = listOf("param" with "aa"),
                    expectedStatusCode = 400,
                    rule = OutOfMinimumLengthStringSchemaValidationRule::class.java.name,
                )
            )
        ),
        Arguments.of(
            "Cookie parameter with string schema",
            CookieParameter().name("param").schema(StringSchema().minLength(3)),
            createBasicTestCase(cookie = listOf("param" with "valid")),
            listOf(
                createBasicTestCase(
                    name = "Invalid Cookie param parameter: Out Of Minimum Length String",
                    cookie = listOf("param" with "aa"),
                    expectedStatusCode = 400,
                    rule = OutOfMinimumLengthStringSchemaValidationRule::class.java.name,
                )
            )
        ),
        Arguments.of(
            "Parameter with array schema requires several cases",
            CookieParameter().name("param")
                .schema(ArraySchema().items(StringSchema().minLength(3).maxLength(5).example("valid")).maxItems(2)),
            createBasicTestCase(cookie = listOf("param" with "valid")),
            listOf(
                createBasicTestCase(
                    name = "Invalid Cookie param parameter: Above Max Items Array",
                    cookie = listOf("param" with listOf("valid", "valid", "valid")),
                    expectedStatusCode = 400,
                    rule = AboveMaxItemsArraySchemaValidationRule::class.java.name,
                ),
                createBasicTestCase(
                    name = "Invalid Cookie param parameter: Array Item Out Of Maximum Length String",
                    cookie = listOf("param" with listOf("aaaaaa")),
                    expectedStatusCode = 400,
                    rule = ArrayItemSchemaValidationRule::class.java.name,
                ),
                createBasicTestCase(
                    name = "Invalid Cookie param parameter: Array Item Out Of Minimum Length String",
                    cookie = listOf("param" with listOf("aa")),
                    expectedStatusCode = 400,
                    rule = ArrayItemSchemaValidationRule::class.java.name,
                )
            )
        ),
        Arguments.of(
            "Parameter without schema",
            CookieParameter().name("query"),
            createBasicTestCase(cookie = listOf("param" with "valid")),
            listOf<TestCase>()
        )
    )

    @ParameterizedTest
    @MethodSource("parameterProvider")
    @DisplayName("provideTestCases should return test cases for parameter schema validation")
    @Description("Verifies that the provideTestCases method returns test cases for parameter schema validation")
    fun provideTestCasesShouldReturnTestCasesForParameterSchemaValidation(
        scenario: String,
        parameter: Parameter,
        validCase: TestCase,
        expectedTestCases: List<TestCase>,
    ) {
        when (val outcome = provider.provideTestCases(parameter, createTestContext(validCase = validCase))) {
            is Outcome.Success -> assertThat(outcome.value).`as`("Test cases are different!").isEqualTo(expectedTestCases)
            is Outcome.PartialSuccess -> assertThat(outcome.value).`as`("Test cases are different!").isEqualTo(expectedTestCases)
            is Outcome.Failure -> assertThat(expectedTestCases).isEmpty() // failure occurs only for unsupported params
        }
    }

    @Test
    @DisplayName("provideTestCases should return Failure on raw parameter with valid schema")
    @Description("Verifies that Failure outcome is returned on raw parameter type")
    fun shouldReturnFailureOnRawParameterWithValidSchema() {
        val param = Parameter().name("param").schema(StringSchema().minLength(3))
        val outcome = provider.provideTestCases(
            param,
            createTestContext(validCase = createBasicTestCase(cookie = listOf("param" with "valid"))),
        )
        assertThat(outcome).isInstanceOf(Outcome.Failure::class.java)
    }

    @Test
    @DisplayName("provideTestCases should use parameter content schema when schema is absent")
    fun shouldUseContentSchemaWhenSchemaIsAbsent() {
        val provider = ParameterSchemaValidationTestProvider(listOf(schemaTitleRule))
        val parameter = QueryParameter().name("filter")
            .content(Content().addMediaType("application/json", MediaType().schema(ObjectSchema().title("content-schema"))))
        val context = createTestContext(createBasicTestCase(queryParams = mapOf("filter" to "valid")), Operation(), OpenAPI())

        val testCases = extractOutcomeValue(provider.provideTestCases(parameter, context))

        assertThat(testCases).hasSize(1)
        assertThat(testCases.single().name).isEqualTo("Invalid Query filter parameter: Schema content-schema")
        assertThat(testCases.single().queryParams).containsEntry("filter", mapOf("source" to "content-schema"))
    }

    @Test
    @DisplayName("provideTestCases should warn and prefer schema when both schema and content are defined")
    fun shouldWarnAndPreferSchemaWhenBothSchemaAndContentAreDefined() {
        val provider = ParameterSchemaValidationTestProvider(listOf(schemaTitleRule))
        val parameter = QueryParameter().name("filter")
            .schema(ObjectSchema().title("schema-section"))
            .content(Content().addMediaType("application/json", MediaType().schema(ObjectSchema().title("content-section"))))
        val context = createTestContext(createBasicTestCase(queryParams = mapOf("filter" to "valid")), Operation(), OpenAPI())

        val (outcome, logs) = TestLogCapture.capture { provider.provideTestCases(parameter, context) }
        val testCases = extractOutcomeValue(outcome)

        assertThat(logs).contains("defines both schema and content. Content is ignored and schema is used.")
        assertThat(testCases).hasSize(1)
        assertThat(testCases.single().queryParams).containsEntry("filter", mapOf("source" to "schema-section"))
    }

    private fun extractOutcomeValue(outcome: Outcome<List<TestCase>>): List<TestCase> = when (outcome) {
        is Outcome.Success -> outcome.value
        is Outcome.PartialSuccess -> outcome.value
        is Outcome.Failure -> emptyList()
    }

    @Test
    @DisplayName("should skip transport-unsafe Invalid Pattern witnesses for headers while keeping safe ones")
    fun shouldFilterUnsafeHeaderPatternWitnesses() {
        val unsafeValues = listOf(
            " ", "\t", " a", "a ", "\ta", "a\t", "a\nb", "a\rb", "a\u0000b", "a\u007Fb", "a\u0085b",
            "a\u00A0b", "à", "\u00FF", "\u0100", "\uD83D\uDE00",
        )
        for (unsafe in unsafeValues) {
            val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule(unsafe)))
            val header = HeaderParameter().name("X-Token").schema(StringSchema().pattern("^x$"))
            val context = createTestContext(createBasicTestCase(headers = listOf("X-Token" with "x")), Operation(), OpenAPI())

            val (outcome, logs) = TestLogCapture.capture { testProvider.provideTestCases(header, context) }
            assertThat(extractOutcomeValue(outcome)).`as`("Header should skip unsafe value '$unsafe'").isEmpty()
            assertThat(logs).contains("not transport-safe for this parameter location")
        }

        val safeValues = listOf("a a", "a\ta", "!", "~", "a\"b", "a\\b", "valid-123")
        for (safe in safeValues) {
            val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule(safe)))
            val header = HeaderParameter().name("X-Token").schema(StringSchema().pattern("^x$"))
            val context = createTestContext(createBasicTestCase(headers = listOf("X-Token" with "x")), Operation(), OpenAPI())

            val cases = extractOutcomeValue(testProvider.provideTestCases(header, context))
            assertThat(cases).`as`("Header should keep safe value '$safe'").hasSize(1)
            assertThat(cases.single().headers.first { it.key == "X-Token" }.value).isEqualTo(safe)
        }
    }

    @Test
    @DisplayName("should skip route-collapsing Invalid Pattern witnesses for path parameters while keeping safe ones")
    fun shouldFilterUnsafePathPatternWitnesses() {
        val unsafeValues = listOf(
            "", ".", "..", "a/b", "a?b", "a#b", "\\", "a\\b", "{", "a{", "a{b}",
            "a\u0000b", "a\rb", "a\nb", "a\tb", "a\u001Fb", "a\u007Fb", "a\u0085b",
        )
        for (unsafe in unsafeValues) {
            val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule(unsafe)))
            val pathParam = PathParameter().name("id").schema(StringSchema().pattern("^x$"))
            val context = createTestContext(createBasicTestCase(pathParams = mapOf("id" to "x")), Operation(), OpenAPI())

            val (outcome, logs) = TestLogCapture.capture { testProvider.provideTestCases(pathParam, context) }
            assertThat(extractOutcomeValue(outcome)).`as`("Path should skip unsafe value '$unsafe'").isEmpty()
            assertThat(logs).contains("not transport-safe for this parameter location")
        }

        val safeValues = listOf("a.", "aaaa", "a-b_c", "a b", "a\"b", "à", "a}")
        for (safe in safeValues) {
            val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule(safe)))
            val pathParam = PathParameter().name("id").schema(StringSchema().pattern("^x$"))
            val context = createTestContext(createBasicTestCase(pathParams = mapOf("id" to "x")), Operation(), OpenAPI())

            val cases = extractOutcomeValue(testProvider.provideTestCases(pathParam, context))
            assertThat(cases).`as`("Path should keep safe value '$safe'").hasSize(1)
            assertThat(cases.single().pathParams["id"]).isEqualTo(safe)
        }
    }

    @Test
    @DisplayName("should skip Invalid Pattern witnesses a cookie value cannot carry while keeping safe ones")
    fun shouldFilterUnsafeCookiePatternWitnesses() {
        val unsafeValues = listOf(
            "a b", "a\tb", "a\"b", "a,b", "a;b", "a\\b",
            "a\u0000b", "a\rb", "a\nb", "a\u001Fb", "a\u007Fb", "a\u0080b", "a\u009Fb",
            "a\u00A0b", "à", "\u00FF", "\u0100", "a\u2028b", "a\u2029b", "\uD83D\uDE00",
        )
        for (unsafe in unsafeValues) {
            val (cases, logs) = patternCasesFor(CookieParameter().name("session"), unsafe)
            assertThat(cases).`as`("Cookie should skip unsafe value '$unsafe'").isEmpty()
            assertThat(logs).contains("not transport-safe for this parameter location")
        }

        for (safe in listOf("", "A", "!", "~", "a=b", "a:b", "[a]", "{a}")) {
            val (cases, _) = patternCasesFor(CookieParameter().name("session"), safe)
            assertThat(cases).`as`("Cookie should keep safe value '$safe'").hasSize(1)
            assertThat(cases.single().cookie).containsExactly("session" with safe)
        }
    }

    @Test
    @DisplayName("should skip every structured Invalid Pattern cookie because its JSON form is not a cookie value")
    fun shouldSkipStructuredCookiePatternWitnesses() {
        val structuredValues = nestedContainersOf("A") + listOf(
            listOf("A"),
            listOf("a", "B"),
            selfReferencingList("A"),
            selfReferencingMap("A"),
            deeplyNestedList("A"),
        )
        structuredValues.forEachIndexed { index, structured ->
            val (cases, logs) = patternCasesFor(CookieParameter().name("prefs"), structured)
            assertThat(cases.size).`as`("Cookie should skip structured value #$index").isEqualTo(0)
            assertThat(logs).contains("not transport-safe for this parameter location")
        }
    }

    @Test
    @DisplayName("should inspect strings nested in arrays and objects for header parameters")
    fun shouldInspectNestedContainersForHeaderTransportSafety() {
        for (nested in nestedContainersOf("à")) {
            val (cases, logs) = patternCasesFor(HeaderParameter().name("p"), nested)
            assertThat(cases).`as`("Header should skip nested unsafe value $nested").isEmpty()
            assertThat(logs).contains("not transport-safe for this parameter location")
        }
        for (nested in nestedContainersOf("A")) {
            val (cases, _) = patternCasesFor(HeaderParameter().name("p"), nested)
            assertThat(cases).`as`("Header should keep nested safe value $nested").hasSize(1)
            assertThat(cases.single().headers).containsExactly("p" with nested)
        }
    }

    @Test
    @DisplayName("should inspect strings nested in arrays for path parameters")
    fun shouldInspectNestedArraysForPathTransportSafety() {
        // JSON escapes a nested quote as \", which puts a backslash into the path.
        for (unsafe in listOf("", "..", "a/b", "a\\b", "a\"b", "{", "a{")) {
            for (nested in listOf(listOf(unsafe), listOf("A", unsafe), listOf(listOf(unsafe)))) {
                val (cases, logs) = patternCasesFor(PathParameter().name("p"), nested)
                assertThat(cases).`as`("Path should skip nested unsafe value $nested").isEmpty()
                assertThat(logs).contains("not transport-safe for this parameter location")
            }
        }
        for (nested in listOf(listOf("A"), listOf("a", "B"), listOf(listOf("A")), listOf(1, null, "A"))) {
            val (cases, _) = patternCasesFor(PathParameter().name("p"), nested)
            assertThat(cases).`as`("Path should keep nested safe value $nested").hasSize(1)
            assertThat(cases.single().pathParams).isEqualTo(mapOf("p" to nested))
        }
    }

    @Test
    @DisplayName("should skip path parameters containing an object at any depth because clients read its JSON braces as a placeholder")
    fun shouldSkipPathWitnessesContainingObjects() {
        val safeObject = mapOf("key" to "A")
        val valuesWithObjects = mapOf(
            "object" to safeObject,
            "empty object" to emptyMap<String, Any>(),
            "array of objects" to listOf(safeObject),
            "array of arrays of objects" to listOf(listOf(safeObject)),
            "object after a safe string" to listOf("A", safeObject),
            "object before a safe string" to listOf(safeObject, "A"),
            "self-referencing map" to selfReferencingMap("A"),
            "cyclic list containing a map" to mutuallyReferencingListAndMap("A"),
            "deeply nested object" to deeplyNestedList(safeObject),
        )
        for ((name, value) in valuesWithObjects) {
            val (cases, logs) = patternCasesFor(PathParameter().name("p"), value)
            assertThat(cases.size).`as`("Path should skip $name").isEqualTo(0)
            assertThat(logs).contains("not transport-safe for this parameter location")
        }
    }

    @Test
    @DisplayName("should inspect object property names of header parameters")
    fun shouldInspectObjectPropertyNamesForTransportSafety() {
        val (unsafeCases, logs) = patternCasesFor(HeaderParameter().name("X-Filter"), mapOf("clé" to "A"))
        assertThat(unsafeCases).isEmpty()
        assertThat(logs).contains("not transport-safe for this parameter location")

        val (safeCases, _) = patternCasesFor(HeaderParameter().name("X-Filter"), mapOf("key" to "A"))
        assertThat(safeCases).hasSize(1)
    }

    @Test
    @DisplayName("should inspect Jackson nodes of spec examples that surround a header witness")
    fun shouldInspectJacksonNodesForTransportSafety() {
        val header = HeaderParameter().name("X-Filter")
        for (unsafe in listOf("""{"clé": "A"}""", """{"key": "à"}""", """[{"key": ["à"]}]""")) {
            val (cases, logs) = patternCasesFor(header, listOf("A", jsonMapper.readTree(unsafe)))
            assertThat(cases).`as`("Header should skip $unsafe").isEmpty()
            assertThat(logs).contains("not transport-safe for this parameter location")
        }

        val safe = listOf("A", jsonMapper.readTree("""{"key": ["A", 1, null]}"""))
        val (safeCases, _) = patternCasesFor(header, safe)
        assertThat(safeCases).hasSize(1)
        assertThat(safeCases.single().headers).containsExactly("X-Filter" with safe)
    }

    @Test
    @DisplayName("should inspect cyclic lists and maps for transport safety without exhausting the stack")
    fun shouldInspectCyclicContainersForTransportSafety() {
        val header = HeaderParameter().name("p")
        assertKeepsCleanAndSkipsUnsafeContainer(header, "self-referencing list", ::selfReferencingList)
        assertKeepsCleanAndSkipsUnsafeContainer(header, "self-referencing map", ::selfReferencingMap)
        assertKeepsCleanAndSkipsUnsafeContainer(header, "mutually referencing list and map", ::mutuallyReferencingListAndMap)
        assertKeepsCleanAndSkipsUnsafeContainer(PathParameter().name("p"), "self-referencing list", ::selfReferencingList)
    }

    @Test
    @DisplayName("should inspect deeply nested lists for transport safety without exhausting the stack")
    fun shouldInspectDeeplyNestedListsForTransportSafety() {
        for (parameter in listOf(HeaderParameter().name("p"), PathParameter().name("p"))) {
            assertKeepsCleanAndSkipsUnsafeContainer(parameter, "deeply nested list", ::deeplyNestedList)
        }
    }

    @Test
    @DisplayName("should skip Invalid Pattern cases of every location when another path parameter makes the request path unsafe")
    fun shouldSkipPatternWitnessesWithUnsafeInheritedPathParameters() {
        val safeObject = mapOf("code" to "A")
        val unsafeInheritedValues = mapOf(
            "trailing brace" to "a{",
            "empty string" to "",
            "dot segment" to "..",
            "slash" to "a/b",
            "object" to safeObject,
            "empty object" to emptyMap<String, Any>(),
            "array of objects" to listOf(safeObject),
            "array of arrays of objects" to listOf(listOf(safeObject)),
            "array with a brace" to listOf("a{"),
            "array with a quote" to listOf("a\"b"),
            // Explicit spec examples stay Jackson nodes or byte arrays.
            "JSON object example" to jsonMapper.readTree("""{"code": "A"}"""),
            "JSON array of objects example" to jsonMapper.readTree("""[{"code": "A"}]"""),
            "JSON array with a slash example" to jsonMapper.readTree("""["a/b"]"""),
            "byte example with a slash in its Base64 form" to "???".toByteArray(),
        )
        val parameters = mapOf(
            "Query" to { QueryParameter().name("p") },
            "Path" to { PathParameter().name("p") },
            "Header" to { HeaderParameter().name("p") },
            "Cookie" to { CookieParameter().name("p") },
        )
        for ((valueName, inherited) in unsafeInheritedValues) {
            for ((location, parameter) in parameters) {
                val (cases, logs) = patternCasesFor(parameter(), "A", inheritedPathParams = mapOf("safe" to "a", "id" to inherited))
                assertThat(cases.size).`as`("$location should be skipped for inherited $valueName").isEqualTo(0)
                assertThat(logs).contains(
                    "Skipping 'Invalid $location p parameter: Invalid Pattern' because the value of path parameter 'id' " +
                        "is not transport-safe for this parameter location",
                )
            }
        }
    }

    @Test
    @DisplayName("should keep Invalid Pattern cases when every inherited path parameter is safe")
    fun shouldKeepPatternWitnessesWithSafeInheritedPathParameters() {
        val inherited = mapOf(
            "string" to "a}",
            "number" to 7,
            "array" to listOf("A"),
            "jsonArray" to jsonMapper.readTree("""["A", 1, null]"""),
            "bytes" to "abc".toByteArray(),
        )

        val (cases, _) = patternCasesFor(QueryParameter().name("q"), "à", inheritedPathParams = inherited)

        assertThat(cases).hasSize(1)
        assertThat(cases.single().queryParams).isEqualTo(mapOf("q" to "à"))
        assertThat(cases.single().pathParams).isEqualTo(inherited)
    }

    @Test
    @DisplayName("should keep a safe Invalid Pattern path witness that replaces its own unsafe baseline value")
    fun shouldKeepPathWitnessReplacingUnsafeBaseline() {
        val (cases, _) = patternCasesFor(PathParameter().name("id"), "A", inheritedPathParams = mapOf("id" to "a{"))

        assertThat(cases).hasSize(1)
        assertThat(cases.single().pathParams).isEqualTo(mapOf("id" to "A"))
    }

    @Test
    @DisplayName("should NOT filter non-pattern cases of an operation with an unsafe inherited path parameter")
    fun shouldNotFilterNonPatternRulesForUnsafeInheritedPathParameters() {
        val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule("A"), schemaTitleRule))
        val query = QueryParameter().name("q").schema(ObjectSchema().title("other-rule"))

        for (inherited in listOf("a{", mapOf("code" to "A"), listOf(mapOf("code" to "A")))) {
            val context = createTestContext(createBasicTestCase(pathParams = mapOf("id" to inherited)), Operation(), OpenAPI())

            val cases = extractOutcomeValue(testProvider.provideTestCases(query, context))

            assertThat(cases.map { it.name }).containsExactly("Invalid Query q parameter: Schema other-rule")
            assertThat(cases.single().pathParams).isEqualTo(mapOf("id" to inherited))
        }
    }

    @Test
    @DisplayName("should NOT filter unsafe cookie values produced by non-pattern rules")
    fun shouldNotFilterNonPatternRulesForCookies() {
        val testProvider = ParameterSchemaValidationTestProvider(listOf(schemaTitleRule))
        val cookie = CookieParameter().name("session").schema(ObjectSchema().title("a; b"))
        val context = createTestContext(createBasicTestCase(cookie = listOf("session" with "x")), Operation(), OpenAPI())

        val cases = extractOutcomeValue(testProvider.provideTestCases(cookie, context))

        assertThat(cases).hasSize(1)
        assertThat(cases.single().cookie).containsExactly("session" with mapOf("source" to "a; b"))
    }

    @Test
    @DisplayName("should NOT filter non-pattern rules such as Out Of Minimum Length String producing empty strings")
    fun shouldNotFilterNonPatternRules() {
        val pathParam = PathParameter().name("id").schema(StringSchema().minLength(1))
        val context = createTestContext(createBasicTestCase(pathParams = mapOf("id" to "a")), Operation(), OpenAPI())

        val cases = extractOutcomeValue(provider.provideTestCases(pathParam, context))
        assertThat(cases).hasSize(1)
        assertThat(cases.single().pathParams["id"]).isEqualTo("")
    }

    private fun patternCasesFor(
        parameter: Parameter,
        invalidValue: Any,
        inheritedPathParams: Map<String, Any> = emptyMap(),
    ): Pair<List<TestCase>, String> {
        val testProvider = ParameterSchemaValidationTestProvider(listOf(fixedPatternRule(invalidValue)))
        val context = createTestContext(createBasicTestCase(pathParams = inheritedPathParams), Operation(), OpenAPI())
        val (outcome, logs) = TestLogCapture.capture {
            testProvider.provideTestCases(parameter.schema(StringSchema().pattern("^x$")), context)
        }
        return extractOutcomeValue(outcome) to logs
    }

    private fun assertKeepsCleanAndSkipsUnsafeContainer(parameter: Parameter, name: String, containerOf: (String) -> Any) {
        val location = parameter.`in`
        val clean = containerOf("A")
        val (cleanCases, _) = patternCasesFor(parameter, clean)
        assertThat(cleanCases.size).`as`("$location should keep clean $name").isEqualTo(1)
        val case = cleanCases.single()
        val sent = if (parameter is PathParameter) case.pathParams.getValue("p") else case.headers.single().value
        // Identity check: equals, hashCode, and toString recurse endlessly on cyclic containers.
        assertThat(sent === clean).`as`("$location should carry the same $name").isTrue()

        val (unsafeCases, logs) = patternCasesFor(parameter, containerOf("a\u0000b"))
        assertThat(unsafeCases.size).`as`("$location should skip unsafe $name").isEqualTo(0)
        assertThat(logs).contains("not transport-safe for this parameter location")
    }

    // Cyclic containers hold the string between two back-references, so either traversal order meets the cycle first.
    private fun selfReferencingList(value: String): Any = mutableListOf<Any>().apply {
        add(this)
        add(value)
        add(this)
    }

    private fun selfReferencingMap(value: String): Any = linkedMapOf<String, Any>().apply {
        put("first", this)
        put("key", value)
        put("last", this)
    }

    private fun mutuallyReferencingListAndMap(value: String): Any = mutableListOf<Any>().apply {
        add(mapOf("first" to this, "key" to value, "last" to this))
    }

    private fun deeplyNestedList(value: Any): Any {
        var nested: Any = value
        repeat(5_000) { nested = listOf(nested) }
        return nested
    }

    private fun nestedContainersOf(value: String): List<Any> = listOf(
        listOf(listOf(value)),
        mapOf("key" to value),
        mapOf("safe" to "a", "count" to 1, "absent" to null, "items" to listOf(mapOf("key" to value))),
    )

    private fun fixedPatternRule(invalidValue: Any): SchemaValidationRule = object : SchemaValidationRule {
        override fun getRuleName(): String = "Invalid Pattern"

        override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> =
            sequenceOf(RuleValue(getRuleName(), invalidValue))
    }

    private val jsonMapper = ObjectMapper()

    private val schemaTitleRule = object : SchemaValidationRule {
        override fun getRuleName(): String = "schema-title"

        override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> =
            sequenceOf(
                RuleValue(
                    description = "Schema ${schema.title ?: "unknown"}",
                    value = mapOf("source" to (schema.title ?: "unknown")),
                )
            )
    }
}


