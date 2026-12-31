package art.galushko.openapi.testgen.generator.template

import java.util.HexFormat
import java.util.function.Function

/**
 * Escapes [value] for a double-quoted literal that must compile as both Java and Kotlin source, because templates do not declare their language.
 *
 * That is why `$` becomes `\u0024` (no string template in Kotlin, a plain `$` in Java), a form feed becomes `\u000c` (Kotlin has no `\f`),
 * and `/` stays as it is (`\/` exists only in JSON).
 */
internal fun escapeStringLiteral(value: String): String =
    if (value.none(::needsEscape)) value else buildString(value.length) { value.forEach { appendEscaped(it) } }

private fun needsEscape(ch: Char): Boolean =
    ch < ' ' || ch == '\\' || ch == '"' || ch == '$' || ch == '\u2028' || ch == '\u2029'

private fun StringBuilder.appendEscaped(ch: Char) {
    when (ch) {
        '\\', '"' -> append('\\').append(ch)
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        '\b' -> append("\\b")
        else -> if (needsEscape(ch)) append("\\u").append(HexFormat.of().toHexDigits(ch)) else append(ch)
    }
}

/** What templates call as `{{#escapeString}}...{{/escapeString}}`; a value that is not a string passes through. */
internal val ESCAPE_STRING_FUNCTION: Function<Any, Any> = Function { if (it is String) escapeStringLiteral(it) else it }
