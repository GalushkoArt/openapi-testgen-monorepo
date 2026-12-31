package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.config.ParserSettings
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.parser.OpenAPIV3Parser
import io.swagger.v3.parser.converter.SwaggerConverter
import io.swagger.v3.parser.core.models.ParseOptions
import org.slf4j.LoggerFactory
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/** Parses OpenAPI 3.x and Swagger 2.0 specifications with swagger-parser; Swagger 2.0 is converted to the OpenAPI 3 model. */
internal object OpenApiSpecParser {
    private const val SUPPORTED_SWAGGER_VERSION = "2.0"
    private val log = LoggerFactory.getLogger(OpenApiSpecParser::class.java)
    private val parserOptionsLock = Any()

    /**
     * @param inputSpec path, URL or classpath resource of the specification
     * @throws IllegalArgumentException if the specification cannot be read or parsed
     */
    fun parseOpenApi(inputSpec: String, parserSettings: ParserSettings = ParserSettings()): OpenAPI =
        withConfiguredParserOptions(parserSettings) { parse(inputSpec) }

    /** Runs one [action] at a time, because swagger-parser keeps its options in static fields. */
    fun <T> withConfiguredParserOptions(parserSettings: ParserSettings, action: () -> T): T =
        synchronized(parserOptionsLock) { GlobalParserOptions.runWith(parserSettings, action) }

    private fun parse(inputSpec: String): OpenAPI {
        val content = readSpecContent(inputSpec)
        val version = content?.let { SpecVersionDetector.detect(it, inputSpec) }
        val isSwagger = version?.format == SpecFormat.SWAGGER
        require(!isSwagger || version?.value == SUPPORTED_SWAGGER_VERSION) {
            "Unsupported Swagger version '${version?.value}' in $inputSpec. Only Swagger $SUPPORTED_SWAGGER_VERSION is supported."
        }

        val parsed = when {
            isSwagger -> SwaggerConverter().readLocation(inputSpec, null, parseOptions())
            version != null -> OpenAPIV3Parser().readContents(content, null, parseOptions(), inputSpec)
            else -> OpenAPIV3Parser().readLocation(inputSpec, null, parseOptions())
        }

        val versionName = version?.toString() ?: "unknown OpenAPI/Swagger version"
        val messages = parsed.messages.orEmpty()
        if (messages.isNotEmpty()) {
            log.warn("Errors on parsing {} spec:\n{}", versionName, messages.joinToString("\n"))
        }
        val openAPI = requireNotNull(parsed.openAPI) {
            val details = if (messages.isEmpty()) "Parser returned no diagnostic messages." else "Parser messages: ${messages.joinToString("; ")}"
            "Parsed $versionName model is null for $inputSpec. $details"
        }
        if (isSwagger) Swagger2ModelNormalizer.normalize(openAPI)
        return openAPI
    }

    private fun parseOptions(): ParseOptions = ParseOptions().apply {
        isResolveFully = true
        // Keep combinators intact and let SchemaMerger handle them; swagger-parser combinator resolution is lossy and flattens composed schemas.
        isResolveCombinators = false
        // Otherwise full resolution marks every untyped 3.1 property as `object`, composed string properties included.
        isExplicitObjectSchema = false
        isResolveRequestBody = true
        isResolveResponses = true
    }

    /** Returns `null` when the content cannot be read here; swagger-parser then reads the location itself and reports the error. */
    private fun readSpecContent(inputSpec: String): String? =
        runCatching { openSpecInput(inputSpec)?.use { it.readBytes().toString(Charsets.UTF_8) } }
            .onFailure { log.debug("Unable to inspect OpenAPI spec version for {}", inputSpec, it) }
            .getOrNull()

    private fun openSpecInput(inputSpec: String): InputStream? {
        val uri = runCatching { URI(inputSpec) }.getOrNull()
        return when {
            uri?.scheme == "file" -> Files.newInputStream(Path.of(uri))
            uri?.scheme == "http" || uri?.scheme == "https" -> uri.toURL().openStream()
            // A scheme of one letter is a Windows drive.
            uri?.scheme != null && uri.scheme.length > 1 -> null
            Files.exists(Path.of(inputSpec)) -> Files.newInputStream(Path.of(inputSpec))
            else -> Thread.currentThread().contextClassLoader?.getResourceAsStream(inputSpec)
                ?: OpenApiSpecParser::class.java.classLoader.getResourceAsStream(inputSpec)
        }
    }
}
