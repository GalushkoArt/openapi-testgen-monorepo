package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import kotlin.reflect.KProperty1

/** Merges a generated suite into the [existing] suite of the same operation. */
internal fun mergeSuites(existing: TestSuite, generated: TestSuite, options: TestSuiteWriterOptions): TestSuite =
    if (options.preventOverwriteSuites) {
        existing
    } else {
        generated.copy(testCases = mergeCases(existing.testCases, generated.testCases, options))
    }

private fun mergeCases(existing: List<TestCase>, generated: List<TestCase>, options: TestSuiteWriterOptions): List<TestCase> {
    if (generated.isEmpty()) return existing

    val merged = existing.toMutableList()
    val indexByName = HashMap<String, Int>()
    existing.forEachIndexed { index, testCase -> indexByName[testCase.name] = index }

    for (testCase in generated) {
        val index = indexByName[testCase.name]
        if (index == null) {
            indexByName[testCase.name] = merged.size
            merged.add(testCase)
        } else if (!options.preventOverwriteCases) {
            merged[index] = overwriteCase(merged[index], testCase, options.protectedTestCaseFields)
        }
    }

    // Kept cases stay in the order of the file, which may have been arranged by hand
    return if (options.preventOverwriteCases) merged else merged.sortedBy { it.name }
}

private fun overwriteCase(existing: TestCase, generated: TestCase, protectedFields: Set<String>): TestCase {
    fun <T> pick(field: KProperty1<TestCase, T>): T = field.get(if (field.name in protectedFields) existing else generated)

    return TestCase(
        name = pick(TestCase::name),
        method = pick(TestCase::method),
        path = pick(TestCase::path),
        queryParams = pick(TestCase::queryParams),
        pathParams = pick(TestCase::pathParams),
        headers = pick(TestCase::headers),
        cookie = pick(TestCase::cookie),
        securityValues = pick(TestCase::securityValues),
        body = pick(TestCase::body),
        requestBodyMediaType = pick(TestCase::requestBodyMediaType),
        expectedBody = pick(TestCase::expectedBody),
        responseBodyMediaType = pick(TestCase::responseBodyMediaType),
        needToComplete = pick(TestCase::needToComplete),
        expectedStatusCode = pick(TestCase::expectedStatusCode),
        rule = pick(TestCase::rule),
        expectedBodyKind = pick(TestCase::expectedBodyKind),
    )
}
