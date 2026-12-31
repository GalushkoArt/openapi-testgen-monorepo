package art.galushko.java.spring.boot4.rest.assured;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@DisplayName("Spring Boot 4 + JUnit 6 + Jackson 3 runtime verification")
class SpringBoot4EnvironmentTest {

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    @DisplayName("runs on Spring Boot 4, JUnit 6, and Jackson 3")
    void verifiesSpringBoot4Junit6AndJackson3() {
        String springBootVersion = SpringBootVersion.getVersion();
        String junitVersion = Test.class.getPackage().getImplementationVersion();

        Assertions.assertNotNull(springBootVersion);
        Assertions.assertTrue(springBootVersion.startsWith("4."), "Expected Spring Boot 4.x, got: " + springBootVersion);
        Assertions.assertNotNull(junitVersion);
        Assertions.assertTrue(junitVersion.startsWith("6."), "Expected JUnit 6.x, got: " + junitVersion);
        Assertions.assertEquals("ok", jsonMapper.readTree("{\"status\":\"ok\"}").get("status").asString());
        Assertions.assertThrows(
                ClassNotFoundException.class,
                () -> Class.forName("com.fasterxml.jackson.databind.ObjectMapper"),
                "Spring Boot 4 sample should not depend on Jackson 2 databind"
        );
    }
}
