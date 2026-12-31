plugins {
    id("testgen.library-with-allure")
}

description = "Mustache-based template generator for OpenAPI Test Generator."

testgenQuality {
    koverMinCoverage = 95
}

dependencies {
    api(libs.testgen.core)
    implementation(libs.testgen.example.value)
    implementation(libs.testgen.model)

    implementation(libs.slf4j.api)
    implementation(libs.jackson.databind)
    implementation(libs.jackson.jsr310)
    implementation(libs.mustache)

    // Kotlin compiler for verifying generated Kotlin test classes compile and execute cleanly
    testImplementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:${libs.versions.kotlin.get()}")

    // Logging implementation for test (SLF4J backend)
    testRuntimeOnly(libs.logback.classic)
}
