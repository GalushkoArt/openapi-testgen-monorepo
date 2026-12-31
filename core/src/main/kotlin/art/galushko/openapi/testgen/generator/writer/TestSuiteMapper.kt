package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.model.ExpectedBodyKind
import art.galushko.openapi.testgen.model.TestCase
import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.util.DefaultIndenter
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter
import com.fasterxml.jackson.databind.BeanDescription
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationConfig
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.cfg.CoercionAction
import com.fasterxml.jackson.databind.cfg.CoercionInputShape
import com.fasterxml.jackson.databind.module.SimpleModule
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier
import com.fasterxml.jackson.databind.type.LogicalType
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.KotlinModule
import org.yaml.snakeyaml.LoaderOptions

/**
 * Creates the mapper for test-suite files. MERGE writes back what it reads, so the mapper fails on everything
 * that it would otherwise change or drop.
 */
internal fun testSuiteMapper(options: TestSuiteWriterOptions): ObjectMapper = ObjectMapper(
    when (options.format) {
        OutputFormat.YAML -> YAMLFactory.builder()
            .loaderOptions(LoaderOptions().apply { codePointLimit = Int.MAX_VALUE })
            .build()
        OutputFormat.JSON -> JsonFactory()
    }
)
    .registerModule(KotlinModule.Builder().build())
    .registerModule(JavaTimeModule())
    .registerModule(SimpleModule().setSerializerModifier(OmitDefaultBodyKind()))
    .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
    .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
    .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
    .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
    .apply { coercionConfigFor(LogicalType.Integer).setCoercion(CoercionInputShape.String, CoercionAction.Fail) }
    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
    .enable(SerializationFeature.INDENT_OUTPUT)
    .setDefaultPrettyPrinter(prettyPrinter(options.indent))

private fun prettyPrinter(indent: String): DefaultPrettyPrinter {
    val indenter = DefaultIndenter(indent, DefaultIndenter.SYS_LF)
    return DefaultPrettyPrinter().withObjectIndenter(indenter).withArrayIndenter(indenter)
}

/** Writes [TestCase.expectedBodyKind] only when it differs from the default, so files without assertions keep their previous shape. */
private class OmitDefaultBodyKind : BeanSerializerModifier() {
    override fun changeProperties(
        config: SerializationConfig,
        beanDesc: BeanDescription,
        beanProperties: MutableList<BeanPropertyWriter>,
    ): MutableList<BeanPropertyWriter> {
        if (beanDesc.beanClass == TestCase::class.java) {
            beanProperties.replaceAll { if (it.name == TestCase::expectedBodyKind.name) BodyKindWriter(it) else it }
        }
        return beanProperties
    }

    private class BodyKindWriter(base: BeanPropertyWriter) : BeanPropertyWriter(base) {
        override fun serializeAsField(bean: Any, gen: JsonGenerator, provider: SerializerProvider) {
            if ((bean as TestCase).expectedBodyKind != ExpectedBodyKind.EXAMPLE) super.serializeAsField(bean, gen, provider)
        }
    }
}
