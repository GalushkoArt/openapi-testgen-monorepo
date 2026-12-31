package art.galushko.openapi.testgen.providers

import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.spi.RuleValue
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.parameters.CookieParameter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@Feature("InvalidPatternTransportSafety")
@DisplayName("InvalidPatternTransportSafety")
class InvalidPatternTransportSafetyTest {

    @Test
    @DisplayName("should accept safe ValueNode cookies and reject unsafe ValueNode and container JsonNodes")
    fun shouldHandleJsonNodeCookies() {
        val cookieParam = CookieParameter().name("session")
        val baseCase = TestCase(name = "Invalid Cookie session: Invalid Pattern", method = "GET", path = "/test", expectedStatusCode = 400)
        val mapper = ObjectMapper()
        val objectNode: ObjectNode = mapper.createObjectNode().put("k", "v")
        val arrayNode: ArrayNode = mapper.createArrayNode().add("a")

        assertThat(InvalidPatternTransportSafety.isSafe(baseCase, RuleValue("Invalid Pattern", TextNode("abc")), cookieParam)).isTrue()
        assertThat(InvalidPatternTransportSafety.isSafe(baseCase, RuleValue("Invalid Pattern", TextNode("a;b")), cookieParam)).isFalse()
        assertThat(InvalidPatternTransportSafety.isSafe(baseCase, RuleValue("Invalid Pattern", objectNode), cookieParam)).isFalse()
        assertThat(InvalidPatternTransportSafety.isSafe(baseCase, RuleValue("Invalid Pattern", arrayNode), cookieParam)).isFalse()
    }
}
