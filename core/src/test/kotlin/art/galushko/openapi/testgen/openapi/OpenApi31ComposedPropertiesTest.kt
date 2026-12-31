package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.config.GeneratorConfig
import art.galushko.openapi.testgen.config.TestGenerationEngine.generateReport
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptionsFactory
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("OpenAPI 3.1 composed properties")
class OpenApi31ComposedPropertiesTest {

    private val spec = """
        openapi: 3.1.0
        info: { title: t, version: "1" }
        paths:
          /a:
            post:
              operationId: create
              requestBody:
                required: true
                content:
                  application/json:
                    schema: { ${'$'}ref: '#/components/schemas/Body' }
              responses:
                "200": { description: ok }
        components:
          schemas:
            Name: { type: string, minLength: 2, example: Milo }
            Body:
              type: object
              required: [all, any, one, list, nullFirst, doc, enumWithNull, enumOnly]
              properties:
                all: { allOf: [{ ${'$'}ref: '#/components/schemas/Name' }, { description: d }] }
                any: { anyOf: [{ type: string, minLength: 3 }, { type: array, items: { type: string } }] }
                one: { oneOf: [{ type: integer, minimum: 7 }, { type: boolean }] }
                list: { allOf: [{ type: array, minItems: 1, items: { type: string, example: item } }] }
                nullFirst: { anyOf: [{ type: "null" }, { type: string, minLength: 3 }] }
                doc: { description: accepts anything }
                enumWithNull: { enum: [x, null] }
                enumOnly: { enum: [x, y] }
    """.trimIndent()

    @Test
    @DisplayName("valid bodies use the type declared inside the composition")
    fun validBodyUsesComposedTypes(@TempDir tmp: Path) {
        val validCase = generateCases(tmp).single { it.name == "Test Valid Case" }

        assertThat(jacksonObjectMapper().writeValueAsString(validCase.body)).isEqualTo(
            """{"all":"Milo","any":"aaa","doc":{},"enumOnly":"x","enumWithNull":"x","list":["item"],"nullFirst":"aaa","one":7}"""
        )
    }

    @Test
    @DisplayName("null cases are generated only for properties that reject null")
    fun nullCasesSkipPropertiesThatAcceptNull(@TempDir tmp: Path) {
        val nullCases = generateCases(tmp).map { it.name }.filter { "Null For Required Property" in it }

        assertThat(nullCases).containsExactlyInAnyOrder(
            "Incorrect Request Body: Null For Required Property all",
            "Incorrect Request Body: Null For Required Property any",
            "Incorrect Request Body: Null For Required Property enumOnly",
            "Incorrect Request Body: Null For Required Property list",
            "Incorrect Request Body: Null For Required Property one",
        )
    }

    private fun generateCases(tmp: Path) = generateReport(
        TestGeneratorExecutionOptionsFactory.fromConfig(
            GeneratorConfig(
                specFile = Files.writeString(tmp.resolve("spec.yaml"), spec).toString(),
                outputDir = tmp.resolve("out").toString(),
                generator = "test-suite-writer",
                generatorOptions = mapOf("outputFileName" to "suites.json"),
                testGenerationSettings = mapOf("includeValidCase" to true),
            )
        )
    ).successfulSuites.single().testCases
}
