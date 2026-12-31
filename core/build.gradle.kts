plugins {
    id("testgen.library-with-allure")
}

description = "Core test generation engine for OpenAPI Test Generator."

testgenQuality {
    koverMinCoverage = 95
}

dependencies {
    api(libs.testgen.model)
    api(libs.testgen.example.value)
    api(libs.swagger.models)
    implementation(libs.slf4j.api)
    api(libs.jackson.databind)
    implementation(libs.jackson.core)
    implementation(libs.jackson.yaml)
    implementation(libs.snakeyaml)
    implementation(libs.jackson.kotlin)
    implementation(libs.jackson.jsr310)
    implementation(libs.jackson.annotations)
    implementation(libs.swagger.parser.core)
    implementation(libs.swagger.parser)
    implementation(libs.swagger.parser.v1)
    implementation(libs.swagger.parser.v2.converter)
    // Pull 1.0.77 directly so both Gradle and Maven consumers receive the swagger-parser#2416 security fix
    // instead of swagger-parser-v2-converter 2.1.42's transitive 1.0.76 (java-json-tools/rhino).
    runtimeOnly(libs.swagger.compat.spec.parser)
    // Pull 1.6.17 directly so both Gradle and Maven consumers receive Guava 33.8.0-android (CVE-2026-102554)
    // instead of swagger-compat-spec-parser 1.0.77's transitive swagger-core 1.6.16 (Guava 32.1.3-android).
    runtimeOnly(libs.swagger.core.v1)
    implementation(libs.commons.lang3)

    // Logging implementation for test (SLF4J backend)
    testImplementation(libs.logback.classic)
}
