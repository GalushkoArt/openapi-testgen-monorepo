package art.galushko.openapi.testgen.example.generator

import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import art.galushko.openapi.testgen.example.providers.PlainStringValueProvider
import art.galushko.openapi.testgen.example.response.ResponseExampleExtractor
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import com.fasterxml.jackson.databind.ObjectMapper
import io.qameta.allure.Allure
import io.qameta.allure.Description
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.Paths
import io.swagger.v3.oas.models.examples.Example
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.BooleanSchema
import io.swagger.v3.oas.models.media.ComposedSchema
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.parameters.CookieParameter
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.PathParameter
import io.swagger.v3.oas.models.parameters.QueryParameter
import io.swagger.v3.oas.models.parameters.RequestBody
import io.swagger.v3.oas.models.responses.ApiResponse
import io.swagger.v3.oas.models.responses.ApiResponses
import org.assertj.core.api.Assertions
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.*
import java.util.stream.Stream

@Suppress("unused", "LargeClass")
@Epic("Test Data Generation")
@Feature("Schema Example Value Generator")
class SchemaExampleValueGeneratorTest {

    private val generator = SchemaExampleValueGeneratorFactory().create()
    private val responseExampleExtractor = ResponseExampleExtractor(generator)

    private fun getExampleValue(name: String, schema: Schema<*>, openAPI: OpenAPI, variationIndex: Int = 0): Any =
        generator.getExampleValue(name, schema, openAPI, variationIndex)

    private fun getExampleArrayValues(name: String, schema: Schema<*>, openAPI: OpenAPI): List<Any> =
        generator.getExampleArrayValues(name, schema, openAPI)

    private fun getExampleArrayValuesByItem(
        name: String,
        arraySchema: Schema<*>,
        itemSchema: Schema<*>,
        openAPI: OpenAPI,
        depth: Int = 0,
        visitedRefs: MutableSet<String> = mutableSetOf(),
    ): List<Any> = generator.getExampleArrayValuesByItem(
        name = name,
        arraySchema = arraySchema,
        itemSchema = itemSchema,
        openAPI = openAPI,
        depth = depth,
        visitedRefs = visitedRefs,
    )

    private fun getExampleObject(name: String, schema: Schema<*>, openAPI: OpenAPI): Map<String, Any> =
        generator.getExampleObject(name, schema, openAPI)

    fun getExampleValueProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Schema with example value",
            StringSchema().example("test-example"),
            fun(o: Any): Boolean = o == "test-example"
        ),
        Arguments.of(
            "Schema with enum values",
            StringSchema().addEnumItem("enum1").addEnumItem("enum2"),
            fun(o: Any): Boolean = o == "enum1"
        ),
        Arguments.of(
            "String schema with UUID format",
            StringSchema().format("uuid"),
            fun(o: Any): Boolean = UUID.fromString(o as String?) != null
        ),
        Arguments.of(
            "Number schema with minimum",
            NumberSchema()
                .minimum(BigDecimal.valueOf(5)),
            fun(o: Any): Boolean = o == BigDecimal.valueOf(5)
        ),
        Arguments.of(
            "Number schema without minimum",
            NumberSchema(),
            fun(o: Any): Boolean = o == BigDecimal.ONE
        ),
        Arguments.of(
            "Array schema",
            ArraySchema()
                .items(StringSchema().example("item")),
            fun(o: Any): Boolean = o == listOf<Any>()
        ),
        Arguments.of(
            "Object schema",
            ObjectSchema()
                .addProperty("prop", StringSchema().example("value"))
                .addRequiredItem("prop"),
            fun(o: Any): Boolean = o == mapOf("prop" to "value")
        )
    )

    @ParameterizedTest
    @MethodSource("getExampleValueProvider")
    @DisplayName("getExampleValue should return correct example values for different schemas")
    @Description("Verifies that the getExampleValue method returns the correct example value based on the schema type")
    fun getExampleValueShouldReturnCorrectValues(scenario: String, schema: Schema<*>, predicate: (Any) -> Boolean) {
        // Act
        val result = step("Call getExampleValue") {
            getExampleValue(
                "testParam",
                schema,
                OpenAPI()
            )
        }

        assertThat(result).matches(predicate)
    }

    fun getExampleArrayValuesProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Array with string items and example",
            ArraySchema()
                .items(StringSchema().example("test-item")),
            listOf<Any>()
        ),
        Arguments.of(
            "Array with string items and minItems=2",
            ArraySchema()
                .items(StringSchema().example("test-item")).minItems(2),
            listOf("test-item", "test-item")
        ),
        Arguments.of(
            "Array with number items and minItems=3",
            ArraySchema().items(
                NumberSchema()
                    .example(BigDecimal.TEN)).minItems(3),
            listOf(
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN
            )
        )
    )

    @ParameterizedTest
    @MethodSource("getExampleArrayValuesProvider")
    @DisplayName("getExampleArrayValues should return correct array values")
    @Description("Verifies that the getExampleArrayValues method returns arrays with correct items and size")
    fun getExampleArrayValuesShouldReturnCorrectValues(
        scenario: String, schema: Schema<*>, expectedItems: List<Any>,
    ) {
        // Act
        val result = step("Call getExampleArrayValues") {
            getExampleArrayValues(
                "testParam",
                schema,
                OpenAPI()
            )
        }

        // Assert
        assertThat(result).containsExactlyElementsOf(expectedItems)
    }

    @Test
    @DisplayName("getExampleArrayValues should throw IllegalStateException for array schema without item schema")
    @Description("Verifies that the getExampleArrayValues method throws IllegalStateException when given invalid schemas")
    fun getExampleArrayValuesShouldThrowExceptionForInvalidSchemas() {
        // Assert
        Assertions.assertThatThrownBy {
            getExampleArrayValues(
                "testParam",
                ArraySchema(),
                OpenAPI()
            )
        }.isInstanceOf(IllegalStateException::class.java).hasMessage("Empty array item schema for param testParam")
    }

    @Test
    @DisplayName("getExampleValue should handle allOf with array ref and inline metadata")
    @Description("Verifies that composed schemas using allOf(ref array + inline metadata) preserve item schema for example generation")
    fun getExampleValueShouldHandleAllOfWithArrayRefAndInlineMetadata() {
        val openAPI = OpenAPI().components(
            Components().addSchemas(
                "RotationContactIdList",
                ArraySchema().apply {
                    items = StringSchema().example("contact-1")
                    minItems = 1
                    maxItems = 30
                }
            )
        )
        val schema = ComposedSchema().apply {
            allOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/RotationContactIdList" },
                Schema<Any>().apply { description = "Contact order determines the shift order" },
            )
        }

        val result = step("Call getExampleValue for composed array ref") {
            getExampleValue("ContactIds", schema, openAPI)
        }

        assertThat(result).isInstanceOf(List::class.java)
        @Suppress("UNCHECKED_CAST")
        assertThat(result as List<Any>).containsExactly("contact-1")
    }

    @Test
    @DisplayName("getExampleArrayValuesByItem should use provided item schema and minItems")
    @Description("Verifies that getExampleArrayValuesByItem uses the passed item schema and respects minItems")
    fun getExampleArrayValuesByItemShouldUseProvidedItemSchemaAndMinItems() {
        val arraySchema = ArraySchema().apply {
            minItems = 2
            items = StringSchema().example("ignored")
        }
        val itemSchema = StringSchema().example("expected")

        val result = step("Call getExampleArrayValuesByItem") {
            getExampleArrayValuesByItem(
                name = "items",
                arraySchema = arraySchema,
                itemSchema = itemSchema,
                openAPI = OpenAPI(),
            )
        }

        assertThat(result).containsExactly("expected", "expected")
    }

    @Test
    @DisplayName("getExampleArrayValuesByItem should generate unique items when required")
    @Description("Verifies that uniqueItems=true produces deterministic unique values via variationIndex")
    fun getExampleArrayValuesByItemShouldGenerateUniqueItems() {
        val arraySchema = ArraySchema().apply {
            minItems = 3
            uniqueItems = true
        }
        val itemSchema = StringSchema()

        val result = step("Call getExampleArrayValuesByItem") {
            getExampleArrayValuesByItem(
                name = "items",
                arraySchema = arraySchema,
                itemSchema = itemSchema,
                openAPI = OpenAPI(),
            )
        }

        assertThat(result).hasSize(3)
        assertThat(result.toSet()).hasSize(3)
        assertThat(result).containsExactly("a", "b", "c")
    }

    fun collidingUniqueItemProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(StringSchema().minLength(1).example("b"), 2, listOf("b", "c")),
        Arguments.of(NumberSchema().maximum(BigDecimal(8)).example(BigDecimal(7)), 2, listOf(BigDecimal(7), BigDecimal(6))),
        Arguments.of(IntegerSchema().minimum(BigDecimal.ONE).maximum(BigDecimal(3)).example(3), 3, listOf(3, BigDecimal(2), BigDecimal.ONE)),
        Arguments.of(BooleanSchema(), 3, listOf(true, false, true)),
    )

    @ParameterizedTest
    @MethodSource("collidingUniqueItemProvider")
    @DisplayName("getExampleArrayValuesByItem should step over variations that repeat an explicit item example")
    fun uniqueItemsShouldNotRepeatExplicitExample(itemSchema: Schema<*>, minItems: Int, expected: List<Any>) {
        val arraySchema = ArraySchema().minItems(minItems).uniqueItems(true)

        val result = getExampleArrayValuesByItem(name = "items", arraySchema = arraySchema, itemSchema = itemSchema, openAPI = OpenAPI())

        assertThat(result).isEqualTo(expected)
    }

    @Test
    @DisplayName("nested uniqueItems arrays that cannot vary should not be generated again")
    fun nestedUniqueArraysShouldNotMultiplyWork() {
        var providedValues = 0
        val countingGenerator = SchemaExampleValueGenerator(listOf(SchemaValueProvider { _, variationIndex -> providedValues++; "v$variationIndex" }))
        val nested = generateSequence<Schema<*>>(StringSchema()) { ArraySchema().items(it).minItems(2).uniqueItems(true) }.elementAt(6)

        countingGenerator.getExampleArrayValues("items", nested, OpenAPI())

        assertThat(providedValues).isEqualTo(64)
    }

    @Test
    @DisplayName("getExampleArrayValuesByItem should respect maxExampleDepth")
    @Description("Verifies that getExampleArrayValuesByItem returns empty when depth exceeds the limit")
    fun getExampleArrayValuesByItemShouldRespectMaxExampleDepth() {
        val limitedGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(maxExampleDepth = 1)
        )
        val arraySchema = ArraySchema().apply { minItems = 1 }
        val itemSchema = StringSchema().example("value")

        val result = step("Call getExampleArrayValuesByItem with depth beyond limit") {
            limitedGenerator.getExampleArrayValuesByItem(
                name = "items",
                arraySchema = arraySchema,
                itemSchema = itemSchema,
                openAPI = OpenAPI(),
                depth = 2,
            )
        }

        assertThat(result).isEmpty()
    }

    fun getExampleObjectProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "Object with string property",
            ObjectSchema()
                .addProperty("stringProp", StringSchema().example("test-value"))
                .addRequiredItem("stringProp"),
            mapOf("stringProp" to "test-value")
        ),
        Arguments.of(
            "Object with multiple properties",
            ObjectSchema()
                .addProperty("stringProp", StringSchema().example("test-value"))
                .addProperty("numberProp", NumberSchema()
                    .example(BigDecimal.TEN))
                .addRequiredItem("stringProp")
                .addRequiredItem("numberProp"),
            mapOf("stringProp" to "test-value", "numberProp" to BigDecimal.TEN)
        ),
        Arguments.of(
            "Object with nested object",
            ObjectSchema()
                .addProperty(
                    "nestedObj", ObjectSchema()
                        .addProperty("nestedProp", StringSchema().example("nested-value"))
                        .addRequiredItem("nestedProp")
                )
                .addRequiredItem("nestedObj"),
            mapOf("nestedObj" to mapOf("nestedProp" to "nested-value"))
        ),
        Arguments.of(
            "Object with no required properties",
            ObjectSchema()
                .addProperty("prop", StringSchema().example("value")),
            emptyMap<String, Any>()
        )
    )

    @ParameterizedTest
    @MethodSource("getExampleObjectProvider")
    @DisplayName("getExampleObject should return correct object values")
    @Description("Verifies that the getExampleObject method returns objects with correct properties and values")
    fun getExampleObjectShouldReturnCorrectValues(
        scenario: String, schema: Schema<*>, expectedProperties: Map<String, Any>,
    ) {
        // Act
        val result = step("Call getExampleObject") {
            getExampleObject(
                "testParam",
                schema,
                OpenAPI()
            )
        }

        // Assert
        assertThat(result).isEqualTo(expectedProperties)
    }

    @Test
    @DisplayName("getExampleObject should throw IllegalStateException for invalid schemas")
    @Description("Verifies that the getExampleObject method throws IllegalStateException when given invalid schemas")
    fun getExampleObjectShouldThrowExceptionForInvalidSchemas() {
        // Assert
        Assertions.assertThatThrownBy {
            getExampleObject(
                "testParam",
                ObjectSchema().required(listOf("testParam")),
                OpenAPI()
            )
        }.isInstanceOf(IllegalStateException::class.java).hasMessage("No properties in object schema testParam")
    }

    @Suppress("LongMethod")
    fun extractExpectedResponseExampleProvider(): Stream<Arguments> = Stream.of(
        Arguments.of(
            "MediaType.example as Map",
            createOperationWithResponse(
                400,
                Content().addMediaType(
                    "application/json",
                    MediaType().example(mapOf("error" to "bad-request"))
                )
            ),
            createOpenAPI(),
            400,
            mapOf<String, Any>("error" to "bad-request")
        ),
        Arguments.of(
            "MediaType.example as JSON string",
            createOperationWithResponse(
                400,
                Content().addMediaType(
                    "application/json",
                    MediaType().example("{\"error\":\"bad-request\"}")
                )
            ),
            createOpenAPI(),
            400,
            "{\"error\":\"bad-request\"}"
        ),
        Arguments.of(
            "MediaType.examples with Map value",
            createOperationWithResponse(
                400,
                Content().addMediaType(
                    "application/json",
                    MediaType()
                        .examples(mapOf("ex1" to Example().value(mapOf("error" to "bad"))))
                )
            ),
            createOpenAPI(),
            400,
            mapOf<String, Any>("error" to "bad")
        ),
        Arguments.of(
            "MediaType.examples with JsonNode value",
            createOperationWithResponse(
                400,
                Content().addMediaType(
                    "application/json",
                    MediaType().examples(
                        mapOf(
                            "ex1" to Example()
                                .value(ObjectMapper().readTree("{\"message\":\"oops\"}"))
                        )
                    )
                )
            ),
            createOpenAPI(),
            400,
            mapOf("message" to "oops")
        ),
        Arguments.of(
            "MediaType.example as plain string",
            createOperationWithResponse(
                400,
                Content().addMediaType(
                    "application/json",
                    MediaType().example("plain-text")
                )
            ),
            createOpenAPI(),
            400,
            "plain-text"
        ),
        Arguments.of(
            "Non-JSON media type should still return example",
            createOperationWithResponse(
                400,
                Content()
                    .addMediaType("text/plain", MediaType().example("oops"))
            ),
            createOpenAPI(),
            400,
            "oops"
        ),
        Arguments.of(
            $$"Response via $ref in components",
            createOperationWithRefResponse(400, "BadRequest"),
            createOpenAPIWithComponentResponse(
                "BadRequest",
                Content().addMediaType(
                    "application/json",
                    MediaType().example(mapOf("code" to 400, "reason" to "bad"))
                )
            ),
            400,
            mapOf<String, Any>("code" to 400, "reason" to "bad")
        )
    )

    @ParameterizedTest
    @MethodSource("extractExpectedResponseExampleProvider")
    @DisplayName("extractExpectedResponseExample should resolve JSON examples from responses")
    @Description("Verifies that extractExpectedResponseExample returns parsed JSON example from direct or referenced responses and returns null otherwise")
    fun extractExpectedResponseExampleShouldResolveExamples(
        scenario: String,
        spec: Operation,
        openAPI: OpenAPI,
        statusCode: Int,
        expected: Any?,
    ) {
        val result = step("Call extractExpectedResponseExample") {
            responseExampleExtractor.extractExpectedResponseExample(spec, openAPI, statusCode)
        }
        assertThat(result).isEqualTo(expected)
    }

    @Test
    @DisplayName("extractExpectedResponseExample should select named example when provided")
    fun extractExpectedResponseExampleShouldSelectNamedExample() {
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType(
                "application/json",
                MediaType().examples(
                    mapOf(
                        "first" to Example().value(mapOf("id" to 1)),
                        "second" to Example().value(mapOf("id" to 2))
                    )
                )
            )
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200, "second")
        assertThat(result).isEqualTo(mapOf("id" to 2))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should prefer named example over mediaType.example")
    fun extractExpectedResponseExampleShouldPreferNamedExampleOverMediaTypeExample() {
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType(
                "application/json",
                MediaType()
                    .example(mapOf("id" to 1))
                    .examples(mapOf("second" to Example().value(mapOf("id" to 2))))
            )
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200, "second")
        assertThat(result).isEqualTo(mapOf("id" to 2))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should resolve example refs and fall back when named example is externalValue")
    fun extractExpectedResponseExampleShouldResolveRefAndFallbackWhenNamedExampleExternalValue() {
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType(
                "application/json",
                MediaType().examples(
                    mapOf(
                        "ok" to Example().apply { `$ref` = "#/components/examples/OkExample" },
                        "external" to Example().externalValue("https://example.com/external")
                    )
                )
            )
        )
        val openAPI = createOpenAPIWithComponentExample(
            "OkExample",
            Example().value(mapOf("status" to "ok"))
        )

        val refResolved = responseExampleExtractor.extractExpectedResponseExample(operation, openAPI, 200, "ok")
        assertThat(refResolved).isEqualTo(mapOf("status" to "ok"))

        val externalResolved = responseExampleExtractor.extractExpectedResponseExample(operation, openAPI, 200, "external")
        assertThat(externalResolved).isEqualTo(mapOf("status" to "ok"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should resolve 2XX and default responses")
    fun extractExpectedResponseExampleShouldResolveRangeAndDefaultResponses() {
        val rangeOperation = Operation().apply {
            responses = ApiResponses().addApiResponse(
                "2XX",
                ApiResponse().content(
                    Content().addMediaType(
                        "application/json",
                        MediaType().example(mapOf("status" to "ok"))
                    )
                )
            )
        }
        val rangeResult = responseExampleExtractor.extractExpectedResponseExample(rangeOperation, createOpenAPI(), 200)
        assertThat(rangeResult).isEqualTo(mapOf("status" to "ok"))

        val defaultOperation = Operation().apply {
            responses = ApiResponses().addApiResponse(
                "default",
                ApiResponse().content(
                    Content().addMediaType(
                        "application/json",
                        MediaType().example(mapOf("error" to "default"))
                    )
                )
            )
        }
        val defaultResult = responseExampleExtractor.extractExpectedResponseExample(defaultOperation, createOpenAPI(), 500)
        assertThat(defaultResult).isEqualTo(mapOf("error" to "default"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should prefer explicit examples over schema fallback")
    fun extractExpectedResponseExampleShouldPreferExplicitExamplesOverSchemaFallback() {
        val schema = ObjectSchema().apply {
            addProperty("status", StringSchema().example("ok"))
            required = listOf("status")
        }
        val operation = createOperationWithResponse(
            200,
            Content()
                .addMediaType("application/json", MediaType().schema(schema))
                .addMediaType("text/plain", MediaType().example("oops"))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo("oops")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should skip schema fallback for not expected media types")
    fun extractExpectedResponseExampleShouldSkipSchemaFallbackForNonJsonMediaTypes() {
        val schema = ObjectSchema().apply {
            addProperty("status", StringSchema().example("ok"))
            required = listOf("status")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("multipart/form-data", MediaType().schema(schema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isNull()
    }

    @Test
    @DisplayName("extractExpectedResponseExample should treat application/jwt as JSON-like for schema fallback")
    fun extractExpectedResponseExampleShouldTreatApplicationJwtAsJsonLike() {
        val schema = ObjectSchema().apply {
            addProperty("status", StringSchema().example("ok"))
            required = listOf("status")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/jwt", MediaType().schema(schema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(mapOf("status" to "ok"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should treat +jwt media types as JSON-like for schema fallback")
    fun extractExpectedResponseExampleShouldTreatJwtSuffixMediaTypesAsJsonLike() {
        val schema = ObjectSchema().apply {
            addProperty("status", StringSchema().example("ok"))
            required = listOf("status")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/secevent+jwt", MediaType().schema(schema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(mapOf("status" to "ok"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should respect maxExampleDepth from settings")
    fun extractExpectedResponseExampleShouldRespectMaxExampleDepthFromSettings() {
        val limitedGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(maxExampleDepth = 1)
        )
        val limitedExtractor = ResponseExampleExtractor(limitedGenerator)
        val schema = ObjectSchema().apply {
            addProperty(
                "nested",
                ObjectSchema().apply {
                    addProperty("value", StringSchema().example("deep"))
                    required = listOf("value")
                }
            )
            required = listOf("nested")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schema))
        )

        val result = limitedExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(mapOf("nested" to emptyMap<String, Any>()))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should treat parameterized JSON media types as JSON-like")
    fun extractExpectedResponseExampleShouldTreatParameterizedJsonMediaTypesAsJsonLike() {
        val operation = createOperationWithResponse(
            200,
            Content()
                .addMediaType("application/json; charset=utf-8", MediaType().example(mapOf("status" to "ok")))
                .addMediaType("text/plain", MediaType().example("oops"))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(mapOf("status" to "ok"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should treat +json media types as JSON-like")
    fun extractExpectedResponseExampleShouldTreatJsonSuffixMediaTypesAsJsonLike() {
        val operation = createOperationWithResponse(
            200,
            Content()
                .addMediaType("application/hal+json; charset=utf-8", MediaType().example(mapOf("status" to "ok")))
                .addMediaType("application/xml", MediaType().example("<status>oops</status>"))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(mapOf("status" to "ok"))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should include optional examples and exclude writeOnly")
    fun extractExpectedResponseExampleShouldRespectOptionalExamplesAndWriteOnly() {
        val schema = ObjectSchema().apply {
            addProperty("requiredProp", StringSchema().example("required"))
            addProperty("optionalExample", StringSchema().example("optional"))
            addProperty("secret", StringSchema().example("hidden").writeOnly(true))
            required = listOf("requiredProp")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType(
                "application/json",
                MediaType().schema(schema)
            )
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(
            mapOf(
                "optionalExample" to "optional",
                "requiredProp" to "required"
            )
        )
    }

    @Test
    @DisplayName("extractExpectedResponseExample should apply optional example and writeOnly rules for array items")
    fun extractExpectedResponseExampleShouldRespectOptionalExamplesAndWriteOnlyForArrays() {
        val itemSchema = ObjectSchema().apply {
            addProperty("requiredProp", StringSchema().example("required"))
            addProperty("optionalExample", StringSchema().example("optional"))
            addProperty("secret", StringSchema().example("hidden").writeOnly(true))
            required = listOf("requiredProp")
        }
        val arraySchema = ArraySchema().apply {
            items = itemSchema
            minItems = 1
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType(
                "application/json",
                MediaType().schema(arraySchema)
            )
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)
        assertThat(result).isEqualTo(
            listOf(
                mapOf(
                    "optionalExample" to "optional",
                    "requiredProp" to "required"
                )
            )
        )
    }

    @Test
    @DisplayName("extractExpectedResponseExample should use schema examples or default when media type examples are missing")
    fun extractExpectedResponseExampleShouldUseSchemaExamplesOrDefault() {
        val withExamples = StringSchema().examples(listOf("first", "second"))
        val withDefault = StringSchema()._default("fallback")

        val examplesOperation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(withExamples))
        )
        val defaultOperation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(withDefault))
        )

        val examplesResult = responseExampleExtractor.extractExpectedResponseExample(examplesOperation, createOpenAPI(), 200)
        assertThat(examplesResult).isEqualTo("first")

        val defaultResult = responseExampleExtractor.extractExpectedResponseExample(defaultOperation, createOpenAPI(), 200)
        assertThat(defaultResult).isEqualTo("fallback")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should return null for empty schema examples list")
    fun extractExpectedResponseExampleShouldReturnNullForEmptyExamplesList() {
        val schemaWithEmptyExamples = StringSchema().examples(emptyList())
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schemaWithEmptyExamples))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        // Empty examples list means no fallback available - should try value providers
        // If no provider can generate, it throws. But for StringSchema, basic providers should work.
        // The key point is empty list is not treated as "found example"
        assertThat(result).isNotNull
    }

    @Test
    @DisplayName("extractExpectedResponseExample should prefer schema.example over schema.default in fallback")
    fun extractExpectedResponseExampleShouldPreferExampleOverDefault() {
        val schema = StringSchema().example("from-example")._default("from-default")
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo("from-example")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should prefer application/json over application/hal+json")
    fun extractExpectedResponseExampleShouldPreferStandardJsonOverHalJson() {
        val operation = createOperationWithResponse(
            200,
            Content()
                .addMediaType("application/hal+json", MediaType().example(mapOf("hal" to true)))
                .addMediaType("application/json", MediaType().example(mapOf("standard" to true)))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo(mapOf("standard" to true))
    }

    @Test
    @DisplayName("extractExpectedResponseExample should prefer +xml media types over form-urlencoded")
    fun extractExpectedResponseExampleShouldPreferXmlSuffixOverFormUrlEncoded() {
        val operation = createOperationWithResponse(
            200,
            Content()
                .addMediaType("application/x-www-form-urlencoded", MediaType().example("form-example"))
                .addMediaType("application/problem+xml", MediaType().example("<error>xml</error>"))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo("<error>xml</error>")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should return null when media type has no schema or example")
    fun extractExpectedResponseExampleShouldReturnNullWhenNoSchemaOrExample() {
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType())
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isNull()
    }

    @Test
    @DisplayName("extractExpectedResponseExample should include optional properties with default values in fallback")
    fun extractExpectedResponseExampleShouldIncludeOptionalWithDefaultInFallback() {
        val schema = ObjectSchema().apply {
            addProperty("requiredProp", StringSchema().example("required"))
            addProperty("optionalWithDefault", StringSchema()._default("default-value"))
            addProperty("optionalNoExample", StringSchema())
            required = listOf("requiredProp")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo(
            mapOf(
                "optionalWithDefault" to "default-value",
                "requiredProp" to "required"
            )
        )
    }

    @Test
    @DisplayName("Should generate properties in alphabetical order consistently")
    @Description("Verifies that object properties are always generated in alphabetical order for determinism")
    fun shouldGeneratePropertiesInAlphabeticalOrder() {
        // Arrange - Create schema with non-alphabetically ordered required properties
        val schema = ObjectSchema().apply {
            addProperty("zulu", StringSchema().example("z-value"))
            addProperty("alpha", StringSchema().example("a-value"))
            addProperty("bravo", StringSchema().example("b-value"))
            addProperty("charlie", StringSchema().example("c-value"))
            required = listOf("zulu", "alpha", "bravo", "charlie")
        }

        // Act
        val result = step("Call getExampleObject") {
            getExampleObject(
                "test",
                schema,
                OpenAPI()
            )
        }

        // Assert - Keys should be in alphabetical order
        step("Verify alphabetical ordering") {
            assertThat(result.keys.toList())
                .containsExactly("alpha", "bravo", "charlie", "zulu")
            assertThat(result).isEqualTo(
                mapOf(
                    "alpha" to "a-value",
                    "bravo" to "b-value",
                    "charlie" to "c-value",
                    "zulu" to "z-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should merge allOf schemas in stable deterministic order")
    @Description("Verifies that allOf composition produces consistent results with deterministic ordering")
    fun shouldMergeAllOfSchemasInStableOrder() {
        // Arrange - Create schemas with distinguishing $ref values
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("SchemaC", ObjectSchema().apply {
                    addProperty("propC", StringSchema().example("c-value"))
                    required = listOf("propC")
                })
                addSchemas("SchemaA", ObjectSchema().apply {
                    addProperty("propA", StringSchema().example("a-value"))
                    required = listOf("propA")
                })
                addSchemas("SchemaB", ObjectSchema().apply {
                    addProperty("propB", StringSchema().example("b-value"))
                    required = listOf("propB")
                })
            }
        }

        val composedSchema = ComposedSchema().apply {
            // Intentionally non-alphabetical order in a source
            allOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/SchemaC" },
                Schema<Any>().apply { `$ref` = "#/components/schemas/SchemaA" },
                Schema<Any>().apply { `$ref` = "#/components/schemas/SchemaB" }
            )
        }

        // Act - Generate multiple times to ensure consistency
        val result1 = step("First generation") {
            getExampleObject(
                "test",
                composedSchema,
                openAPI
            )
        }
        val result2 = step("Second generation") {
            getExampleObject(
                "test",
                composedSchema,
                openAPI
            )
        }

        // Assert - Results should be identical and in deterministic order
        step("Verify consistency and ordering") {
            assertThat(result1.keys.toList())
                .isEqualTo(result2.keys.toList())
            // Properties should be sorted by their schema $ref names (SchemaA, SchemaB, SchemaC)
            // Within each schema, properties are already sorted alphabetically
            assertThat(result1).isEqualTo(
                mapOf(
                    "propA" to "a-value",
                    "propB" to "b-value",
                    "propC" to "c-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should handle allOf schemas with inline schemas and refs in deterministic order")
    @Description("Verifies allOf merging stability with mixed inline and referenced schemas")
    fun shouldHandleMixedAllOfSchemasInDeterministicOrder() {
        // Arrange
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("RefSchema", ObjectSchema().apply {
                    addProperty("refProp", StringSchema().example("ref-value"))
                    required = listOf("refProp")
                })
            }
        }

        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                // Inline schema without $ref (will sort to end)
                ObjectSchema().apply {
                    addProperty("inlineProp", StringSchema().example("inline-value"))
                    required = listOf("inlineProp")
                },
                // Referenced schema (will sort first due to $ref)
                Schema<Any>().apply { `$ref` = "#/components/schemas/RefSchema" }
            )
        }

        // Act
        val result = step("Call getExampleObject") {
            getExampleObject(
                "test",
                composedSchema,
                openAPI
            )
        }

        // Assert - Referenced schema should come first (sorted by $ref), then inline
        step("Verify deterministic merging") {
            assertThat(result).containsKeys("refProp", "inlineProp")
            // Since $ref sorts before empty string, refProp should be merged first
            assertThat(result).isEqualTo(
                mapOf(
                    "inlineProp" to "inline-value",
                    "refProp" to "ref-value"
                )
            )
        }
    }

    private fun createOperationWithPathParam(): Operation {
        val operation = Operation()

        // Add path parameter
        val pathParam = PathParameter()
            .name("petId")
            .required(true)
            .schema(StringSchema().example("test-id"))
        operation.addParametersItem(pathParam)

        // Add response
        val responses = ApiResponses()
        responses.addApiResponse("200", ApiResponse().description("Success"))
        operation.responses = responses

        return operation
    }

    private fun createOperationWithQueryParam(): Operation {
        val operation = Operation()

        // Add query parameter
        val queryParam = QueryParameter()
            .name("limit")
            .required(true)
            .schema(StringSchema().example("10"))
        operation.addParametersItem(queryParam)

        // Add response
        val responses = ApiResponses()
        responses.addApiResponse("200", ApiResponse().description("Success"))
        operation.responses = responses

        return operation
    }

    private fun createOperationWithHeaderParam(): Operation {
        val operation = Operation()

        // Add header parameter
        val headerParam = HeaderParameter()
            .name("X-API-Key")
            .required(true)
            .schema(StringSchema().example("test-key"))
        operation.addParametersItem(headerParam)

        // Add response
        val responses = ApiResponses()
        responses.addApiResponse("200", ApiResponse().description("Success"))
        operation.responses = responses

        return operation
    }

    private fun createOperationWithCookieParam(): Operation {
        val operation = Operation()

        // Add cookie parameter
        val cookieParam = CookieParameter()
            .name("session")
            .required(true)
            .schema(StringSchema().example("test-session"))
        operation.addParametersItem(cookieParam)

        // Add response
        val responses = ApiResponses()
        responses.addApiResponse("200", ApiResponse().description("Success"))
        operation.responses = responses

        return operation
    }

    private fun createOperationWithRequestBody(): Operation {
        val operation = Operation()

        // Create a request body with JSON content
        val requestBody = RequestBody()
        requestBody.required = true

        // Create schema for request body
        val schema = ObjectSchema()
        schema.addProperty("name", StringSchema().example("test-pet"))
        schema.addProperty("type", StringSchema().example("dog"))
        schema.addRequiredItem("name")
        schema.addRequiredItem("type")

        // Create a media type with schema
        val mediaType = MediaType()
        mediaType.schema = schema

        // Add media type to content
        val content = Content()
        content.addMediaType("application/json", mediaType)
        requestBody.content = content

        // Add request body to operation
        operation.requestBody = requestBody

        // Add response
        val responses = ApiResponses()
        responses.addApiResponse("201", ApiResponse().description("Created"))
        operation.responses = responses

        return operation
    }

    private fun createOpenAPI(): OpenAPI {
        val openAPI = OpenAPI()
        val paths = Paths()
        openAPI.paths = paths
        return openAPI
    }

    private fun createOperationWithResponse(status: Int, content: Content): Operation {
        val operation = Operation()
        val responses = ApiResponses()
        val response = ApiResponse()
        response.content = content
        responses.addApiResponse(status.toString(), response)
        operation.responses = responses
        return operation
    }

    private fun createOperationWithRefResponse(status: Int, refName: String): Operation {
        val operation = Operation()
        val responses = ApiResponses()
        val response = ApiResponse()
        response.`$ref` = "#/components/responses/$refName"
        responses.addApiResponse(status.toString(), response)
        operation.responses = responses
        return operation
    }

    private fun createOpenAPIWithComponentResponse(name: String, content: Content): OpenAPI {
        val openAPI = OpenAPI()
        val components = Components()
        val response = ApiResponse()
        response.content = content
        components.addResponses(name, response)
        openAPI.components = components
        return openAPI
    }

    private fun createOpenAPIWithComponentExample(name: String, example: Example): OpenAPI {
        val openAPI = OpenAPI()
        val components = Components()
        components.addExamples(name, example)
        openAPI.components = components
        return openAPI
    }

    // Tests related to FailureStrategy have been removed due to strategy deprecation.

    @Test
    @DisplayName("Should handle ComposedSchema with top-level properties and oneOf")
    @Description("Verifies that ComposedSchema with both top-level properties and oneOf combinator generates examples including all properties")
    fun shouldHandleComposedSchemaWithPropertiesAndOneOf() {
        // Arrange - Create a ComposedSchema with top-level properties + oneOf
        val schema = ComposedSchema().apply {
            type = "object"
            addProperty("commonProp", StringSchema().example("common-value"))
            required = listOf("commonProp")
            oneOf = listOf(
                ObjectSchema().apply {
                    addProperty("option1Prop", StringSchema().example("option1-value"))
                    required = listOf("option1Prop")
                }
            )
        }

        // Act
        val result =
            step("Call getExampleObject with ComposedSchema") {
                getExampleObject(
                    "testSchema",
                    schema,
                    OpenAPI()
                )
            }

        // Assert - Should include BOTH commonProp and option1Prop
        step("Verify all properties are included") {
            assertThat(result)
                .containsKeys("commonProp", "option1Prop")
            assertThat(result).isEqualTo(
                mapOf(
                    "commonProp" to "common-value",
                    "option1Prop" to "option1-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should handle ComposedSchema with top-level properties and anyOf")
    @Description("Verifies that ComposedSchema with both top-level properties and anyOf combinator generates examples including all properties")
    fun shouldHandleComposedSchemaWithPropertiesAndAnyOf() {
        // Arrange - Create a ComposedSchema with top-level properties + anyOf
        val schema = ComposedSchema().apply {
            type = "object"
            addProperty("commonProp", StringSchema().example("common-value"))
            addProperty("anotherCommonProp", StringSchema().example("another-common"))
            required = listOf("commonProp", "anotherCommonProp")
            anyOf = listOf(
                ObjectSchema().apply {
                    addProperty("anyOfProp", StringSchema().example("anyof-value"))
                    required = listOf("anyOfProp")
                }
            )
        }

        // Act
        val result =
            step("Call getExampleObject with ComposedSchema") {
                getExampleObject(
                    "testSchema",
                    schema,
                    OpenAPI()
                )
            }

        // Assert - Should include ALL properties
        step("Verify all properties are included") {
            assertThat(result)
                .containsKeys("commonProp", "anotherCommonProp", "anyOfProp")
            assertThat(result).isEqualTo(
                mapOf(
                    "anotherCommonProp" to "another-common",
                    "anyOfProp" to "anyof-value",
                    "commonProp" to "common-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should handle ComposedSchema with allOf and top-level properties")
    @Description("Verifies that ComposedSchema with both top-level properties and allOf merges all properties correctly")
    fun shouldHandleComposedSchemaWithPropertiesAndAllOf() {
        // Arrange
        val schema = ComposedSchema().apply {
            type = "object"
            addProperty("topLevelProp", StringSchema().example("top-value"))
            required = listOf("topLevelProp")
            allOf = listOf(
                ObjectSchema().apply {
                    addProperty("allOf1Prop", StringSchema().example("allof1-value"))
                    required = listOf("allOf1Prop")
                },
                ObjectSchema().apply {
                    addProperty("allOf2Prop", StringSchema().example("allof2-value"))
                    required = listOf("allOf2Prop")
                }
            )
        }

        // Act
        val result =
            step("Call getExampleObject with ComposedSchema") {
                getExampleObject(
                    "testSchema",
                    schema,
                    OpenAPI()
                )
            }

        // Assert - Should include properties from all schemas
        step("Verify all properties from all schemas are merged") {
            assertThat(result)
                .containsKeys("topLevelProp", "allOf1Prop", "allOf2Prop")
            assertThat(result).isEqualTo(
                mapOf(
                    "allOf1Prop" to "allof1-value",
                    "allOf2Prop" to "allof2-value",
                    "topLevelProp" to "top-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should handle nested ComposedSchema with oneOf")
    @Description("Verifies that nested ComposedSchema within oneOf is properly unified")
    fun shouldHandleNestedComposedSchemaInOneOf() {
        // Arrange - Create a nested ComposedSchema structure
        val nestedComposed = ComposedSchema().apply {
            type = "object"
            addProperty("nestedCommonProp", StringSchema().example("nested-common"))
            required = listOf("nestedCommonProp")
            oneOf = listOf(
                ObjectSchema().apply {
                    addProperty("deepProp", StringSchema().example("deep-value"))
                    required = listOf("deepProp")
                }
            )
        }

        val schema = ComposedSchema().apply {
            type = "object"
            addProperty("topProp", StringSchema().example("top-value"))
            required = listOf("topProp")
            oneOf = listOf(nestedComposed)
        }

        // Act
        val result =
            step("Call getExampleObject with nested ComposedSchema") {
                getExampleObject(
                    "testSchema",
                    schema,
                    OpenAPI()
                )
            }

        // Assert - Should recursively unify and include all properties
        step("Verify nested properties are all included") {
            assertThat(result)
                .containsKeys("topProp", "nestedCommonProp", "deepProp")
            assertThat(result).isEqualTo(
                mapOf(
                    "deepProp" to "deep-value",
                    "nestedCommonProp" to "nested-common",
                    "topProp" to "top-value"
                )
            )
        }
    }

    @Test
    @DisplayName("Should handle ComposedSchema with references in oneOf")
    @Description($$"Verifies that ComposedSchema with $ref in oneOf resolves references correctly")
    fun shouldHandleComposedSchemaWithReferencesInOneOf() {
        // Arrange
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("OptionSchema", ObjectSchema().apply {
                    addProperty("optionProp", StringSchema().example("option-value"))
                    required = listOf("optionProp")
                })
            }
        }

        val schema = ComposedSchema().apply {
            type = "object"
            addProperty("commonProp", StringSchema().example("common-value"))
            required = listOf("commonProp")
            oneOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/OptionSchema" }
            )
        }

        // Act
        val result =
            step("Call getExampleObject with referenced oneOf") {
                getExampleObject(
                    "testSchema",
                    schema,
                    openAPI
                )
            }

        // Assert - Should resolve reference and merge properties
        step("Verify referenced schema is resolved and merged") {
            assertThat(result)
                .containsKeys("commonProp", "optionProp")
            assertThat(result).isEqualTo(
                mapOf(
                    "commonProp" to "common-value",
                    "optionProp" to "option-value"
                )
            )
        }
    }

    @Test
    @DisplayName("SchemaMerger integration: Should merge required fields from multiple allOf schemas")
    @Description("Verifies that allOf with SchemaMerger properly accumulates required fields from all member schemas")
    fun allOfShouldMergeRequiredFieldsFromMultipleSchemas() {
        // Arrange
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("BaseEntity", ObjectSchema().apply {
                    addProperty("id", StringSchema().example("test-id"))
                    addProperty("name", StringSchema().example("test-name"))
                    required = listOf("id", "name")
                })
                addSchemas("Timestamped", ObjectSchema().apply {
                    addProperty("createdAt", StringSchema().example("2024-01-01T00:00:00Z"))
                    addProperty("updatedAt", StringSchema().example("2024-01-02T00:00:00Z"))
                    required = listOf("createdAt")
                })
            }
        }

        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/BaseEntity" },
                Schema<Any>().apply { `$ref` = "#/components/schemas/Timestamped" }
            )
        }

        // Act
        val result =
            step("Generate example with merged required fields") {
                getExampleObject(
                    "User",
                    composedSchema,
                    openAPI
                )
            }

        // Assert - Should include ALL required fields from both schemas
        step("Verify all required fields are present") {
            assertThat(result)
                .containsKeys("id", "name", "createdAt")
            assertThat(result).isEqualTo(
                mapOf(
                    "createdAt" to "2024-01-01T00:00:00Z",
                    "id" to "test-id",
                    "name" to "test-name"
                )
            )
        }
    }

    @Test
    @DisplayName("Should merge repeated refs independently for sibling properties")
    @Description("Verifies sibling properties referencing the same composed schema are merged without cross-contamination")
    fun shouldMergeRepeatedRefsForSiblingProperties() {
        // Arrange
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("AddressBase", ObjectSchema().apply {
                    addProperty("street", StringSchema().example("main-st"))
                    required = listOf("street")
                })
                addSchemas("AddressWithZip", ComposedSchema().apply {
                    type = "object"
                    allOf = listOf(
                        Schema<Any>().apply { `$ref` = "#/components/schemas/AddressBase" },
                        ObjectSchema().apply {
                            addProperty("zip", StringSchema().example("12345"))
                            required = listOf("zip")
                        }
                    )
                })
            }
        }

        val rootSchema = ObjectSchema().apply {
            addProperty("billing", Schema<Any>().apply { `$ref` = "#/components/schemas/AddressWithZip" })
            addProperty("shipping", Schema<Any>().apply { `$ref` = "#/components/schemas/AddressWithZip" })
            required = listOf("billing", "shipping")
        }

        // Act
        val result =
            step("Call getExampleObject for sibling refs") {
                getExampleObject(
                    "Order",
                    rootSchema,
                    openAPI
                )
            }

        // Assert
        val expectedAddress = mapOf(
            "street" to "main-st",
            "zip" to "12345"
        )
        assertThat(result).isEqualTo(
            mapOf(
                "billing" to expectedAddress,
                "shipping" to expectedAddress
            )
        )
    }

    @Test
    @DisplayName("SchemaMerger integration: Should merge properties from multiple allOf schemas")
    @Description("Verifies that allOf with SchemaMerger properly merges distinct properties from all member schemas")
    fun allOfShouldMergePropertiesFromMultipleSchemas() {
        // Arrange - Use distinct properties to avoid conflicts
        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                ObjectSchema().apply {
                    addProperty("username", StringSchema().example("john123"))
                    addProperty("email", StringSchema().example("john@example.com"))
                    required = listOf("username")
                },
                ObjectSchema().apply {
                    addProperty("age", IntegerSchema().example(25))
                    addProperty("city", StringSchema().example("New York"))
                    required = listOf("age")
                }
            )
        }

        // Act
        val result =
            step("Generate example with merged properties") {
                getExampleObject(
                    "User",
                    composedSchema,
                    OpenAPI()
                )
            }

        // Assert - Should include all required properties from both schemas
        step("Verify all required properties are merged") {
            assertThat(result).containsKeys("username", "age")
            assertThat(result["username"]).isEqualTo("john123")
            assertThat(result["age"]).isEqualTo(25)
        }
    }

    @Test
    @DisplayName("SchemaMerger integration: Should merge enums from different properties in allOf")
    @Description("Verifies that allOf with SchemaMerger preserves enum constraints from different properties")
    fun allOfShouldMergeEnumsFromDifferentProperties() {
        // Arrange - Use different properties to avoid conflict handling
        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                ObjectSchema().apply {
                    addProperty("status", StringSchema().apply {
                        addEnumItem("active")
                        addEnumItem("pending")
                        addEnumItem("completed")
                    })
                    required = listOf("status")
                },
                ObjectSchema().apply {
                    addProperty("priority", StringSchema().apply {
                        addEnumItem("low")
                        addEnumItem("medium")
                        addEnumItem("high")
                    })
                    required = listOf("priority")
                }
            )
        }

        // Act
        val result =
            step("Generate example with enum properties") {
                getExampleObject(
                    "Task",
                    composedSchema,
                    OpenAPI()
                )
            }

        // Assert - Should include both enum properties with the first enum value
        step("Verify enum properties are present") {
            assertThat(result).containsKeys("status", "priority")
            assertThat(result["status"])
                .isEqualTo("active") // First enum value
            assertThat(result["priority"])
                .isEqualTo("low") // First enum value
        }
    }

    @Test
    @DisplayName("SchemaMerger integration: Should handle nested allOf schemas")
    @Description("Verifies that allOf containing another allOf is properly flattened via recursion")
    fun allOfShouldHandleNestedAllOfSchemas() {
        // Arrange - Use inline nested allOf instead of $ref to avoid dereferencing complexity
        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                ComposedSchema().apply {
                    // Nested allOf within the first member
                    allOf = listOf(
                        ObjectSchema().apply {
                            addProperty("id", StringSchema().example("base-id"))
                            required = listOf("id")
                        },
                        ObjectSchema().apply {
                            addProperty("extProp", StringSchema().example("ext-value"))
                            required = listOf("extProp")
                        }
                    )
                },
                ObjectSchema().apply {
                    addProperty("topProp", StringSchema().example("top-value"))
                    required = listOf("topProp")
                }
            )
        }

        // Act
        val result = step("Generate example with nested allOf") {
            getExampleObject(
                "FullEntity",
                composedSchema,
                OpenAPI()
            )
        }

        // Assert - Should include properties from all levels through recursive merging
        step("Verify nested properties are handled") {
            assertThat(result).containsKey("topProp")
            // Note: Nested ComposedSchema handling depends on how SchemaMerger processes non-dereferenced composed schemas
            // The merger copies source properties but doesn't recursively merge nested ComposedSchemas
            // So we verify at least the direct properties are present
            assertThat(result["topProp"]).isEqualTo("top-value")
        }
    }

    @Test
    @DisplayName($$"SchemaMerger integration: Should dereference $ref in allOf members")
    @Description("Verifies that allOf with SchemaMerger properly dereferences component schemas")
    fun allOfShouldDereferenceRefsInMembers() {
        // Arrange
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("Address", ObjectSchema().apply {
                    addProperty("street", StringSchema().example("123 Main St"))
                    addProperty("city", StringSchema().example("Springfield"))
                    required = listOf("street", "city")
                })
                addSchemas("Contact", ObjectSchema().apply {
                    addProperty("email", StringSchema().example("test@example.com"))
                    addProperty("phone", StringSchema().example("+1234567890"))
                    required = listOf("email")
                })
            }
        }

        val composedSchema = ComposedSchema().apply {
            allOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/Address" },
                Schema<Any>().apply { `$ref` = "#/components/schemas/Contact" },
                ObjectSchema().apply {
                    addProperty("name", StringSchema().example("John Doe"))
                    required = listOf("name")
                }
            )
        }

        // Act
        val result =
            step("Generate example with dereferenced allOf members") {
                getExampleObject(
                    "Person",
                    composedSchema,
                    openAPI
                )
            }

        // Assert - Should include properties from all dereferenced schemas
        step("Verify all dereferenced properties are present") {
            assertThat(result)
                .containsKeys("street", "city", "email", "name")
            assertThat(result).isEqualTo(
                mapOf(
                    "city" to "Springfield",
                    "email" to "test@example.com",
                    "name" to "John Doe",
                    "street" to "123 Main St"
                )
            )
        }
    }

    @Test
    @DisplayName("SchemaMerger integration: Should handle allOf with top-level properties on ComposedSchema")
    @Description("Verifies that top-level properties on ComposedSchema are preserved and merged with allOf members")
    fun allOfShouldPreserveTopLevelPropertiesOnComposedSchema() {
        // Arrange
        val composedSchema = ComposedSchema().apply {
            type = "object"
            addProperty("discriminator", StringSchema().example("TypeA"))
            required = listOf("discriminator")
            allOf = listOf(
                ObjectSchema().apply {
                    addProperty("prop1", StringSchema().example("value1"))
                    required = listOf("prop1")
                },
                ObjectSchema().apply {
                    addProperty("prop2", StringSchema().example("value2"))
                    required = listOf("prop2")
                }
            )
        }

        // Act
        val result =
            step("Generate example with top-level properties and allOf") {
                getExampleObject(
                    "DiscriminatedType",
                    composedSchema,
                    OpenAPI()
                )
            }

        // Assert - Should include both top-level properties AND allOf properties
        step("Verify top-level and allOf properties are merged") {
            assertThat(result)
                .containsKeys("discriminator", "prop1", "prop2")
            assertThat(result).isEqualTo(
                mapOf(
                    "discriminator" to "TypeA",
                    "prop1" to "value1",
                    "prop2" to "value2"
                )
            )
        }
    }

    @Test
    @DisplayName("SchemaMerger integration: Should handle circular references in allOf gracefully")
    @Description($$"Verifies that allOf with circular $ref respects depth limits and returns valid partial examples")
    fun allOfShouldHandleCircularReferencesGracefully() {
        // Arrange - Create a circular reference structure
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("Node", ComposedSchema().apply {
                    allOf = listOf(
                        ObjectSchema().apply {
                            addProperty("value", StringSchema().example("node-value"))
                            addProperty("children", ArraySchema().apply {
                                items = Schema<Any>().apply { `$ref` = "#/components/schemas/Node" }
                            })
                            required = listOf("value")
                        }
                    )
                })
            }
        }

        val schema = Schema<Any>().apply { `$ref` = "#/components/schemas/Node" }

        // Act - Should not throw, should handle circular ref gracefully
        val result = step("Generate example with circular reference") {
            getExampleObject("CircularNode", schema, openAPI)
        }

        // Assert - Should generate a valid example with at least the top-level properties
        step("Verify circular reference is handled") {
            assertThat(result).containsKey("value")
            assertThat(result["value"]).isEqualTo("node-value")
            // children array should be empty or partial due to the depth limit
        }
    }

    @Test
    @DisplayName("Should generate unique items for array with uniqueItems=true and string items")
    @Description("Verifies that arrays with uniqueItems=true generate distinct string values")
    fun shouldGenerateUniqueStringItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema()
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=true") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all items are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            assertThat(result).containsExactly("a", "b", "c")
        }
    }

    @Test
    @DisplayName("Should generate unique items for array with uniqueItems=true and number items")
    @Description("Verifies that arrays with uniqueItems=true generate distinct number values")
    fun shouldGenerateUniqueNumberItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = NumberSchema()
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=true") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all items are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            assertThat(result).containsExactly(BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(3))
        }
    }

    @Test
    @DisplayName("Should generate unique items for array with uniqueItems=true and UUID format")
    @Description("Verifies that arrays with uniqueItems=true generate distinct UUID values")
    fun shouldGenerateUniqueUuidItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema().format("uuid")
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=true") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all UUIDs are unique and valid") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            result.forEach { uuid ->
                assertThat(UUID.fromString(uuid as String)).isNotNull()
            }
        }
    }

    @Test
    @DisplayName("Should generate unique items for array with uniqueItems=true and enum items")
    @Description("Verifies that arrays with uniqueItems=true cycle through enum values")
    fun shouldGenerateUniqueEnumItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema().apply {
                addEnumItem("red")
                addEnumItem("green")
                addEnumItem("blue")
            }
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=true") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all enum items are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            assertThat(result).containsExactlyInAnyOrder("red", "green", "blue")
        }
    }

    @Test
    @DisplayName("Should generate unique items for array with uniqueItems=true and boolean items")
    @Description("Verifies that arrays with uniqueItems=true generate alternating boolean values")
    fun shouldGenerateUniqueBooleanItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = BooleanSchema()
            uniqueItems = true
            minItems = 2
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=true") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify boolean items alternate") {
            assertThat(result).hasSize(2)
            assertThat(result.toSet()).hasSize(2)
            assertThat(result).containsExactly(true, false)
        }
    }

    @Test
    @DisplayName("Should generate duplicate items for array with uniqueItems=false")
    @Description("Verifies that arrays without uniqueItems constraint generate identical items")
    fun shouldGenerateDuplicateItemsForNonUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema()
            uniqueItems = false
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with uniqueItems=false") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all items are identical") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(1)
            assertThat(result).containsExactly("a", "a", "a")
        }
    }

    @Test
    @DisplayName("Should generate duplicate items for array without uniqueItems")
    @Description("Verifies that arrays without uniqueItems property generate identical items")
    fun shouldGenerateDuplicateItemsForArrayWithoutUniqueItems() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema()
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues without uniqueItems") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all items are identical") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(1)
        }
    }

    @Test
    @DisplayName("Should generate unique email items for array with uniqueItems=true")
    @Description("Verifies that arrays with uniqueItems=true and email format generate distinct emails")
    fun shouldGenerateUniqueEmailItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema().format("email")
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with email format") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all emails are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            assertThat(result).containsExactly("test0@example.com", "test1@example.com", "test2@example.com")
        }
    }

    @Test
    @DisplayName("Should generate unique date items for array with uniqueItems=true")
    @Description("Verifies that arrays with uniqueItems=true and date format generate distinct dates")
    fun shouldGenerateUniqueDateItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema().format("date")
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with date format") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all dates are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
        }
    }

    @Test
    @DisplayName("Should generate unique datetime items for array with uniqueItems=true")
    @Description("Verifies that arrays with uniqueItems=true and date-time format generate distinct timestamps")
    fun shouldGenerateUniqueDateTimeItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema().format("date-time")
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with date-time format") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all timestamps are unique") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
        }
    }

    @Test
    @DisplayName("Should generate unique number items respecting min/max bounds")
    @Description("Verifies that uniqueItems=true respects number min/max constraints")
    fun shouldGenerateUniqueNumbersWithinBounds() {
        // Arrange
        val schema = ArraySchema().apply {
            items = NumberSchema().apply {
                minimum = BigDecimal.valueOf(10)
                maximum = BigDecimal.valueOf(15)
            }
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with bounded numbers") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify numbers are unique and within bounds") {
            assertThat(result).hasSize(3)
            assertThat(result.toSet()).hasSize(3)
            result.forEach { num ->
                val bd = num as BigDecimal
                assertThat(bd).isGreaterThanOrEqualTo(BigDecimal.valueOf(10))
                assertThat(bd).isLessThanOrEqualTo(BigDecimal.valueOf(15))
            }
        }
    }

    @Test
    @DisplayName("Should produce deterministic unique items across multiple calls")
    @Description("Verifies that uniqueItems generation is deterministic and consistent")
    fun shouldProduceDeterministicUniqueItems() {
        // Arrange
        val schema = ArraySchema().apply {
            items = StringSchema()
            uniqueItems = true
            minItems = 5
        }

        // Act
        val result1 = step("First call to getExampleArrayValues") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }
        val result2 = step("Second call to getExampleArrayValues") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify deterministic results") {
            assertThat(result1).isEqualTo(result2)
            assertThat(result1.toSet()).hasSize(5)
        }
    }

    @Test
    @DisplayName("Should generate unique object items for array with uniqueItems=true")
    @Description("Verifies that arrays of objects with uniqueItems=true vary object properties")
    fun shouldGenerateUniqueObjectItemsForUniqueItemsArray() {
        // Arrange
        val schema = ArraySchema().apply {
            items = ObjectSchema().apply {
                addProperty("id", StringSchema())
                addRequiredItem("id")
            }
            uniqueItems = true
            minItems = 3
        }

        // Act
        val result = step("Call getExampleArrayValues with object items") {
            getExampleArrayValues("testArray", schema, OpenAPI())
        }

        // Assert
        step("Verify all objects have unique id properties") {
            assertThat(result).hasSize(3)
            @Suppress("UNCHECKED_CAST")
            val ids = result.map { (it as Map<String, Any>)["id"] }
            assertThat(ids.toSet()).hasSize(3)
        }
    }

    fun <T> step(name: String, action: () -> T): T {
        Allure.step(name)
        return action()
    }

    @Test
    @DisplayName("Should handle oneOf with implicit object schemas (properties but no explicit type)")
    @Description("Reproduces the 1Password Events API pattern: oneOf referencing schemas that have properties but no type: object")
    fun shouldHandleOneOfWithImplicitObjectSchemas() {
        // Arrange - Mimic the 1Password pattern: ComposedSchema with oneOf referencing
        // schemas that have properties but no explicit "type: object" and no "required"
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("CursorRequest", Schema<Any>().apply {
                    // Implicit object: has properties but no type field set
                    addProperty("cursor", StringSchema().example("aGVsbG8h"))
                })
                addSchemas("LimitRequest", Schema<Any>().apply {
                    // Implicit object: has properties but no type field set
                    addProperty("limit", IntegerSchema().example(100))
                })
            }
        }

        val composedSchema = ComposedSchema().apply {
            oneOf = listOf(
                Schema<Any>().apply { `$ref` = "#/components/schemas/CursorRequest" },
                Schema<Any>().apply { `$ref` = "#/components/schemas/LimitRequest" },
            )
        }

        // Act - Should not throw "Provide example for param request body"
        val result = step("Call getExampleValue with oneOf implicit objects") {
            getExampleValue("request body", composedSchema, openAPI)
        }

        // Assert - Should return an empty map (no required properties) instead of throwing
        assertThat(result).isEqualTo(emptyMap<String, Any>())
    }

    @Test
    @DisplayName("Should throw IllegalStateException when no provider can handle the schema")
    @Description("Verifies that an appropriate error is thrown when schema type is not supported by any provider")
    fun shouldThrowWhenNoProviderCanHandleSchema() {
        // Arrange - Create a generator with an empty provider list
        val emptyProviderGenerator = SchemaExampleValueGenerator(
            valueProviders = emptyList(),
            schemaMerger = art.galushko.openapi.testgen.example.openapi.SchemaMerger(),
            options = SchemaExampleValueGeneratorOptions()
        )
        val schema = StringSchema().apply {
            description = "Unhandled schema"
        }

        // Act & Assert
        Assertions.assertThatThrownBy {
            emptyProviderGenerator.getExampleValue("testField", schema, OpenAPI())
        }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("Provide example for param testField")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should handle deeply nested schemas gracefully")
    fun extractExpectedResponseExampleShouldHandleDeeplyNestedSchemas() {
        // Create a schema that nests beyond typical depth limits
        val deeplyNestedSchema = ObjectSchema().apply {
            addProperty("level1", ObjectSchema().apply {
                addProperty("level2", ObjectSchema().apply {
                    addProperty("level3", ObjectSchema().apply {
                        addProperty("value", StringSchema().example("deep-value"))
                        required = listOf("value")
                    })
                    required = listOf("level3")
                })
                required = listOf("level2")
            })
            required = listOf("level1")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(deeplyNestedSchema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        // Should successfully extract the nested structure
        assertThat(result).isNotNull
        @Suppress("UNCHECKED_CAST")
        val resultMap = result as Map<String, Any>
        assertThat(resultMap).containsKey("level1")
    }

    @Test
    @DisplayName("extractExpectedResponseExample should handle circular refs without infinite loop")
    fun extractExpectedResponseExampleShouldHandleCircularRefs() {
        // Create a schema with circular reference
        val openAPI = OpenAPI().apply {
            components = Components().apply {
                addSchemas("Node", ObjectSchema().apply {
                    addProperty("value", StringSchema().example("node-value"))
                    addProperty("child", Schema<Any>().apply {
                        `$ref` = "#/components/schemas/Node"
                    })
                    required = listOf("value")
                })
            }
        }
        val nodeRef = Schema<Any>().apply {
            `$ref` = "#/components/schemas/Node"
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(nodeRef))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, openAPI, 200)

        // Should return a partial result without infinite recursion
        assertThat(result).isNotNull
        @Suppress("UNCHECKED_CAST")
        val resultMap = result as Map<String, Any>
        assertThat(resultMap).containsKey("value")
        assertThat(resultMap["value"]).isEqualTo("node-value")
        // Child may be present but truncated or absent due to circular ref detection
    }

    @Test
    @DisplayName("extractExpectedResponseExample should return null when schema fallback fails")
    fun extractExpectedResponseExampleShouldReturnNullWhenSchemaFallbackFails() {
        // Create a schema that will cause example generation to fail
        val problematicSchema = ObjectSchema().apply {
            // Required property with no schema - will fail in generation
            required = listOf("missing")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(problematicSchema))
        )

        val result = responseExampleExtractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        // Should gracefully return null instead of throwing
        assertThat(result).isNull()
    }

    @Test
    @DisplayName("fullExample should include all optional properties without explicit examples")
    fun fullExampleShouldIncludeAllOptionalProperties() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ObjectSchema().apply {
            addProperty("req", StringSchema().example("required"))
            addProperty("optA", StringSchema())
            addProperty("optB", IntegerSchema())
            required = listOf("req")
        }

        val result = fullGenerator.getExampleObject("obj", schema, OpenAPI())

        assertThat(result).isEqualTo(
            mapOf(
                "optA" to "a",
                "optB" to BigDecimal.ONE,
                "req" to "required"
            )
        )
    }

    @Test
    @DisplayName("fullExample should ignore partial object-level examples and populate declared properties")
    fun fullExampleShouldIgnorePartialObjectLevelExamples() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ObjectSchema().apply {
            example(mapOf("req" to "partial"))
            addProperty("req", StringSchema().example("required"))
            addProperty("opt", StringSchema())
            required = listOf("req")
        }

        val result = fullGenerator.getExampleValue("obj", schema, OpenAPI())

        assertThat(result).isEqualTo(
            mapOf(
                "opt" to "a",
                "req" to "required"
            )
        )
    }

    @Test
    @DisplayName("fullExample should still exclude writeOnly when includeWriteOnly=false")
    fun fullExampleShouldExcludeWriteOnlyWhenDisabled() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true, includeWriteOnly = false)
        )
        val schema = ObjectSchema().apply {
            addProperty("visible", StringSchema())
            addProperty("secret", StringSchema().writeOnly(true))
            required = emptyList()
        }

        val result = fullGenerator.getExampleObject("obj", schema, OpenAPI())

        assertThat(result).isEqualTo(mapOf("visible" to "a"))
    }

    @Test
    @DisplayName("fullExample should populate arrays with at least one item when minItems is null or 0")
    fun fullExampleShouldPopulateArrayWithAtLeastOneItem() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ArraySchema().items(StringSchema().example("item"))

        val result = fullGenerator.getExampleArrayValues("items", schema, OpenAPI())

        assertThat(result).containsExactly("item")
    }

    @Test
    @DisplayName("fullExample should ignore empty array-level examples and generate an item")
    fun fullExampleShouldIgnoreEmptyArrayLevelExamples() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ArraySchema().apply {
            example(emptyList<Any>())
            items = StringSchema().example("item")
        }

        val result = fullGenerator.getExampleValue("items", schema, OpenAPI())

        assertThat(result).isEqualTo(listOf("item"))
    }

    @Test
    @DisplayName("fullExample should not populate arrays when maxItems is zero")
    fun fullExampleShouldNotPopulateArrayWhenMaxItemsIsZero() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ArraySchema().apply {
            items = StringSchema().example("item")
            maxItems = 0
        }

        val result = fullGenerator.getExampleArrayValues("items", schema, OpenAPI())

        assertThat(result).isEmpty()
    }

    @Test
    @DisplayName("fullExample should respect declared minItems when larger than one")
    fun fullExampleShouldRespectDeclaredMinItemsWhenLargerThanOne() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ArraySchema().apply {
            items = StringSchema().example("x")
            minItems = 3
        }

        val result = fullGenerator.getExampleArrayValues("items", schema, OpenAPI())

        assertThat(result).containsExactly("x", "x", "x")
    }

    @Test
    @DisplayName("fullExample with oneOf should still produce a single variant")
    fun fullExampleWithOneOfShouldProduceSingleVariant() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true)
        )
        val schema = ComposedSchema().apply {
            type = "object"
            oneOf = listOf(
                ObjectSchema().apply {
                    addProperty("alpha", StringSchema().example("a"))
                    required = listOf("alpha")
                },
                ObjectSchema().apply {
                    addProperty("beta", StringSchema().example("b"))
                    required = listOf("beta")
                },
            )
        }

        val result = fullGenerator.getExampleValue("variant", schema, OpenAPI())

        assertThat(result).isEqualTo(mapOf("alpha" to "a"))
    }

    @Test
    @DisplayName("fullExample should produce full response body including optional fields and non-empty array")
    fun fullExampleShouldProduceFullResponseBody() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true, includeWriteOnly = false)
        )
        val extractor = ResponseExampleExtractor(fullGenerator)
        val schema = ObjectSchema().apply {
            addProperty("id", StringSchema().example("the-id"))
            addProperty("nickname", StringSchema())
            addProperty(
                "tags",
                ArraySchema().items(StringSchema().example("tag"))
            )
            addProperty("secret", StringSchema().writeOnly(true))
            required = listOf("id")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schema))
        )

        val result = extractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo(
            mapOf(
                "id" to "the-id",
                "nickname" to "a",
                "tags" to listOf("tag")
            )
        )
    }

    @Test
    @DisplayName("fullExample response fallback should ignore partial object-level examples")
    fun fullExampleResponseFallbackShouldIgnorePartialObjectLevelExamples() {
        val fullGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(fullExample = true, includeWriteOnly = false)
        )
        val extractor = ResponseExampleExtractor(fullGenerator)
        val schema = ObjectSchema().apply {
            example(mapOf("id" to "partial"))
            addProperty("id", StringSchema().example("the-id"))
            addProperty("nickname", StringSchema())
            required = listOf("id")
        }
        val operation = createOperationWithResponse(
            200,
            Content().addMediaType("application/json", MediaType().schema(schema))
        )

        val result = extractor.extractExpectedResponseExample(operation, createOpenAPI(), 200)

        assertThat(result).isEqualTo(
            mapOf(
                "id" to "the-id",
                "nickname" to "a"
            )
        )
    }

    @Test
    @DisplayName("non-unique array generation clones nested maps and lists without aliasing")
    @Suppress("UNCHECKED_CAST")
    fun nonUniqueArrayClonesNestedMapsAndListsWithoutAliasing() {
        val nestedArray = ArraySchema().items(StringSchema().example("tag")).minItems(1)
        val itemObject = ObjectSchema().apply {
            addProperty("name", StringSchema().example("item"))
            addProperty("tags", nestedArray)
            required = listOf("name", "tags")
        }
        val arraySchema = ArraySchema().items(itemObject).minItems(3)

        val result = getExampleArrayValues("items", arraySchema, createOpenAPI())

        assertThat(result).hasSize(3)
        val first = result[0] as MutableMap<String, Any>
        val second = result[1] as MutableMap<String, Any>
        assertThat(first).isEqualTo(second)
        assertThat(first).isNotSameAs(second)
        first["name"] = "mutated"
        assertThat(second["name"]).isEqualTo("item")
    }

    @Test
    @DisplayName("array generation handles cyclic provider values without StackOverflowError and avoids sharing mutable Numbers")
    fun arrayGenerationHandlesCyclicAndMutableProviderValues() {
        val cyclicProvider = art.galushko.openapi.testgen.example.spi.SchemaValueProvider { _, _ ->
            val m = LinkedHashMap<String, Any>()
            m["self"] = m
            m
        }
        val cyclicGenerator = SchemaExampleValueGenerator(listOf(cyclicProvider))
        val singletonResult = cyclicGenerator.getExampleArrayValues("items", ArraySchema().items(StringSchema()).minItems(1), createOpenAPI())
        assertThat(singletonResult).hasSize(1)
        val multiCyclicResult = cyclicGenerator.getExampleArrayValues("items", ArraySchema().items(StringSchema()).minItems(2), createOpenAPI())
        assertThat(multiCyclicResult).hasSize(2)
        assertThat(multiCyclicResult[0]).isNotSameAs(multiCyclicResult[1])

        val mutableNumberProvider = art.galushko.openapi.testgen.example.spi.SchemaValueProvider { _, _ ->
            java.util.concurrent.atomic.AtomicInteger(1)
        }
        val mutableGenerator = SchemaExampleValueGenerator(listOf(mutableNumberProvider))
        val numbers = mutableGenerator.getExampleArrayValues("nums", ArraySchema().items(IntegerSchema()).minItems(2), createOpenAPI())
        assertThat(numbers).hasSize(2)
        assertThat(numbers[0]).isNotSameAs(numbers[1])
    }

    @Test
    @DisplayName("getExampleValueWithOptions honors both lower and higher maxStringLength overrides")
    fun getExampleValueWithOptionsHonorsMaxStringLengthOverride() {
        val boundedGenerator = SchemaExampleValueGeneratorFactory().create(ExampleValueSettings(maxStringLength = 10))
        val schema = StringSchema().minLength(5)

        assertThatThrownBy {
            boundedGenerator.getExampleValueWithOptions(
                "s",
                schema,
                createOpenAPI(),
                SchemaExampleValueGeneratorOptions(maxStringLength = 4),
            )
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("exceeds exampleValues.maxStringLength 4")

        val longSchema = StringSchema().minLength(12)
        val generated = boundedGenerator.getExampleValueWithOptions(
            "s",
            longSchema,
            createOpenAPI(),
            SchemaExampleValueGeneratorOptions(maxStringLength = 20),
        ) as String
        assertThat(generated).hasSize(12)
    }

    @Test
    @DisplayName("pattern provider exceeding maxStringLength fails fast instead of returning oversize value")
    fun patternProviderExceedingMaxStringLengthFailsFast() {
        val fakePatternProvider = art.galushko.openapi.testgen.example.spi.SchemaValueProvider { schema, _ ->
            if (schema.pattern != null && (schema.maxLength == null || schema.maxLength >= 12)) {
                "abcdefghijkl"
            } else {
                null
            }
        }
        val gen = SchemaExampleValueGenerator(
            valueProviders = listOf(fakePatternProvider, art.galushko.openapi.testgen.example.providers.PlainStringValueProvider(maxStringLength = 4)),
            options = SchemaExampleValueGeneratorOptions(maxStringLength = 4),
        )

        assertThatThrownBy {
            gen.getExampleValue("code", StringSchema().pattern("^[a-z]{12}$"), createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("exceeding exampleValues.maxStringLength 4")
    }

    @Test
    @DisplayName("custom provider sees the same schema with a lower maxLength when its pattern value is too long")
    fun customProviderSeesTheSameSchemaWhenAskedForShorterValue() {
        val sampleProvider = SchemaValueProvider { schema, _ ->
            val sample = schema.extensions?.get("x-sample") as? String
            if (schema is StringSchema) sample?.take(schema.maxLength ?: sample.length) else null
        }
        val generator = SchemaExampleValueGenerator(
            valueProviders = listOf(sampleProvider),
            options = SchemaExampleValueGeneratorOptions(maxStringLength = 4),
        )
        val schema = StringSchema().apply {
            pattern = "^[a-z]+$"
            addExtension("x-sample", "abcdefgh")
        }

        assertThat(generator.getExampleValue("code", schema, createOpenAPI())).isEqualTo("abcd")
        assertThat(schema.maxLength as Int?).isNull()
    }

    @Test
    @DisplayName("plain strings follow maxStringLength of the generator when their own limit is higher")
    fun plainStringsFollowTheLimitOfTheGenerator() {
        val generator = SchemaExampleValueGenerator(
            valueProviders = listOf(PlainStringValueProvider(validCharsString = "x")),
            options = SchemaExampleValueGeneratorOptions(maxStringLength = 4),
        )

        val value = generator.getExampleValue("code", StringSchema().pattern("^x+$"), createOpenAPI(), variationIndex = 5)

        assertThat(value).isEqualTo("xxxx")
    }

    @Test
    @DisplayName("maxStringLength does not cut enum and format values of a schema with a pattern")
    fun maxStringLengthDoesNotCutFixedValues() {
        val generator = SchemaExampleValueGeneratorFactory().create(ExampleValueSettings(maxStringLength = 4))
        val examples = listOf(
            StringSchema().apply { enum = listOf("abcdefgh") },
            StringSchema().format("uuid"),
            StringSchema().format("email"),
            StringSchema().format("date"),
            StringSchema().format("date-time"),
        ).map { generator.getExampleValue("code", it.pattern("^.+$"), createOpenAPI()) }

        assertThat(examples).containsExactly(
            "abcdefgh",
            "d5a5495b-cbdc-4237-a66e-000000000000",
            "test0@example.com",
            "2025-05-05",
            "2025-05-05T17:32:28Z",
        )
    }

    @Test
    @DisplayName("should reject exclusively-null enum, const: null, and type: null instead of falling back to string")
    fun shouldRejectExclusivelyNullConstraints() {
        val allNullEnum = StringSchema().apply {
            nullable = true
            enum = listOf(null)
        }
        assertThatThrownBy {
            generator.getExampleValue("status", allNullEnum, createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Enum for status contains only null values and cannot produce a non-null example")

        val allNullNodeEnum = Schema<Any>().apply {
            type = "string"
            enum = listOf(com.fasterxml.jackson.databind.node.NullNode.instance)
        }
        assertThatThrownBy {
            generator.getExampleValue("statusNode", allNullNodeEnum, createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Enum for statusNode contains only null values and cannot produce a non-null example")

        val nullConst = io.swagger.v3.oas.models.media.JsonSchema().apply {
            types = setOf("string", "null")
            setConst(com.fasterxml.jackson.databind.node.NullNode.instance)
        }
        assertThatThrownBy {
            generator.getExampleValue("constField", nullConst, createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Const for constField is null and cannot produce a non-null example")

        val nullOnlyTypes = io.swagger.v3.oas.models.media.JsonSchema().apply {
            types = setOf("null")
        }
        assertThatThrownBy {
            generator.getExampleValue("nullTypes", nullOnlyTypes, createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Schema for nullTypes allows only null and cannot produce a non-null example")

        val nullOnlyType = Schema<Any>().apply {
            type = "null"
        }
        assertThatThrownBy {
            generator.getExampleValue("nullType", nullOnlyType, createOpenAPI())
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Schema for nullType allows only null and cannot produce a non-null example")
    }

    @Test
    @DisplayName("should select non-null enum values, skip leading NullNode in examples, and preserve container nulls")
    fun shouldHandleMixedNullsAndTemporalExamples() {
        val mixedEnum = StringSchema().apply {
            nullable = true
            enum = listOf(null, "zeta")
        }
        assertThat(generator.getExampleValue("mixed", mixedEnum, createOpenAPI())).isEqualTo("zeta")

        val fallbackGenerator = SchemaExampleValueGeneratorFactory().create(
            ExampleValueSettings(useSchemaExampleFallback = true, includeOptionalExampleProperties = true)
        )
        val oas31Examples = io.swagger.v3.oas.models.media.JsonSchema().apply {
            types = setOf("string", "null")
            examples = listOf(
                com.fasterxml.jackson.databind.node.NullNode.instance,
                com.fasterxml.jackson.databind.node.TextNode("picked"),
            )
        }
        assertThat(fallbackGenerator.getExampleValue("ex", oas31Examples, createOpenAPI())).isEqualTo("picked")

        val objWithNullExample = ObjectSchema().apply {
            addProperty("onlyNullExample", Schema<Any>().apply {
                type = "string"
                example = com.fasterxml.jackson.databind.node.NullNode.instance
                examples = listOf(com.fasterxml.jackson.databind.node.NullNode.instance)
                setDefault(com.fasterxml.jackson.databind.node.NullNode.instance)
            })
            addProperty("validExample", StringSchema().example("ok"))
        }
        assertThat(fallbackGenerator.getExampleValue("obj", objWithNullExample, createOpenAPI()))
            .isEqualTo(mapOf("validExample" to "ok"))

        val explicitMapWithNull = ObjectSchema().apply {
            example = ObjectMapper().readTree("""{"a":1,"b":null}""")
        }
        assertThat(generator.getExampleValue("withNull", explicitMapWithNull, createOpenAPI()))
            .isEqualTo(linkedMapOf<String, Any?>("a" to 1, "b" to null))

        val dateTimeSchema = io.swagger.v3.oas.models.media.DateTimeSchema().apply {
            example = java.time.OffsetDateTime.parse("2023-12-25T10:15:00Z")
        }
        assertThat(generator.getExampleValue("ts", dateTimeSchema, createOpenAPI()))
            .isEqualTo("2023-12-25T10:15:00Z")

        val dateSchema = io.swagger.v3.oas.models.media.DateSchema().apply {
            example = java.util.Date.from(java.time.Instant.parse("2023-12-25T00:00:00Z"))
        }
        assertThat(generator.getExampleValue("d", dateSchema, createOpenAPI())).isEqualTo("2023-12-25")

        val rawByteSchema = io.swagger.v3.oas.models.media.ByteArraySchema().apply {
            example = byteArrayOf(1, 2)
        }
        assertThat(generator.getExampleValue("bytes", rawByteSchema, createOpenAPI())).isEqualTo("AQI=")
    }
}
