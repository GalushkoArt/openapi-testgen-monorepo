package art.galushko.openapi.testgen.example.generator

import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.stream.Stream

@DisplayName("Examples of composed and untyped schemas")
class ComposedSchemaExamplesTest {
    private val generator = SchemaExampleValueGeneratorFactory().create(
        ExampleValueSettings(useSchemaExampleFallback = true, includeOptionalExampleProperties = true)
    )
    private val openAPI = OpenAPI().components(
        Components().addSchemas("Name", StringSchema().minLength(2).example("Milo"))
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("composedSchemas")
    fun exampleOfComposedSchema(scenario: String, schema: Schema<*>, expected: Any) {
        assertThat(generator.getExampleValue("value", schema, openAPI)).describedAs(scenario).isEqualTo(expected)
    }

    @Test
    @DisplayName("an optional property is included when its example comes from an allOf conjunct")
    fun optionalPropertyWithInheritedExample() {
        val schema = ObjectSchema().apply {
            addProperty("nick", allOf(reference("Name"), Schema<Any>().description("nickname")))
            addProperty("other", allOf(StringSchema(), Schema<Any>().description("no example")))
        }

        assertThat(generator.getExampleValue("pet", schema, openAPI)).isEqualTo(mapOf("nick" to "Milo"))
    }

    @Test
    @DisplayName("an untyped schema accepts any value in OpenAPI 3.1 and needs an example in 3.0")
    fun untypedSchemas() {
        val untyped31 = Schema<Any>(SpecVersion.V31).description("anything")
        val untyped30 = Schema<Any>().description("anything")

        assertThat(generator.getExampleValue("value", untyped31, openAPI)).isEqualTo(emptyMap<String, Any>())
        assertThatThrownBy { generator.getExampleValue("value", untyped30, openAPI) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Provide example for param value")
    }

    @Test
    @DisplayName("an untyped OpenAPI 3.1 schema that demands properties has no neutral example")
    fun untypedSchemaWithRequiredProperties() {
        val schema = Schema<Any>(SpecVersion.V31).required(listOf("id"))

        assertThatThrownBy { generator.getExampleValue("value", schema, openAPI) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Provide example for param value")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("constSchemas")
    @DisplayName("const wins over enum and generated structures")
    fun constWins(scenario: String, schema: Schema<*>, expected: Any) {
        assertThat(generator.getExampleValue("value", schema, openAPI)).describedAs(scenario).isEqualTo(expected)
    }

    companion object {
        @JvmStatic
        fun constSchemas(): Stream<Arguments> = Stream.of(
            Arguments.of("enum", allOf(StringSchema().apply { enum = listOf("a", "b") }, constant("b")), "b"),
            Arguments.of(
                "a const of a union branch that enum excludes is ignored",
                IntegerSchema().apply { setEnum(listOf<Number>(3)) }.oneOf(listOf(constant(0), constant(3))),
                3,
            ),
            Arguments.of("array", allOf(ArraySchema().items(IntegerSchema()), constant(listOf(2, 4))), listOf(2, 4)),
            Arguments.of(
                "object",
                allOf(ObjectSchema().addProperty("k", IntegerSchema()).required(listOf("k")), constant(mapOf("k" to 123))),
                mapOf("k" to 123),
            ),
        )

        private fun constant(value: Any): Schema<*> = Schema<Any>().apply { setConst(value) }

        private fun reference(name: String): Schema<*> = Schema<Any>().`$ref`(name)

        private fun allOf(vararg conjuncts: Schema<*>): Schema<*> = Schema<Any>().allOf(conjuncts.toList())

        private fun ofTypes(vararg types: String): Schema<Any> = Schema<Any>(SpecVersion.V31).apply { this.types = types.toSet() }

        @JvmStatic
        fun composedSchemas(): Stream<Arguments> = Stream.of(
            Arguments.of(
                "example of a referenced conjunct next to documentation",
                allOf(reference("Name"), Schema<Any>().description("docs")),
                "Milo",
            ),
            Arguments.of(
                "example of an annotation-only conjunct wins",
                allOf(reference("Name"), Schema<Any>().example("Rex")),
                "Rex",
            ),
            Arguments.of(
                "example of the composed schema itself wins",
                allOf(reference("Name")).example("Own"),
                "Own",
            ),
            Arguments.of(
                "example of a conjunct is ignored when another conjunct adds a constraint",
                allOf(reference("Name"), Schema<Any>().minLength(6)),
                "aaaaaa",
            ),
            Arguments.of(
                "3.1 examples of a conjunct",
                allOf(ofTypes("string").apply { examples = listOf("first", "second") }, Schema<Any>(SpecVersion.V31).description("docs")),
                "first",
            ),
            Arguments.of(
                "const of a conjunct",
                allOf(ofTypes("string").apply { setConst("fixed") }, Schema<Any>(SpecVersion.V31).description("docs")),
                "fixed",
            ),
            Arguments.of(
                "null branch written first in anyOf",
                Schema<Any>(SpecVersion.V31).anyOf(listOf(ofTypes("null"), StringSchema().minLength(3))),
                "aaa",
            ),
            Arguments.of(
                "null branch written first in oneOf",
                Schema<Any>(SpecVersion.V31).oneOf(listOf(ofTypes("null"), IntegerSchema().minimum(BigDecimal(7)))),
                BigDecimal(7),
            ),
        )
    }
}
