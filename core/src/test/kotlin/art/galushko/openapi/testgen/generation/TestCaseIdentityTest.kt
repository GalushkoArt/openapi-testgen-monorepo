package art.galushko.openapi.testgen.generation

import art.galushko.openapi.testgen.model.TestCase
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@Feature("TestCaseIdentity")
@DisplayName("TestCaseIdentity")
class TestCaseIdentityTest {

    private val base = TestCase(name = "Case", method = "GET", path = "/pets", expectedStatusCode = 400, rule = "rule-a")

    @Test
    @DisplayName("should drop cases whose request and expectation equal an earlier case, whatever their name or rule")
    fun shouldDropDuplicateRequests() {
        val first = base.copy(queryParams = mapOf("q" to "a"))
        val sameRequestOtherName = first.copy(name = "Other name", rule = "rule-b")
        val different = first.copy(queryParams = mapOf("q" to "b"), name = "Different")

        val result = TestCaseIdentity.normalize(listOf(first, sameRequestOtherName, different))

        assertThat(result).containsExactly(first, different)
    }

    @Test
    @DisplayName("should keep distinct requests that share a name and number the later ones")
    fun shouldNumberDuplicateNames() {
        val a = base.copy(queryParams = mapOf("q" to "a"))
        val b = base.copy(queryParams = mapOf("q" to "aa"))
        val c = base.copy(queryParams = mapOf("q" to "aaa"))

        val result = TestCaseIdentity.normalize(listOf(a, b, c))

        assertThat(result).containsExactly(a, b.copy(name = "Case #2"), c.copy(name = "Case #3"))
    }

    @Test
    @DisplayName("should skip a suffix that is already taken by another case")
    fun shouldSkipTakenSuffix() {
        val a = base.copy(queryParams = mapOf("q" to "a"))
        val taken = base.copy(name = "Case #2", queryParams = mapOf("q" to "b"))
        val b = base.copy(queryParams = mapOf("q" to "c"))

        val result = TestCaseIdentity.normalize(listOf(a, taken, b))

        assertThat(result).containsExactly(a, taken, b.copy(name = "Case #3"))
    }

    @Test
    @DisplayName("should return the same list when every case is distinct and uniquely named")
    fun shouldKeepDistinctCases() {
        val a = base.copy(name = "A", queryParams = mapOf("q" to "a"))
        val b = base.copy(name = "B", queryParams = mapOf("q" to "b"))

        assertThat(TestCaseIdentity.normalize(listOf(a, b))).containsExactly(a, b)
    }
}
