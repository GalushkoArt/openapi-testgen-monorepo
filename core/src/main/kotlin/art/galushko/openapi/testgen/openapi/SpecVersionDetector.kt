package art.galushko.openapi.testgen.openapi

import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLParser
import io.swagger.v3.parser.util.DeserializationUtils
import org.slf4j.LoggerFactory
import org.yaml.snakeyaml.LoaderOptions

/** The version that a specification declares in its root `swagger` or `openapi` field. */
internal data class DeclaredSpecVersion(val format: SpecFormat, val value: String) {
    override fun toString(): String = "${format.title} $value".trim()
}

/** In order of precedence: a document that declares both formats is a Swagger one. */
internal enum class SpecFormat(val title: String, val rootField: String) {
    SWAGGER("Swagger", "swagger"),
    OPENAPI("OpenAPI", "openapi"),
}

/** Finds the declared version, which decides which parser reads the specification. */
internal object SpecVersionDetector {
    private const val BYTE_ORDER_MARK = '\uFEFF'
    private const val YAML_MERGE_KEY = "<<"
    private val log = LoggerFactory.getLogger(SpecVersionDetector::class.java)

    /**
     * Returns `null` when [content] declares no version, cannot be read, or exceeds the configured YAML size.
     * Scans only the root fields if possible, because reading the whole tree takes about as long as parsing the specification.
     */
    fun detect(content: String, inputSpec: String): DeclaredSpecVersion? {
        val isJson = content.firstOrNull { it != BYTE_ORDER_MARK && !it.isWhitespace() } == '{'
        val codePointLimit = DeserializationUtils.getOptions().maxYamlCodePoints
        if (!isJson && content.codePointCount(0, content.length) > codePointLimit) return null

        val factory = if (isJson) JsonFactory() else yamlFactory(codePointLimit)
        val scanned = runCatching {
            factory.createParser(content).use { scanRootFields(it, mayDeclareSwagger = SpecFormat.SWAGGER.rootField in content) }
        }
        return scanned.getOrNull() ?: readFromTree(content, inputSpec)
    }

    private fun yamlFactory(codePointLimit: Int): YAMLFactory =
        YAMLFactory.builder().loaderOptions(LoaderOptions().apply { this.codePointLimit = codePointLimit }).build()

    /** Returns `null` also when the version may come from a YAML alias or merge key, which only the tree resolves. */
    private fun scanRootFields(parser: JsonParser, mayDeclareSwagger: Boolean): DeclaredSpecVersion? {
        if (parser.nextToken() != JsonToken.START_OBJECT) return null
        var openApi: DeclaredSpecVersion? = null
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            val field = parser.currentName()
            val format = SpecFormat.entries.find { it.rootField == field }
            val token = parser.nextToken()
            if (field == YAML_MERGE_KEY || format != null && (parser as? YAMLParser)?.isCurrentAlias == true) return null
            if (format != null && (token == JsonToken.VALUE_STRING || token.isNumeric)) {
                val version = DeclaredSpecVersion(format, parser.text)
                if (format == SpecFormat.SWAGGER || !mayDeclareSwagger) return version
                openApi = version
            }
            parser.skipChildren()
        }
        return openApi
    }

    private fun readFromTree(content: String, inputSpec: String): DeclaredSpecVersion? {
        val root = runCatching { DeserializationUtils.deserializeIntoTree(content, inputSpec) }
            .onFailure { log.debug("Unable to sniff OpenAPI spec version for {}", inputSpec, it) }
            .getOrNull() ?: return null
        return SpecFormat.entries.firstNotNullOfOrNull { format ->
            // YAML resolves an unquoted `swagger: 2.0` to a number.
            root[format.rootField]?.takeIf { it.isTextual || it.isNumber }?.let { DeclaredSpecVersion(format, it.asText()) }
        }
    }
}
