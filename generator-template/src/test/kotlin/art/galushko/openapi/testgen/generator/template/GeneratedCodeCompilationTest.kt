package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.databind.ObjectMapper
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider

@Epic("Generator")
@Feature("Generated Code Compilation")
@DisplayName("Generated Java and Kotlin Compilation & Runtime Verification Tests")
@Suppress("LargeClass")
class GeneratedCodeCompilationTest {

    private val mapper = ObjectMapper()

    @Test
    @DisplayName("RestAssured harness stubs reject requestSpec.trace(...) in both Java and Kotlin")
    fun harnessRejectsUnsupportedTraceMethod(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))

        val badJava = tempDir.resolve("bad-java/BadTraceTest.java").also {
            Files.createDirectories(it.parent)
            Files.writeString(
                it,
                """
                import io.restassured.RestAssured;
                public class BadTraceTest {
                    public void bad() {
                        RestAssured.given().trace("/echo");
                    }
                }
                """.trimIndent(),
            )
        }
        assertThat(compileJavaFiles(listOf(badJava), tempDir.resolve("bad-java-out"), stubsDir)).isNotEmpty()

        val badKotlin = tempDir.resolve("bad-kotlin/BadTraceTest.kt").also {
            Files.createDirectories(it.parent)
            Files.writeString(
                it,
                """
                import io.restassured.RestAssured
                class BadTraceTest {
                    fun bad() {
                        RestAssured.given().trace("/echo")
                    }
                }
                """.trimIndent(),
            )
        }
        assertThat(compileKotlinFiles(listOf(badKotlin), tempDir.resolve("bad-kotlin-out"), stubsDir)).isNotEmpty()
    }

    @Test
    @DisplayName("generated Java and Kotlin suites compile and execute with exact runtime strings for escaping and TRACE")
    fun shouldCompileAndVerifyEscapingAndHttpMethodsAtRuntime(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val baseUrl = "https://api.example.com/\$v1/\"quoted\"\\tail?a=1&b=2"
        val operationName = "op \"\$top\"\nline2 & <xml> \\ path"
        val testCaseName = "OData \"\$filter\" & <tag> \\ \${injected} \\u000a"
        val path = "/\$metadata/{\$id}/\"quoted\"\\segment"
        val expectedBodyMap = linkedMapOf("echo" to "value\"\$x\\y&<tag>", "emoji" to "\uD83D\uDE00\uD83D\uDE80")
        val requestBodyMap = linkedMapOf(
            "key\$1" to "quote\"slash/back\\dollar\$brace\${x}ctrl\u000c\u0000\n\r\t\u2028\u2029",
            "backDollar" to "\\\$foo",
        )
        val suite = buildEscapingAndMethodsSuite(
            operationName = operationName,
            testCaseName = testCaseName,
            path = path,
            requestBodyMap = requestBodyMap,
            expectedBodyMap = expectedBodyMap,
        )

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            val outClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve(lang.name.lowercase()),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(suite),
                templateVariables = mapOf("package" to "com.example.compiled", "baseUrl" to baseUrl),
            )
            URLClassLoader(arrayOf(outClasses.toUri().toURL(), stubsDir.toUri().toURL()), javaClass.classLoader).use { loader ->
                val testClass = loader.loadClass("com.example.compiled.OpTopLine2XmlPathTest")
                assertThat(testClass.getAnnotation(DisplayName::class.java)?.value).isEqualTo("Tests for $operationName")

                val harness = RestAssuredHarnessProxy(loader)
                invokeSetup(testClass)
                assertThat(harness.baseUri()).isEqualTo(baseUrl)

                val instance = testClass.getDeclaredConstructor().newInstance()
                verifyEscapingCaseExecuted(
                    testClass = testClass,
                    instance = instance,
                    harness = harness,
                    expectation = EscapingCaseExpectation(
                        testCaseName = testCaseName,
                        path = path,
                        requestBodyJson = mapper.writeValueAsString(requestBodyMap),
                        expectedBodyJson = mapper.writeValueAsString(expectedBodyMap),
                    ),
                )
                val disabledMethod = testClass.getDeclaredMethod("disabledMultipartCase")
                assertThat(disabledMethod.getAnnotation(org.junit.jupiter.api.Disabled::class.java)?.value).isEqualTo(
                    "Request body for media type 'multipart/form-data; boundary=\"\$abc\"\\x' needs manual serialization; " +
                        "see the TODO in the method body",
                )
                verifyAllHttpMethodsExecuted(testClass, instance, harness)
            }
        }
    }

    private fun verifyEscapingCaseExecuted(
        testClass: Class<*>,
        instance: Any,
        harness: RestAssuredHarnessProxy,
        expectation: EscapingCaseExpectation,
    ) {
        val escapingMethod = testClass.getDeclaredMethod("oDataFilterTagInjectedU000a")
        assertThat(escapingMethod.getAnnotation(DisplayName::class.java)?.value).isEqualTo(expectation.testCaseName)

        harness.reset(expectation.expectedBodyJson)
        escapingMethod.invoke(instance)
        val record = harness.lastCall()
        assertThat(record["httpMethod"]).isEqualTo("POST")
        assertThat(record["invocationStyle"]).isEqualTo("direct")
        assertThat(record["path"]).isEqualTo(expectation.path)
        assertThat(record["statusCode"]).isEqualTo(200)
        assertThat(record["body"]).isEqualTo(expectation.requestBodyJson)
        assertThat(record["headers"]).isEqualTo(
            listOf(
                "X-\$Custom\"Header\\" to "val\"&<>'\$foo\\bar",
                "Content-Type" to "application/vnd.api+json; profile=\"https://example.com/\$v1\"",
                "Accept" to "application/json; charset=\"utf-8\"; ext=\"\$x\"",
            ),
        )
        assertThat(record["pathParams"]).isEqualTo(listOf("\$id" to "val\"\$x\\y"))
        assertThat(record["queryParams"]).isEqualTo(
            listOf(
                "\$top" to "10",
                "\$filter" to "name eq 'O'Brien' && price eq \$10\\20\n\t\u000c\u0000\u2028\u2029",
                "backslashDollar" to "\\\$foo",
            ),
        )
        assertThat(record["cookies"]).isEqualTo(listOf("\$session\"id" to "tok\$en\\val\"1"))
    }

    @Test
    @DisplayName("generated Java (chunked) and Kotlin (single literal) >70KB request and EXACT response bodies compile and preserve surrogate pairs")
    fun shouldCompileAndVerifyLargeBodiesWithSurrogatePairs(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val largeRequestPayload = buildSurrogateStraddlingPayload("req", jsonFieldName = "data")
        val largeResponsePayload = buildSurrogateStraddlingPayload("res", jsonFieldName = "result")
        val expectedRequestJson = mapper.writeValueAsString(mapOf("data" to largeRequestPayload))
        val expectedResponseJson = mapper.writeValueAsString(mapOf("result" to largeResponsePayload))
        assertThat(expectedRequestJson.length).isGreaterThan(70_000)
        assertThat(expectedResponseJson.length).isGreaterThan(70_000)
        assertThat(Character.isHighSurrogate(expectedRequestJson[MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1])).isTrue()
        assertThat(Character.isLowSurrogate(expectedRequestJson[MAX_JAVA_STRING_LITERAL_CHUNK_CHARS])).isTrue()
        assertThat(Character.isHighSurrogate(expectedResponseJson[MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1])).isTrue()
        assertThat(Character.isLowSurrogate(expectedResponseJson[MAX_JAVA_STRING_LITERAL_CHUNK_CHARS])).isTrue()

        val suite = TestSuite(
            path = "/bulk/large",
            method = "POST",
            operationName = "submitLargePayload",
            testCases = listOf(
                TestCase(
                    name = "Large surrogate payload",
                    method = "POST",
                    path = "/bulk/large",
                    body = mapOf("data" to largeRequestPayload),
                    requestBodyMediaType = "application/json",
                    expectedBody = mapOf("result" to largeResponsePayload),
                    responseBodyMediaType = "application/json",
                    expectedBodyKind = ExpectedBodyKind.ASSERTION,
                    expectedStatusCode = 200,
                ),
            ),
        )

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            val outClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve(lang.name.lowercase()),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(suite),
                templateVariables = mapOf("package" to "com.example.large"),
            )
            URLClassLoader(arrayOf(outClasses.toUri().toURL(), stubsDir.toUri().toURL()), javaClass.classLoader).use { loader ->
                val testClass = loader.loadClass("com.example.large.SubmitLargePayloadTest")
                val harness = RestAssuredHarnessProxy(loader)
                invokeSetup(testClass)
                val instance = testClass.getDeclaredConstructor().newInstance()
                val method = testClass.getDeclaredMethod("largeSurrogatePayload")

                harness.reset(expectedResponseJson)
                method.invoke(instance)
                assertThat(harness.lastCall()["body"]).isEqualTo(expectedRequestJson)

                // Mutated response must fail exact JSON assertion
                harness.reset(expectedResponseJson.replaceFirst("res", "mut"))
                assertThatThrownBy { method.invoke(instance) }
                    .isInstanceOf(InvocationTargetException::class.java)
                    .hasCauseInstanceOf(AssertionError::class.java)
            }
        }
    }

    @Test
    @DisplayName("generated Java and Kotlin suites with parameters above the 64 KB constant limit compile and send the exact values")
    fun shouldCompileAndSendLongParameters(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val long = "a\"\$".repeat(30_000)
        val suite = TestSuite(
            path = "/items/{id}",
            method = "GET",
            operationName = "longParameters",
            testCases = listOf(
                TestCase(
                    name = "Long parameters",
                    method = "GET",
                    path = "/items/{id}",
                    headers = listOf(KeyValuePair("X-Long", long)),
                    pathParams = mapOf("id" to long),
                    queryParams = mapOf("q" to long, "short" to "s"),
                    cookie = listOf(KeyValuePair("c", long)),
                    expectedStatusCode = 400,
                ),
            ),
        )

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            val outClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve(lang.name.lowercase()),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(suite),
                templateVariables = mapOf("package" to "com.example.params"),
            )
            URLClassLoader(arrayOf(outClasses.toUri().toURL(), stubsDir.toUri().toURL()), javaClass.classLoader).use { loader ->
                val testClass = loader.loadClass("com.example.params.LongParametersTest")
                val harness = RestAssuredHarnessProxy(loader)
                invokeSetup(testClass)
                harness.reset("{}")
                testClass.getDeclaredMethod("longParameters").invoke(testClass.getDeclaredConstructor().newInstance())

                val record = harness.lastCall()
                assertThat(record["headers"] == listOf("X-Long" to long)).isTrue()
                assertThat(record["pathParams"] == listOf("id" to long)).isTrue()
                assertThat(record["queryParams"] == listOf("q" to long, "short" to "s")).isTrue()
                assertThat(record["cookies"] == listOf("c" to long)).isTrue()
            }
        }
    }

    @Test
    @DisplayName("generated Java and Kotlin suites with digit-leading, punctuation-only, and reserved identifiers compile and run")
    fun shouldCompileAndRunTrickyIdentifierSuites(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val suites = buildTrickyIdentifierSuites()
        val expectedClasses = listOf(
            "com.example.ids.Op58acde123456Test",
            "com.example.ids.Op1foryouGetVoucherTest",
            "com.example.ids.TestTest",
            "com.example.ids.Op123ItemsTest",
        )

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            val outClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve(lang.name.lowercase()),
                stubsDir = stubsDir,
                language = lang,
                suites = suites,
                templateVariables = mapOf("package" to "com.example.ids"),
            )
            executeCompiledClasses(outClasses, stubsDir, expectedClasses)

            // Also verify methodPrefix="set" + "up" -> "setup" is sanitized to "testSetup" and compiles
            val affixedSuite = TestSuite(
                path = "/affix",
                method = "GET",
                operationName = "affixCheck",
                testCases = listOf(TestCase(name = "up", method = "GET", path = "/affix", expectedStatusCode = 200)),
            )
            val affixedClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve("${lang.name.lowercase()}-affix"),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(affixedSuite),
                templateVariables = mapOf("package" to "com.example.affix", "methodPrefix" to "set"),
            )
            executeCompiledClasses(affixedClasses, stubsDir, listOf("com.example.affix.AffixCheckTest"))
        }
    }

    @Test
    @DisplayName("generated Java and Kotlin suites sanitize hostile JLS 3.3 Unicode escapes and Windows paths in comments")
    fun shouldCompileAndPreventCommentInjectionInJavaAndKotlin(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val suite = buildCommentSafetySuite()

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            val outClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve(lang.name.lowercase()),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(suite),
                templateVariables = mapOf("package" to "com.example.comments"),
            )
            // Executing every compiled test method also proves no injected statement broke out of a comment
            executeCompiledClasses(outClasses, stubsDir, listOf("com.example.comments.CommentSafetyTest"))
        }
    }

    private fun buildCommentSafetySuite(): TestSuite {
        val injectionTail = "if (true) throw new RuntimeException(\"INJECTED\"); //"
        val parityPayloads = listOf(
            """\u000a$injectionTail""", """\\u000a$injectionTail""", """\\\u000a$injectionTail""",
            """\\\\u000a$injectionTail""", """\u000d$injectionTail""", """\\u000d$injectionTail""",
            """\users""", """\\users""", "\\\u2028", "\\\u2029", "\\\u0085", "\\\n",
        ).joinToString(" | ")
        val path = "/comment-safety"
        val mediaSuffix = """x=\u000a$injectionTail; p=C:\users\public"""

        return TestSuite(
            path = path,
            method = "POST",
            operationName = "commentSafety",
            testCases = listOf(
                exampleCommentCase("Json response example with unicode newline escape", mapOf("payload" to "\\u000a$injectionTail"), "application/json"),
                exampleCommentCase("Plain text windows path", """C:\users\public""", "text/plain"),
                exampleCommentCase("Backslash parity and raw separators", parityPayloads, "text/plain"),
                TestCase(
                    name = "Hostile response media type comment",
                    method = "GET",
                    path = path,
                    expectedBody = "preview",
                    responseBodyMediaType = "text/plain; $mediaSuffix",
                    expectedBodyKind = ExpectedBodyKind.ASSERTION,
                    expectedStatusCode = 200,
                ),
                TestCase(
                    name = "Hostile request media type comment",
                    method = "POST",
                    path = path,
                    body = mapOf("k" to "v"),
                    requestBodyMediaType = "application/x-custom; $mediaSuffix",
                    expectedStatusCode = 200,
                ),
            ),
        )
    }

    private fun exampleCommentCase(name: String, expectedBody: Any, responseBodyMediaType: String): TestCase = TestCase(
        name = name,
        method = "GET",
        path = "/comment-safety",
        expectedBody = expectedBody,
        responseBodyMediaType = responseBodyMediaType,
        expectedBodyKind = ExpectedBodyKind.EXAMPLE,
        expectedStatusCode = 200,
    )

    @Test
    @DisplayName("generated Java and Kotlin suites guard imported class-name collisions and invalid identifier affixes")
    fun shouldCompileGuardedImportedClassNamesAndSanitizedAffixes(@TempDir tempDir: Path) {
        val stubsDir = compileRestAssuredStubs(tempDir.resolve("stubs"))
        val simpleCase = listOf(TestCase(name = "valid case", method = "GET", path = "/x", expectedStatusCode = 200))

        for (lang in listOf(LanguageSpec.JAVA, LanguageSpec.KOTLIN)) {
            // operationId = "springBoot" with default classSuffix = "Test" -> OpSpringBootTest
            val springClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve("${lang.name.lowercase()}-spring"),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(TestSuite(path = "/x", method = "GET", operationName = "springBoot", testCases = simpleCase)),
                templateVariables = mapOf("package" to "com.example.guarded"),
            )
            executeCompiledClasses(springClasses, stubsDir, listOf("com.example.guarded.OpSpringBootTest"))

            // Empty classSuffix with operationId = "test" and "response" -> OpTest, OpResponse
            val emptySuffixClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve("${lang.name.lowercase()}-empty-suffix"),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(
                    TestSuite(path = "/t", method = "GET", operationName = "test", testCases = simpleCase),
                    TestSuite(path = "/r", method = "GET", operationName = "response", testCases = simpleCase),
                ),
                templateVariables = mapOf("package" to "com.example.guarded", "classSuffix" to ""),
            )
            executeCompiledClasses(
                emptySuffixClasses,
                stubsDir,
                listOf("com.example.guarded.OpTest", "com.example.guarded.OpResponse"),
            )

            // Invalid characters in classSuffix, methodPrefix, and methodSuffix are sanitized to valid identifiers
            val affixClasses = generateAndCompileSuites(
                tempDir = tempDir.resolve("${lang.name.lowercase()}-invalid-affixes"),
                stubsDir = stubsDir,
                language = lang,
                suites = listOf(TestSuite(path = "/a", method = "GET", operationName = "getItems", testCases = simpleCase)),
                templateVariables = mapOf(
                    "package" to "com.example.guarded",
                    "classSuffix" to "-Test!",
                    "methodPrefix" to "test-",
                    "methodSuffix" to "-v1!",
                ),
            )
            executeCompiledClasses(affixClasses, stubsDir, listOf("com.example.guarded.GetItemsTest"))
            URLClassLoader(arrayOf(affixClasses.toUri().toURL(), stubsDir.toUri().toURL()), javaClass.classLoader).use { loader ->
                val clazz = loader.loadClass("com.example.guarded.GetItemsTest")
                assertThat(clazz.declaredMethods.map { it.name }).contains("testValidCaseV1")
            }
        }
    }

    private fun buildTrickyIdentifierSuites(): List<TestSuite> {
        val reservedNames = listOf(
            "", "---", "123start", "class", "default", "enum", "for", "fun", "in", "is", "null",
            "object", "return", "switch", "true", "false", "typealias", "typeof", "val", "var",
            "when", "while", "yield", "setup", "assertExpectedJsonBody", "getObjectMapper",
            "getClass", "wait", "notify", "notifyAll", "hashCode", "toString", "equals", "clone",
            "finalize", "testClass",
        )
        return listOf(
            TestSuite(
                path = "/a",
                method = "GET",
                operationName = "58acde123456",
                testCases = reservedNames.map { TestCase(name = it, method = "GET", path = "/a", expectedStatusCode = 200) },
            ),
            TestSuite(
                path = "/b",
                method = "GET",
                operationName = "1foryouGetVoucher",
                testCases = listOf(TestCase(name = "ok", method = "GET", path = "/b", expectedStatusCode = 200)),
            ),
            TestSuite(
                path = "/c",
                method = "GET",
                operationName = "---",
                testCases = listOf(TestCase(name = "???", method = "GET", path = "/c", expectedStatusCode = 200)),
            ),
            TestSuite(
                path = "/123/items",
                method = "GET",
                operationName = null,
                testCases = listOf(TestCase(name = "ok", method = "GET", path = "/123/items", expectedStatusCode = 200)),
            ),
        )
    }

    private fun executeCompiledClasses(
        outClasses: Path,
        stubsDir: Path,
        classNames: List<String>,
    ) {
        URLClassLoader(arrayOf(outClasses.toUri().toURL(), stubsDir.toUri().toURL()), javaClass.classLoader).use { loader ->
            val harness = RestAssuredHarnessProxy(loader)
            for (className in classNames) {
                executeAllTestMethods(loader.loadClass(className), harness)
            }
        }
    }

    private fun executeAllTestMethods(clazz: Class<*>, harness: RestAssuredHarnessProxy) {
        invokeSetup(clazz)
        assertThat(harness.baseUri()).isEqualTo("")
        val instance = clazz.getDeclaredConstructor().newInstance()
        val testMethods = clazz.declaredMethods.filter { it.isAnnotationPresent(Test::class.java) }
        assertThat(testMethods).isNotEmpty()
        for (method in testMethods) {
            harness.reset("")
            method.invoke(instance)
        }
    }

    private fun buildEscapingAndMethodsSuite(
        operationName: String,
        testCaseName: String,
        path: String,
        requestBodyMap: Map<String, Any>,
        expectedBodyMap: Map<String, Any>,
    ): TestSuite {
        val escapingCase = TestCase(
            name = testCaseName,
            method = "POST",
            path = path,
            headers = listOf(KeyValuePair("X-\$Custom\"Header\\", "val\"&<>'\$foo\\bar")),
            pathParams = mapOf("\$id" to "val\"\$x\\y"),
            queryParams = linkedMapOf(
                "\$top" to "10",
                "\$filter" to "name eq 'O'Brien' && price eq \$10\\20\n\t\u000c\u0000\u2028\u2029",
                "backslashDollar" to "\\\$foo",
            ),
            cookie = listOf(KeyValuePair("\$session\"id", "tok\$en\\val\"1")),
            body = requestBodyMap,
            requestBodyMediaType = "application/vnd.api+json; profile=\"https://example.com/\$v1\"",
            expectedBody = expectedBodyMap,
            responseBodyMediaType = "application/json; charset=\"utf-8\"; ext=\"\$x\"",
            expectedBodyKind = ExpectedBodyKind.ASSERTION,
            expectedStatusCode = 200,
        )
        val disabledCase = TestCase(
            name = "Disabled multipart case",
            method = "POST",
            path = "/upload",
            body = mapOf("file" to "data"),
            requestBodyMediaType = "multipart/form-data; boundary=\"\$abc\"\\x",
            expectedStatusCode = 200,
        )
        val methodCases = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "TRACE", "QUERY").map { httpMethod ->
            TestCase(
                name = "Method $httpMethod",
                method = httpMethod,
                path = "/\$op/${httpMethod.lowercase()}",
                expectedStatusCode = 200,
            )
        }
        return TestSuite(
            path = path,
            method = "POST",
            operationName = operationName,
            testCases = listOf(escapingCase, disabledCase) + methodCases,
        )
    }

    private fun verifyAllHttpMethodsExecuted(
        testClass: Class<*>,
        instance: Any,
        harness: RestAssuredHarnessProxy,
    ) {
        val expectations = listOf(
            Triple("methodGET", "GET", "direct"),
            Triple("methodPOST", "POST", "direct"),
            Triple("methodPUT", "PUT", "direct"),
            Triple("methodDELETE", "DELETE", "direct"),
            Triple("methodPATCH", "PATCH", "direct"),
            Triple("methodHEAD", "HEAD", "direct"),
            Triple("methodOPTIONS", "OPTIONS", "direct"),
            Triple("methodTRACE", "TRACE", "request"),
            Triple("methodQUERY", "QUERY", "request"),
        )
        for ((methodName, expectedHttpMethod, expectedStyle) in expectations) {
            harness.reset("")
            testClass.getDeclaredMethod(methodName).invoke(instance)
            val call = harness.lastCall()
            assertThat(call["httpMethod"]).isEqualTo(expectedHttpMethod)
            assertThat(call["invocationStyle"]).isEqualTo(expectedStyle)
            assertThat(call["path"]).isEqualTo("/\$op/${expectedHttpMethod.lowercase()}")
        }
    }

    private fun buildSurrogateStraddlingPayload(tag: String, jsonFieldName: String): String {
        val emoji = "\uD83D\uDE00"
        // JSON prefix is `{"<jsonFieldName>":"` -> length = jsonFieldName.length + 5
        val jsonPrefixLen = jsonFieldName.length + 5
        val sb = StringBuilder(76_000)
        sb.append(tag).append("-start-")
        // Pad so the emoji's high surrogate lands at exact index MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1 in the JSON
        val padBeforeFirstBoundary = MAX_JAVA_STRING_LITERAL_CHUNK_CHARS - 1 - jsonPrefixLen - sb.length
        sb.append("a".repeat(padBeforeFirstBoundary))
        sb.append(emoji)
        // Add special escapes and additional >64KB payload including thousands of 6-byte Modified UTF-8 surrogate pairs
        sb.append("\"\$\\ctrl\n\t").append("b".repeat(50_000)).append(emoji.repeat(4_000))
        return sb.toString()
    }

    private fun generateAndCompileSuites(
        tempDir: Path,
        stubsDir: Path,
        language: LanguageSpec,
        suites: List<TestSuite>,
        templateVariables: Map<String, Any?>,
    ): Path {
        val srcDir = tempDir.resolve("src").toFile().apply { mkdirs() }
        val classesDir = tempDir.resolve("classes")
        val generator = TemplateArtifactGenerator(
            srcDir,
            mapOf("templateSet" to language.templateSet, "templateVariables" to templateVariables),
        )
        generator.generateTests(suites)

        val sourceFiles = srcDir.listFiles()
            ?.filter { it.extension == language.extension }
            ?.map { it.toPath() }
            .orEmpty()
        assertThat(sourceFiles).hasSize(suites.size)

        val errors = when (language) {
            LanguageSpec.JAVA -> compileJavaFiles(sourceFiles, classesDir, stubsDir)
            LanguageSpec.KOTLIN -> compileKotlinFiles(sourceFiles, classesDir, stubsDir)
        }
        assertThat(errors)
            .withFailMessage("Compilation failed for %s:\n%s", language, errors.joinToString("\n"))
            .isEmpty()
        return classesDir
    }

    private fun invokeSetup(testClass: Class<*>) {
        val setup = testClass.getDeclaredMethod("setup")
        if (setup.isAnnotationPresent(BeforeAll::class.java)) {
            setup.invoke(null)
        } else {
            assertThat(setup.isAnnotationPresent(BeforeEach::class.java)).isTrue()
            setup.invoke(testClass.getDeclaredConstructor().newInstance())
        }
    }

    private fun compileRestAssuredStubs(stubsDir: Path): Path {
        val stubSourcesDir = stubsDir.resolve("src")
        val stubClassesDir = stubsDir.resolve("classes")
        val files = REST_ASSURED_STUBS.map { (relativePath, content) ->
            stubSourcesDir.resolve(relativePath).also { file ->
                Files.createDirectories(file.parent)
                Files.writeString(file, content, StandardCharsets.UTF_8)
            }
        }
        val errors = compileJavaFiles(files, stubClassesDir, extraClasspathDir = null)
        assertThat(errors)
            .withFailMessage("Failed to compile RestAssured stubs:\n%s", errors.joinToString("\n"))
            .isEmpty()
        return stubClassesDir
    }

    private fun compileJavaFiles(
        sourceFiles: List<Path>,
        outputDir: Path,
        extraClasspathDir: Path?,
    ): List<String> {
        Files.createDirectories(outputDir)
        val compiler = requireNotNull(ToolProvider.getSystemJavaCompiler()) {
            "JDK JavaCompiler is unavailable; tests must run on a JDK"
        }
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        val classpath = buildClasspath(extraClasspathDir)
        compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8).use { fileManager ->
            val units = fileManager.getJavaFileObjectsFromPaths(sourceFiles)
            val options = listOf("-encoding", "UTF-8", "-d", outputDir.toString(), "-cp", classpath)
            val task = compiler.getTask(null, fileManager, diagnostics, options, null, units)
            val ok = task.call()
            if (ok) return emptyList()
            return diagnostics.diagnostics.map { d ->
                "${d.kind}: ${d.source?.name}:${d.lineNumber}: ${d.getMessage(null)}"
            }
        }
    }

    private fun compileKotlinFiles(
        sourceFiles: List<Path>,
        outputDir: Path,
        extraClasspathDir: Path,
    ): List<String> {
        Files.createDirectories(outputDir)
        val errors = mutableListOf<String>()
        val collector = object : MessageCollector {
            override fun clear() {
                errors.clear()
            }

            override fun hasErrors(): Boolean = errors.isNotEmpty()

            override fun report(
                severity: CompilerMessageSeverity,
                message: String,
                location: CompilerMessageSourceLocation?,
            ) {
                if (severity.isError) {
                    val where = location?.let { "${it.path}:${it.line}:${it.column}: " }.orEmpty()
                    errors.add("$severity: $where$message")
                }
            }
        }
        val args = K2JVMCompilerArguments().apply {
            freeArgs = sourceFiles.map { it.toString() }
            destination = outputDir.toString()
            classpath = buildClasspath(extraClasspathDir)
            jvmTarget = "21"
            noStdlib = true
            noReflect = true
        }
        val exitCode = K2JVMCompiler().exec(collector, Services.EMPTY, args)
        if (exitCode != ExitCode.OK && errors.isEmpty()) {
            errors.add("kotlinc exited with $exitCode")
        }
        return errors
    }

    private fun buildClasspath(extraClasspathDir: Path?): String {
        val parts = mutableListOf<String>()
        if (extraClasspathDir != null) {
            parts.add(extraClasspathDir.toString())
        }
        parts.add(System.getProperty("java.class.path"))
        return parts.joinToString(File.pathSeparator)
    }

    private data class EscapingCaseExpectation(
        val testCaseName: String,
        val path: String,
        val requestBodyJson: String,
        val expectedBodyJson: String,
    )

    private enum class LanguageSpec(val templateSet: String, val extension: String) {
        JAVA("restassured-java", "java"),
        KOTLIN("restassured-kotlin", "kt"),
    }

    private class RestAssuredHarnessProxy(loader: ClassLoader) {
        private val restAssuredClass = loader.loadClass("io.restassured.RestAssured")

        fun reset(responseBody: String) {
            restAssuredClass.getDeclaredMethod("resetRecorder", String::class.java).invoke(null, responseBody)
        }

        fun baseUri(): String? = restAssuredClass.getDeclaredField("baseURI").get(null) as? String

        @Suppress("UNCHECKED_CAST")
        fun lastCall(): Map<String, Any?> {
            val raw = restAssuredClass.getDeclaredMethod("lastCallSnapshot").invoke(null) as Map<String, Any?>
            return raw.mapValues { (key, value) ->
                if (key in setOf("headers", "pathParams", "queryParams", "cookies")) {
                    (value as List<Array<String>>).map { it[0] to it[1] }
                } else {
                    value
                }
            }
        }
    }

    private companion object {
        private val REST_ASSURED_STUBS: Map<String, String> = mapOf(
            "io/restassured/response/ResponseBody.java" to """
                package io.restassured.response;

                public interface ResponseBody {
                    String asString();
                }
            """.trimIndent(),
            "io/restassured/response/ValidatableResponse.java" to """
                package io.restassured.response;

                public interface ValidatableResponse {
                    ValidatableResponse statusCode(int expectedStatusCode);
                }
            """.trimIndent(),
            "io/restassured/response/Response.java" to """
                package io.restassured.response;

                public interface Response {
                    ValidatableResponse then();
                    ResponseBody getBody();
                }
            """.trimIndent(),
            "io/restassured/specification/RequestSpecification.java" to """
                package io.restassured.specification;

                import io.restassured.response.Response;

                // Matches RestAssured 5.5.7 direct HTTP methods (intentionally no trace() or query()).
                public interface RequestSpecification {
                    RequestSpecification header(String headerName, Object headerValue, Object... additionalHeaderValues);
                    RequestSpecification pathParam(String parameterName, Object parameterValue);
                    RequestSpecification queryParam(String parameterName, Object... parameterValues);
                    RequestSpecification cookie(String cookieName, Object value, Object... additionalValues);
                    RequestSpecification body(String body);
                    Response get(String path, Object... pathParams);
                    Response post(String path, Object... pathParams);
                    Response put(String path, Object... pathParams);
                    Response delete(String path, Object... pathParams);
                    Response head(String path, Object... pathParams);
                    Response patch(String path, Object... pathParams);
                    Response options(String path, Object... pathParams);
                    Response request(String method, String path, Object... pathParams);
                }
            """.trimIndent(),
            "io/restassured/RestAssured.java" to """
                package io.restassured;

                import io.restassured.response.Response;
                import io.restassured.response.ResponseBody;
                import io.restassured.response.ValidatableResponse;
                import io.restassured.specification.RequestSpecification;
                import java.util.ArrayList;
                import java.util.LinkedHashMap;
                import java.util.List;
                import java.util.Map;

                public class RestAssured {
                    public static String baseURI;
                    private static String mockResponseBody = "";
                    private static Map<String, Object> lastCall = new LinkedHashMap<>();

                    public static void resetRecorder(String responseBody) {
                        mockResponseBody = responseBody;
                        lastCall = new LinkedHashMap<>();
                    }

                    public static Map<String, Object> lastCallSnapshot() {
                        return lastCall;
                    }

                    public static RequestSpecification given() {
                        return new RecordingSpec();
                    }

                    private static final class RecordingSpec implements RequestSpecification {
                        private final List<String[]> headers = new ArrayList<>();
                        private final List<String[]> pathParams = new ArrayList<>();
                        private final List<String[]> queryParams = new ArrayList<>();
                        private final List<String[]> cookies = new ArrayList<>();
                        private String body;

                        @Override
                        public RequestSpecification header(String name, Object value, Object... extra) {
                            headers.add(new String[] { name, String.valueOf(value) });
                            return this;
                        }

                        @Override
                        public RequestSpecification pathParam(String name, Object value) {
                            pathParams.add(new String[] { name, String.valueOf(value) });
                            return this;
                        }

                        @Override
                        public RequestSpecification queryParam(String name, Object... values) {
                            queryParams.add(new String[] { name, values.length > 0 ? String.valueOf(values[0]) : "" });
                            return this;
                        }

                        @Override
                        public RequestSpecification cookie(String name, Object value, Object... extra) {
                            cookies.add(new String[] { name, String.valueOf(value) });
                            return this;
                        }

                        @Override
                        public RequestSpecification body(String requestBody) {
                            this.body = requestBody;
                            return this;
                        }

                        @Override
                        public Response get(String path, Object... p) { return finish("GET", "direct", path); }

                        @Override
                        public Response post(String path, Object... p) { return finish("POST", "direct", path); }

                        @Override
                        public Response put(String path, Object... p) { return finish("PUT", "direct", path); }

                        @Override
                        public Response delete(String path, Object... p) { return finish("DELETE", "direct", path); }

                        @Override
                        public Response head(String path, Object... p) { return finish("HEAD", "direct", path); }

                        @Override
                        public Response patch(String path, Object... p) { return finish("PATCH", "direct", path); }

                        @Override
                        public Response options(String path, Object... p) { return finish("OPTIONS", "direct", path); }

                        @Override
                        public Response request(String method, String path, Object... p) { return finish(method, "request", path); }

                        private Response finish(String method, String style, String path) {
                            Map<String, Object> snap = new LinkedHashMap<>();
                            snap.put("httpMethod", method);
                            snap.put("invocationStyle", style);
                            snap.put("path", path);
                            snap.put("headers", headers);
                            snap.put("pathParams", pathParams);
                            snap.put("queryParams", queryParams);
                            snap.put("cookies", cookies);
                            snap.put("body", body);
                            lastCall = snap;
                            return new Response() {
                                @Override
                                public ValidatableResponse then() {
                                    return expectedStatus -> {
                                        snap.put("statusCode", expectedStatus);
                                        return null;
                                    };
                                }

                                @Override
                                public ResponseBody getBody() {
                                    return () -> mockResponseBody;
                                }
                            };
                        }
                    }
                }
            """.trimIndent(),
        )
    }
}
