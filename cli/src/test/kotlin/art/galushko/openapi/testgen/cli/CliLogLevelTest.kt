package art.galushko.openapi.testgen.cli

import art.galushko.openapi.testgen.distribution.TestGenerationRunner
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.LoggerFactory
import picocli.CommandLine
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("CLI --log-level")
class CliLogLevelTest {

    private val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger
    private lateinit var initialLevel: Level

    @BeforeEach
    fun rememberLevel() {
        initialLevel = root.level
    }

    @AfterEach
    fun restoreLevel() {
        root.level = initialLevel
    }

    @ParameterizedTest
    @ValueSource(strings = ["DEBUG", "WARN", "OFF"])
    @DisplayName("sets the level of the generator's own logs")
    fun appliesToGeneratorLogs(level: String, @TempDir tmp: Path) {
        val spec = tmp.resolve("spec.yaml")
        Files.writeString(spec, "openapi: 3.0.3\ninfo: { title: t, version: \"1\" }\npaths: {}\n")

        val exitCode = CommandLine(GenerateCommand()).execute(
            "--spec-file", spec.toString(),
            "--output-dir", tmp.resolve("out").toString(),
            "--generator", "test-suite-writer",
            "--generator-option", "outputFileName=suites.json",
            "--log-level", level,
        )

        assertThat(exitCode).isZero()
        val generatorLogger = LoggerFactory.getLogger(TestGenerationRunner::class.java) as Logger
        assertThat(generatorLogger.effectiveLevel).isEqualTo(Level.valueOf(level))
    }
}
