package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

@Epic("Generator")
@Feature("Template Robustness")
@DisplayName("Template Robustness and Edge-Case Rendering Tests")
class TemplateRobustnessTest {

    @Nested
    @DisplayName("HTTP method rendering")
    inner class HttpMethodRenderingTests {

        @Test
        @DisplayName("TRACE and non-standard HTTP methods render requestSpec.request(...) in both Java and Kotlin")
        fun shouldRenderTraceAndCustomMethodsViaRequest(@TempDir tempDir: Path) {
            val suite = TestSuite(
                path = "/\$echo/{id}",
                method = "TRACE",
                operationName = "traceEcho",
                testCases = listOf(
                    TestCase(
                        name = "Trace echo",
                        method = "TRACE",
                        path = "/\$echo/{id}",
                        pathParams = mapOf("id" to "1"),
                        expectedStatusCode = 200,
                    ),
                    TestCase(
                        name = "Query method",
                        method = "QUERY",
                        path = "/\$query",
                        expectedStatusCode = 200,
                    ),
                    TestCase(
                        name = "Standard get",
                        method = "GET",
                        path = "/\$items",
                        expectedStatusCode = 200,
                    ),
                ),
            )

            val javaDir = tempDir.resolve("java").toFile().apply { mkdirs() }
            val kotlinDir = tempDir.resolve("kotlin").toFile().apply { mkdirs() }
            TemplateArtifactGenerator(javaDir, mapOf("templateSet" to "restassured-java")).generateTests(suite)
            TemplateArtifactGenerator(kotlinDir, mapOf("templateSet" to "restassured-kotlin")).generateTests(suite)

            val javaCode = javaDir.resolve("TraceEchoTest.java").readText()
            assertThat(javaCode)
                .contains("""Response response = requestSpec.request("TRACE", "/\u0024echo/{id}");""")
                .contains("""Response response = requestSpec.request("QUERY", "/\u0024query");""")
                .contains("""Response response = requestSpec.get("/\u0024items");""")
                .doesNotContain("requestSpec.trace(")
                .doesNotContain("requestSpec.query(")

            val kotlinCode = kotlinDir.resolve("TraceEchoTest.kt").readText()
            assertThat(kotlinCode)
                .contains("""val response = requestSpec.request("TRACE", "/\u0024echo/{id}")""")
                .contains("""val response = requestSpec.request("QUERY", "/\u0024query")""")
                .contains("""val response = requestSpec.get("/\u0024items")""")
                .doesNotContain("requestSpec.trace(")
                .doesNotContain("requestSpec.query(")
        }
    }

    @Nested
    @DisplayName("String literal escaping across all template slots")
    inner class EscapingSlotsTests {

        @Test
        @DisplayName("should escape every string literal slot without HTML entity mangling in Java and Kotlin")
        fun shouldEscapeAllSlotsInJavaAndKotlin(@TempDir tempDir: Path) {
            val suite = TestSuite(
                path = "/\$metadata/\"seg\"\\1",
                method = "POST",
                operationName = "op \"\$top\" & <tag>\\x",
                testCases = listOf(
                    TestCase(
                        name = "Case \"\$filter\" & <xml>\\y",
                        method = "POST",
                        path = "/\$metadata/\"seg\"\\1",
                        headers = listOf(KeyValuePair("X-\$Hdr\"\\", "hval\"&\$\\")),
                        pathParams = mapOf("\$id\"\\" to "pval\"&\$\\"),
                        queryParams = mapOf("\$top\"\\" to "qval\"&\$\\"),
                        cookie = listOf(KeyValuePair("\$ck\"\\", "cval\"&\$\\")),
                        body = mapOf("k" to "v"),
                        requestBodyMediaType = "application/json; ext=\"\$req\"",
                        expectedBody = mapOf("ok" to true),
                        responseBodyMediaType = "application/json; ext=\"\$res\"",
                        expectedBodyKind = ExpectedBodyKind.ASSERTION,
                        expectedStatusCode = 200,
                    ),
                ),
            )
            val templateVars = mapOf("baseUrl" to "https://example.com/\$v1/\"api\"\\a&b")

            val javaDir = tempDir.resolve("java").toFile().apply { mkdirs() }
            val kotlinDir = tempDir.resolve("kotlin").toFile().apply { mkdirs() }
            TemplateArtifactGenerator(
                javaDir,
                mapOf("templateSet" to "restassured-java", "templateVariables" to templateVars),
            ).generateTests(suite)
            TemplateArtifactGenerator(
                kotlinDir,
                mapOf("templateSet" to "restassured-kotlin", "templateVariables" to templateVars),
            ).generateTests(suite)

            val expectedClass = "OpTopTagXTest"
            for (code in listOf(
                javaDir.resolve("$expectedClass.java").readText(),
                kotlinDir.resolve("$expectedClass.kt").readText(),
            )) {
                assertThat(code)
                    .contains("""@DisplayName("Tests for op \"\u0024top\" & <tag>\\x")""")
                    .contains("""RestAssured.baseURI = "https://example.com/\u0024v1/\"api\"\\a&b"""")
                    .contains("""@DisplayName("Case \"\u0024filter\" & <xml>\\y")""")
                    .contains("""requestSpec.header("X-\u0024Hdr\"\\", "hval\"&\u0024\\")""")
                    .contains("""requestSpec.header("Content-Type", "application/json; ext=\"\u0024req\"")""")
                    .contains("""requestSpec.header("Accept", "application/json; ext=\"\u0024res\"")""")
                    .contains("""requestSpec.pathParam("\u0024id\"\\", "pval\"&\u0024\\")""")
                    .contains("""requestSpec.queryParam("\u0024top\"\\", "qval\"&\u0024\\")""")
                    .contains("""requestSpec.cookie("\u0024ck\"\\", "cval\"&\u0024\\")""")
                    .contains("""requestSpec.post("/\u0024metadata/\"seg\"\\1")""")
                    .doesNotContain("&quot;", "&amp;", "&lt;", "&gt;")
            }
        }

        @Test
        @DisplayName("should preserve raw context fields for custom templates")
        fun shouldPreserveRawContextFieldsForCustomTemplates(@TempDir tempDir: Path) {
            val templateDir = tempDir.resolve("custom").toFile().apply { mkdirs() }
            File(templateDir, "class.mustache").writeText(
                """
                rawOp={{{operationName}}}
                rawBase={{{customVariables.baseUrl}}}
                {{#methods}}
                rawCase={{{testCaseName}}}
                rawPath={{{path}}}
                rawReqMt={{{requestBodyMediaType}}}
                rawResMt={{{responseBodyMediaType}}}
                rawMethod={{{httpMethod}}}
                {{#queryParams}}rawKey={{{key}}}|rawVal={{{value}}}{{/queryParams}}
                {{#requestBody}}rawBody={{{requestBody.rawBody}}}{{/requestBody}}
                {{/methods}}
                """.trimIndent(),
            )
            val outDir = tempDir.resolve("out").toFile().apply { mkdirs() }
            val suite = TestSuite(
                path = "/\$metadata",
                method = "POST",
                operationName = "raw\$Op",
                testCases = listOf(
                    TestCase(
                        name = "raw\$Case",
                        method = "POST",
                        path = "/\$metadata",
                        queryParams = mapOf("\$top" to "5"),
                        body = mapOf("a" to "\$1"),
                        requestBodyMediaType = "application/json",
                        responseBodyMediaType = "application/json",
                        expectedStatusCode = 200,
                    ),
                ),
            )

            TemplateArtifactGenerator(
                outDir,
                mapOf(
                    "templateSet" to "custom",
                    "customTemplateDir" to templateDir.absolutePath,
                    "classTemplatePath" to "class.mustache",
                    "outputFileExtension" to "txt",
                    "templateVariables" to mapOf("baseUrl" to "https://example.com/\$raw"),
                ),
            ).generateTests(suite)

            val rendered = outDir.resolve("RawOpTest.txt").readText()
            assertThat(rendered)
                .contains("rawOp=raw\$Op")
                .contains("rawBase=https://example.com/\$raw")
                .contains("rawCase=raw\$Case")
                .contains("rawPath=/\$metadata")
                .contains("rawReqMt=application/json")
                .contains("rawResMt=application/json")
                .contains("rawMethod=post")
                .contains("rawKey=\$top|rawVal=5")
                .contains("""rawBody={"a":"$1"}""")
        }
    }

    @Nested
    @DisplayName("Identifier sanitization and collision contracts")
    inner class IdentifierSanitizationTests {

        @Test
        @DisplayName("should sanitize digit-leading, empty, and punctuation-only operation names")
        fun shouldSanitizeInvalidClassNames(@TempDir tempDir: Path) {
            val cases = listOf(
                Triple("58acde9900", "/items", "Op58acde9900Test"),
                Triple("1foryouGetVoucher", "/voucher", "Op1foryouGetVoucherTest"),
                Triple("", "/empty", "TestTest"),
                Triple("---", "/dashes", "TestTest"),
                Triple(null, "/123/items", "Op123ItemsTest"),
            )

            for ((index, spec) in cases.withIndex()) {
                val (opName, path, expectedClass) = spec
                val outDir = tempDir.resolve("case-$index").toFile().apply { mkdirs() }
                val suite = TestSuite(
                    path = path,
                    method = "GET",
                    operationName = opName,
                    testCases = listOf(
                        TestCase(name = "ok", method = "GET", path = path, expectedStatusCode = 200),
                    ),
                )
                TemplateArtifactGenerator(outDir, mapOf("templateSet" to "restassured-java")).generateTests(suite)
                val generated = outDir.resolve("$expectedClass.java")
                assertThat(generated).exists()
                assertThat(generated.readText()).contains("public class $expectedClass {")
            }
        }

        @Test
        @DisplayName("should still fail loudly on class name collisions including Op-prefixed collisions")
        fun shouldStillFailOnClassNameCollision(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
            val first = TestSuite(
                path = "/a",
                method = "GET",
                operationName = "123",
                testCases = listOf(TestCase(name = "ok", method = "GET", path = "/a", expectedStatusCode = 200)),
            )
            val second = TestSuite(
                path = "/b",
                method = "GET",
                operationName = "op123",
                testCases = listOf(TestCase(name = "ok", method = "GET", path = "/b", expectedStatusCode = 200)),
            )

            generator.generateTests(first)
            assertThatThrownBy { generator.generateTests(second) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: operations '123' and 'op123' both generate 'Op123Test.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
        }

        @Test
        @DisplayName("should validate method names after applying methodPrefix and methodSuffix")
        fun shouldValidateMethodNamesAfterAffixes(@TempDir tempDir: Path) {
            val suite = TestSuite(
                path = "/users",
                method = "GET",
                operationName = "getUsers",
                testCases = listOf(
                    TestCase(name = "up", method = "GET", path = "/users", expectedStatusCode = 200),
                    TestCase(name = "---", method = "GET", path = "/users", expectedStatusCode = 200),
                ),
            )

            // methodPrefix="set" + "up" -> "setup" (collides with @BeforeAll setup()) -> "testSetup"
            val setPrefixDir = tempDir.resolve("set-prefix").toFile().apply { mkdirs() }
            TemplateArtifactGenerator(
                setPrefixDir,
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf("methodPrefix" to "set"),
                ),
            ).generateTests(suite)
            val setPrefixCode = setPrefixDir.resolve("GetUsersTest.java").readText()
            assertThat(setPrefixCode)
                .contains("public void testSetup()")
                .contains("public void settest()")

            // methodPrefix="123_" -> starts with digit -> "test123_up"
            val digitPrefixDir = tempDir.resolve("digit-prefix").toFile().apply { mkdirs() }
            TemplateArtifactGenerator(
                digitPrefixDir,
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf("methodPrefix" to "123_"),
                ),
            ).generateTests(suite)
            assertThat(digitPrefixDir.resolve("GetUsersTest.java").readText())
                .contains("public void test123_up()")
        }
    }

    @Nested
    @DisplayName("Large body chunking")
    inner class LargeBodyChunkingTests {

        @Test
        @DisplayName("should chunk >16384-char bodies via StringBuilder in Java only and keep ordinary literals in Kotlin")
        fun shouldChunkLargeBodiesInJavaOnly(@TempDir tempDir: Path) {
            val hugeString = "x".repeat(70_000)
            val suite = TestSuite(
                path = "/bulk",
                method = "POST",
                operationName = "bulkUpload",
                testCases = listOf(
                    TestCase(
                        name = "Large bodies",
                        method = "POST",
                        path = "/bulk",
                        body = mapOf("payload" to hugeString),
                        requestBodyMediaType = "application/json",
                        expectedBody = mapOf("echo" to hugeString),
                        responseBodyMediaType = "application/json",
                        expectedBodyKind = ExpectedBodyKind.ASSERTION,
                        expectedStatusCode = 200,
                    ),
                    TestCase(
                        name = "Small bodies",
                        method = "POST",
                        path = "/bulk",
                        body = mapOf("payload" to "small"),
                        requestBodyMediaType = "application/json",
                        expectedBody = mapOf("echo" to "small"),
                        responseBodyMediaType = "application/json",
                        expectedBodyKind = ExpectedBodyKind.ASSERTION,
                        expectedStatusCode = 200,
                    ),
                ),
            )

            val javaDir = tempDir.resolve("java").toFile().apply { mkdirs() }
            val kotlinDir = tempDir.resolve("kotlin").toFile().apply { mkdirs() }
            TemplateArtifactGenerator(javaDir, mapOf("templateSet" to "restassured-java")).generateTests(suite)
            TemplateArtifactGenerator(kotlinDir, mapOf("templateSet" to "restassured-kotlin")).generateTests(suite)

            val javaCode = javaDir.resolve("BulkUploadTest.java").readText()
            assertThat(javaCode)
                .contains("String requestBody = new StringBuilder().append(")
                .contains("String expectedBodyJson = new StringBuilder().append(")
                .contains("""String requestBody = "{\"payload\":\"small\"}";""")
                .contains("""String expectedBodyJson = "{\"echo\":\"small\"}";""")

            val kotlinCode = kotlinDir.resolve("BulkUploadTest.kt").readText()
            assertThat(kotlinCode)
                .doesNotContain("StringBuilder")
                .contains("""val requestBody = "{\"payload\":\"$hugeString\"}"""")
                .contains("""val expectedBodyJson = "{\"echo\":\"$hugeString\"}"""")
        }
    }
}
