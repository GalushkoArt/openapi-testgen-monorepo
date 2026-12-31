package art.galushko.openapi.testgen.providers

import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.spi.RuleValue
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.ValueNode
import io.swagger.v3.oas.models.parameters.CookieParameter
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.Parameter
import org.slf4j.LoggerFactory
import java.util.Base64
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Rejects `Invalid Pattern` cases whose request cannot reach the application unchanged, so that their expected 400
 * comes from validation rather than from the HTTP client or server. Cases of other rules are never rejected.
 */
internal object InvalidPatternTransportSafety {
    private const val INVALID_PATTERN_RULE_NAME: String = "Invalid Pattern"
    private const val TAB: Char = '\t'
    private val PRINTABLE_ASCII: CharRange = ' '..'~'
    private const val COOKIE_UNSAFE_CHARS: String = " \",;\\"

    /**
     * URI delimiters, plus the backslash: servers answer 400 to `%5C` before the request reaches the application.
     * The opening brace starts a RestAssured path placeholder, and RestAssured 5.5.7 never returns on a trailing one.
     */
    private const val PATH_UNSAFE_CHARS: String = "/?#\\{"

    private val log = LoggerFactory.getLogger(InvalidPatternTransportSafety::class.java)

    /**
     * Checks the mutated header or cookie value and every path parameter of [testCase]: the path is sent as a whole,
     * so a value inherited from the valid baseline breaks the request just like a mutated one.
     *
     * @param parameter the parameter mutated with [invalidValue], or `null` when the request body is mutated
     */
    fun isSafe(testCase: TestCase, invalidValue: RuleValue, parameter: Parameter? = null): Boolean {
        if (invalidValue.description.lastOrNull() != INVALID_PATTERN_RULE_NAME) return true
        val unsafeParameter = when {
            parameter is HeaderParameter && !isHeaderValueSuitable(invalidValue.value) -> "header parameter '${parameter.name}'"
            parameter is CookieParameter && !isCookieValueSuitable(invalidValue.value) -> "cookie parameter '${parameter.name}'"
            else -> testCase.pathParams.entries.firstOrNull { !isPathValueSuitable(it.value) }?.let { "path parameter '${it.key}'" }
        } ?: return true
        log.warn(
            "Skipping '{}' because the value of {} is not transport-safe for this parameter location",
            testCase.name,
            unsafeParameter,
        )
        return false
    }

    /** Iterative with identity-tracked containers, so cyclic or deeply nested values cannot exhaust the stack. */
    private fun allStringsSuitable(value: Any, allowObjects: Boolean, isStringSuitable: (String) -> Boolean): Boolean {
        val pending = ArrayDeque<Any?>().apply { add(value) }
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        while (pending.isNotEmpty()) {
            val current = pending.removeLast() ?: continue
            val text = textOf(current)
            when {
                text != null -> if (!isStringSuitable(text)) return false
                !allowObjects && (current is Map<*, *> || current is ObjectNode) -> return false
                visited.add(current) -> pending.addAll(childrenOf(current))
            }
        }
        return true
    }

    /** Explicit spec examples stay Jackson nodes or byte arrays, which are sent as their text or Base64 form. */
    private fun textOf(value: Any): String? = when (value) {
        is String -> value
        is ValueNode -> value.asText()
        is ByteArray -> Base64.getEncoder().encodeToString(value)
        else -> null
    }

    private fun childrenOf(value: Any): Iterable<Any?> = when (value) {
        is Map<*, *> -> value.keys.toList() + value.values
        is ObjectNode -> value.fieldNames().asSequence().toList() + value
        is Iterable<*> -> value
        else -> emptyList()
    }

    private fun isHeaderValueSuitable(value: Any): Boolean =
        allStringsSuitable(value, allowObjects = true, ::isHeaderStringSuitable)

    /** Printable ASCII with inner tabs: clients replace other characters, often with ones that satisfy the pattern. */
    private fun isHeaderStringSuitable(value: String): Boolean {
        if (value.isNotEmpty() && (isHeaderOws(value.first()) || isHeaderOws(value.last()))) {
            return false
        }
        return value.all { ch -> ch == TAB || ch in PRINTABLE_ASCII }
    }

    private fun isHeaderOws(ch: Char): Boolean = ch == ' ' || ch == TAB

    /** RFC 6265 cookie-octets. Arrays and objects are sent as JSON, and servers drop a cookie containing its quotes. */
    private fun isCookieValueSuitable(value: Any): Boolean = when (value) {
        is String -> isCookieStringSuitable(value)
        is ValueNode -> isCookieStringSuitable(value.asText())
        is Iterable<*>, is Map<*, *> -> false
        else -> true
    }

    private fun isCookieStringSuitable(value: String): Boolean =
        value.all { ch -> ch in PRINTABLE_ASCII && ch !in COOKIE_UNSAFE_CHARS }

    /**
     * Arrays are sent as JSON, which escapes a nested quote with a backslash. Objects are never suitable: RestAssured
     * reads their JSON braces as a path placeholder and rejects the request.
     */
    private fun isPathValueSuitable(value: Any): Boolean {
        val unsafeChars = if (value is String) PATH_UNSAFE_CHARS else PATH_UNSAFE_CHARS + '"'
        return allStringsSuitable(value, allowObjects = false) { isPathStringSuitable(it, unsafeChars) }
    }

    private fun isPathStringSuitable(value: String, unsafeChars: String): Boolean =
        value.isNotEmpty() && value != "." && value != ".." && value.none { ch -> ch in unsafeChars || ch.isISOControl() }
}
