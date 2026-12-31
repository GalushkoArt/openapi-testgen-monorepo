package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.config.ParserSettings
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.parser.util.DeserializationUtils
import io.swagger.v3.parser.util.SchemaTypeUtil
import org.slf4j.LoggerFactory
import io.swagger.parser.util.DeserializationUtils as V1DeserializationUtils

/** The YAML limits and binary value handling of swagger-parser, which it reads from static fields and system properties. */
internal object GlobalParserOptions {
    private val log = LoggerFactory.getLogger(GlobalParserOptions::class.java)

    /**
     * System properties that keep `format: byte` and `format: binary` values as they are written in the specification.
     * Otherwise swagger-parser encodes `example` values and decodes `default` and `enum` values.
     */
    private val rawBinaryProperties = mapOf(
        SchemaTypeUtil.BINARY_AS_STRING to "true",
        Schema.BINARY_STRING_CONVERSION_PROPERTY to Schema.BynaryStringConversion.BINARY_STRING_CONVERSION_STRING_SCHEMA.toString(),
    )

    /**
     * Runs [action] with [settings] applied and restores the previous options afterwards. Not safe to run concurrently.
     * Swagger 2.0 documents are read by the v1 parser, which has its own options.
     */
    fun <T> runWith(settings: ParserSettings, action: () -> T): T {
        val options = DeserializationUtils.getOptions()
        val v1Options = V1DeserializationUtils.getOptions()
        val savedLimits = options.yamlLimits
        val savedV1Limits = v1Options.yamlLimits
        val unsetProperties = rawBinaryProperties.filterKeys { System.getProperty(it) == null && System.getenv(it) == null }
        try {
            options.yamlLimits = settings.orDefaults(DeserializationUtils.Options().yamlLimits)
            v1Options.yamlLimits = settings.orDefaults(V1DeserializationUtils.Options().yamlLimits)
            unsetProperties.forEach { (name, value) -> System.setProperty(name, value) }
            log.debug(
                "Configured parser options: maxYamlCodePoints={}, maxYamlAliasesForCollections={}, yamlAllowRecursiveKeys={}, maxYamlDepth={}",
                options.maxYamlCodePoints,
                options.maxYamlAliasesForCollections,
                options.isYamlAllowRecursiveKeys,
                options.maxYamlDepth,
            )
            return action()
        } finally {
            unsetProperties.keys.forEach { System.clearProperty(it) }
            v1Options.yamlLimits = savedV1Limits
            options.yamlLimits = savedLimits
        }
    }

    /** The options that [ParserSettings] controls. Both parser versions have them, but in unrelated classes. */
    private data class YamlLimits(
        val maxCodePoints: Int?,
        val maxAliasesForCollections: Int?,
        val allowRecursiveKeys: Boolean,
        val maxDepth: Int?,
    )

    private fun ParserSettings.orDefaults(defaults: YamlLimits): YamlLimits = YamlLimits(
        maxCodePoints = yamlCodePointLimit ?: defaults.maxCodePoints,
        maxAliasesForCollections = yamlMaxAliasesForCollections ?: defaults.maxAliasesForCollections,
        allowRecursiveKeys = yamlAllowRecursiveKeys ?: defaults.allowRecursiveKeys,
        maxDepth = yamlNestingDepthLimit ?: defaults.maxDepth,
    )

    private var DeserializationUtils.Options.yamlLimits: YamlLimits
        get() = YamlLimits(maxYamlCodePoints, maxYamlAliasesForCollections, isYamlAllowRecursiveKeys, maxYamlDepth)
        set(limits) {
            maxYamlCodePoints = limits.maxCodePoints
            maxYamlAliasesForCollections = limits.maxAliasesForCollections
            isYamlAllowRecursiveKeys = limits.allowRecursiveKeys
            maxYamlDepth = limits.maxDepth
        }

    private var V1DeserializationUtils.Options.yamlLimits: YamlLimits
        get() = YamlLimits(maxYamlCodePoints, maxYamlAliasesForCollections, isYamlAllowRecursiveKeys, maxYamlDepth)
        set(limits) {
            maxYamlCodePoints = limits.maxCodePoints
            maxYamlAliasesForCollections = limits.maxAliasesForCollections
            isYamlAllowRecursiveKeys = limits.allowRecursiveKeys
            maxYamlDepth = limits.maxDepth
        }
}
