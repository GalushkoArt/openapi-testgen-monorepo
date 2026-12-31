package art.galushko.openapi.testgen.config

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path

/**
 * YAML configuration model for the OpenAPI Test Generator.
 *
 * Mirrors CLI/Gradle task options and is merged with overrides by
 * [TestGeneratorExecutionOptionsFactory.fromConfig].
 */
public data class GeneratorConfig(
    val logLevel: String? = null,
    val specFile: String? = null,
    val outputDir: String? = null,
    val generator: String? = null,
    val generatorOptions: Map<String, Any?>? = null,
    val testGenerationSettings: Map<String, Any?>? = null,
    val alwaysWriteTests: Boolean? = null,
    val parserSettings: Map<String, Any?>? = null,
)

/**
 * Loads [GeneratorConfig] from a YAML file.
 *
 * Unknown top-level fields are rejected so that a typo (`generatorOption:`) fails the run instead of being
 * silently ignored.
 */
public object GeneratorConfigLoader {
    private val mapper: ObjectMapper by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ObjectMapper(YAMLFactory())
            .registerModule(KotlinModule.Builder().build())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
    }

    private val knownFields: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        GeneratorConfig::class.java.declaredFields
            .map { it.name }
            .filterNot { it.startsWith("$") }
            .sorted()
    }

    /**
     * Loads configuration from a YAML file.
     *
     * @throws IllegalArgumentException if the file is missing, unreadable, or contains an unknown top-level key
     */
    public fun load(path: Path): GeneratorConfig {
        require(Files.exists(path)) { "Config file does not exist: $path" }
        require(Files.isReadable(path)) { "Config file is not readable: $path" }
        Files.newBufferedReader(path).use { reader ->
            try {
                return mapper.readValue(reader, GeneratorConfig::class.java)
            } catch (e: UnrecognizedPropertyException) {
                throw IllegalArgumentException(
                    "Unknown property '${e.propertyName}' in config file $path. Known properties: $knownFields",
                    e,
                )
            }
        }
    }
}


