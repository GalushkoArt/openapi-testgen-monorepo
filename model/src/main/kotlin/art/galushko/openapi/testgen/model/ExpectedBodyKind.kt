package art.galushko.openapi.testgen.model

/**
 * How generators must treat [TestCase.expectedBody].
 *
 * The default response policy asserts the status code only: a body extracted from the specification is
 * documentation for the reader (an example), because a schema-derived or even a spec example rarely
 * equals the exact payload a real server returns. Exact equality is an explicit opt-in
 * (`responseAssertion: exact`).
 */
public enum class ExpectedBodyKind {
    /** Informational example; generators must not assert it. */
    EXAMPLE,

    /** Generators assert the response body equals [TestCase.expectedBody]. */
    ASSERTION,
}
