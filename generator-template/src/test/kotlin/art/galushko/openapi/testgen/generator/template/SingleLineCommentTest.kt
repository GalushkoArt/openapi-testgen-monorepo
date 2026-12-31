package art.galushko.openapi.testgen.generator.template

import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@Epic("Generator")
@Feature("Single-line comments")
@DisplayName("Text of single-line comments")
class SingleLineCommentTest {

    fun comments(): Stream<Arguments> = Stream.of(
        // An odd number of backslashes before 'u' gains one, an even number stays
        Arguments.of("""\u000a""", """\\u000a"""),
        Arguments.of("""\\u000a""", """\\u000a"""),
        Arguments.of("""\\\u000a""", """\\\\u000a"""),
        Arguments.of("""\\\\u000a""", """\\\\u000a"""),
        Arguments.of("""\u000d""", """\\u000d"""),
        Arguments.of("""\\u000d""", """\\u000d"""),
        Arguments.of("""\uu000a""", """\\uu000a"""),
        Arguments.of("""C:\users\public""", """C:\\users\public"""),
        Arguments.of("""C:\\users\public""", """C:\\users\public"""),
        Arguments.of("""trailing\u""", """trailing\\u"""),

        // Line separators become escapes, and those escapes follow the same rule
        Arguments.of("a\r\nb\rc\nd", """a\r\nb\rc\nd"""),
        Arguments.of("a\u2028b", """a\\u2028b"""),
        Arguments.of("\\\u2028", """\\u2028"""),
        Arguments.of("\\\\\u2028", """\\\\u2028"""),
        Arguments.of("\\\u2029", """\\u2029"""),
        Arguments.of("\\\u0085", """\\u0085"""),
        Arguments.of("\\\n", """\\n"""),

        Arguments.of("plain text", "plain text"),
    )

    @ParameterizedTest(name = "[{index}] {1}")
    @MethodSource("comments")
    @DisplayName("should stay on one line and contain no active Java unicode escape")
    fun shouldBeSafeInsideSingleLineComment(comment: String, expected: String) {
        assertThat(sanitizeSingleLineComment(comment)).isEqualTo(expected)
    }
}
