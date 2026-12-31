package art.galushko.openapi.testgen.config

/**
 * Response assertion policy applied to generated test cases.
 *
 * Status-only is the default because schema-derived (and most spec-example) bodies do not equal the exact
 * payload of a real server; asserting them produces failures that are not defects of the API under test.
 */
public enum class ResponseAssertion {
    /** Assert the HTTP status code only; expected bodies stay informational examples. */
    STATUS,

    /** Assert exact equality of the expected body in addition to the status code. */
    EXACT,
}
