package art.galushko.openapi.testgen.example.generator

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers
import art.galushko.openapi.testgen.example.response.ResponseExampleExtractor
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.responses.ApiResponse
import io.swagger.v3.oas.models.responses.ApiResponses
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("readOnly / writeOnly handling")
class ReadOnlyPropertiesTest {
    private val schema = ObjectSchema().apply {
        addProperty("id", StringSchema().example("42").readOnly(true))
        addProperty("secret", StringSchema().example("hidden").writeOnly(true))
        addProperty("name", StringSchema().example("Milo"))
        required = listOf("id", "secret", "name")
    }
    private val generator = SchemaExampleValueGeneratorFactory().create()

    @Test
    @DisplayName("request examples omit readOnly properties even when they are required")
    fun requestExamplesOmitReadOnly() {
        val result = generator.getExampleValue("pet", schema, OpenAPI())

        assertThat(result).isEqualTo(mapOf("name" to "Milo", "secret" to "hidden"))
    }

    @Test
    @DisplayName("response examples keep readOnly properties and omit writeOnly ones")
    fun responseExamplesKeepReadOnly() {
        val operation = Operation().responses(
            ApiResponses().addApiResponse(
                "200",
                ApiResponse().content(Content().addMediaType("application/json", MediaType().schema(schema)))
            )
        )

        val result = ResponseExampleExtractor(generator).extractExpectedResponseExample(operation, OpenAPI(), 200)

        assertThat(result).isEqualTo(mapOf("id" to "42", "name" to "Milo"))
    }

    @Test
    @DisplayName("includeReadOnly=true keeps readOnly properties in generated examples")
    fun optionIncludesReadOnly() {
        val result = generator.getExampleValueWithOptions(
            "pet",
            schema,
            OpenAPI(),
            SchemaExampleValueGeneratorOptions.REQUEST_DEFAULTS.withIncludeReadOnly(true),
        )

        assertThat(result).isEqualTo(mapOf("id" to "42", "name" to "Milo", "secret" to "hidden"))
    }

    @Test
    @DisplayName("readOnly and writeOnly declared by an allOf conjunct, directly or behind a \$ref, are honored")
    fun accessModeInsideAllOf() {
        val openAPI = OpenAPI().components(Components().addSchemas("Id", StringSchema().readOnly(true)))
        val composed = ObjectSchema().apply {
            addProperty("id", Schema<Any>().example("42").allOf(listOf(Schema<Any>().`$ref`("Id"), Schema<Any>().description("docs only"))))
            addProperty("etag", Schema<Any>().example("v1").allOf(listOf(StringSchema(), Schema<Any>().readOnly(true))))
            addProperty("secret", Schema<Any>().example("hidden").allOf(listOf(StringSchema(), Schema<Any>().writeOnly(true))))
            addProperty("name", StringSchema().example("Milo"))
            required = listOf("id", "etag", "secret", "name")
        }

        assertThat(generator.getExampleValue("pet", composed, openAPI)).isEqualTo(mapOf("name" to "Milo", "secret" to "hidden"))
        assertThat(generator.getExampleValueWithOptions("pet", composed, openAPI, SchemaExampleValueGeneratorOptions.RESPONSE_DEFAULTS))
            .isEqualTo(mapOf("etag" to "v1", "id" to "42", "name" to "Milo"))
    }

    @Test
    @DisplayName("readOnly behind a chain of \$ref aliases or thousands of nested allOf wrappers is found")
    fun accessModeBehindAliasesAndDeepNesting() {
        val openAPI = OpenAPI().components(
            Components()
                .addSchemas("Id", StringSchema().readOnly(true))
                .addSchemas("Alias", Schema<Any>().`$ref`("Id"))
        )
        val wrapped = generateSequence<Schema<*>>(StringSchema().readOnly(true)) { Schema<Any>().allOf(listOf(it)) }.elementAt(5_000)

        assertThat(SchemaTypeHelpers.isReadOnly(Schema<Any>().`$ref`("Alias"), openAPI)).isTrue()
        assertThat(SchemaTypeHelpers.isReadOnly(wrapped, openAPI)).isTrue()
        assertThat(SchemaTypeHelpers.isWriteOnly(wrapped, openAPI)).isFalse()
    }

    @Test
    @DisplayName("self-referencing allOf terminates and is not treated as readOnly")
    fun cyclicAllOfTerminates() {
        val node = Schema<Any>()
        node.allOf = listOf(node)

        assertThat(SchemaTypeHelpers.isReadOnly(node, OpenAPI())).isFalse()
        assertThat(SchemaTypeHelpers.isWriteOnly(node, OpenAPI())).isFalse()
    }
}
