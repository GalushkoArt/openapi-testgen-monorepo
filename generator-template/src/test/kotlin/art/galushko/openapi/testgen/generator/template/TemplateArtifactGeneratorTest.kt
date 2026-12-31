package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.KeyValuePair
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.qameta.allure.Story
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.stream.Stream

@Epic("Generator")
@Feature("TemplateArtifactGenerator")
@DisplayName("TemplateArtifactGenerator Tests")
class TemplateArtifactGeneratorTest {

    private val basicTestSuite = TestSuite(
        path = "/users",
        method = "POST",
        operationName = "createUser",
        testCases = listOf(
            TestCase(
                name = "Valid Case",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
                body = mapOf("name" to "John"),
            ),
        )
    )

    @Nested
    @Story("Class Name Generation")
    @DisplayName("Class Name Generation")
    inner class ClassNameGenerationTests {

        fun classNameProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(
                "From operationName",
                TestSuite(path = "/users", method = "POST", operationName = "createUser", testCases = emptyList()),
                emptyMap<String, Any?>(),
                "CreateUserTest"
            ),
            Arguments.of(
                "From fallback operationName (method + path)",
                TestSuite(
                    path = "/users/{userId}/orders",
                    method = "GET",
                    operationName = "get /users/{userId}/orders",
                    testCases = emptyList()
                ),
                emptyMap<String, Any?>(),
                "GetUsersUserIdOrdersTest"
            ),
            Arguments.of(
                "From path when no operationName",
                TestSuite(path = "/users/{userId}/orders", method = "GET", operationName = null, testCases = emptyList()),
                emptyMap<String, Any?>(),
                "UsersOrdersTest"
            ),
            Arguments.of(
                "Path with only parameters falls back to ApiTest",
                TestSuite(path = "/{id}", method = "GET", operationName = null, testCases = emptyList()),
                emptyMap<String, Any?>(),
                "ApiTestTest"
            ),
            Arguments.of(
                "Empty path falls back to ApiTest",
                TestSuite(path = "/", method = "GET", operationName = null, testCases = emptyList()),
                emptyMap<String, Any?>(),
                "ApiTestTest"
            ),
            Arguments.of(
                "Custom classSuffix from templateVariables",
                TestSuite(path = "/users", method = "GET", operationName = "getUser", testCases = emptyList()),
                mapOf("classSuffix" to "Api"),
                "GetUserApi"
            ),
            Arguments.of(
                "Path with multiple segments",
                TestSuite(path = "/api/v1/users/{id}/profile", method = "GET", operationName = null, testCases = emptyList()),
                emptyMap<String, Any?>(),
                "ApiV1UsersProfileTest"
            ),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("classNameProvider")
        @DisplayName("should generate correct class name")
        fun shouldGenerateCorrectClassName(
            scenario: String,
            testSuite: TestSuite,
            templateVariables: Map<String, Any?>,
            expectedClassName: String,
            @TempDir tempDir: Path,
        ) {
            val options = mapOf(
                "templateSet" to "restassured-java",
                "templateVariables" to templateVariables,
            )
            val generator = TemplateArtifactGenerator(tempDir.toFile(), options)

            step("Generate tests for suite") {
                generator.generateTests(testSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify generated file name contains expected class name") {
                val generatedFile = tempDir.resolve("$expectedClassName.java").toFile()
                assertThat(generatedFile).exists()
            }
        }
    }

    @Nested
    @Story("Method Name Generation")
    @DisplayName("Method Name Generation")
    inner class MethodNameGenerationTests {

        @Test
        @DisplayName("should convert test case name to camelCase method name")
        @Description("Verifies that spaces and special characters are handled correctly")
        fun shouldConvertTestCaseNameToCamelCase(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Invalid Body: Missing Field",
                method = "POST",
                path = "/users",
                expectedStatusCode = 400,
            )
            val testSuite = basicTestSuite.copy(testCases = listOf(testCase))

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify method name in generated file") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).contains("invalidBodyMissingField")
            }
        }

        @Test
        @DisplayName("should apply methodPrefix from templateVariables")
        @Description("Verifies that methodPrefix is prepended to method names")
        fun shouldApplyMethodPrefix(@TempDir tempDir: Path) {
            val testCase = createMinimalTestCase()
            val testSuite = basicTestSuite.copy(testCases = listOf(testCase))

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf("methodPrefix" to "test_"),
                )
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify method name has prefix") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).contains("test_validCase")
            }
        }

        @Test
        @DisplayName("should apply methodSuffix from templateVariables")
        @Description("Verifies that methodSuffix is appended to method names")
        fun shouldApplyMethodSuffix(@TempDir tempDir: Path) {
            val testCase = createMinimalTestCase()
            val testSuite = basicTestSuite.copy(testCases = listOf(testCase))

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf("methodSuffix" to "_negative"),
                )
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify method name has suffix") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).contains("validCase_negative")
            }
        }
    }

    @Nested
    @Story("Context Creation")
    @DisplayName("Context Creation")
    inner class ContextCreationTests {

        @Test
        @DisplayName("should include all test case fields in generated output")
        @Description("Verifies that headers, params, cookies, body are rendered")
        fun shouldIncludeAllTestCaseFields(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Full Test Case",
                method = "POST",
                path = "/users/{userId}",
                expectedStatusCode = 200,
                headers = listOf(
                    KeyValuePair("Authorization", "Bearer token123"),
                    KeyValuePair("X-Request-Id", "req-001"),
                ),
                pathParams = mapOf("userId" to "42"),
                queryParams = mapOf("include" to "profile"),
                cookie = listOf(KeyValuePair("session", "abc123")),
                body = mapOf("name" to "John", "email" to "john@example.com"),
            )
            val testSuite = basicTestSuite.copy(testCases = listOf(testCase))

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify generated content includes all fields") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("Authorization")
                assertThat(content).contains("Bearer token123")
                assertThat(content).contains("X-Request-Id")
                assertThat(content).contains("pathParam(\"userId\"")
                assertThat(content).contains("queryParam(\"include\"")
            }
        }

        fun shouldHaveBodyProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("POST should have body", "POST", true),
            Arguments.of("PUT should have body", "PUT", true),
            Arguments.of("PATCH should have body", "PATCH", true),
            Arguments.of("GET should not have body", "GET", false),
            Arguments.of("DELETE should not have body", "DELETE", false),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("shouldHaveBodyProvider")
        @DisplayName("should compute shouldHaveBody correctly")
        fun shouldComputeShouldHaveBodyCorrectly(
            scenario: String,
            httpMethod: String,
            shouldHaveContentTypeHeader: Boolean,
            @TempDir tempDir: Path,
        ) {
            val testCase = TestCase(
                name = "Test",
                method = httpMethod,
                path = "/test",
                expectedStatusCode = 200,
            )
            val testSuite = TestSuite(
                path = "/test",
                method = httpMethod,
                operationName = "testOp",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify Content-Type header presence") {
                val generatedFile = tempDir.resolve("TestOpTest.java").toFile()
                val content = generatedFile.readText()

                if (shouldHaveContentTypeHeader) {
                    assertThat(content).contains("Content-Type")
                } else {
                    assertThat(content).doesNotContain("Content-Type")
                }
            }
        }

        @Test
        @DisplayName("should use requestBodyMediaType when provided")
        @Description("Verifies that custom request body media type is used for Content-Type header")
        fun shouldUseRequestBodyMediaTypeWhenProvided(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Custom request media type",
                method = "POST",
                path = "/test",
                expectedStatusCode = 200,
                body = mapOf("value" to "test"),
                requestBodyMediaType = "application/hal+json",
            )
            val testSuite = TestSuite(
                path = "/test",
                method = "POST",
                operationName = "testOp",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify custom Content-Type header") {
                val generatedFile = tempDir.resolve("TestOpTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("header(\"Content-Type\", \"application/hal+json\")")
                assertThat(content).doesNotContain("header(\"Content-Type\", \"application/json\")")
            }
        }

        @Test
        @DisplayName("should use responseBodyMediaType for Accept header")
        @Description("Verifies that Accept header is generated from response media type")
        fun shouldUseResponseBodyMediaTypeForAcceptHeader(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Custom response media type",
                method = "GET",
                path = "/test",
                expectedStatusCode = 200,
                expectedBody = mapOf("status" to "ok"),
                responseBodyMediaType = "application/problem+json",
            )
            val testSuite = TestSuite(
                path = "/test",
                method = "GET",
                operationName = "testOp",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify Accept header") {
                val generatedFile = tempDir.resolve("TestOpTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("header(\"Accept\", \"application/problem+json\")")
            }
        }

        @Test
        @DisplayName("should flatten query params with JSON array values")
        @Description("Verifies that an ArrayNode is sent like the list of its elements")
        fun shouldFlattenQueryParamsWithArrayNodeValues(@TempDir tempDir: Path) {
            val tags = JsonNodeFactory.instance.arrayNode().add("kotlin").add(2).addNull()
            val testSuite = TestSuite(
                path = "/search",
                method = "GET",
                operationName = "search",
                testCases = listOf(
                    TestCase(name = "Array node", method = "GET", path = "/search", expectedStatusCode = 200, queryParams = mapOf("tags" to tags))
                ),
            )

            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java")).generateTests(testSuite)

            assertThat(tempDir.resolve("SearchTest.java").toFile().readLines().filter { "queryParam(" in it }.map { it.trim() })
                .containsExactly(
                    "requestSpec.queryParam(\"tags\", \"kotlin\");",
                    "requestSpec.queryParam(\"tags\", \"2\");",
                    "requestSpec.queryParam(\"tags\", \"\");",
                )
        }

        @Test
        @DisplayName("should flatten query params with list values")
        @Description("Verifies that list query param values are flattened to multiple params")
        fun shouldFlattenQueryParamsWithListValues(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Test with list param",
                method = "GET",
                path = "/search",
                expectedStatusCode = 200,
                queryParams = mapOf("tags" to listOf("kotlin", "java", "scala")),
            )
            val testSuite = TestSuite(
                path = "/search",
                method = "GET",
                operationName = "search",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify all list values are present") {
                val generatedFile = tempDir.resolve("SearchTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("queryParam(\"tags\", \"kotlin\")")
                assertThat(content).contains("queryParam(\"tags\", \"java\")")
                assertThat(content).contains("queryParam(\"tags\", \"scala\")")
            }
        }

        @Test
        @DisplayName("should serialize body to JSON")
        @Description("Verifies that request body is serialized to JSON correctly")
        fun shouldSerializeBodyToJson(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Test with body",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
                body = mapOf(
                    "name" to "John",
                    "age" to 30,
                    "active" to true,
                ),
            )
            val testSuite = basicTestSuite.copy(testCases = listOf(testCase))

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify body contains JSON") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("requestBody")
                assertThat(content).contains("name")
                assertThat(content).contains("John")
            }
        }

        @Test
        @DisplayName("should serialize structured query params as JSON strings")
        fun shouldSerializeStructuredQueryParamsAsJsonStrings(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Structured query param",
                method = "GET",
                path = "/search",
                expectedStatusCode = 200,
                queryParams = mapOf("filter" to mapOf("status" to "ACTIVE", "page" to 1)),
            )
            val testSuite = TestSuite(
                path = "/search",
                method = "GET",
                operationName = "search",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify structured param is JSON-serialized") {
                val generatedFile = tempDir.resolve("SearchTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("queryParam(\"filter\", \"{\\\"status\\\":\\\"ACTIVE\\\",\\\"page\\\":1}\")")
                assertThat(content).doesNotContain("{status=ACTIVE, page=1}")
            }
        }

        @Test
        @DisplayName("should add manual completion comment for structured form request bodies")
        fun shouldAddManualCompletionCommentForStructuredFormRequestBodies(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Form request",
                method = "POST",
                path = "/forms",
                expectedStatusCode = 200,
                body = mapOf(
                    "userId" to "u-123",
                    "items" to listOf(
                        mapOf("sku" to "SKU-1", "quantity" to 1),
                    ),
                ),
                requestBodyMediaType = "application/x-www-form-urlencoded",
            )
            val testSuite = TestSuite(
                path = "/forms",
                method = "POST",
                operationName = "createForm",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify structured form body falls back to manual completion") {
                val generatedFile = tempDir.resolve("CreateFormTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("header(\"Content-Type\", \"application/x-www-form-urlencoded\")")
                assertThat(content).contains("Manual request body serialization required for media type 'application/x-www-form-urlencoded'")
                assertThat(content).contains("String requestBody = \"\";")
            }
        }

        @Test
        @DisplayName("should use raw XML request bodies when body is already a string")
        fun shouldUseRawXmlRequestBodiesWhenBodyIsString(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "XML request",
                method = "POST",
                path = "/xml",
                expectedStatusCode = 200,
                body = "<user><name>John</name></user>",
                requestBodyMediaType = "application/xml",
            )
            val testSuite = TestSuite(
                path = "/xml",
                method = "POST",
                operationName = "createXmlUser",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify XML body is not JSON-quoted") {
                val generatedFile = tempDir.resolve("CreateXmlUserTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("String requestBody = \"<user><name>John")
                assertThat(content).contains("requestSpec.body(requestBody);")
                assertThat(content).doesNotContain("\\\"<user><name>John</name></user>\\\"")
            }
        }

        @Test
        @DisplayName("should emit manual response-assertion comment for non-JSON expected body")
        @Description("Verifies the non-JSON branch of createResponseAssertionPlan: structured body with XML media type yields a TODO and a JSON preview")
        fun shouldEmitManualResponseAssertionForStructuredXmlResponseBody(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Structured XML response",
                method = "GET",
                path = "/xml",
                expectedStatusCode = 200,
                expectedBody = mapOf("name" to "John"),
                responseBodyMediaType = "application/xml",
                expectedBodyKind = ExpectedBodyKind.ASSERTION,
            )
            val testSuite = TestSuite(
                path = "/xml",
                method = "GET",
                operationName = "getXmlUser",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify manual response-assertion TODO is emitted and no JSON assertion is invoked") {
                val generatedFile = tempDir.resolve("GetXmlUserTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains(
                    "Manual response assertion required for media type 'application/xml'"
                )
                // The JSON-assertion branch emits `String expectedBodyJson = ...;` plus a call
                // to the helper. The helper itself is always defined on the class, but the
                // per-method invocation must not be present for non-JSON media types.
                assertThat(content).doesNotContain("String expectedBodyJson =")
                assertThat(content).doesNotContain("assertExpectedJsonBody(expectedBodyJson")
            }
        }

        @Test
        @DisplayName("should emit manual response-assertion comment for primitive non-JSON expected body")
        @Description("Verifies the non-JSON branch with a primitive body uses toString() rather than JSON serialization")
        fun shouldEmitManualResponseAssertionForPrimitiveNonJsonResponseBody(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Plain text response",
                method = "GET",
                path = "/plain",
                expectedStatusCode = 200,
                expectedBody = "hello world",
                responseBodyMediaType = "text/plain",
                expectedBodyKind = ExpectedBodyKind.ASSERTION,
            )
            val testSuite = TestSuite(
                path = "/plain",
                method = "GET",
                operationName = "getPlain",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify manual response-assertion TODO is emitted and no JSON assertion is invoked") {
                val generatedFile = tempDir.resolve("GetPlainTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains(
                    "Manual response assertion required for media type 'text/plain'"
                )
                assertThat(content).doesNotContain("String expectedBodyJson =")
                assertThat(content).doesNotContain("assertExpectedJsonBody(expectedBodyJson")
            }
        }

        @Test
        @DisplayName("should add manual completion comment for structured XML request bodies")
        fun shouldAddManualCompletionCommentForStructuredXmlRequestBodies(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Structured XML request",
                method = "POST",
                path = "/xml",
                expectedStatusCode = 200,
                body = mapOf("name" to "John"),
                requestBodyMediaType = "application/xml",
            )
            val testSuite = TestSuite(
                path = "/xml",
                method = "POST",
                operationName = "createXmlUser",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify manual placeholder is emitted instead of invalid XML") {
                val generatedFile = tempDir.resolve("CreateXmlUserTest.java").toFile()
                val content = generatedFile.readText()

                assertThat(content).contains("Manual request body serialization required for media type 'application/xml'")
                assertThat(content).contains("String requestBody = \"\";")
                assertThat(content).doesNotContain("{\\\"name\\\":\\\"John\\\"}")
            }
        }

        @Test
        @DisplayName("should render slash and dollar values as compilable string literals")
        @Description("Values containing '/' and '$' (URLs, money amounts) must not use JSON-only escapes in generated source")
        fun shouldRenderSlashAndDollarValuesAsCompilableLiterals(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Url body",
                method = "POST",
                path = "/links",
                expectedStatusCode = 201,
                body = mapOf(
                    "url" to "https://example.com/callback",
                    "label" to "pay $10",
                ),
            )
            val testSuite = TestSuite(
                path = "/links",
                method = "POST",
                operationName = "createLink",
                testCases = listOf(testCase),
            )

            step("Generate tests with the Java template set") {
                TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                    .generateTests(testSuite)
            }
            step("Generate tests with the Kotlin template set") {
                TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-kotlin"))
                    .generateTests(testSuite)
            }

            step("Verify slashes stay unescaped and dollars are unicode-escaped in both languages") {
                for (fileName in listOf("CreateLinkTest.java", "CreateLinkTest.kt")) {
                    val content = tempDir.resolve(fileName).toFile().readText()
                    assertThat(content).contains("https://example.com/callback")
                    assertThat(content).contains("pay \\u002410")
                    assertThat(content).doesNotContain("\\/")
                }
            }
        }
    }

    @Nested
    @Story("WriteMode Behavior")
    @DisplayName("WriteMode Behavior")
    inner class WriteModeTests {

        @Test
        @DisplayName("should overwrite existing file when writeMode is OVERWRITE")
        @Description("Verifies that OVERWRITE mode replaces existing files")
        fun shouldOverwriteExistingFile(@TempDir tempDir: Path) {
            val existingFile = tempDir.resolve("CreateUserTest.java").toFile()
            existingFile.writeText("// Original content")

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "writeMode" to "OVERWRITE",
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify file was overwritten") {
                val content = existingFile.readText()
                assertThat(content).doesNotContain("// Original content")
                assertThat(content).contains("class CreateUserTest")
            }
        }

        @Test
        @DisplayName("should skip existing file when writeMode is SKIP_IF_EXISTS")
        @Description("Verifies that SKIP_IF_EXISTS mode preserves existing files")
        fun shouldSkipExistingFile(@TempDir tempDir: Path) {
            val existingFile = tempDir.resolve("CreateUserTest.java").toFile()
            existingFile.writeText("// Original content")

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "writeMode" to "SKIP_IF_EXISTS",
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify file was not overwritten") {
                val content = existingFile.readText()
                assertThat(content).isEqualTo("// Original content")
            }
        }

        @Test
        @DisplayName("should propagate write failures to the caller")
        @Description("Verifies that an IOException during artifact writing fails the run instead of being logged and swallowed")
        fun shouldPropagateWriteFailure(@TempDir tempDir: Path) {
            // Create a regular file at the path the generator will use as its output directory.
            // Writing CreateUserTest.java inside this "directory" fails with an IOException.
            val fileAsDir = tempDir.resolve("not-a-directory").toFile()
            fileAsDir.writeText("blocker")
            assertThat(fileAsDir.isFile).isTrue

            val generator = TemplateArtifactGenerator(
                fileAsDir,
                mapOf("templateSet" to "restassured-java"),
            )

            step("Generate tests into an output path that is actually a file") {
                assertThatThrownBy {
                    generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
                }.isInstanceOf(IOException::class.java)
            }

            step("Verify the blocking file was not replaced by a directory") {
                assertThat(fileAsDir.isFile).isTrue
                assertThat(fileAsDir.readText()).isEqualTo("blocker")
            }
        }

        @Test
        @DisplayName("should create new file when writeMode is SKIP_IF_EXISTS and file does not exist")
        @Description("Verifies that SKIP_IF_EXISTS mode creates new files")
        fun shouldCreateNewFileWhenNotExists(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "writeMode" to "SKIP_IF_EXISTS",
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify file was created") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                assertThat(generatedFile).exists()
                assertThat(generatedFile.readText()).contains("class CreateUserTest")
            }
        }

        @Test
        @DisplayName("should still fail on class name collision when writeMode is SKIP_IF_EXISTS")
        fun shouldDetectClassNameCollisionUnderSkipIfExists(@TempDir tempDir: Path) {
            val existingFile = tempDir.resolve("GetUserTest.java").toFile()
            existingFile.writeText("// Original content")

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "writeMode" to "SKIP_IF_EXISTS",
                )
            )

            val firstSuite = basicTestSuite.copy(operationName = "get-user", testCases = listOf(createMinimalTestCase()))
            val collidingSuite = basicTestSuite.copy(operationName = "get_user", testCases = listOf(createMinimalTestCase()))

            generator.generateTests(firstSuite)
            assertThatThrownBy { generator.generateTests(collidingSuite) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: operations 'get-user' and 'get_user' both generate 'GetUserTest.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
            assertThat(existingFile.readText()).isEqualTo("// Original content")
        }
    }

    @Nested
    @Story("Template Loading")
    @DisplayName("Template Loading")
    inner class TemplateLoadingTests {

        @Test
        @DisplayName("should load template from classpath")
        @Description("Verifies that templates are loaded from resources")
        fun shouldLoadTemplateFromClasspath(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify file was generated using classpath template") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                assertThat(generatedFile).exists()
                assertThat(generatedFile.readText()).contains("RestAssured")
            }
        }

        @Test
        @DisplayName("should load template from custom directory")
        @Description("Verifies that custom template directory is used when specified")
        fun shouldLoadTemplateFromCustomDirectory(@TempDir tempDir: Path) {
            val customTemplateDir = tempDir.resolve("custom-templates").toFile()
            customTemplateDir.mkdirs()

            val classTemplate = File(customTemplateDir, "class.mustache")
            classTemplate.writeText(
                """
                // Custom Template
                public class {{className}} {
                {{#methods}}
                    public void {{methodName}}() {}
                {{/methods}}
                }
                """.trimIndent()
            )

            val outputDir = tempDir.resolve("output").toFile()
            outputDir.mkdirs()

            val generator = TemplateArtifactGenerator(
                outputDir,
                mapOf(
                    "templateSet" to "custom",
                    "customTemplateDir" to customTemplateDir.absolutePath,
                    "classTemplatePath" to "class.mustache",
                    "outputFileExtension" to "java",
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify custom template was used") {
                val generatedFile = File(outputDir, "CreateUserTest.java")
                assertThat(generatedFile).exists()
                assertThat(generatedFile.readText()).contains("// Custom Template")
            }
        }

        @Test
        @DisplayName("should throw when template not found in classpath")
        @Description("Verifies that missing classpath template throws IllegalStateException")
        fun shouldThrowWhenTemplateNotFoundInClasspath(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "nonexistent-template",
                    "outputFileExtension" to "java",
                )
            )

            assertThatThrownBy {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("Failed to load template")
        }

        @Test
        @DisplayName("should throw when custom template not found")
        @Description("Verifies that missing custom template throws IllegalStateException")
        fun shouldThrowWhenCustomTemplateNotFound(@TempDir tempDir: Path) {
            val emptyTemplateDir = tempDir.resolve("empty-templates").toFile()
            emptyTemplateDir.mkdirs()

            val outputDir = tempDir.resolve("output").toFile()
            outputDir.mkdirs()

            val generator = TemplateArtifactGenerator(
                outputDir,
                mapOf(
                    "templateSet" to "custom",
                    "customTemplateDir" to emptyTemplateDir.absolutePath,
                    "classTemplatePath" to "missing.mustache",
                    "outputFileExtension" to "java",
                )
            )

            assertThatThrownBy {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("Custom template not found")
        }
    }

    @Nested
    @Story("camelCaseName Utility")
    @DisplayName("camelCaseName Utility")
    inner class CamelCaseNameTests {

        fun camelCaseProvider(): Stream<Arguments> = Stream.of(
            Arguments.of("null input", null, true, "test"),
            Arguments.of("empty input", "", true, "test"),
            Arguments.of("underscore separator with capitalize", "hello_world", true, "HelloWorld"),
            Arguments.of("hyphen separator without capitalize", "hello-world", false, "helloWorld"),
            Arguments.of("space separator with capitalize", "hello world", true, "HelloWorld"),
            Arguments.of("colon separator without capitalize", "path:segment", false, "pathSegment"),
            Arguments.of("mixed separators", "hello_world-test:case", true, "HelloWorldTestCase"),
            Arguments.of("already camelCase", "alreadyCamel", false, "alreadyCamel"),
            Arguments.of("single word capitalize", "word", true, "Word"),
            Arguments.of("single word no capitalize", "Word", false, "word"),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("camelCaseProvider")
        @DisplayName("should convert to camelCase correctly")
        @Suppress("UnusedParameter") // capitalizeFirst documents the test scenario context
        fun shouldConvertToCamelCaseCorrectly(
            scenario: String,
            input: String?,
            capitalizeFirst: Boolean,
            expected: String,
            @TempDir tempDir: Path,
        ) {
            // Test via method name generation which uses camelCaseName internally
            val testCase = TestCase(
                name = input ?: "",
                method = "GET",
                path = "/test",
                expectedStatusCode = 200,
            )
            val testSuite = TestSuite(
                path = "/test",
                method = "GET",
                operationName = "testOp",
                testCases = listOf(testCase),
            )

            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java")
            )

            step("Generate tests") {
                generator.generateTests(testSuite)
            }

            step("Verify method name follows camelCase rules") {
                val generatedFile = tempDir.resolve("TestOpTest.java").toFile()
                val content = generatedFile.readText()
                // Method names use capitalizeFirst=false, so we check the lowercase version
                if (input.isNullOrEmpty()) {
                    assertThat(content).contains("public void test()")
                } else {
                    assertThat(content).contains(expected.replaceFirstChar { it.lowercaseChar() })
                }
            }
        }
    }

    @Nested
    @Story("Template Variables")
    @DisplayName("Template Variables")
    inner class TemplateVariablesTests {

        @Test
        @DisplayName("should render package from templateVariables")
        @Description("Verifies that package template variable is rendered in output")
        fun shouldRenderPackage(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf(
                        "package" to "com.example.generated.tests",
                    ),
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify package is in generated file") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).contains("package com.example.generated.tests;")
            }
        }

        @Test
        @DisplayName("should render baseUrl from templateVariables")
        @Description("Verifies that baseUrl template variable is rendered in output")
        fun shouldRenderBaseUrl(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf(
                        "baseUrl" to "http://localhost:9090/api",
                    ),
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify baseUrl is in generated file") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).contains("http://localhost:9090/api")
            }
        }

        @Test
        @DisplayName("should render fileHeaderComment when provided")
        @Description("Verifies that fileHeaderComment is rendered at the top of the file")
        fun shouldRenderFileHeaderComment(@TempDir tempDir: Path) {
            val headerComment = "// Auto-generated by OpenAPI Test Generator"
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf(
                    "templateSet" to "restassured-java",
                    "fileHeaderComment" to headerComment,
                )
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify header comment is in generated file") {
                val generatedFile = tempDir.resolve("CreateUserTest.java").toFile()
                val content = generatedFile.readText()
                assertThat(content).startsWith(headerComment)
            }
        }
    }

    @Nested
    @Story("Kotlin Template")
    @DisplayName("Kotlin Template Generation")
    inner class KotlinTemplateTests {

        @Test
        @DisplayName("should generate Kotlin test file with .kt extension")
        @Description("Verifies that Kotlin template generates .kt files")
        fun shouldGenerateKotlinFile(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-kotlin")
            )

            step("Generate tests") {
                generator.generateTests(basicTestSuite.copy(testCases = listOf(createMinimalTestCase())))
            }

            step("Verify .kt file was generated") {
                val generatedFile = tempDir.resolve("CreateUserTest.kt").toFile()
                assertThat(generatedFile).exists()
                assertThat(generatedFile.readText()).contains("class CreateUserTest")
            }
        }
    }

    @Nested
    @Story("Request Rendering")
    @DisplayName("Request rendering per parameter location")
    inner class RequestRenderingTests {

        private val fullCase = TestCase(
            name = "Full Test Case",
            method = "POST",
            path = "/users/{userId}",
            expectedStatusCode = 200,
            headers = listOf(KeyValuePair("Authorization", "Bearer token123")),
            pathParams = mapOf("userId" to "42"),
            queryParams = mapOf("include" to "profile"),
            cookie = listOf(KeyValuePair("session", "abc123")),
            body = mapOf("name" to "John"),
        )

        @Test
        @DisplayName("Java template renders headers, path, query and cookie parameters")
        fun javaTemplateRendersEveryLocation(@TempDir tempDir: Path) {
            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                .generateTests(basicTestSuite.copy(testCases = listOf(fullCase)))

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains(
                """        requestSpec.header("Authorization", "Bearer token123");""",
                """        requestSpec.pathParam("userId", "42");""",
                """        requestSpec.queryParam("include", "profile");""",
                """        requestSpec.cookie("session", "abc123");""",
            )
        }

        @Test
        @DisplayName("Kotlin template renders headers, path, query and cookie parameters")
        fun kotlinTemplateRendersEveryLocation(@TempDir tempDir: Path) {
            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-kotlin"))
                .generateTests(basicTestSuite.copy(testCases = listOf(fullCase)))

            val content = tempDir.resolve("CreateUserTest.kt").toFile().readText()
            assertThat(content).contains(
                """        requestSpec.header("Authorization", "Bearer token123")""",
                """        requestSpec.pathParam("userId", "42")""",
                """        requestSpec.queryParam("include", "profile")""",
                """        requestSpec.cookie("session", "abc123")""",
            )
        }
    }

    @Nested
    @Story("Naming")
    @DisplayName("Unique method and class names")
    inner class NamingTests {

        @Test
        @DisplayName("case names that collapse to the same identifier get numbered method names")
        fun methodNamesAreUnique(@TempDir tempDir: Path) {
            val suite = basicTestSuite.copy(
                testCases = listOf(
                    createMinimalTestCase().copy(name = "a-b"),
                    createMinimalTestCase().copy(name = "a b", expectedStatusCode = 400),
                )
            )

            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java")).generateTests(suite)

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains("public void aB()", "public void aB2()")
        }

        @Test
        @DisplayName("operations that generate the same class name fail instead of overwriting each other")
        fun classNameCollisionFails(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
            val first = basicTestSuite.copy(operationName = "get-user", testCases = listOf(createMinimalTestCase()))
            val second = basicTestSuite.copy(operationName = "get_user", testCases = listOf(createMinimalTestCase()))

            generator.generateTests(first)

            assertThatThrownBy { generator.generateTests(second) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: operations 'get-user' and 'get_user' both generate 'GetUserTest.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
        }

        @Test
        @DisplayName("a class name collision inside one run is found before any file is written")
        fun classNameCollisionWritesNothing(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
            val suites = listOf("list-users", "get-user", "get_user")
                .map { basicTestSuite.copy(operationName = it, testCases = listOf(createMinimalTestCase())) }

            assertThatThrownBy { generator.generateTests(suites) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: operations 'get-user' and 'get_user' both generate 'GetUserTest.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
            assertThat(tempDir).isEmptyDirectory()
        }

        @Test
        @DisplayName("a file name pattern without the class name fails for more than one operation")
        fun constantFileNameFailsForSeveralOperations(@TempDir tempDir: Path) {
            val options = mapOf("templateSet" to "restassured-java", "outputFileNamePattern" to "Suite.java")
            val suites = listOf("getUser", "listUsers")
                .map { basicTestSuite.copy(operationName = it, testCases = listOf(createMinimalTestCase())) }

            assertThatThrownBy { TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(suites) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: operations 'getUser' and 'listUsers' both generate 'Suite.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
            assertThat(tempDir).isEmptyDirectory()

            TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(suites.take(1))
            assertThat(tempDir.toFile().list()).containsExactly("Suite.java")
        }

        @Test
        @DisplayName("two operations with one name in one run fail instead of overwriting each other")
        fun sameOperationNameInOneRunFails(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
            val suites = listOf("/users", "/members")
                .map { TestSuite(path = it, method = "GET", operationName = "getUser", testCases = listOf(createMinimalTestCase())) }

            assertThatThrownBy { generator.generateTests(suites) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(
                    "Output file collision: two operations named 'getUser' both generate 'GetUserTest.java'. " +
                        "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
                )
            assertThat(tempDir).isEmptyDirectory()
        }

        @Test
        @DisplayName("a later call may generate the same operation again")
        fun sameOperationInSeparateCallsIsGeneratedAgain(@TempDir tempDir: Path) {
            val generator = TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
            val output = tempDir.resolve("GetUserTest.java").toFile()

            listOf("first run", "second run").forEach { caseName ->
                generator.generateTests(
                    basicTestSuite.copy(operationName = "getUser", testCases = listOf(createMinimalTestCase().copy(name = caseName)))
                )
                assertThat(output.readText()).contains("""@DisplayName("$caseName")""")
            }
        }
    }

    @Nested
    @Story("Response Policy")
    @DisplayName("Expected body kind")
    inner class ResponsePolicyTests {

        private fun caseWithBody(kind: ExpectedBodyKind) = TestCase(
            name = "Get status",
            method = "GET",
            path = "/status",
            expectedStatusCode = 200,
            expectedBody = mapOf("status" to "ok"),
            responseBodyMediaType = "application/json",
            expectedBodyKind = kind,
        )

        @Test
        @DisplayName("an EXAMPLE body is rendered as a comment and never asserted")
        fun exampleBodyIsNotAsserted(@TempDir tempDir: Path) {
            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                .generateTests(basicTestSuite.copy(testCases = listOf(caseWithBody(ExpectedBodyKind.EXAMPLE))))

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains(
                """        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"status":"ok"}"""
            )
            assertThat(content).doesNotContain("assertExpectedJsonBody(expectedBodyJson")
            assertThat(content).contains("response.then().statusCode(200);")
        }

        @Test
        @DisplayName("an ASSERTION body is compared as JSON")
        fun assertionBodyIsAsserted(@TempDir tempDir: Path) {
            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                .generateTests(basicTestSuite.copy(testCases = listOf(caseWithBody(ExpectedBodyKind.ASSERTION))))

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains("""        String expectedBodyJson = "{\"status\":\"ok\"}";""")
            assertThat(content).contains("        assertExpectedJsonBody(expectedBodyJson, responseBody);")
            assertThat(content).doesNotContain("Expected response body example")
        }
    }

    @Nested
    @Story("Disabled Cases")
    @DisplayName("Unsupported rendering plans")
    inner class DisabledCaseTests {

        @Test
        @DisplayName("a structured non-JSON request body is emitted as a @Disabled test with the reason")
        fun structuredNonJsonBodyIsDisabled(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Xml body",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
                body = mapOf("name" to "John"),
                requestBodyMediaType = "application/xml",
            )

            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                .generateTests(basicTestSuite.copy(testCases = listOf(testCase)))

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains(
                """    @Disabled("Request body for media type 'application/xml' needs manual serialization; see the TODO in the method body")"""
            )
            assertThat(content).contains("import org.junit.jupiter.api.Disabled;")
        }

        @Test
        @DisplayName("a scalar non-JSON request body stays enabled")
        fun scalarNonJsonBodyStaysEnabled(@TempDir tempDir: Path) {
            val testCase = TestCase(
                name = "Text body",
                method = "POST",
                path = "/users",
                expectedStatusCode = 201,
                body = "hello",
                requestBodyMediaType = "text/plain",
            )

            TemplateArtifactGenerator(tempDir.toFile(), mapOf("templateSet" to "restassured-java"))
                .generateTests(basicTestSuite.copy(testCases = listOf(testCase)))

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).doesNotContain("@Disabled(")
            assertThat(content).contains("""        String requestBody = "hello";""")
        }
    }

    @Nested
    @Story("Spring Boot 4 and Jackson 3")
    @DisplayName("Spring Boot 4 and Jackson 3 template variable rendering")
    inner class SpringBoot4AndJackson3Tests {

        @Test
        @DisplayName("restassured-java with springBootVersion=4 renders Jackson 3 JsonMapper and SpringBootTest")
        fun javaSpringBoot4Rendering(@TempDir tempDir: Path) {
            val options = mapOf(
                "templateSet" to "restassured-java",
                "templateVariables" to mapOf(
                    "package" to "com.example.boot4",
                    "baseUrl" to "http://localhost:8080/v1",
                    "springBootVersion" to "4",
                ),
            )

            TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(basicTestSuite)

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains(
                "import tools.jackson.core.JacksonException;",
                "import tools.jackson.databind.JsonNode;",
                "import tools.jackson.databind.json.JsonMapper;",
                "import org.springframework.boot.test.context.SpringBootTest;",
                "import org.springframework.beans.factory.annotation.Autowired;",
                "@SpringBootTest(",
                "    @Autowired\n    private JsonMapper objectMapper;",
                "        } catch (JacksonException e) {",
                "        } catch (JacksonException ignored) {",
                "            Assertions.assertEquals(expectedNode.asString(), responseBody);",
            )
            assertThat(content).doesNotContain(
                "com.fasterxml.jackson",
                "JsonProcessingException",
                "expectedNode.asText()",
            )
        }

        @Test
        @DisplayName("restassured-kotlin with springBootVersion=4 renders Jackson 3 JsonMapper and SpringBootTest")
        fun kotlinSpringBoot4Rendering(@TempDir tempDir: Path) {
            val options = mapOf(
                "templateSet" to "restassured-kotlin",
                "templateVariables" to mapOf(
                    "package" to "com.example.boot4",
                    "baseUrl" to "http://localhost:8080/v1",
                    "springBootVersion" to 4,
                ),
            )

            TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(basicTestSuite)

            val content = tempDir.resolve("CreateUserTest.kt").toFile().readText()
            assertThat(content).contains(
                "import tools.jackson.core.JacksonException",
                "import tools.jackson.databind.json.JsonMapper",
                "import org.springframework.boot.test.context.SpringBootTest",
                "import org.springframework.beans.factory.annotation.Autowired",
                "@SpringBootTest(",
                "    @Autowired\n    lateinit var objectMapper: JsonMapper",
                "        } catch (e: JacksonException) {",
                "            expectedNode.isValueNode -> Assertions.assertEquals(expectedNode.asString(), responseBody)",
            )
            assertThat(content).doesNotContain(
                "com.fasterxml.jackson",
                "JsonProcessingException",
                "expectedNode.asText()",
            )
        }

        @Test
        @DisplayName("standalone jacksonVersion=3 uses JsonMapper.builder().build() without SpringBootTest")
        fun standaloneJackson3Rendering(@TempDir tempDir: Path) {
            val javaDir = tempDir.resolve("java").toFile().apply { mkdirs() }
            val kotlinDir = tempDir.resolve("kotlin").toFile().apply { mkdirs() }

            TemplateArtifactGenerator(
                javaDir,
                mapOf(
                    "templateSet" to "restassured-java",
                    "templateVariables" to mapOf("baseUrl" to "http://localhost:8080", "jacksonVersion" to 3),
                ),
            ).generateTests(basicTestSuite)
            TemplateArtifactGenerator(
                kotlinDir,
                mapOf(
                    "templateSet" to "restassured-kotlin",
                    "templateVariables" to mapOf("baseUrl" to "http://localhost:8080", "jacksonVersion" to "3"),
                ),
            ).generateTests(basicTestSuite)

            val javaContent = javaDir.resolve("CreateUserTest.java").readText()
            assertThat(javaContent).contains("private JsonMapper objectMapper = JsonMapper.builder().build();")
            assertThat(javaContent).doesNotContain("@SpringBootTest", "@Autowired", "com.fasterxml.jackson")

            val kotlinContent = kotlinDir.resolve("CreateUserTest.kt").readText()
            assertThat(kotlinContent).contains("val objectMapper = JsonMapper.builder().build()")
            assertThat(kotlinContent).doesNotContain("@SpringBootTest", "@Autowired", "com.fasterxml.jackson")
        }

        @Test
        @DisplayName("springBootVersion=4 with jacksonVersion=2 keeps Jackson 2 ObjectMapper and SpringBootTest")
        fun springBoot4WithJackson2Override(@TempDir tempDir: Path) {
            val options = mapOf(
                "templateSet" to "restassured-java",
                "templateVariables" to mapOf(
                    "baseUrl" to "http://localhost:8080",
                    "springBootVersion" to "4",
                    "jacksonVersion" to "2",
                ),
            )

            TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(basicTestSuite)

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains(
                "import com.fasterxml.jackson.databind.ObjectMapper;",
                "@SpringBootTest(",
                "    @Autowired\n    private ObjectMapper objectMapper;",
            )
            assertThat(content).doesNotContain("tools.jackson")
        }

        @Test
        @DisplayName("springBootTest='false' string disables SpringBootTest annotations")
        fun springBootTestFalseStringDisablesSpringBoot(@TempDir tempDir: Path) {
            val options = mapOf(
                "templateSet" to "restassured-java",
                "templateVariables" to mapOf(
                    "baseUrl" to "http://localhost:8080",
                    "springBootTest" to "false",
                ),
            )

            TemplateArtifactGenerator(tempDir.toFile(), options).generateTests(basicTestSuite)

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains("private ObjectMapper objectMapper = new ObjectMapper();")
            assertThat(content).doesNotContain("@SpringBootTest", "@Autowired")
        }

        @Test
        @DisplayName("multiline response example and quoted media type are sanitized to compile cleanly")
        fun multilineResponseExampleAndQuotedMediaTypeAreSanitized(@TempDir tempDir: Path) {
            val suite = basicTestSuite.copy(
                testCases = listOf(
                    createMinimalTestCase().copy(
                        name = "Multiline Example",
                        body = mapOf("k" to "v"),
                        requestBodyMediaType = "multipart/form-data; boundary=\"abc\"",
                        expectedBody = "line1\nline2\r\n\\u000aInjected",
                        responseBodyMediaType = "text/plain",
                    )
                )
            )
            val generator = TemplateArtifactGenerator(
                tempDir.toFile(),
                mapOf("templateSet" to "restassured-java"),
            )

            generator.generateTests(suite)

            val content = tempDir.resolve("CreateUserTest.java").toFile().readText()
            assertThat(content).contains("line1\\nline2\\r\\n\\\\u000aInjected")
            assertThat(content).doesNotContain("\nline2")
            assertThat(content).contains("""requestSpec.header("Content-Type", "multipart/form-data; boundary=\"abc\"");""")
            assertThat(content).doesNotContain("&quot;")
        }
    }

    private fun createMinimalTestCase(): TestCase = TestCase(
        name = "Valid Case",
        method = "POST",
        path = "/users",
        expectedStatusCode = 201,
    )
}

