package art.galushko.openapi.testgen.distribution

import art.galushko.openapi.testgen.model.error.GenerationReport

/**
 * Sealed class representing the result of test generation execution.
 *
 * Allows CLI and plugin to handle success and failure cases differently:
 * - CLI returns exit code (0 for success, 1 for failure)
 * - Plugin throws exception on failure
 *
 * A run with generation errors is always a [Failure], even when `alwaysWriteTests` forced the
 * artifacts to be written; [Failure.testsWritten] tells the caller whether output exists.
 */
public sealed class TestGenerationResult {

    /**
     * Successful test generation.
     *
     * @property report the generation report containing test suites and summary
     * @property testsWritten whether test suites were passed to the generator; false when no operation produced test cases.
     *   A generator with `writeMode: SKIP_IF_EXISTS` still leaves existing files as they are
     */
    public data class Success(
        val report: GenerationReport,
        val testsWritten: Boolean,
    ) : TestGenerationResult()

    /**
     * Failed test generation.
     *
     * @property report the generation report containing errors and partial results
     * @property message human-readable error message
     * @property testsWritten same as [Success.testsWritten]; true only when `alwaysWriteTests` is enabled as well
     */
    public data class Failure(
        val report: GenerationReport,
        val message: String,
        val testsWritten: Boolean = false,
    ) : TestGenerationResult()
}
