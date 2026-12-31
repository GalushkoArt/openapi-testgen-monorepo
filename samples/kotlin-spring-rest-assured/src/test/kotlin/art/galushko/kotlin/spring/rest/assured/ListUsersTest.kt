package art.galushko.kotlin.spring.rest.assured

import io.restassured.RestAssured
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.BeforeEach
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.beans.factory.annotation.Autowired

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT
)
@DisplayName("Tests for listUsers")
class ListUsersTest {
    @Autowired
    lateinit var objectMapper: ObjectMapper

    @BeforeEach
    fun setup() {
        RestAssured.baseURI = "http://localhost:8080/v1"
    }

    private fun assertExpectedJsonBody(expectedBodyJson: String, responseBody: String) {
        val expectedNode = objectMapper.readTree(expectedBodyJson)
        val actualNode = try {
            objectMapper.readTree(responseBody)
        } catch (e: JsonProcessingException) {
            null
        }

        when {
            actualNode != null -> Assertions.assertEquals(expectedNode, actualNode)
            expectedNode.isValueNode -> Assertions.assertEquals(expectedNode.asText(), responseBody)
            else -> Assertions.fail("Response body is not valid JSON")
        }
    }

    @Test
    @DisplayName("No security values provided")
    fun noSecurityValuesProvided() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"unauthorized","message":"API key required"}
        requestSpec.header("Accept", "application/json")

        val response = requestSpec.get("/users")
        response.then().statusCode(401)
    }

    @Test
    @DisplayName("Invalid X-API-Key API key security")
    fun invalidXAPIKeyAPIKeySecurity() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"unauthorized","message":"API key required"}
        requestSpec.header("X-API-Key", "new_invalid_api_key")
        requestSpec.header("Accept", "application/json")

        val response = requestSpec.get("/users")
        response.then().statusCode(401)
    }

    @Test
    @DisplayName("Invalid Query page parameter: Integer Breaking")
    fun invalidQueryPageParameterIntegerBreaking() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("page", "1.5")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

    @Test
    @DisplayName("Invalid Query page parameter: Out Of Minimum Boundary Number")
    fun invalidQueryPageParameterOutOfMinimumBoundaryNumber() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("page", "0")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

    @Test
    @DisplayName("Invalid Query pageSize parameter: Integer Breaking")
    fun invalidQueryPageSizeParameterIntegerBreaking() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("pageSize", "1.5")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

    @Test
    @DisplayName("Invalid Query pageSize parameter: Out Of Maximum Boundary Number")
    fun invalidQueryPageSizeParameterOutOfMaximumBoundaryNumber() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("pageSize", "101")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

    @Test
    @DisplayName("Invalid Query pageSize parameter: Out Of Minimum Boundary Number")
    fun invalidQueryPageSizeParameterOutOfMinimumBoundaryNumber() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("pageSize", "0")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

    @Test
    @DisplayName("Invalid Query q parameter: Out Of Maximum Length String")
    fun invalidQueryQParameterOutOfMaximumLengthString() {
        val requestSpec = RestAssured.given()
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): {"code":"bad_request","message":"Invalid input"}
        requestSpec.header("X-API-Key", "test-api-key-123")
        requestSpec.header("Accept", "application/json")
        requestSpec.queryParam("q", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")

        val response = requestSpec.get("/users")
        response.then().statusCode(400)
    }

}
