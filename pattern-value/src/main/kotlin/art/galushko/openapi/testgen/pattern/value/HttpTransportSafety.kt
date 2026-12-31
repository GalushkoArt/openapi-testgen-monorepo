package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions

/**
 * HTTP transport safety checks and length-probing helpers for negative pattern witnesses.
 */
internal object HttpTransportSafety {
    private const val SPACE: Char = ' '
    private const val TAB: Char = '\t'
    private const val DEL: Char = '\u007F'
    private const val C1_START: Char = '\u0080'
    private const val C1_END: Char = '\u009F'
    private const val LATIN_1_MAX: Char = '\u00FF'
    private const val LINE_SEPARATOR: Char = '\u2028'
    private const val PARAGRAPH_SEPARATOR: Char = '\u2029'
    private const val MAX_LENGTH_PROBES: Int = 16

    // Printable Latin-1 characters excluding '/', '?', '#', OWS edges, and dot-only segments.
    private const val SAFE_EDGE_CLASS: String = "[\\x21-\\x22\\x24-\\x2E\\x30-\\x3E\\x40-\\x7E\\xA1-\\xFF]"
    private const val SAFE_INNER_CLASS: String = "[\\x20-\\x22\\x24-\\x2E\\x30-\\x3E\\x40-\\x7E\\xA0-\\xFF\\t]"

    /** Characters that a header, a cookie, or a path segment cannot carry unchanged, although other locations can. */
    private const val LOCATION_UNSAFE_CHARS: String = "\",;\\{"
    private val VISIBLE_ASCII: CharRange = '!'..'~'
    private const val VISIBLE_LOCATION_SAFE_CLASS: String =
        "[\\x21\\x24-\\x2B\\x2D-\\x2E\\x30-\\x3A\\x3C-\\x3E\\x40-\\x5B\\x5D-\\x7A\\x7C-\\x7E]"

    /**
     * Returns `true` when [value] contains no HTTP-unsafe control or line-breaking characters.
     *
     * Rejects NUL, CR, LF, C0 controls except HTAB, DEL, C1 controls (including NEL), and Unicode
     * line/paragraph separators (U+2028, U+2029).
     */
    fun isHttpTransportSafe(value: String): Boolean {
        for (i in value.indices) {
            if (!isTransportSafeChar(value[i])) {
                return false
            }
        }
        return true
    }

    /**
     * Returns `true` when [value] is non-empty, HTTP-transport-safe, Latin-1-only, free of leading
     * or trailing HTTP optional whitespace (`' '` / `'\t'`), not a URI dot segment (`"."` / `".."`),
     * and free of URI path/query/fragment delimiters (`'/'`, `'?'`, `'#'`).
     */
    fun isUniversallyHttpSafe(value: String): Boolean {
        if (value.isEmpty() || value == "." || value == "..") {
            return false
        }
        if (isOws(value[0]) || isOws(value[value.length - 1])) {
            return false
        }
        for (i in value.indices) {
            val ch = value[i]
            if (!isTransportSafeChar(ch) || ch > LATIN_1_MAX || isUriDelimiter(ch)) {
                return false
            }
        }
        return true
    }

    /**
     * Returns `true` when [value] is [universally safe][isUniversallyHttpSafe] and also reaches the application unchanged
     * from every parameter location: visible ASCII without the characters that cookies or path templates give a meaning.
     */
    fun isSafeInEveryLocation(value: String): Boolean =
        isUniversallyHttpSafe(value) && value.all { it in VISIBLE_ASCII && it !in LOCATION_UNSAFE_CHARS }

    /**
     * Builds a constrained FULL-mode pattern matching only strings that are [safe in every location][isSafeInEveryLocation]
     * and do NOT contain any match of [pattern], or `null` if the wrapped pattern would exceed
     * [RegexOptions.DEFAULT_MAX_PATTERN_LENGTH].
     */
    fun buildLocationSafeWitnessPattern(pattern: String): String? = buildWitnessPattern(pattern, "$VISIBLE_LOCATION_SAFE_CLASS+")

    /** Like [buildLocationSafeWitnessPattern], for [universally safe][isUniversallyHttpSafe] Latin-1 strings. */
    fun buildSafeWitnessPattern(pattern: String): String? =
        buildWitnessPattern(pattern, "$SAFE_EDGE_CLASS(?:$SAFE_INNER_CLASS*$SAFE_EDGE_CLASS)?")

    private fun buildWitnessPattern(pattern: String, safeText: String): String? =
        "^(?![\\s\\S]*(?:$pattern))(?!\\.{1,2}$)$safeText$".takeIf { it.length <= RegexOptions.DEFAULT_MAX_PATTERN_LENGTH }

    /** Length ranges in `[lo, hi]` worth probing for a non-matching value: outside the lengths of [view], then one by one. */
    fun lengthsToProbe(view: Deregex, lo: Int, hi: Int): List<IntRange> {
        val minNonEmpty = maxOf(1, lo)
        val shorterThanMatches = view.minLength?.let { minNonEmpty..minOf(hi, it - 1) }
        val longerThanMatches = view.maxLength?.let { maxOf(lo, it + 1)..hi }
        val single = (minNonEmpty..minOf(hi, minNonEmpty + MAX_LENGTH_PROBES - 1)).map { it..it }
        return (listOfNotNull(shorterThanMatches, longerThanMatches) + single).filterNot(IntRange::isEmpty)
    }

    private fun isTransportSafeChar(ch: Char): Boolean {
        if (ch < SPACE && ch != TAB) return false
        if (ch == DEL || ch in C1_START..C1_END) return false
        return ch != LINE_SEPARATOR && ch != PARAGRAPH_SEPARATOR
    }

    private fun isOws(ch: Char): Boolean = ch == SPACE || ch == TAB

    private fun isUriDelimiter(ch: Char): Boolean = ch == '/' || ch == '?' || ch == '#'
}
