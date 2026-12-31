package art.galushko.openapi.testgen.pattern.support

import art.galushko.openapi.testgen.config.TestGenerationEngine
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptions
import art.galushko.openapi.testgen.config.TestGenerationSettings
import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.model.error.GenerationReport
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@Epic("Test Data Generation")
@Feature("Pattern Parameter Transport Safety")
class PatternParameterTransportIntegrationTest {

    @Test
    @DisplayName("should produce HTTP-safe header and path negative witnesses and skip unsafe ones")
    fun shouldPreserveTransportAndRouteValidityForHeaderAndPathParameters(@TempDir tempDir: Path) {
        val suite = generateSuite(tempDir, TRANSPORT_SPEC)
        val patternCasesByName = suite.testCases
            .filter { it.rule == InvalidPatternSchemaValidationRule::class.java.name }
            .associateBy { it.name }

        // Header ^\S+$: witness "a a" survives HTTP OWS trimming and violates ^\S+$
        val nonSpaceHeaderCase = patternCasesByName["Invalid Header X-Non-Space parameter: Invalid Pattern"]
        assertThat(nonSpaceHeaderCase).isNotNull()
        assertThat(nonSpaceHeaderCase!!.headers.first { it.key == "X-Non-Space" }.value).isEqualTo("a a")

        // Header ^[ -~]*$: only non-ASCII violates it, and clients may send 'à' as '?', which matches -> skipped
        assertThat(patternCasesByName).doesNotContainKey("Invalid Header X-Ascii-Only parameter: Invalid Pattern")

        // Header ^[^Ā]*$: only non-ASCII 'Ā' violates pattern -> skipped for HTTP header transport
        assertThat(patternCasesByName).doesNotContainKey("Invalid Header X-No-Macron parameter: Invalid Pattern")

        // Path ^[^.]+$: witness "a." avoids URI dot-segment collapse ("." / "..")
        val noDotPathCase = patternCasesByName["Invalid Path noDotId parameter: Invalid Pattern"]
        assertThat(noDotPathCase).isNotNull()
        assertThat(noDotPathCase!!.pathParams["noDotId"]).isEqualTo("a.")

        // Path ^[^\\]*$: '\' travels as %5C, which servers reject before routing -> skipped
        assertThat(patternCasesByName).doesNotContainKey("Invalid Path noBackslashId parameter: Invalid Pattern")

        // Path ^.{1,3}$ with maxLength=3: only empty string "" is transport-safe -> skipped for path route validity
        assertThat(patternCasesByName).doesNotContainKey("Invalid Path boundedDotId parameter: Invalid Pattern")

        // Path ^.{1,3}$ unbounded: witness "aaaa" is route-safe and violates ^.{1,3}$
        val unboundedDotPathCase = patternCasesByName["Invalid Path unboundedDotId parameter: Invalid Pattern"]
        assertThat(unboundedDotPathCase).isNotNull()
        assertThat(unboundedDotPathCase!!.pathParams["unboundedDotId"]).isEqualTo("aaaa")
    }

    @Test
    @DisplayName("should keep only cookie negative witnesses that survive cookie transport")
    fun shouldPreserveTransportValidityForCookieParameters(@TempDir tempDir: Path) {
        val suite = generateSuite(tempDir, COOKIE_SPEC)
        val patternCookies = suite.testCases
            .filter { it.name.startsWith("Invalid Cookie ") && it.name.endsWith("Invalid Pattern") }
            .associate { case ->
                val cookieName = case.name.removePrefix("Invalid Cookie ").substringBefore(' ')
                case.name to case.cookie.single { it.key == cookieName }.value
            }

        // ^\S+$, ^[^;]*$, and ^[^;]+$ are violated only by a space or ';', which would split or truncate the cookie;
        // ^[ -~]*$ and ^[^à]*$ only by non-ASCII, which clients replace with '?' or U+FFFD
        assertThat(patternCookies).containsExactlyInAnyOrderEntriesOf(
            mapOf("Invalid Cookie lowercase parameter: Invalid Pattern" to "A"),
        )
    }

    @Test
    @DisplayName("should keep non-ASCII negative witnesses for query parameters and JSON bodies")
    fun shouldKeepNonAsciiWitnessesForQueryAndBody(@TempDir tempDir: Path) {
        val suite = generateSuite(tempDir, NON_ASCII_SPEC)
        val patternCases = suite.testCases.filter { it.name.endsWith("Invalid Pattern") }.associateBy { it.name }

        assertThat(patternCases.keys).containsExactlyInAnyOrder(
            "Invalid Query term parameter: Invalid Pattern",
            "Incorrect Request Body: Object Property code Invalid Pattern",
        )
        assertThat(patternCases.getValue("Invalid Query term parameter: Invalid Pattern").queryParams).isEqualTo(mapOf("term" to "à"))
        assertThat(patternCases.getValue("Incorrect Request Body: Object Property code Invalid Pattern").body).isEqualTo(mapOf("code" to "à"))
    }

    @Test
    @DisplayName("should skip unsafe witnesses nested in array and object parameters and all structured cookies")
    fun shouldSkipUnsafeWitnessesInNestedContainers(@TempDir tempDir: Path) {
        val suite = generateSuite(tempDir, NESTED_SPEC)

        assertThat(suite.testCases.map { it.name }.filter { it.endsWith("Invalid Pattern") }).containsExactlyInAnyOrder(
            "Invalid Path codes parameter: Array Item Array Item Invalid Pattern",
            "Invalid Header X-Matrix parameter: Array Item Array Item Invalid Pattern",
        )
    }

    @Test
    @DisplayName("should skip path witnesses that put an opening brace into the URL while keeping cases with a safe request path")
    fun shouldSkipPathWitnessesWithOpeningBraces(@TempDir tempDir: Path) {
        val suite = generateSuites(tempDir, PATH_BRACE_SPEC).getValue("sendSafePath")
        val patternCases = suite.testCases.filter { it.name.endsWith("Invalid Pattern") }.associateBy { it.name }

        // noBrace and lateBrace are violated only by '{'
        assertThat(patternCases.keys).containsExactlyInAnyOrder(
            "Invalid Path slug parameter: Invalid Pattern",
            "Invalid Path tags parameter: Array Item Invalid Pattern",
            "Invalid Query term parameter: Invalid Pattern",
            "Invalid Header X-Filter parameter: Object Property code Invalid Pattern",
            "Invalid Cookie session parameter: Invalid Pattern",
            "Incorrect Request Body: Object Property code Invalid Pattern",
        )
        assertThat(patternCases.getValue("Invalid Path slug parameter: Invalid Pattern").pathParams["slug"]).isEqualTo("A")
        assertThat(patternCases.getValue("Invalid Path tags parameter: Array Item Invalid Pattern").pathParams["tags"])
            .isEqualTo(listOf("A"))
        assertThat(patternCases.getValue("Invalid Query term parameter: Invalid Pattern").queryParams).isEqualTo(mapOf("term" to "à"))
        assertThat(
            patternCases.getValue("Invalid Header X-Filter parameter: Object Property code Invalid Pattern")
                .headers.single { it.key == "X-Filter" }.value,
        ).isEqualTo(mapOf("code" to "A"))
        assertThat(patternCases.getValue("Invalid Cookie session parameter: Invalid Pattern").cookie.single().value).isEqualTo("A")
        assertThat(patternCases.getValue("Incorrect Request Body: Object Property code Invalid Pattern").body)
            .isEqualTo(mapOf("code" to "A"))
    }

    @Test
    @DisplayName("should skip every pattern case that inherits an unsafe path parameter while keeping the other cases")
    fun shouldSkipPatternCasesInheritingUnsafePathParameters(@TempDir tempDir: Path) {
        val caseNamesByOperation = generateSuites(tempDir, PATH_BRACE_SPEC)
            .minus("sendSafePath")
            .mapValues { (_, suite) -> suite.testCases.map { it.name } }

        val bodyCases = listOf(
            "Required Request Body is missing",
            "Incorrect Request Body: Missed Required Object Properties code",
            "Incorrect Request Body: Null For Required Property code",
        )
        assertThat(caseNamesByOperation.keys)
            .containsExactlyInAnyOrder("inheritBrace", "inheritObject", "inheritObjectExample")
        assertThat(caseNamesByOperation.getValue("inheritBrace")).containsExactlyInAnyOrderElementsOf(bodyCases)
        assertThat(caseNamesByOperation.getValue("inheritObject")).containsExactlyInAnyOrder(
            "Invalid Path filter parameter: Missed Required Object Properties code",
            "Invalid Path filter parameter: Null For Required Property code",
            "Invalid Path filters parameter: Array Item Missed Required Object Properties code",
            "Invalid Path filters parameter: Array Item Null For Required Property code",
            "Invalid Header X-Filter parameter: Missed Required Object Properties code",
            "Invalid Header X-Filter parameter: Null For Required Property code",
        )
        assertThat(caseNamesByOperation.getValue("inheritObjectExample")).containsExactlyInAnyOrderElementsOf(bodyCases)
    }

    private fun generateSuite(tempDir: Path, spec: String): TestSuite = generateSuites(tempDir, spec).values.single()

    private fun generateSuites(tempDir: Path, spec: String): Map<String, TestSuite> {
        val specPath = tempDir.resolve("transport-patterns.yaml")
        Files.writeString(specPath, spec)

        val options = TestGeneratorExecutionOptions(
            specFile = specPath.toString(),
            outputDir = tempDir.resolve("out"),
            generatorId = "test-suite-writer",
            generatorOptions = emptyMap(),
            testGenerationSettings = TestGenerationSettings(
                exampleValues = ExampleValueSettings(
                    providers = listOf(
                        "enum",
                        "const",
                        "uuid",
                        "email",
                        "date",
                        "date-time",
                        "pattern",
                        "plain-string",
                        "number",
                        "boolean",
                    ),
                ),
            ),
            alwaysWriteTests = false,
        )

        val report: GenerationReport = TestGenerationEngine.generateReport(
            options = options,
            modules = listOf(PatternSupportModule()),
        )

        assertThat(report.errors).isEmpty()
        return report.successfulSuites.associateBy { checkNotNull(it.operationName) }
    }

    private companion object {
        val TRANSPORT_SPEC = """
            openapi: 3.0.3
            info:
              title: Pattern Transport Safety API
              version: 1.0.0
            paths:
              /items/{noDotId}/{boundedDotId}/{unboundedDotId}/{noBackslashId}:
                get:
                  operationId: getItem
                  parameters:
                    - name: noDotId
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^[^.]+$'
                    - name: boundedDotId
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^.{1,3}$'
                        maxLength: 3
                    - name: unboundedDotId
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^.{1,3}$'
                    - name: noBackslashId
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^[^\\]*$'
                    - name: X-Non-Space
                      in: header
                      required: true
                      schema:
                        type: string
                        pattern: '^\S+$'
                    - name: X-Ascii-Only
                      in: header
                      required: true
                      schema:
                        type: string
                        pattern: '^[ -~]*$'
                    - name: X-No-Macron
                      in: header
                      required: true
                      schema:
                        type: string
                        pattern: '^[^\u0100]*$'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
        """.trimIndent()

        val COOKIE_SPEC = """
            openapi: 3.0.3
            info:
              title: Cookie Transport Safety API
              version: 1.0.0
            paths:
              /items:
                get:
                  operationId: listItems
                  parameters:
                    - name: nonSpace
                      in: cookie
                      schema:
                        type: string
                        pattern: '^\S+$'
                    - name: noSemicolon
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[^;]*$'
                    - name: noSemicolonRequired
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[^;]+$'
                    - name: lowercase
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[a-z]+$'
                    - name: asciiOnly
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[ -~]*$'
                    - name: noAgrave
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[^à]*$'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
        """.trimIndent()

        val NON_ASCII_SPEC = """
            openapi: 3.0.3
            info:
              title: Non-ASCII Witness API
              version: 1.0.0
            paths:
              /items:
                post:
                  operationId: createItem
                  parameters:
                    - name: term
                      in: query
                      required: true
                      schema:
                        type: string
                        pattern: '^[ -~]*$'
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema:
                          type: object
                          required: [code]
                          properties:
                            code:
                              type: string
                              pattern: '^[ -~]*$'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
        """.trimIndent()

        val PATH_BRACE_SPEC = $$"""
            openapi: 3.0.3
            info:
              title: Path Brace Transport Safety API
              version: 1.0.0
            paths:
              /items/{noBrace}/{lateBrace}/{slug}/{tags}:
                post:
                  operationId: sendSafePath
                  parameters:
                    - name: noBrace
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^[^{]*$'
                    - name: lateBrace
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^\{?[^{]*$'
                    - name: slug
                      in: path
                      required: true
                      schema:
                        type: string
                        pattern: '^[a-z]+$'
                    - name: tags
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: string
                          pattern: '^[a-z]+$'
                    - name: term
                      in: query
                      schema:
                        type: string
                        pattern: '^[^à]*$'
                    - name: X-Filter
                      in: header
                      schema:
                        type: object
                        required: [code]
                        properties:
                          code:
                            type: string
                            pattern: '^[a-z]+$'
                    - name: session
                      in: cookie
                      schema:
                        type: string
                        pattern: '^[a-z]+$'
                  requestBody:
                    $ref: '#/components/requestBodies/Code'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
              /braces/{id}:
                post:
                  operationId: inheritBrace
                  parameters:
                    - name: id
                      in: path
                      required: true
                      schema:
                        type: string
                        example: 'a{'
                    - name: q
                      in: query
                      schema:
                        type: string
                        pattern: '^[^à]*$'
                  requestBody:
                    $ref: '#/components/requestBodies/Code'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
              /objects/{filter}/{filters}/{tags}:
                get:
                  operationId: inheritObject
                  parameters:
                    - name: filter
                      in: path
                      required: true
                      schema:
                        type: object
                        required: [code]
                        properties:
                          code:
                            type: string
                            pattern: '^[^à]*$'
                    - name: filters
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: object
                          required: [code]
                          properties:
                            code:
                              type: string
                              pattern: '^[^à]*$'
                    - name: tags
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: string
                          pattern: '^[a-z]+$'
                    - name: X-Filter
                      in: header
                      schema:
                        type: object
                        required: [code]
                        properties:
                          code:
                            type: string
                            pattern: '^[a-z]+$'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
              /examples/{filter}:
                post:
                  operationId: inheritObjectExample
                  parameters:
                    - name: filter
                      in: path
                      required: true
                      schema:
                        type: object
                        example:
                          code: abc
                    - name: q
                      in: query
                      schema:
                        type: string
                        pattern: '^[^à]*$'
                  requestBody:
                    $ref: '#/components/requestBodies/Code'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
            components:
              requestBodies:
                Code:
                  required: true
                  content:
                    application/json:
                      schema:
                        type: object
                        required: [code]
                        properties:
                          code:
                            type: string
                            pattern: '^[a-z]+$'
        """.trimIndent()

        val NESTED_SPEC = """
            openapi: 3.0.3
            info:
              title: Nested Container Transport Safety API
              version: 1.0.0
            paths:
              /items/{codes}/{segments}/{quotes}:
                get:
                  operationId: getNestedItem
                  parameters:
                    - name: codes
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: array
                          items:
                            type: string
                            pattern: '^[a-z]+$'
                    - name: segments
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: array
                          items:
                            type: string
                            pattern: '^[^/]*$'
                    - name: quotes
                      in: path
                      required: true
                      schema:
                        type: array
                        items:
                          type: string
                          pattern: '^[^"]*$'
                    - name: X-Matrix
                      in: header
                      schema:
                        type: array
                        items:
                          type: array
                          items:
                            type: string
                            pattern: '^[a-z]+$'
                    - name: X-No-Macron-Matrix
                      in: header
                      schema:
                        type: array
                        items:
                          type: array
                          items:
                            type: string
                            pattern: '^[^\u0100]*$'
                    - name: prefs
                      in: cookie
                      schema:
                        type: object
                        required: [code, token]
                        properties:
                          code:
                            type: string
                            pattern: '^[a-z]+$'
                          token:
                            type: string
                            pattern: '^\S+$'
                    - name: tags
                      in: cookie
                      schema:
                        type: array
                        items:
                          type: string
                          pattern: '^[a-z]+$'
                  responses:
                    '200':
                      description: OK
                    '400':
                      description: Bad Request
        """.trimIndent()
    }
}
