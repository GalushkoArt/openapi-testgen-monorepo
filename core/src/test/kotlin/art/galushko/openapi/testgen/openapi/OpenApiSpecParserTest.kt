package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.config.ParserSettings
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.parser.util.DeserializationUtils
import io.swagger.v3.parser.util.SchemaTypeUtil
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("OpenApiSpecParser")
class OpenApiSpecParserTest {

    private val originalOptions = snapshotOptions(DeserializationUtils.getOptions())
    private val specPath: String by lazy {
        Path.of(requireNotNull(this::class.java.getResource("/oas/openapi.yaml")).toURI()).toString()
    }

    @AfterEach
    fun restoreParserOptions() {
        restoreOptions(originalOptions)
    }

    @Test
    @DisplayName("should use swagger parser defaults for unspecified values inside the configured parse scope")
    fun shouldUseDefaultsForUnspecifiedValuesInsideConfiguredScope() {
        val defaults = DeserializationUtils.Options()
        val customOptions = optionsSnapshot(
            maxYamlDepth = 321,
            maxYamlReferences = 654L,
            validateYamlInput = false,
            yamlCycleCheck = false,
            maxYamlCodePoints = 9_999_999,
            maxYamlAliasesForCollections = 777,
            yamlAllowRecursiveKeys = true,
        )
        restoreOptions(customOptions)

        OpenApiSpecParser.withConfiguredParserOptions(ParserSettings(yamlCodePointLimit = 7_777_777)) {
            val options = DeserializationUtils.getOptions()

            assertThat(options.maxYamlCodePoints).isEqualTo(7_777_777)
            assertThat(options.maxYamlAliasesForCollections).isEqualTo(defaults.maxYamlAliasesForCollections)
            assertThat(options.isYamlAllowRecursiveKeys).isEqualTo(defaults.isYamlAllowRecursiveKeys)
            assertThat(options.maxYamlDepth).isEqualTo(defaults.maxYamlDepth)
        }

        assertThat(snapshotOptions(DeserializationUtils.getOptions())).isEqualTo(customOptions)
    }

    @Test
    @DisplayName("should restore parser options after successful parse")
    fun shouldRestoreParserOptionsAfterSuccessfulParse() {
        val customOptions = optionsSnapshot(
            maxYamlDepth = 444,
            maxYamlReferences = 888L,
            validateYamlInput = false,
            yamlCycleCheck = false,
            maxYamlCodePoints = 5_555_555,
            maxYamlAliasesForCollections = 99,
            yamlAllowRecursiveKeys = true,
        )
        restoreOptions(customOptions)

        OpenApiSpecParser.parseOpenApi(
            specPath,
            ParserSettings(
                yamlCodePointLimit = 7_777_777,
                yamlMaxAliasesForCollections = 123,
                yamlAllowRecursiveKeys = false,
                yamlNestingDepthLimit = 222,
            ),
        )

        assertThat(snapshotOptions(DeserializationUtils.getOptions())).isEqualTo(customOptions)
    }

    @Test
    @DisplayName("should restore parser options after failed parse")
    fun shouldRestoreParserOptionsAfterFailedParse() {
        val customOptions = optionsSnapshot(
            maxYamlDepth = 111,
            maxYamlReferences = 222L,
            validateYamlInput = false,
            yamlCycleCheck = false,
            maxYamlCodePoints = 3_333_333,
            maxYamlAliasesForCollections = 55,
            yamlAllowRecursiveKeys = true,
        )
        restoreOptions(customOptions)

        assertThatThrownBy {
            OpenApiSpecParser.parseOpenApi(
                inputSpec = "file:///definitely-missing-openapi.yaml",
                parserSettings = ParserSettings(
                    yamlCodePointLimit = 7_777_777,
                    yamlMaxAliasesForCollections = 123,
                    yamlAllowRecursiveKeys = false,
                    yamlNestingDepthLimit = 222,
                ),
            )
        }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Parsed unknown OpenAPI/Swagger version model is null")
            .hasMessageContaining("Unable to read location")

        assertThat(snapshotOptions(DeserializationUtils.getOptions())).isEqualTo(customOptions)
    }


    @Test
    @DisplayName("should sniff Swagger precedence over OpenAPI regardless of key order in JSON")
    fun shouldPreferSwaggerOverOpenApiRegardlessOfOrder(@TempDir tmp: Path) {
        val jsonSpec = tmp.resolve("mixed.json")
        Files.writeString(
            jsonSpec,
            """{"openapi":"3.0.3","info":{"title":"Mixed","version":"1.0"},"swagger":"2.0",""" +
                """"paths":{"/ping":{"get":{"responses":{"200":{"description":"ok"}}}}}}""",
        )

        val openAPI = OpenApiSpecParser.parseOpenApi(jsonSpec.toString())

        assertThat(openAPI.paths).containsKey("/ping")
        assertThat(openAPI.extensions).containsEntry("x-original-swagger-version", "2.0")
    }

    @Test
    @DisplayName("should parse UTF-8 BOM-prefixed JSON OpenAPI specs via streaming sniffer")
    fun shouldParseBomPrefixedJsonSpec(@TempDir tmp: Path) {
        val bomSpec = tmp.resolve("bom.json")
        Files.writeString(
            bomSpec,
            "\uFEFF" + """{"openapi":"3.0.3","info":{"title":"BOM","version":"1.0"},""" +
                """"paths":{"/ok":{"get":{"responses":{"200":{"description":"ok"}}}}}}""",
        )

        val openAPI = OpenApiSpecParser.parseOpenApi(bomSpec.toString())

        assertThat(openAPI.paths).containsKey("/ok")
    }

    @Test
    @DisplayName("should parse Swagger 2.0 YAML when version field uses a YAML alias")
    fun shouldParseSwagger2WithYamlAliasVersion(@TempDir tmp: Path) {
        val aliasSpec = tmp.resolve("alias.yaml")
        Files.writeString(
            aliasSpec,
            """
            x-ver: &v "2.0"
            swagger: *v
            info:
              title: Alias Swagger
              version: "1.0"
            paths:
              /ping:
                get:
                  responses:
                    "200":
                      description: ok
            """.trimIndent(),
        )

        val openAPI = OpenApiSpecParser.parseOpenApi(aliasSpec.toString())

        assertThat(openAPI.paths).containsKey("/ping")
    }

    @Test
    @DisplayName("should measure maxYamlCodePoints in Unicode code points rather than UTF-16 code units")
    fun shouldCountCodePointsNotUtf16Units(@TempDir tmp: Path) {
        val emojis = "\uD83D\uDE00".repeat(80) // 80 code points, 160 UTF-16 code units
        val yaml = """
            swagger: "2.0"
            info:
              title: "$emojis"
              version: "1.0"
            paths:
              /ok:
                get:
                  responses:
                    "200":
                      description: ok
        """.trimIndent()
        val codePoints = yaml.codePointCount(0, yaml.length)
        assertThat(yaml.length).isGreaterThan(codePoints)

        val specFile = tmp.resolve("emoji-swagger.yaml")
        Files.writeString(specFile, yaml)

        val openAPI = OpenApiSpecParser.parseOpenApi(
            specFile.toString(),
            ParserSettings(yamlCodePointLimit = codePoints + 5),
        )

        assertThat(openAPI.paths).containsKey("/ok")
    }

    @Test
    @DisplayName("should preserve format: byte and format: binary string provenance across example, default, and enum")
    fun shouldPreserveByteAndBinaryStringProvenance(@TempDir tmp: Path) {
        val oas30Spec = tmp.resolve("byte-provenance-oas30.yaml")
        Files.writeString(
            oas30Spec,
            """
            openapi: "3.0.3"
            info:
              title: Byte Provenance Test
              version: "1.0"
            paths:
              /bytes:
                get:
                  parameters:
                    - name: fromExample
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        example: "AQI="
                    - name: fromDefault
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        default: "AQI="
                    - name: fromEnum
                      in: query
                      required: true
                      schema:
                        type: string
                        format: byte
                        enum:
                          - "AQI="
                    - name: rawBinary
                      in: query
                      required: true
                      schema:
                        type: string
                        format: binary
                        example: "hello"
                  responses:
                    "200":
                      description: ok
            """.trimIndent(),
        )

        val previousBinaryAsString = System.getProperty(SchemaTypeUtil.BINARY_AS_STRING)
        val previousBinaryConversion = System.getProperty(Schema.BINARY_STRING_CONVERSION_PROPERTY)
        val openAPI = OpenApiSpecParser.parseOpenApi(oas30Spec.toString())

        assertThat(System.getProperty(SchemaTypeUtil.BINARY_AS_STRING)).isEqualTo(previousBinaryAsString)
        assertThat(System.getProperty(Schema.BINARY_STRING_CONVERSION_PROPERTY)).isEqualTo(previousBinaryConversion)

        val paramsByName = openAPI.paths["/bytes"]!!.get.parameters.associateBy { it.name }
        assertThat(paramsByName["fromExample"]!!.schema.example).isEqualTo("AQI=")
        assertThat(paramsByName["fromDefault"]!!.schema.default).isEqualTo("AQI=")
        assertThat(paramsByName["fromEnum"]!!.schema.enum).containsExactly("AQI=")
        assertThat(paramsByName["rawBinary"]!!.schema.example).isEqualTo("hello")
    }

    @Test
    @DisplayName("should preserve format: byte string provenance when converting Swagger 2.0 specs")
    fun shouldPreserveSwagger2ByteStringProvenance(@TempDir tmp: Path) {
        val swagger2Spec = tmp.resolve("byte-provenance-swagger2.yaml")
        Files.writeString(
            swagger2Spec,
            """
            swagger: "2.0"
            info:
              title: Swagger 2 Byte Provenance Test
              version: "1.0"
            paths:
              /bytes:
                post:
                  consumes:
                    - application/json
                  parameters:
                    - name: fromDefault
                      in: query
                      required: true
                      type: string
                      format: byte
                      default: "AQI="
                    - name: payload
                      in: body
                      required: true
                      schema:
                        type: object
                        properties:
                          checksum:
                            type: string
                            format: byte
                            example: "AQI="
                  responses:
                    "200":
                      description: ok
            """.trimIndent(),
        )

        val openAPI = OpenApiSpecParser.parseOpenApi(swagger2Spec.toString())
        val operation = openAPI.paths["/bytes"]!!.post
        val fromDefaultParam = operation.parameters.single { it.name == "fromDefault" }
        val checksumSchema = operation.requestBody.content["application/json"]!!.schema.properties["checksum"]!!
        assertThat(fromDefaultParam.schema.default).isEqualTo("AQI=")
        assertThat(checksumSchema.example).isEqualTo("AQI=")
    }

    private data class OptionsSnapshot(
        val maxYamlDepth: Int?,
        val maxYamlReferences: Long?,
        val validateYamlInput: Boolean,
        val yamlCycleCheck: Boolean,
        val maxYamlCodePoints: Int?,
        val maxYamlAliasesForCollections: Int?,
        val yamlAllowRecursiveKeys: Boolean,
    )

    @Test
    @DisplayName("should not infer an object type for OpenAPI 3.1 properties that declare no type")
    fun shouldKeepUntypedPropertiesUntyped(@TempDir tmp: Path) {
        val specFile = tmp.resolve("untyped.yaml")
        Files.writeString(
            specFile,
            """
            openapi: 3.1.0
            info: { title: t, version: "1" }
            paths: {}
            components:
              schemas:
                Str: { type: string, minLength: 2 }
                Body:
                  type: object
                  properties:
                    all: { allOf: [{ ${'$'}ref: '#/components/schemas/Str' }, { description: d }] }
                    any: { anyOf: [{ type: string }, { type: "null" }] }
                    one: { oneOf: [{ type: integer }, { type: boolean }] }
                    doc: { description: anything }
                    typed: { type: object }
            """.trimIndent()
        )

        val body = OpenApiSpecParser.parseOpenApi(specFile.toString()).components.schemas.getValue("Body")

        assertThat(body.properties.mapValues { it.value.types }).isEqualTo(
            mapOf("all" to null, "any" to null, "one" to null, "doc" to null, "typed" to setOf("object"))
        )
    }

    @Suppress("LongParameterList")
    private fun optionsSnapshot(
        maxYamlDepth: Int?,
        maxYamlReferences: Long?,
        validateYamlInput: Boolean,
        yamlCycleCheck: Boolean,
        maxYamlCodePoints: Int?,
        maxYamlAliasesForCollections: Int?,
        yamlAllowRecursiveKeys: Boolean,
    ): OptionsSnapshot =
        OptionsSnapshot(
            maxYamlDepth = maxYamlDepth,
            maxYamlReferences = maxYamlReferences,
            validateYamlInput = validateYamlInput,
            yamlCycleCheck = yamlCycleCheck,
            maxYamlCodePoints = maxYamlCodePoints,
            maxYamlAliasesForCollections = maxYamlAliasesForCollections,
            yamlAllowRecursiveKeys = yamlAllowRecursiveKeys,
        )

    private fun snapshotOptions(options: DeserializationUtils.Options): OptionsSnapshot =
        OptionsSnapshot(
            maxYamlDepth = options.maxYamlDepth,
            maxYamlReferences = options.maxYamlReferences,
            validateYamlInput = options.isValidateYamlInput,
            yamlCycleCheck = options.isYamlCycleCheck,
            maxYamlCodePoints = options.maxYamlCodePoints,
            maxYamlAliasesForCollections = options.maxYamlAliasesForCollections,
            yamlAllowRecursiveKeys = options.isYamlAllowRecursiveKeys,
        )

    private fun restoreOptions(snapshot: OptionsSnapshot) {
        val options = DeserializationUtils.getOptions()
        options.maxYamlDepth = snapshot.maxYamlDepth
        options.maxYamlReferences = snapshot.maxYamlReferences
        options.isValidateYamlInput = snapshot.validateYamlInput
        options.isYamlCycleCheck = snapshot.yamlCycleCheck
        options.maxYamlCodePoints = snapshot.maxYamlCodePoints
        options.maxYamlAliasesForCollections = snapshot.maxYamlAliasesForCollections
        options.isYamlAllowRecursiveKeys = snapshot.yamlAllowRecursiveKeys
    }
}
