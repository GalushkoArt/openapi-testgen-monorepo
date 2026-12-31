package art.galushko.kotlin.spring.boot4.rest.assured

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.test.context.SpringBootTest
import tools.jackson.databind.json.JsonMapper

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@DisplayName("Spring Boot 4 + JUnit 6 + Jackson 3 runtime verification")
class SpringBoot4EnvironmentTest {

    @Autowired
    lateinit var jsonMapper: JsonMapper

    @Test
    @DisplayName("runs on Spring Boot 4, JUnit 6, and Jackson 3")
    fun verifiesSpringBoot4Junit6AndJackson3() {
        val springBootVersion = SpringBootVersion.getVersion()
        val junitVersion = Test::class.java.`package`.implementationVersion

        Assertions.assertNotNull(springBootVersion)
        Assertions.assertTrue(springBootVersion.startsWith("4."), "Expected Spring Boot 4.x, got: $springBootVersion")
        Assertions.assertNotNull(junitVersion)
        Assertions.assertTrue(junitVersion.startsWith("6."), "Expected JUnit 6.x, got: $junitVersion")
        Assertions.assertEquals("ok", jsonMapper.readTree("""{"status":"ok"}""").get("status").asString())
        Assertions.assertThrows(ClassNotFoundException::class.java) {
            Class.forName("com.fasterxml.jackson.databind.ObjectMapper")
        }
    }
}
