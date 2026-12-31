package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.TestCase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("TestCase fields drift guard")
class TestCaseFieldsGuardTest {

    /**
     * overwriteCase in TestSuiteMerge.kt and VALID_TEST_CASE_FIELDS list the fields of the TestCase model.
     * This guard fails when TestCase gains, loses, or renames a field so that they (and the
     * `protectedTestCaseFields` option docs) get updated together with the model.
     */
    @Test
    @DisplayName("overwriteCase must cover every TestCase constructor field")
    fun mergeFieldsMustMirrorTestCase() {
        val primaryConstructor = TestCase::class.java.constructors
            .filter { !it.isSynthetic }
            .maxByOrNull { it.parameterCount }
            ?: error("No public TestCase constructor found")

        val fieldNames = primaryConstructor.parameters.map { it.name }

        assertThat(fieldNames)
            .withFailMessage(
                "TestCase fields changed: %s. Update overwriteCase in TestSuiteMerge.kt, VALID_TEST_CASE_FIELDS " +
                    "and the protectedTestCaseFields documentation, then adjust this guard.",
                fieldNames,
            )
            .containsExactlyInAnyOrder(
                "name",
                "method",
                "path",
                "queryParams",
                "pathParams",
                "headers",
                "cookie",
                "securityValues",
                "body",
                "requestBodyMediaType",
                "expectedBody",
                "responseBodyMediaType",
                "needToComplete",
                "expectedStatusCode",
                "rule",
                "expectedBodyKind",
            )
    }
}
