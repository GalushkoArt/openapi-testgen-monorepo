package art.galushko.openapi.testgen.generator.template

private val BACKSLASHES_BEFORE_U = Regex("""(?<!\\)\\++(?=u)""")

/**
 * Makes [comment] safe after `//` in Java and Kotlin source.
 *
 * Line separators become visible escapes. Java also reads `\uXXXX` inside comments when the number of backslashes before the `u` is odd
 * (JLS 3.3): `\u000a` would end the comment, and `C:\users` would not compile. One more backslash makes the number even.
 */
internal fun sanitizeSingleLineComment(comment: String): String =
    comment
        .replace("\r", "\\r")
        .replace("\n", "\\n")
        .replace("\u0085", "\\u0085")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
        .replace(BACKSLASHES_BEFORE_U) { run -> if (run.value.length % 2 == 1) run.value + '\\' else run.value }
