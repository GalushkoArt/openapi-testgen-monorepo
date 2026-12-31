package art.galushko.openapi.testgen.generator.template

import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.stream.Stream

@Epic("Generator")
@Feature("Template Identifiers")
@DisplayName("Template Identifier Sanitization Tests")
class TemplateIdentifiersTest {

    @Nested
    @DisplayName("camelCaseName")
    inner class CamelCaseNameTests {

        fun camelCaseInputs(): Stream<Arguments> = Stream.of(
            Arguments.of("null with capitalizeFirst=true", null, true, "Test"),
            Arguments.of("null with capitalizeFirst=false", null, false, "test"),
            Arguments.of("empty with capitalizeFirst=true", "", true, "Test"),
            Arguments.of("empty with capitalizeFirst=false", "", false, "test"),
            Arguments.of("blank with capitalizeFirst=true", "   \t ", true, "Test"),
            Arguments.of("blank with capitalizeFirst=false", "   \t ", false, "test"),
            Arguments.of("all hyphens with capitalizeFirst=true", "---", true, "Test"),
            Arguments.of("all hyphens with capitalizeFirst=false", "---", false, "test"),
            Arguments.of("all punctuation with capitalizeFirst=true", "???\$@#!", true, "Test"),
            Arguments.of("all punctuation with capitalizeFirst=false", "???\$@#!", false, "test"),
            Arguments.of("snake case capitalized", "hello_world", true, "HelloWorld"),
            Arguments.of("kebab case uncapitalized", "hello-world", false, "helloWorld"),
            Arguments.of("digit-leading value capitalized", "58acde_item", true, "58acdeItem"),
            Arguments.of("digit-leading value uncapitalized", "123-case", false, "123Case"),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("camelCaseInputs")
        @DisplayName("should convert inputs and guard empty/punctuation-only results")
        fun shouldConvertInputsSafely(
            scenario: String,
            input: String?,
            capitalizeFirst: Boolean,
            expected: String,
        ) {
            assertThat(camelCaseName(input, capitalizeFirst)).isEqualTo(expected)
        }
    }

    @Nested
    @DisplayName("sanitizeClassName")
    inner class SanitizeClassNameTests {

        fun classNameInputs(): Stream<Arguments> = Stream.of(
            Arguments.of("standard operationId", "createUser", "Test", "CreateUserTest"),
            Arguments.of("hex digit-leading operationId", "58acde1234", "Test", "Op58acde1234Test"),
            Arguments.of("alphanumeric digit-leading operationId", "1foryouGetVoucher", "Test", "Op1foryouGetVoucherTest"),
            Arguments.of("numeric-only operationId", "123", "Test", "Op123Test"),
            Arguments.of("numeric-only operationId without suffix", "123", "", "Op123"),
            Arguments.of("empty operationId", "", "Test", "TestTest"),
            Arguments.of("all-punctuation operationId", "---", "Test", "TestTest"),
            Arguments.of("all-punctuation operationId without suffix", "???", "", "OpTest"),
            Arguments.of("dollar-prefixed operationId", "\$metadata", "Test", "MetadataTest"),
            Arguments.of("springBoot with Test suffix collides with SpringBootTest", "springBoot", "Test", "OpSpringBootTest"),
            Arguments.of("test without suffix collides with JUnit Test", "test", "", "OpTest"),
            Arguments.of("classSuffix with leading hyphen", "createUser", "-Test", "CreateUserTest"),
            Arguments.of("classSuffix with trailing punctuation", "createUser", "Test!", "CreateUserTest"),
            Arguments.of("classSuffix with hyphenated lowercase words", "createUser", "-api-it", "CreateUserApiIt"),
            Arguments.of("classSuffix preserving underscore", "createUser", "_IT", "CreateUser_IT"),
        )

        @ParameterizedTest(name = "{0}")
        @MethodSource("classNameInputs")
        @DisplayName("should produce valid Java and Kotlin class identifiers")
        fun shouldProduceValidClassIdentifiers(
            scenario: String,
            baseName: String,
            classSuffix: String,
            expected: String,
        ) {
            assertThat(sanitizeClassName(baseName, classSuffix)).isEqualTo(expected)
        }

        @ParameterizedTest(name = "reserved imported/built-in class name '{0}'")
        @ValueSource(
            strings = [
                "Test", "DisplayName", "Disabled", "BeforeAll", "BeforeEach", "Assertions",
                "RestAssured", "RequestSpecification", "Response",
                "ObjectMapper", "JsonMapper", "JsonNode", "JsonProcessingException", "JacksonException",
                "SpringBootTest", "Autowired", "String", "StringBuilder",
            ]
        )
        @DisplayName("should prefix class names that collide with template imports or unqualified types")
        fun shouldPrefixReservedClassNames(reservedClassName: String) {
            assertThat(sanitizeClassName(reservedClassName, "")).isEqualTo("Op$reservedClassName")
        }
    }

    @Nested
    @DisplayName("sanitizeMethodName")
    inner class SanitizeMethodNameTests {

        @Test
        @DisplayName("should return 'test' for empty or blank candidate")
        fun shouldReturnTestForBlankCandidate() {
            assertThat(sanitizeMethodName("")).isEqualTo("test")
            assertThat(sanitizeMethodName("   ")).isEqualTo("test")
            assertThat(sanitizeMethodName("---")).isEqualTo("test")
        }

        @Test
        @DisplayName("should sanitize invalid characters in affixes while preserving underscores")
        fun shouldSanitizeInvalidAffixCharacters() {
            assertThat(sanitizeMethodName("test-validCase")).isEqualTo("testValidCase")
            assertThat(sanitizeMethodName("validCase-negative!")).isEqualTo("validCaseNegative")
            assertThat(sanitizeMethodName("test_validCase_negative")).isEqualTo("test_validCase_negative")
            assertThat(sanitizeMethodName("123-up")).isEqualTo("test123Up")
            assertThat(sanitizeMethodName("class!")).isEqualTo("testClass")
        }

        @Test
        @DisplayName("should prefix digit-leading method names with 'test'")
        fun shouldPrefixDigitLeadingMethodNames() {
            assertThat(sanitizeMethodName("123Invalid")).isEqualTo("test123Invalid")
            assertThat(sanitizeMethodName("0")).isEqualTo("test0")
            assertThat(sanitizeMethodName("123_valid")).isEqualTo("test123_valid")
        }

        @ParameterizedTest(name = "reserved identifier '{0}'")
        @ValueSource(
            strings = [
                "_", "abstract", "as", "assert", "boolean", "break", "byte", "case", "catch", "char",
                "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
                "false", "final", "finally", "float", "for", "fun", "goto", "if", "implements", "import",
                "in", "instanceof", "int", "interface", "is", "long", "native", "new", "null", "object",
                "package", "private", "protected", "public", "return", "short", "static", "strictfp",
                "super", "switch", "synchronized", "this", "throw", "throws", "transient", "true", "try",
                "typealias", "typeof", "val", "var", "void", "volatile", "when", "while", "yield",
                "setup", "assertExpectedJsonBody", "getObjectMapper",
                "getClass", "wait", "notify", "notifyAll", "hashCode", "toString", "equals", "clone", "finalize",
            ]
        )
        @DisplayName("should prefix reserved keywords and colliding member names")
        fun shouldPrefixReservedAndCollidingMethodNames(reserved: String) {
            val expected = "test" + reserved.replaceFirstChar { it.uppercaseChar() }
            assertThat(sanitizeMethodName(reserved)).isEqualTo(expected)
        }

        @Test
        @DisplayName("should keep valid non-reserved method names unchanged")
        fun shouldKeepValidMethodNamesUnchanged() {
            assertThat(sanitizeMethodName("validCase")).isEqualTo("validCase")
            assertThat(sanitizeMethodName("test_for")).isEqualTo("test_for")
            assertThat(sanitizeMethodName("class2")).isEqualTo("class2")
            assertThat(sanitizeMethodName("test")).isEqualTo("test")
        }
    }
}
