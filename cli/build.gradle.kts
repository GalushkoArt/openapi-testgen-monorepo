import org.gradle.kotlin.dsl.support.serviceOf

plugins {
    id("testgen.library-with-allure")
    application
    alias(libs.plugins.graalvm.native)
    alias(libs.plugins.shadow)
}

description = "Command-line interface for OpenAPI Test Generator."

testgenQuality {
    koverMinCoverage = 80
    koverDisabledForTestTasks = listOf("testFatJar", "testNative", "testDistributions", "nativeTest")
}

dependencies {
    implementation(libs.testgen.distribution.bundle)

    implementation(libs.picocli)

    // Logback is the logging backend for the CLI application
    implementation(libs.logback.classic)
    implementation(libs.slf4j.api)

    testImplementation(libs.jackson.kotlin)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
}


application {
    applicationName = "openapi-testgen"
    mainClass = "art.galushko.openapi.testgen.cli.MainKt"
    // Short-lived CLI invocations spend more time in C2 JIT compilation than execution;
    // C1-only compilation cuts cold JVM startup and small/medium spec runtime by ~25%.
    applicationDefaultJvmArgs = listOf(
        "-XX:+IgnoreUnrecognizedVMOptions",
        "-XX:TieredStopAtLevel=1",
    )
}

tasks.test {
    useJUnitPlatform {
        excludeTags("native-binary", "fat-jar")
    }
}

graalvmNative {
    binaries {
        named("main") {
            imageName.set("openapi-testgen")
            mainClass.set("art.galushko.openapi.testgen.cli.MainKt")

            // Enable static linking with musl on Linux for maximum portability
            // This eliminates GLIBC dependency, allowing the binary to run on any Linux distro
            // Controlled via -Pstatic-linux (set by CI for Linux builds)
            if (project.hasProperty("static-linux")) {
                buildArgs.addAll(
                    "--static",
                    "--libc=musl",
                )
            }
        }
    }
    // Disable toolchain detection for static builds - we need the GraalVM from setup-graalvm action
    // which has the musl toolchain configured. With detection enabled, Gradle may find a different GraalVM.
    toolchainDetection.set(!project.hasProperty("static-linux"))
}

val testSourceSet: SourceSet = the<SourceSetContainer>()["test"]
val mainSourceSet: SourceSet = the<SourceSetContainer>()["main"]

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "OpenAPI Test Generator",
            "Implementation-Version" to project.version,
        )
    }
}

// Shadow JAR configuration for fat JAR distribution
tasks.shadowJar {
    archiveBaseName.set("openapi-testgen")
    archiveClassifier.set("all")
    archiveVersion.set(project.version.toString())

    manifest {
        attributes(
            "Main-Class" to "art.galushko.openapi.testgen.cli.MainKt",
            "Implementation-Title" to "OpenAPI Test Generator",
            "Implementation-Version" to project.version,
        )
    }

    // Merge service files for SLF4J, Jackson, etc.
    // Shadow 9.5+ requires non-EXCLUDE duplicatesStrategy on matched entries so transformers see duplicates.
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    filesMatching("META-INF/*.kotlin_module") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()

    // Relocate dependencies to avoid classpath conflicts
    relocate("com.fasterxml.jackson", "art.galushko.openapi.testgen.shadow.jackson")
    relocate("com.github.mustachejava", "art.galushko.openapi.testgen.shadow.mustache")
    relocate("org.yaml.snakeyaml", "art.galushko.openapi.testgen.shadow.snakeyaml")

    // Exclude unnecessary files
    exclude("META-INF/*.SF")
    exclude("META-INF/*.DSA")
    exclude("META-INF/*.RSA")
    exclude("META-INF/NOTICE*")
    exclude("META-INF/LICENSE*")

    // Reproducible builds
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

val nativeBinaryName = provider {
    if (System.getProperty("os.name").contains("win", ignoreCase = true)) {
        "openapi-testgen.exe"
    } else {
        "openapi-testgen"
    }
}

val nativeBinaryFile: Provider<RegularFile> = layout.buildDirectory.file(
    nativeBinaryName.map { "native/nativeCompile/$it" }
)

// Base configuration common to all smoke tests
fun Test.configureBaseSmokeTest(descriptionSuffix: String) {
    group = "verification"
    description = "Run smoke tests against $descriptionSuffix"

    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath

    filter {
        includeTestsMatching("*DistributionSmokeTest*")
    }
}

fun Test.dependsOnFatJar() {
    val fatJarFile = tasks.shadowJar.flatMap { it.archiveFile }
    dependsOn(tasks.shadowJar)
    inputs.file(fatJarFile)
        .withPropertyName("fatJar")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Pass the path as an environment variable
    environment("TEST_FATJAR_PATH", fatJarFile.get().asFile.absolutePath)
}

fun Test.dependsOnNative() {
    dependsOn(tasks.named("nativeCompile"))
    inputs.file(nativeBinaryFile)
        .withPropertyName("nativeBinary")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    environment("TEST_NATIVE_PATH", nativeBinaryFile.get().asFile.absolutePath)
}

tasks.register<Test>("testFatJar") {
    configureBaseSmokeTest("fat JAR")
    useJUnitPlatform {
        includeTags("fat-jar")
        excludeTags("native-binary")
    }
    dependsOnFatJar()
}

tasks.register<Test>("testNative") {
    configureBaseSmokeTest("native binary")
    useJUnitPlatform {
        excludeTags("fat-jar")
        includeTags("native-binary")
    }
    dependsOnNative()
}

tasks.register<Test>("testDistributions") {
    configureBaseSmokeTest("fat JAR and native binary")
    description = "Verify all distribution formats work correctly"
    useJUnitPlatform {
        includeTags("fat-jar", "native-binary")
    }
    // Simply compose the behaviors
    dependsOnFatJar()
    dependsOnNative()
}

// Native image configuration regeneration
// Runs the tracing agent against representative workloads to capture reflection/resource metadata
val nativeImageConfigDir = "src/main/resources/META-INF/native-image/art.galushko.openapi.testgen"

tasks.register("regenerateNativeImageConfig") {
    group = "native"
    description = "Regenerate native-image reflection/resource configs using the tracing agent"
    val execOps = serviceOf<ExecOperations>()
    dependsOn(tasks.named("classes"))

    val agentOutputDir = layout.buildDirectory.dir("native-image-agent-output")
    val outputDir = layout.buildDirectory.dir("native-agent-test-output")
    val specFiles = listOf(
        file("src/test/resources/openapi-30.yaml"),
        file("src/test/resources/openapi-31.yaml"),
        file("src/test/resources/swagger-20.yaml"),
    )
    val sourceConfigDir = file(nativeImageConfigDir)
    val configFiles = listOf(
        "reflect-config.json",
        "resource-config.json",
        "jni-config.json",
        "proxy-config.json",
        "serialization-config.json",
    )
    val os = org.gradle.internal.os.OperatingSystem.current()
    val agentLibName = when {
        os.isWindows -> "native-image-agent.dll"
        os.isMacOsX -> "libnative-image-agent.dylib"
        else -> "libnative-image-agent.so"
    }

    doFirst {
        agentOutputDir.get().asFile.mkdirs()
        outputDir.get().asFile.mkdirs()

        val javaHomePath = System.getenv("GRAALVM_HOME")
            ?: System.getenv("JAVA_HOME")
            ?: System.getProperty("java.home")
        val javaHome = file(javaHomePath)
        val agentCandidates = listOf(
            javaHome.resolve("lib/$agentLibName"),
            javaHome.resolve("lib/svm/$agentLibName"),
            javaHome.resolve("bin/$agentLibName"),
        )
        require(agentCandidates.any { it.exists() }) {
            "native-image-agent not found. Set JAVA_HOME or GRAALVM_HOME to GraalVM and run `gu install native-image`."
        }
        require(specFiles.all { it.exists() }) {
            val missingSpecs = specFiles.filterNot { it.exists() }.joinToString(", ") { it.path }
            "Spec fixtures for native-image agent are missing: $missingSpecs"
        }

        // Seed the merge directory with the current configs so manual entries are preserved.
        configFiles.forEach { configFile ->
            val existing = sourceConfigDir.resolve(configFile)
            if (existing.exists()) {
                existing.copyTo(agentOutputDir.get().file(configFile).asFile, overwrite = true)
            }
        }
    }

    doLast {
        val javaHomePath = System.getenv("GRAALVM_HOME")
            ?: System.getenv("JAVA_HOME")
            ?: System.getProperty("java.home")
        val javaBin = if (os.isWindows) "bin/java.exe" else "bin/java"
        val javaExecutable = file(javaHomePath).resolve(javaBin).absolutePath
        val classpath = mainSourceSet.runtimeClasspath.asPath
        val mainClass = "art.galushko.openapi.testgen.cli.MainKt"
        val agentArg = "-agentlib:native-image-agent=config-merge-dir=${agentOutputDir.get().asFile.absolutePath}"

        specFiles.forEach { specFile ->
            val specOutputDir = outputDir.get().dir(specFile.nameWithoutExtension).asFile
            specOutputDir.mkdirs()

            // Run test-suite-writer generator (JSON output).
            execOps.exec {
                commandLine(
                    javaExecutable, agentArg, "-cp", classpath, mainClass,
                    "--spec-file", specFile.absolutePath,
                    "--output-dir", specOutputDir.absolutePath,
                    "--generator", "test-suite-writer",
                    "--setting", "validSecurityValues.ApiKeyAuth=test-api-key",
                    "--generator-option", "outputFileName=${specFile.nameWithoutExtension}.json",
                )
            }

            // Run template generator (Mustache templates - captures template reflection).
            execOps.exec {
                commandLine(
                    javaExecutable, agentArg, "-cp", classpath, mainClass,
                    "--spec-file", specFile.absolutePath,
                    "--output-dir", specOutputDir.absolutePath,
                    "--generator", "template",
                    "--setting", "validSecurityValues.ApiKeyAuth=test-api-key",
                    "--generator-option", "templateSet=restassured-java",
                    "--generator-option", "templateVariables.package=com.example.test",
                )
            }
        }

        // Copy generated configs to source directory (excluding native-image.properties which is manually maintained)
        configFiles.forEach { configFile ->
            val generated = agentOutputDir.get().file(configFile).asFile
            if (generated.exists() && generated.length() > 10) { // Skip empty/trivial files
                generated.copyTo(sourceConfigDir.resolve(configFile), overwrite = true)
                println("Updated: $nativeImageConfigDir/$configFile")
            }
        }
        println("\nReview the generated configs and commit the changes.")
        println("Note: native-image.properties is manually maintained and not overwritten.")
    }
}
