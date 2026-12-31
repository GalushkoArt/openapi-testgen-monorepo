import art.galushko.openapi.testgen.model.error.ErrorMode
import art.galushko.openapi.testgen.plugin.OpenApiTestGeneratorTask

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.spring")
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.openapi.generator") version "7.29.0"
    id("art.galushko.openapi-test-generator")
}

group = "art.galushko"
version = libs.versions.openapi.testgen.get()

kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")

    implementation("io.swagger.core.v3:swagger-annotations:2.2.56")

    // Jackson 3 Kotlin module (managed by Spring Boot 4 BOM)
    implementation("tools.jackson.module:jackson-module-kotlin")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.rest-assured:rest-assured:7.0.1")
    testImplementation("io.rest-assured:kotlin-extensions:7.0.1")
}

tasks.test { useJUnitPlatform() }

// OpenAPI Generator configuration (Spring Boot 4 / Jackson 3 server-side interfaces)
openApiGenerate {
    generatorName.set("spring")
    inputSpec.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set("${project.layout.buildDirectory.get().asFile.absolutePath}/generated/openapi")
    apiPackage.set("art.galushko.kotlin.spring.boot4.rest.assured.api")
    modelPackage.set("art.galushko.kotlin.spring.boot4.rest.assured.model")
    invokerPackage.set("art.galushko.kotlin.spring.boot4.rest.assured.invoker")
    library.set("spring-boot")
    openapiGeneratorIgnoreList = listOf("**/ApiUtil.java")
    configOptions.set(
        mapOf(
            "useSpringBoot4" to "true",
            "interfaceOnly" to "false",
            "delegatePattern" to "true",
            "useTags" to "true",
            "useSpringBuiltInValidation" to "true",
            "dateLibrary" to "java8",
            "skipDefaultInterface" to "false",
        ),
    )
    globalProperties.set(
        mapOf(
            "modelDocs" to "false",
            "apis" to "",
            "models" to "",
        ),
    )
}

sourceSets.named("main") {
    java.srcDir(layout.buildDirectory.dir("generated/openapi/src/main/java"))
}

tasks.named("compileKotlin") { dependsOn(tasks.named("openApiGenerate")) }

// Configure OpenAPI Test Generator plugin with Spring Boot 4 / Jackson 3 template options (runs on JUnit 6)
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests/art/galushko/kotlin/spring/boot4/rest/assured"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-kotlin",
            "templateVariables" to mapOf(
                "package" to "art.galushko.kotlin.spring.boot4.rest.assured.generatedtests",
                "baseUrl" to "http://localhost:8080/v1",
                "springBootVersion" to "4",
            ),
        ),
    )
    testGenerationSettings {
        ignoreTestCases.putAll(mapOf("/orders" to mapOf("GET" to listOf("Invalid Query page parameter: Integer Breaking"))))
        validSecurityValues.putAll(mapOf("ApiKeyAuth" to "test-api-key-123"))
        overrideBasicTestData.putAll(mapOf("invalidApiKey" to "unrealistic_key"))
        maxSchemaDepth.set(15)
        maxSchemaCombinations.set(100)
        maxTestCasesPerOperation.set(1000)
        maxErrors.set(100)
        errorMode.set(ErrorMode.FAIL_FAST)
    }
    manualOnly.set(false)
}

// Additional generation from YAML config (demonstrates springBootVersion: 4 in YAML)
val yamlGeneratedTestsDir = layout.buildDirectory.dir("generated/openapi-tests-yaml")
val generateOpenApiTestsFromYaml = tasks.register<OpenApiTestGeneratorTask>("generateOpenApiTestsFromYaml") {
    configFile.set(layout.projectDirectory.file("open-api-test-generation-config.yaml"))
    outputDir.set(yamlGeneratedTestsDir.map { it.dir("art/galushko/kotlin/spring/boot4/rest/assured/yaml") })
}

sourceSets.named("test") {
    kotlin.srcDir(yamlGeneratedTestsDir)
}

tasks.named("compileTestKotlin") { dependsOn(generateOpenApiTestsFromYaml) }
