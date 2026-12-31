package art.galushko.openapi.testgen.example.generator

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeoutPreemptively
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.time.Duration
import java.util.stream.Stream

@DisplayName("Example objects honor minProperties")
class MinPropertiesExampleTest {

    fun scenarios(): Stream<Arguments> = Stream.of(
        Arguments.of("optional properties fill an object without required ones", schema(1), mapOf("a" to "a")),
        Arguments.of("required properties count", schema(2, "c"), mapOf("a" to "a", "c" to "c")),
        Arguments.of("nothing is added when required properties are enough", schema(1, "c"), mapOf("c" to "c")),
        Arguments.of("all properties are used when there are too few", schema(9), mapOf("a" to "a", "c" to "c")),
        Arguments.of(
            "an optional property without an example value is passed over",
            schema(1).addProperty("Untyped", Schema<Any>().description("anything")),
            mapOf("a" to "a"),
        ),
        Arguments.of(
            "scalars are added before objects",
            schema(1).addProperty("Address", ObjectSchema().addProperty("city", StringSchema())),
            mapOf("a" to "a"),
        ),
        Arguments.of("a composed object is filled too", Schema<Any>().allOf(listOf(schema(1), ObjectSchema())), mapOf("a" to "a")),
    )

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    @DisplayName("request objects")
    fun fillsUpToMinProperties(scenario: String, schema: Schema<*>, expected: Map<String, Any>) {
        val generator = SchemaExampleValueGeneratorFactory().create()

        assertThat(generator.getExampleValue("body", schema, OpenAPI())).isEqualTo(expected)
    }

    @Test
    @DisplayName("a recursive property is added once and not inside itself")
    fun recursiveSchema() {
        val node = ObjectSchema().minProperties(2)
        node.addProperty("left", Schema<Any>().`$ref`("Node")).addProperty("right", Schema<Any>().`$ref`("Node"))
        node.addProperty("size", StringSchema().example("s"))
        val openAPI = OpenAPI().components(Components().addSchemas("Node", node))

        val example = SchemaExampleValueGeneratorFactory().create().getExampleValue("body", node, openAPI)

        assertThat(example).isEqualTo(mapOf("left" to mapOf("size" to "s"), "size" to "s"))
    }

    @Test
    @DisplayName("nested objects are filled at every level")
    fun chainOfObjects() {
        val chain = (1..6).fold(StringSchema().example("s") as Schema<*>) { inner, _ -> ObjectSchema().addProperty("sub", inner).minProperties(1) }
        val expected = (1..6).fold("s" as Any) { inner, _ -> mapOf("sub" to inner) }

        assertThat(SchemaExampleValueGeneratorFactory().create().getExampleValue("body", chain, OpenAPI())).isEqualTo(expected)
    }

    @Test
    @DisplayName("a property whose value multiplies without end is passed over")
    fun endlessValues() {
        val tree = ObjectSchema().required(listOf("left", "right"))
        tree.addProperty("left", reference("Tree")).addProperty("right", reference("Tree"))
        val components = Components().addSchemas("Tree", tree)
        repeat(30) { index ->
            val node = ObjectSchema().minProperties(3)
            repeat(4) { offset -> node.addProperty("p$offset", reference("Node${(index + offset + 1) % 30}")) }
            components.addSchemas("Node$index", node)
        }
        val body = ObjectSchema().minProperties(1).addProperty("filter", reference("Tree")).addProperty("graph", reference("Node0"))
            .addProperty("metadata", ObjectSchema().addProperty("key", StringSchema().example("k")).required(listOf("key")))

        val example = assertTimeoutPreemptively(Duration.ofSeconds(20)) {
            SchemaExampleValueGeneratorFactory().create().getExampleValue("body", body, OpenAPI().components(components))
        }

        assertThat(example).isEqualTo(mapOf("metadata" to mapOf("key" to "k")))
    }

    @Test
    @DisplayName("a property with nested long arrays is passed over")
    fun nestedArrays() {
        val arrays = (1..5).fold(StringSchema() as Schema<*>) { item, _ ->
            ObjectSchema().addProperty("list", ArraySchema().items(item).minItems(40)).minProperties(1)
        }
        val body = ObjectSchema().minProperties(1).addProperty("arrays", arrays)
            .addProperty("metadata", ObjectSchema().addProperty("key", StringSchema().example("k")).required(listOf("key")))

        val example = assertTimeoutPreemptively(Duration.ofSeconds(20)) {
            SchemaExampleValueGeneratorFactory().create().getExampleValue("body", body, OpenAPI())
        }

        assertThat(example).isEqualTo(mapOf("metadata" to mapOf("key" to "k")))
    }

    private fun reference(name: String): Schema<*> = Schema<Any>().`$ref`(name)

    /** `b` is read-only, so a request must not contain it. */
    private fun schema(minProperties: Int, vararg required: String): Schema<*> = ObjectSchema()
        .addProperty("c", StringSchema().example("c"))
        .addProperty("b", StringSchema().example("b").readOnly(true))
        .addProperty("a", StringSchema().example("a"))
        .minProperties(minProperties)
        .required(required.toList())
}
