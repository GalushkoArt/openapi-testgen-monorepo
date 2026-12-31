package art.galushko.openapi.testgen.example.openapi

import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorFactory
import art.galushko.openapi.testgen.example.config.ExampleValueSettings
import art.galushko.openapi.testgen.example.util.CombinationBudget
import art.galushko.openapi.testgen.model.error.BudgetExceededException
import art.galushko.openapi.testgen.model.error.ErrorContext
import com.fasterxml.jackson.databind.node.TextNode
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.BinarySchema
import io.swagger.v3.oas.models.media.ByteArraySchema
import io.swagger.v3.oas.models.media.ComposedSchema
import io.swagger.v3.oas.models.media.DateTimeSchema
import io.swagger.v3.oas.models.media.JsonSchema
import io.swagger.v3.oas.models.media.MapSchema
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.media.XML
import org.assertj.core.api.Assertions.*
import org.junit.jupiter.api.DisplayName
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.Stream

@Epic("Example Value Generation")
@Feature("Schema Merger")
@DisplayName("SchemaMerger")
class SchemaMergerTest {

    private val merger = SchemaMerger()

    private fun resolver(s: Schema<*>): Schema<*> = s

    @Nested
    @DisplayName("mergeWithSubSchemas(input, openAPI) convenience overload")
    inner class MergeWithSubSchemasOpenApiOverloadTests {

        @Test
        @DisplayName("should resolve refs against components and merge allOf members")
        fun shouldResolveRefsAgainstComponentsAndMerge() {
            val baseSchema = ObjectSchema().apply {
                addProperty("id", StringSchema())
                required = listOf("id")
            }
            val openAPI = OpenAPI().apply {
                components = Components().apply {
                    addSchemas("Base", baseSchema)
                }
            }
            val input = ObjectSchema().apply {
                allOf = listOf(
                    Schema<Any>().apply { `$ref` = "#/components/schemas/Base" },
                    ObjectSchema().apply {
                        addProperty("name", StringSchema())
                        required = listOf("name")
                    },
                )
            }

            val merged = merger.mergeWithSubSchemas(input, openAPI)

            assertThat(merged.properties.keys).containsExactlyInAnyOrder("id", "name")
            assertThat(merged.required).containsExactlyInAnyOrder("id", "name")
        }

        @Test
        @DisplayName("should return input unchanged when no subschemas present")
        fun shouldReturnInputUnchangedWhenNoSubschemas() {
            val input = StringSchema().apply { minLength = 3 }

            val merged = merger.mergeWithSubSchemas(input, OpenAPI())

            assertThat(merged).isSameAs(input)
        }
    }

    @Nested
    @DisplayName("SchemaMergerOptions")
    inner class SchemaMergerOptionsTests {

        @Test
        @DisplayName("should reject zero maxMergedSchemaDepth")
        fun shouldRejectZeroMaxMergedSchemaDepth() {
            assertThatThrownBy { SchemaMergerOptions(maxMergedSchemaDepth = 0) }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("maxMergedSchemaDepth must be positive, was 0")
        }

        @Test
        @DisplayName("should reject negative maxMergedSchemaDepth")
        fun shouldRejectNegativeMaxMergedSchemaDepth() {
            assertThatThrownBy { SchemaMergerOptions(maxMergedSchemaDepth = -1) }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("maxMergedSchemaDepth must be positive, was -1")
        }

        @ParameterizedTest(name = "should accept maxMergedSchemaDepth={0}")
        @CsvSource("1", "10", "50", "100")
        fun shouldAcceptPositiveMaxMergedSchemaDepth(depth: Int) {
            assertThatCode { SchemaMergerOptions(maxMergedSchemaDepth = depth) }
                .doesNotThrowAnyException()
        }

        @Test
        @DisplayName("should have default maxMergedSchemaDepth of 50")
        fun shouldHaveDefaultMaxMergedSchemaDepth() {
            assertThat(SchemaMergerOptions.DEFAULT_MAX_MERGED_SCHEMA_DEPTH).isEqualTo(50)
            assertThat(SchemaMergerOptions().maxMergedSchemaDepth).isEqualTo(50)
        }
    }

    @Nested
    @DisplayName("merge() - Scalar Constraints")
    inner class MergeScalarConstraintsTests {
        fun minimumMeetProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN), // max(1, 10) = 10
            Arguments.of(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN), // max(10, 1) = 10
            Arguments.of(null, BigDecimal.TEN, BigDecimal.TEN), // max(null, 10) = 10
            Arguments.of(BigDecimal.ONE, null, BigDecimal.ONE), // max(1, null) = 1
            Arguments.of(null, null, null), // max(null, null) = null
        )

        @ParameterizedTest(name = "minimum: max({0}, {1}) = {2}")
        @MethodSource("minimumMeetProvider")
        fun shouldMeetMinimumConstraints(min1: BigDecimal?, min2: BigDecimal?, expected: BigDecimal?) {
            val source = NumberSchema().apply { specVersion = SpecVersion.V30 }
            val a = NumberSchema().apply { minimum = min1 }
            val b = NumberSchema().apply { minimum = min2 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.minimum).isEqualTo(expected)
        }

        fun maximumMeetProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ONE), // min(1, 10) = 1
            Arguments.of(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ONE), // min(10, 1) = 1
            Arguments.of(null, BigDecimal.TEN, BigDecimal.TEN), // min(null, 10) = 10
            Arguments.of(BigDecimal.ONE, null, BigDecimal.ONE), // min(1, null) = 1
            Arguments.of(null, null, null), // min(null, null) = null
        )

        @ParameterizedTest(name = "maximum: min({0}, {1}) = {2}")
        @MethodSource("maximumMeetProvider")
        fun shouldMeetMaximumConstraints(max1: BigDecimal?, max2: BigDecimal?, expected: BigDecimal?) {
            val source = NumberSchema().apply { specVersion = SpecVersion.V30 }
            val a = NumberSchema().apply { maximum = max1 }
            val b = NumberSchema().apply { maximum = max2 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.maximum).isEqualTo(expected)
        }

        fun minLengthMeetProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(1, 10, 10), // max(1, 10) = 10
            Arguments.of(10, 1, 10), // max(10, 1) = 10
            Arguments.of(0, 10, 10), // max(0, 10) = 10 - using 0 instead of null
            Arguments.of(1, 0, 1), // max(1, 0) = 1
        )

        @ParameterizedTest(name = "minLength: max({0}, {1}) = {2}")
        @MethodSource("minLengthMeetProvider")
        fun shouldMeetMinLengthConstraints(len1: Int, len2: Int, expected: Int) {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { minLength = len1 }
            val b = StringSchema().apply { minLength = len2 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.minLength).isEqualTo(expected)
        }

        fun maxLengthMeetProvider(): Stream<Arguments> = Stream.of(
            Arguments.of(1, 10, 1), // min(1, 10) = 1
            Arguments.of(10, 1, 1), // min(10, 1) = 1
            Arguments.of(100, 10, 10), // min(100, 10) = 10
            Arguments.of(1, 100, 1), // min(1, 100) = 1
        )

        @ParameterizedTest(name = "maxLength: min({0}, {1}) = {2}")
        @MethodSource("maxLengthMeetProvider")
        fun shouldMeetMaxLengthConstraints(len1: Int, len2: Int, expected: Int) {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { maxLength = len1 }
            val b = StringSchema().apply { maxLength = len2 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.maxLength).isEqualTo(expected)
        }

        @Test
        @DisplayName("should meet minItems/maxItems constraints")
        fun shouldMeetMinMaxItemsConstraints() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V30 }
            val a = ArraySchema().apply { minItems = 2; maxItems = 100 }
            val b = ArraySchema().apply { minItems = 5; maxItems = 50 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.minItems).isEqualTo(5)
            assertThat(merged.maxItems).isEqualTo(50)
        }

        @Test
        @DisplayName("should meet minProperties/maxProperties constraints")
        fun shouldMeetMinMaxPropertiesConstraints() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply { minProperties = 1; maxProperties = 20 }
            val b = ObjectSchema().apply { minProperties = 3; maxProperties = 10 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.minProperties).isEqualTo(3)
            assertThat(merged.maxProperties).isEqualTo(10)
        }

        @Test
        @DisplayName("should meet minContains/maxContains constraints")
        fun shouldMeetMinMaxContainsConstraints() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V31 }
            val a = ArraySchema().apply { minContains = 1; maxContains = 10 }
            val b = ArraySchema().apply { minContains = 3; maxContains = 5 }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.minContains).isEqualTo(3)
            assertThat(merged.maxContains).isEqualTo(5)
        }

        @Test
        @DisplayName("should accumulate exclusive bounds for OAS 3.0")
        fun shouldAccumulateExclusiveBoundsOas30() {
            val source = NumberSchema().apply { specVersion = SpecVersion.V30 }
            val a = NumberSchema().apply { maximum = 10.toBigDecimal(); exclusiveMaximum = true }
            val b = NumberSchema().apply { minimum = 1.toBigDecimal(); exclusiveMinimum = true }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.exclusiveMaximum).isTrue()
            assertThat(merged.exclusiveMinimum).isTrue()
        }

        @Test
        @DisplayName("should meet exclusive values for OAS 3.1")
        fun shouldMeetExclusiveValuesOas31() {
            val source = NumberSchema().apply { specVersion = SpecVersion.V31 }
            val a = NumberSchema().apply {
                exclusiveMaximumValue = 100.toBigDecimal()
                exclusiveMinimumValue = 10.toBigDecimal()
            }
            val b = NumberSchema().apply {
                exclusiveMaximumValue = 50.toBigDecimal()
                exclusiveMinimumValue = 20.toBigDecimal()
            }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.exclusiveMaximumValue).isEqualTo(50.toBigDecimal())
            assertThat(merged.exclusiveMinimumValue).isEqualTo(20.toBigDecimal())
        }
    }

    @Nested
    @DisplayName("merge() - Enum Intersection")
    inner class MergeEnumTests {

        @Test
        @DisplayName("should intersect enum values")
        fun shouldIntersectEnumValues() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { enum = listOf("a", "b", "c") }
            val b = StringSchema().apply { enum = listOf("b", "c", "d") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.enum).containsExactlyInAnyOrder("b", "c")
        }

        @Test
        @DisplayName("should return single value for overlapping enums")
        fun shouldReturnSingleValueForOverlappingEnums() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { enum = listOf("active", "inactive", "pending") }
            val b = StringSchema().apply { enum = listOf("active", "archived") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.enum).containsExactly("active")
        }

        @Test
        @DisplayName("should return null for disjoint enums")
        fun shouldReturnNullForDisjointEnums() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { enum = listOf("x", "y") }
            val b = StringSchema().apply { enum = listOf("a", "b") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.enum).isNull()
        }

        @Test
        @DisplayName("should use first enum when second has no enum")
        fun shouldUseFirstEnumWhenSecondHasNoEnum() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { enum = listOf("x", "y") }
            val b = StringSchema()

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.enum).containsExactlyInAnyOrder("x", "y")
        }
    }

    @Nested
    @DisplayName("merge() - Type Intersection")
    inner class MergeTypeTests {

        @Test
        @DisplayName("should intersect OAS 3.1 types")
        fun shouldIntersectOas31Types() {
            val source = JsonSchema().apply {
                specVersion = SpecVersion.V31
                types = setOf("string", "null")
            }
            val a = JsonSchema().apply {
                specVersion = SpecVersion.V31
                types = setOf("string", "integer")
            }
            val b = JsonSchema().apply {
                specVersion = SpecVersion.V31
                types = setOf("string")
            }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as JsonSchema

            assertThat(merged.types).containsExactly("string")
        }

        @Test
        @DisplayName("should handle OAS 3.0 type assignment")
        fun shouldHandleOas30TypeAssignment() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { type = "string" }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)

            assertThat(merged.type).isEqualTo("string")
        }

        @Test
        @DisplayName("should preserve types from ComposedSchema source")
        fun shouldPreserveTypesFromComposedSchemaSource() {
            val source = ComposedSchema().apply {
                specVersion = SpecVersion.V31
                types = setOf("object")
            }
            val additional = ObjectSchema().apply { addProperty("id", StringSchema()) }

            val merged = merger.merge(source, listOf(additional), 0, mutableSetOf(), ::resolver)

            assertThat((merged as? JsonSchema)?.types).containsExactly("object")
        }
    }

    @Nested
    @DisplayName("merge() - Nullable")
    inner class MergeNullableTests {

        @Test
        @DisplayName("should AND nullable across inputs (all true)")
        fun shouldAndNullableAllTrue() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30; nullable = true }
            val a = StringSchema().apply { nullable = true }
            val b = StringSchema().apply { nullable = true }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.nullable).isTrue()
        }

        @Test
        @DisplayName("should AND nullable across inputs (one false)")
        fun shouldAndNullableOneFalse() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30; nullable = true }
            val a = StringSchema().apply { nullable = true }
            val b = StringSchema().apply { nullable = false }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.nullable == true).isFalse()
        }

        @Test
        @DisplayName("should AND nullable across inputs (source false)")
        fun shouldAndNullableSourceFalse() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30; nullable = false }
            val a = StringSchema().apply { nullable = true }
            val b = StringSchema().apply { nullable = true }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.nullable == true).isFalse()
        }
    }

    @Nested
    @DisplayName("merge() - Array Schema")
    inner class MergeArrayTests {

        @Test
        @DisplayName("should create allOf for conflicting array items")
        fun shouldCreateAllOfForConflictingArrayItems() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V30 }
            val a = ArraySchema().apply { items = StringSchema() }
            val b = ArraySchema().apply { items = NumberSchema() }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as ArraySchema
            val items = merged.items as ComposedSchema

            assertThat(items.allOf).hasSize(2)
            assertThat(items.allOf[0]).isInstanceOf(StringSchema::class.java)
            assertThat(items.allOf[1]).isInstanceOf(NumberSchema::class.java)
        }

        @Test
        @DisplayName("should preserve equivalent array items without allOf")
        fun shouldPreserveEquivalentArrayItemsWithoutAllOf() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V30 }
            val a = ArraySchema().apply { items = StringSchema().apply { minLength = 1 } }
            val b = ArraySchema().apply { items = StringSchema().apply { minLength = 1 } }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as ArraySchema

            assertThat(merged.items).isInstanceOf(StringSchema::class.java)
            assertThat(merged.items).isNotInstanceOf(ComposedSchema::class.java)
        }

        @Test
        @DisplayName("should OR uniqueItems constraint")
        fun shouldOrUniqueItemsConstraint() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V30 }
            val a = ArraySchema().apply { items = StringSchema(); uniqueItems = false }
            val b = ArraySchema().apply { items = StringSchema(); uniqueItems = true }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as ArraySchema

            assertThat(merged.uniqueItems).isTrue()
        }

        @Test
        @DisplayName("should copy source items when input has no items")
        fun shouldCopySourceItemsWhenInputHasNoItems() {
            val source = ArraySchema().apply {
                specVersion = SpecVersion.V30
                items = StringSchema().apply { minLength = 5 }
            }
            val a = ArraySchema().apply { minItems = 1 }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver) as ArraySchema

            assertThat((merged.items as StringSchema).minLength).isEqualTo(5)
        }
    }

    @Nested
    @DisplayName("merge() - Map/AdditionalProperties")
    inner class MergeMapTests {

        @Test
        @DisplayName("should use false as most restrictive for additionalProperties")
        fun shouldUseFalseAsMostRestrictive() {
            val source = MapSchema().apply { specVersion = SpecVersion.V30 }
            val a = MapSchema().apply { additionalProperties = StringSchema() }
            val b = MapSchema().apply { additionalProperties = false }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as MapSchema

            assertThat(merged.additionalProperties).isEqualTo(false)
        }

        @Test
        @DisplayName("should create allOf for conflicting additionalProperties schemas")
        fun shouldCreateAllOfForConflictingAdditionalPropertiesSchemas() {
            val source = MapSchema().apply { specVersion = SpecVersion.V30 }
            val a = MapSchema().apply { additionalProperties = StringSchema() }
            val b = MapSchema().apply { additionalProperties = NumberSchema() }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as MapSchema
            val ap = merged.additionalProperties as ComposedSchema

            assertThat(ap.allOf).hasSize(2)
        }

        @Test
        @DisplayName("should preserve schema over true for additionalProperties")
        fun shouldPreserveSchemaOverTrueForAdditionalProperties() {
            val source = MapSchema().apply { specVersion = SpecVersion.V30 }
            val a = MapSchema().apply { additionalProperties = true }
            val b = MapSchema().apply { additionalProperties = StringSchema() }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as MapSchema

            assertThat(merged.additionalProperties).isInstanceOf(StringSchema::class.java)
        }

        @Test
        @DisplayName("should preserve existing schema when incoming is true")
        fun shouldPreserveExistingSchemaWhenIncomingIsTrue() {
            val source = MapSchema().apply { specVersion = SpecVersion.V30 }
            val a = MapSchema().apply { additionalProperties = NumberSchema() }
            val b = MapSchema().apply { additionalProperties = true }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver) as MapSchema

            assertThat(merged.additionalProperties).isInstanceOf(NumberSchema::class.java)
        }

        @Test
        @DisplayName("should copy source additionalProperties")
        fun shouldCopySourceAdditionalProperties() {
            val source = MapSchema().apply {
                specVersion = SpecVersion.V30
                additionalProperties = StringSchema().apply { maxLength = 100 }
            }
            val a = MapSchema()

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver) as MapSchema

            assertThat(merged.additionalProperties).isInstanceOf(StringSchema::class.java)
        }
    }

    @Nested
    @DisplayName("merge() - Object Properties")
    inner class MergeObjectPropertiesTests {

        @Test
        @DisplayName("should merge properties from multiple schemas")
        fun shouldMergePropertiesFromMultipleSchemas() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply {
                addProperty("id", StringSchema())
                addProperty("age", NumberSchema())
            }
            val b = ObjectSchema().apply {
                addProperty("name", StringSchema())
            }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties?.keys).containsExactlyInAnyOrder("id", "age", "name")
        }

        @Test
        @DisplayName("should create allOf for conflicting properties")
        fun shouldCreateAllOfForConflictingProperties() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply { addProperty("id", StringSchema()) }
            val b = ObjectSchema().apply { addProperty("id", NumberSchema()) }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)
            val idProp = merged.properties?.get("id") as ComposedSchema

            assertThat(idProp.allOf).hasSize(2)
        }

        @Test
        @DisplayName("should union required fields")
        fun shouldUnionRequiredFields() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply { required = listOf("id", "name") }
            val b = ObjectSchema().apply { required = listOf("name", "email") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.required).containsExactlyInAnyOrder("id", "name", "email")
        }

        @Test
        @DisplayName("should copy source properties before merging")
        fun shouldCopySourcePropertiesBeforeMerging() {
            val source = ObjectSchema().apply {
                specVersion = SpecVersion.V30
                addProperty("base", StringSchema().apply { minLength = 1 })
            }
            val a = ObjectSchema().apply { addProperty("extra", NumberSchema()) }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties?.keys).containsExactlyInAnyOrder("base", "extra")
        }

        @Test
        @DisplayName("should preserve equivalent properties without allOf")
        fun shouldPreserveEquivalentPropertiesWithoutAllOf() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply {
                addProperty("id", StringSchema().apply { minLength = 5; maxLength = 50 })
            }
            val b = ObjectSchema().apply {
                addProperty("id", StringSchema().apply { minLength = 5; maxLength = 50 })
            }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)
            val idProp = merged.properties?.get("id")

            assertThat(idProp).isInstanceOf(StringSchema::class.java)
            assertThat(idProp).isNotInstanceOf(ComposedSchema::class.java)
        }
    }

    @Nested
    @DisplayName("merge() - Source Property Preservation")
    inner class MergeSourcePreservationTests {

        @Test
        @DisplayName("should preserve source description")
        fun shouldPreserveSourceDescription() {
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                description = "Original description"
            }
            val a = StringSchema().apply { description = "Override description" }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)

            assertThat(merged.description).isEqualTo("Original description")
        }

        @Test
        @DisplayName("should preserve source format")
        fun shouldPreserveSourceFormat() {
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                format = "email"
            }
            val a = StringSchema().apply { format = "uuid" }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)

            assertThat(merged.format).isEqualTo("email")
        }

        @Test
        @DisplayName("should preserve source XML")
        fun shouldPreserveSourceXml() {
            val sourceXml = XML().apply { name = "item"; wrapped = true }
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                xml = sourceXml
            }
            val a = StringSchema()

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)

            assertThat(merged.xml?.name).isEqualTo("item")
            assertThat(merged.xml?.wrapped).isTrue()
        }

        @Test
        @DisplayName("should merge extensions additively")
        fun shouldMergeExtensionsAdditively() {
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                addExtension("x-source", "original")
            }
            val a = StringSchema().apply { addExtension("x-ext-a", "value-a") }
            val b = StringSchema().apply { addExtension("x-ext-b", "value-b") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.extensions).containsKeys("x-source", "x-ext-a", "x-ext-b")
        }

        @Test
        @DisplayName("should override extensions with last write wins")
        fun shouldOverrideExtensionsWithLastWriteWins() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { addExtension("x-shared", "first") }
            val b = StringSchema().apply { addExtension("x-shared", "second") }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.extensions?.get("x-shared")).isEqualTo("second")
        }
    }

    @Nested
    @DisplayName("merge() - ReadOnly/WriteOnly")
    inner class MergeReadWriteOnlyTests {

        @Test
        @DisplayName("should accumulate readOnly flag")
        fun shouldAccumulateReadOnlyFlag() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply {
                addProperty("auditLog", StringSchema().apply { readOnly = true })
            }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)
            val prop = merged.properties?.get("auditLog") as StringSchema

            assertThat(prop.readOnly).isTrue()
        }

        @Test
        @DisplayName("should accumulate writeOnly flag")
        fun shouldAccumulateWriteOnlyFlag() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val a = ObjectSchema().apply {
                addProperty("password", StringSchema().apply { writeOnly = true })
            }

            val merged = merger.merge(source, listOf(a), 0, mutableSetOf(), ::resolver)
            val prop = merged.properties?.get("password") as StringSchema

            assertThat(prop.writeOnly).isTrue()
        }
    }

    @Nested
    @DisplayName("merge() - First-Write-Wins Strategy")
    inner class MergeFirstWriteWinsTests {

        @Test
        @DisplayName("should use first format when source has none")
        fun shouldUseFirstFormatWhenSourceHasNone() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { format = "email" }
            val b = StringSchema().apply { format = "uuid" }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.format).isEqualTo("email")
        }

        @Test
        @DisplayName("should use first const that fits the type of the source")
        fun shouldUseFirstConstThatFitsSourceType() {
            val source = NumberSchema()
            val inputs = listOf("text", "7", "8").map { value -> Schema<Any>().apply { setConst(value) } }

            val merged = merger.merge(source, inputs, 0, mutableSetOf(), ::resolver)

            assertThat(merged.const).isEqualTo(BigDecimal(7))
        }

        @Test
        @DisplayName("should use first pattern when source has none")
        fun shouldUseFirstPatternWhenSourceHasNone() {
            val source = StringSchema().apply { specVersion = SpecVersion.V30 }
            val a = StringSchema().apply { pattern = "^[a-z]+$" }
            val b = StringSchema().apply { pattern = "^[0-9]+$" }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.pattern).isEqualTo("^[a-z]+$")
        }
    }

    @Nested
    @DisplayName("merge() - Ref Handling")
    inner class MergeRefHandlingTests {

        @Test
        @DisplayName("should skip already visited refs in schemasToMerge")
        fun shouldSkipAlreadyVisitedRefsInSchemasToMerge() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val visitedRef = Schema<String>().apply { `$ref` = "#/components/schemas/Visited" }
            val newSchema = ObjectSchema().apply { addProperty("name", StringSchema()) }

            val visitedRefs = mutableSetOf("#/components/schemas/Visited")
            val merged = merger.merge(source, listOf(visitedRef, newSchema), 0, visitedRefs, ::resolver)

            assertThat(merged.properties?.keys).containsExactly("name")
        }

        @Test
        @DisplayName("should track refs during merge to prevent cycles")
        fun shouldTrackRefsDuringMerge() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val ref1 = ObjectSchema().apply {
                `$ref` = "#/components/schemas/Schema1"
                addProperty("a", StringSchema())
            }
            val ref2 = ObjectSchema().apply {
                `$ref` = "#/components/schemas/Schema2"
                addProperty("b", StringSchema())
            }

            val visitedRefs = mutableSetOf<String>()
            val merged = merger.merge(source, listOf(ref1, ref2), 0, visitedRefs, ::resolver)

            assertThat(merged.properties?.keys).containsExactlyInAnyOrder("a", "b")
            assertThat(visitedRefs).contains(
                "#/components/schemas/Schema1",
                "#/components/schemas/Schema2"
            )
        }

        @Test
        @DisplayName("should stop merging when source ref is already visited")
        fun shouldStopMergingWhenSourceRefIsAlreadyVisited() {
            val source = ObjectSchema().apply {
                specVersion = SpecVersion.V30
                `$ref` = "#/components/schemas/Circular"
                addProperty("base", StringSchema())
            }
            val additional = ObjectSchema().apply { addProperty("extra", NumberSchema()) }

            val visitedRefs = mutableSetOf("#/components/schemas/Circular")
            val merged = merger.merge(source, listOf(additional), 0, visitedRefs, ::resolver)

            // When source ref is already visited, merge returns early with a copy of source
            // The copy preserves the structure but has no allOf/oneOf/anyOf
            // Since source had a property, the copy also has it
            assertThat(merged).isNotNull
        }
    }

    @Nested
    @DisplayName("merge() - Depth Limiting")
    inner class MergeDepthLimitingTests {

        @Test
        @DisplayName("should stop recursion at max depth")
        fun shouldStopRecursionAtMaxDepth() {
            val options = SchemaMergerOptions(maxMergedSchemaDepth = 2)
            val customMerger = SchemaMerger(options)

            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val nested = ObjectSchema().apply { addProperty("deep", StringSchema()) }

            // This should not stack overflow even with depth > limit
            val merged = customMerger.merge(source, listOf(nested), 100, mutableSetOf(), ::resolver)

            assertThat(merged).isNotNull
        }
    }

    @Nested
    @DisplayName("mergeWithSubSchemas()")
    inner class MergeWithSubSchemasTests {

        @Test
        @DisplayName("should return input schema when no subschemas present")
        fun shouldReturnInputSchemaWhenNoSubschemasPresent() {
            val schema = StringSchema().apply {
                specVersion = SpecVersion.V30
                minLength = 5
            }

            val result = merger.mergeWithSubSchemas(schema, 0, mutableSetOf(), ::resolver)

            assertThat(result).isSameAs(schema)
            assertThat(result.minLength).isEqualTo(5)
        }

        @Test
        @DisplayName("should merge allOf subschemas")
        fun shouldMergeAllOfSubschemas() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    ObjectSchema().apply { addProperty("id", StringSchema()) },
                    ObjectSchema().apply { addProperty("name", StringSchema()) }
                )
            }

            val result = merger.mergeWithSubSchemas(schema, 0, mutableSetOf(), ::resolver)

            assertThat(result.properties?.keys).containsExactlyInAnyOrder("id", "name")
        }

        @Test
        @DisplayName("should merge first oneOf with first anyOf")
        fun shouldMergeFirstOneOfWithFirstAnyOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    ObjectSchema().apply { addProperty("opt1", StringSchema()) },
                    ObjectSchema().apply { addProperty("opt2", StringSchema()) }
                )
                anyOf = listOf(
                    ObjectSchema().apply { addProperty("any1", NumberSchema()) }
                )
            }

            val result = merger.mergeWithSubSchemas(schema, 0, mutableSetOf(), ::resolver)

            // Should pick first from each
            assertThat(result.properties?.keys).containsExactlyInAnyOrder("opt1", "any1")
        }

        @Test
        @DisplayName("should skip visited refs in subschemas")
        fun shouldSkipVisitedRefsInSubschemas() {
            val refSchema = Schema<String>().apply { `$ref` = "#/components/schemas/Visited" }
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    refSchema,
                    ObjectSchema().apply { addProperty("new", StringSchema()) }
                )
            }

            val visitedRefs = mutableSetOf("#/components/schemas/Visited")
            val result = merger.mergeWithSubSchemas(schema, 0, visitedRefs, ::resolver)

            assertThat(result.properties?.keys).containsExactly("new")
        }

        @Test
        @DisplayName("should respect depth limit")
        fun shouldRespectDepthLimit() {
            val options = SchemaMergerOptions(maxMergedSchemaDepth = 1)
            val customMerger = SchemaMerger(options)

            val deepNested = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    ComposedSchema().apply {
                        allOf = listOf(ObjectSchema().apply { addProperty("deep", StringSchema()) })
                    }
                )
            }

            val result = customMerger.mergeWithSubSchemas(deepNested, 0, mutableSetOf(), ::resolver)

            // Should not throw, result should exist
            assertThat(result).isNotNull
        }
    }

    @Nested
    @DisplayName("getSchemaFlatCombinations()")
    inner class GetSchemaFlatCombinationsTests {

        @Test
        @DisplayName("should return single schema when no subschemas")
        fun shouldReturnSingleSchemaWhenNoSubschemas() {
            val schema = StringSchema().apply {
                specVersion = SpecVersion.V30
                minLength = 5
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(1)
            assertThat(combinations[0].minLength).isEqualTo(5)
        }

        @Test
        @DisplayName("should produce combinations for oneOf")
        fun shouldProduceCombinationsForOneOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 1 },
                    StringSchema().apply { minLength = 10 }
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(2)
            val minLengths = combinations.mapNotNull { it.minLength }.sorted()
            assertThat(minLengths).containsExactly(1, 10)
        }

        @Test
        @DisplayName("should produce combinations for anyOf")
        fun shouldProduceCombinationsForAnyOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                anyOf = listOf(
                    StringSchema().apply { format = "email" },
                    StringSchema().apply { format = "uuid" }
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(2)
            val formats = combinations.mapNotNull { it.format }.sorted()
            assertThat(formats).containsExactly("email", "uuid")
        }

        @Test
        @DisplayName("should produce cartesian product for oneOf and anyOf")
        fun shouldProduceCartesianProductForOneOfAndAnyOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 1 },
                    StringSchema().apply { minLength = 2 }
                )
                anyOf = listOf(
                    StringSchema().apply { maxLength = 10 },
                    StringSchema().apply { maxLength = 20 }
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            // 2 oneOf x 2 anyOf = 4 combinations
            assertThat(combinations).hasSize(4)
        }

        @Test
        @DisplayName("should include allOf with oneOf combinations")
        fun shouldIncludeAllOfWithOneOfCombinations() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(ObjectSchema().apply { addProperty("base", StringSchema()) })
                oneOf = listOf(
                    ObjectSchema().apply { addProperty("opt1", StringSchema()) },
                    ObjectSchema().apply { addProperty("opt2", StringSchema()) }
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(2)
        }

        @Test
        @DisplayName("should deduplicate equivalent schemas")
        fun shouldDeduplicateEquivalentSchemas() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 5 },
                    StringSchema().apply { minLength = 5 } // duplicate
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(1)
        }

        @Test
        @DisplayName("should handle OffsetDateTime examples without serialization errors")
        fun shouldHandleOffsetDateTimeExamplesWithoutSerializationErrors() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    ObjectSchema().apply {
                        addProperty("end_time", DateTimeSchema().example(OffsetDateTime.parse("2020-06-11T16:32:50-03:00")))
                    },
                    ObjectSchema().apply {
                        addProperty("end_time", DateTimeSchema().example(OffsetDateTime.parse("2020-06-11T16:32:50-03:00")))
                    },
                )
            }

            assertThatCode { merger.getSchemaFlatCombinations(schema) }
                .doesNotThrowAnyException()
        }

        @Test
        @DisplayName("should deduplicate schemas with equivalent OffsetDateTime examples")
        fun shouldDeduplicateSchemasWithEquivalentOffsetDateTimeExamples() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    ObjectSchema().apply {
                        addProperty("end_time", DateTimeSchema().example(OffsetDateTime.parse("2020-06-11T16:32:50-03:00")))
                    },
                    ObjectSchema().apply {
                        addProperty("end_time", DateTimeSchema().example(OffsetDateTime.parse("2020-06-11T16:32:50-03:00")))
                    },
                )
            }

            val combinations = merger.getSchemaFlatCombinations(schema)

            assertThat(combinations).hasSize(1)
        }

        @Test
        @DisplayName("should respect max depth limit")
        fun shouldRespectMaxDepthLimit() {
            val options = SchemaMergerOptions(maxMergedSchemaDepth = 1)
            val customMerger = SchemaMerger(options)

            val deepNested = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    ComposedSchema().apply {
                        specVersion = SpecVersion.V30
                        oneOf = listOf(StringSchema().apply { minLength = 100 })
                    }
                )
            }

            val combinations = customMerger.getSchemaFlatCombinations(deepNested)

            assertThat(combinations).isNotEmpty
        }

        @Test
        @DisplayName("should skip visited refs")
        fun shouldSkipVisitedRefs() {
            val refSchema = Schema<String>().apply { `$ref` = "#/components/schemas/Visited" }
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(refSchema, StringSchema().apply { minLength = 5 })
            }

            val visitedRefs = mutableSetOf("#/components/schemas/Visited")
            val combinations = merger.getSchemaFlatCombinations(schema, 0, visitedRefs)

            assertThat(combinations).hasSize(1)
            assertThat(combinations[0].minLength).isEqualTo(5)
        }
    }

    @Nested
    @DisplayName("getSchemaFlatCombinations() - Budget")
    inner class GetSchemaFlatCombinationsBudgetTests {

        private val testContext = ErrorContext.Operation("/test", "GET", "testOperation")

        @Test
        @DisplayName("should consume budget for simple schema")
        fun shouldConsumeBudgetForSimpleSchema() {
            val schema = StringSchema().apply { specVersion = SpecVersion.V30 }
            val budget = CombinationBudget(100, testContext)

            merger.getSchemaFlatCombinations(schema, 0, mutableSetOf(), budget)

            assertThat(budget.combinationsUsed).isEqualTo(1)
        }

        @Test
        @DisplayName("should consume budget for oneOf combinations")
        fun shouldConsumeBudgetForOneOfCombinations() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 1 },
                    StringSchema().apply { minLength = 2 },
                    StringSchema().apply { minLength = 3 }
                )
            }
            val budget = CombinationBudget(100, testContext)

            val combinations = merger.getSchemaFlatCombinations(schema, 0, mutableSetOf(), budget)

            assertThat(combinations).hasSize(3)
            assertThat(budget.combinationsUsed).isGreaterThanOrEqualTo(3)
        }

        @Test
        @DisplayName("should throw BudgetExceededException when limit exceeded")
        fun shouldThrowBudgetExceededExceptionWhenLimitExceeded() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = (1..10).map { StringSchema().apply { minLength = it } }
            }
            val budget = CombinationBudget(5, testContext)

            assertThatThrownBy { merger.getSchemaFlatCombinations(schema, 0, mutableSetOf(), budget) }
                .isInstanceOf(BudgetExceededException::class.java)
        }
    }

    @Nested
    @DisplayName("getOneOfAnyOfCombinations()")
    inner class GetOneOfAnyOfCombinationsTests {

        @Test
        @DisplayName("should return each oneOf as single-element list")
        fun shouldReturnEachOneOfAsSingleElementList() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 1 },
                    StringSchema().apply { minLength = 2 },
                    StringSchema().apply { minLength = 3 }
                )
            }

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf())

            assertThat(combinations).hasSize(3)
            combinations.forEach { assertThat(it).hasSize(1) }
        }

        @Test
        @DisplayName("should return each anyOf as single-element list when no oneOf")
        fun shouldReturnEachAnyOfAsSingleElementListWhenNoOneOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                anyOf = listOf(
                    StringSchema().apply { format = "email" },
                    StringSchema().apply { format = "uuid" }
                )
            }

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf())

            assertThat(combinations).hasSize(2)
            combinations.forEach { assertThat(it).hasSize(1) }
        }

        @Test
        @DisplayName("should produce pairs for both oneOf and anyOf")
        fun shouldProducePairsForBothOneOfAndAnyOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    StringSchema().apply { minLength = 1 },
                    StringSchema().apply { minLength = 2 }
                )
                anyOf = listOf(
                    StringSchema().apply { maxLength = 10 },
                    StringSchema().apply { maxLength = 20 }
                )
            }

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf())

            // 2 anyOf x 2 oneOf = 4 pairs
            assertThat(combinations).hasSize(4)
            combinations.forEach { assertThat(it).hasSize(2) }
        }

        @Test
        @DisplayName("should return empty list as single element when no oneOf or anyOf")
        fun shouldReturnEmptyListAsSingleElementWhenNoOneOfOrAnyOf() {
            val schema = StringSchema().apply {
                specVersion = SpecVersion.V30
                minLength = 5
            }

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf())

            assertThat(combinations).hasSize(1)
            assertThat(combinations[0]).isEmpty()
        }

        @Test
        @DisplayName("should skip visited refs in oneOf")
        fun shouldSkipVisitedRefsInOneOf() {
            val refSchema = Schema<String>().apply { `$ref` = "#/components/schemas/Visited" }
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(refSchema, StringSchema().apply { minLength = 5 })
            }

            val visitedRefs = mutableSetOf("#/components/schemas/Visited")
            val combinations = merger.getOneOfAnyOfCombinations(schema, visitedRefs)

            assertThat(combinations).hasSize(1)
            assertThat(combinations[0]).hasSize(1)
        }

        @Test
        @DisplayName("should skip visited refs in anyOf")
        fun shouldSkipVisitedRefsInAnyOf() {
            val refSchema = Schema<String>().apply { `$ref` = "#/components/schemas/Visited" }
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                anyOf = listOf(refSchema, StringSchema().apply { format = "email" })
            }

            val visitedRefs = mutableSetOf("#/components/schemas/Visited")
            val combinations = merger.getOneOfAnyOfCombinations(schema, visitedRefs)

            assertThat(combinations).hasSize(1)
            assertThat(combinations[0]).hasSize(1)
        }

        @Test
        @DisplayName("should return empty when all oneOf refs are visited")
        fun shouldReturnEmptyWhenAllOneOfRefsAreVisited() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(
                    Schema<String>().apply { `$ref` = "#/components/schemas/Ref1" },
                    Schema<String>().apply { `$ref` = "#/components/schemas/Ref2" }
                )
            }

            val visitedRefs = mutableSetOf(
                "#/components/schemas/Ref1",
                "#/components/schemas/Ref2"
            )
            val combinations = merger.getOneOfAnyOfCombinations(schema, visitedRefs)

            assertThat(combinations).isEmpty()
        }

        @Test
        @DisplayName("should list every oneOf branch of an anyOf branch before the next anyOf branch")
        fun shouldKeepAnyOfMajorOrder() {
            val (one, two) = List(2) { index -> StringSchema().minLength(index) }
            val (a, b) = List(2) { index -> StringSchema().maxLength(index) }
            val schema = ComposedSchema().oneOf(listOf(one, two)).anyOf(listOf(a, b))

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf())

            assertThat(combinations).containsExactly(listOf(a, one), listOf(a, two), listOf(b, one), listOf(b, two))
        }

        @Test
        @DisplayName("should return one empty combination when all anyOf refs are visited and there is no oneOf")
        fun shouldReturnEmptyCombinationWhenAllAnyOfRefsAreVisited() {
            val visited = "#/components/schemas/Visited"
            val schema = ComposedSchema().anyOf(listOf(Schema<Any>().`$ref`(visited)))

            val combinations = merger.getOneOfAnyOfCombinations(schema, mutableSetOf(visited))

            assertThat(combinations).containsExactly(emptyList())
        }
    }

    @Nested
    @DisplayName("Real-World Scenarios")
    inner class RealWorldScenarioTests {

        @Test
        @DisplayName("should merge Entity with Timestamped mixin")
        fun shouldMergeEntityWithTimestampedMixin() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val baseEntity = ObjectSchema().apply {
                addProperty("id", StringSchema())
                addProperty("name", StringSchema().apply { minLength = 1; maxLength = 100 })
                required = listOf("id", "name")
            }
            val timestamped = ObjectSchema().apply {
                addProperty("createdAt", StringSchema().apply { format = "date-time" })
                addProperty("updatedAt", StringSchema().apply { format = "date-time" })
                required = listOf("createdAt")
            }

            val merged = merger.merge(source, listOf(baseEntity, timestamped), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties?.keys)
                .containsExactlyInAnyOrder("id", "name", "createdAt", "updatedAt")
            assertThat(merged.required).containsExactlyInAnyOrder("id", "name", "createdAt")
            val nameProp = merged.properties?.get("name") as StringSchema
            assertThat(nameProp.minLength).isEqualTo(1)
            assertThat(nameProp.maxLength).isEqualTo(100)
        }

        @Test
        @DisplayName("should merge Product with nested array items")
        fun shouldMergeProductWithNestedArrayItems() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val productBase = ObjectSchema().apply {
                addProperty("id", StringSchema())
                addProperty("items", ArraySchema().apply {
                    items = ObjectSchema().apply {
                        addProperty("sku", StringSchema())
                        addProperty("price", NumberSchema().apply { minimum = 0.toBigDecimal() })
                    }
                    minItems = 1
                })
                required = listOf("id", "items")
            }
            val productExtended = ObjectSchema().apply {
                addProperty("items", ArraySchema().apply {
                    items = ObjectSchema().apply {
                        addProperty("quantity", NumberSchema().apply {
                            minimum = 1.toBigDecimal()
                            maximum = 999.toBigDecimal()
                        })
                    }
                    maxItems = 100
                })
            }

            val merged = merger.merge(source, listOf(productBase, productExtended), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties?.keys).containsExactlyInAnyOrder("id", "items")
            val itemsProp = merged.properties?.get("items")
            assertThat(itemsProp).isInstanceOf(ComposedSchema::class.java)
            assertThat(merged.required).containsExactly("id", "items")
        }

        @Test
        @DisplayName("should merge discriminated Payment union")
        fun shouldMergeDiscriminatedPaymentUnion() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val basePayment = ObjectSchema().apply {
                addProperty("type", StringSchema().apply { minLength = 1 })
                addProperty("verified", Schema<Boolean>().apply { type = "boolean" })
                required = listOf("type")
            }
            val creditCard = ObjectSchema().apply {
                addProperty("type", StringSchema().apply { enum = listOf("credit_card"); maxLength = 50 })
                addProperty("cardNumber", StringSchema().apply { pattern = "^[0-9]{16}$" })
                addProperty("cvv", StringSchema().apply { minLength = 3; maxLength = 4 })
                required = listOf("type", "cardNumber", "cvv")
            }

            val merged = merger.merge(source, listOf(basePayment, creditCard), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties?.keys)
                .containsExactlyInAnyOrder("type", "verified", "cardNumber", "cvv")
            assertThat(merged.required)
                .containsExactlyInAnyOrder("type", "cardNumber", "cvv")
            val typeProp = merged.properties?.get("type")
            assertThat(typeProp).isInstanceOf(ComposedSchema::class.java)
        }

        @Test
        @DisplayName("should handle tags array with uniqueness constraint")
        fun shouldHandleTagsArrayWithUniquenessConstraint() {
            val source = ArraySchema().apply { specVersion = SpecVersion.V30 }
            val tagsBase = ArraySchema().apply {
                items = StringSchema()
                minItems = 1
            }
            val tagsUnique = ArraySchema().apply {
                items = StringSchema()
                uniqueItems = true
                maxItems = 20
            }

            val merged = merger.merge(source, listOf(tagsBase, tagsUnique), 0, mutableSetOf(), ::resolver) as ArraySchema

            assertThat(merged.uniqueItems).isTrue()
            assertThat(merged.minItems).isEqualTo(1)
            assertThat(merged.maxItems).isEqualTo(20)
            assertThat(merged.items).isInstanceOf(StringSchema::class.java)
        }

        @Test
        @DisplayName("should preserve array items for allOf ref with inline metadata")
        fun shouldPreserveArrayItemsForAllOfRefWithInlineMetadata() {
            val source = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    Schema<Any>().apply { `$ref` = "#/components/schemas/RotationContactIdList" },
                    Schema<Any>().apply { description = "Inline docs-only schema member" },
                )
            }
            val resolved = mapOf(
                "#/components/schemas/RotationContactIdList" to ArraySchema().apply {
                    specVersion = SpecVersion.V30
                    items = StringSchema().apply { minLength = 1 }
                    minItems = 1
                    maxItems = 30
                }
            )

            val merged = merger.mergeWithSubSchemas(source, 0, mutableSetOf()) { schema ->
                schema.`$ref`?.let { ref -> resolved[ref] } ?: schema
            }

            assertThat(merged.type).isEqualTo("array")
            assertThat(merged.items).isInstanceOf(StringSchema::class.java)
            assertThat((merged.items as StringSchema).minLength).isEqualTo(1)
            assertThat(merged.minItems).isEqualTo(1)
            assertThat(merged.maxItems).isEqualTo(30)
        }

        @Test
        @DisplayName("should preserve array items when allOf ref member is skipped as visited")
        fun shouldPreserveArrayItemsWhenAllOfRefMemberIsSkippedAsVisited() {
            val source = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    Schema<Any>().apply { `$ref` = "#/components/schemas/RotationContactIdList" },
                    Schema<Any>().apply { description = "Inline docs-only schema member" },
                )
            }
            val resolved = mapOf(
                "#/components/schemas/RotationContactIdList" to ArraySchema().apply {
                    specVersion = SpecVersion.V30
                    items = StringSchema()
                }
            )
            val visitedRefs = mutableSetOf("#/components/schemas/RotationContactIdList")

            val merged = merger.mergeWithSubSchemas(source, 0, visitedRefs) { schema ->
                schema.`$ref`?.let { ref -> resolved[ref] } ?: schema
            }

            assertThat(merged.items).isInstanceOf(StringSchema::class.java)
        }
    }

    @Nested
    @DisplayName("Edge Cases")
    inner class EdgeCaseTests {

        @Test
        @DisplayName("should handle deep nesting with multiple allOf levels")
        fun shouldHandleDeepNestingWithMultipleAllOfLevels() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val level1 = ObjectSchema().apply { addProperty("a", StringSchema().apply { minLength = 1 }) }
            val level2 = ObjectSchema().apply { addProperty("a", StringSchema().apply { maxLength = 10 }) }
            val level3 = ObjectSchema().apply { addProperty("a", StringSchema().apply { pattern = "^[a-z]+$" }) }

            val merged = merger.merge(source, listOf(level1, level2, level3), 0, mutableSetOf(), ::resolver)
            val aProp = merged.properties?.get("a") as ComposedSchema

            assertThat(aProp.allOf).hasSize(2)
            assertThat(aProp.allOf[0]).isInstanceOf(ComposedSchema::class.java)
        }

        @Test
        @DisplayName("should handle conflicting readOnly and writeOnly on same property")
        fun shouldHandleConflictingReadOnlyAndWriteOnlyOnSameProperty() {
            val source = ObjectSchema().apply { specVersion = SpecVersion.V30 }
            val withReadOnly = ObjectSchema().apply {
                addProperty("field", StringSchema().apply { readOnly = true })
            }
            val withWriteOnly = ObjectSchema().apply {
                addProperty("field", StringSchema().apply { writeOnly = true })
            }

            val merged = merger.merge(source, listOf(withReadOnly, withWriteOnly), 0, mutableSetOf(), ::resolver)
            val fieldProp = merged.properties?.get("field") as ComposedSchema

            assertThat(fieldProp.allOf).hasSize(2)
            val hasReadOnly = fieldProp.allOf.any { (it as? StringSchema)?.readOnly == true }
            val hasWriteOnly = fieldProp.allOf.any { (it as? StringSchema)?.writeOnly == true }
            assertThat(hasReadOnly).isTrue()
            assertThat(hasWriteOnly).isTrue()
        }

        @Test
        @DisplayName("should merge with unsatisfiable numeric constraints")
        fun shouldMergeWithUnsatisfiableNumericConstraints() {
            val source = NumberSchema().apply { specVersion = SpecVersion.V30 }
            val lowRange = NumberSchema().apply { minimum = 1.toBigDecimal(); maximum = 10.toBigDecimal() }
            val highRange = NumberSchema().apply { minimum = 50.toBigDecimal(); maximum = 100.toBigDecimal() }

            val merged = merger.merge(source, listOf(lowRange, highRange), 0, mutableSetOf(), ::resolver)

            // Meet creates unsatisfiable: min=50, max=10
            assertThat(merged.minimum).isEqualTo(50.toBigDecimal())
            assertThat(merged.maximum).isEqualTo(10.toBigDecimal())
        }

        @Test
        @DisplayName("should handle empty schemas list")
        fun shouldHandleEmptySchemasListToMerge() {
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                minLength = 5
                description = "test description"
            }

            val merged = merger.merge(source, emptyList(), 0, mutableSetOf(), ::resolver)

            // When merging with empty list, should return a target based on source
            assertThat(merged.description).isEqualTo("test description")
            assertThat(merged).isNotNull
        }
    }

    @Nested
    @DisplayName("Union branch stripping and parent constraints")
    inner class UnionBranchTests {
        private val merger = SchemaMerger()

        @Test
        @DisplayName("withoutUnionBranches returns the same instance when nothing needs stripping")
        fun returnsSameInstanceWithoutUnions() {
            val schema = StringSchema().maxLength(5).allOf(listOf(StringSchema().minLength(1)))

            assertThat(merger.withoutUnionBranches(schema)).isSameAs(schema)
        }

        @Test
        @DisplayName("withoutUnionBranches removes multi-branch oneOf/anyOf and keeps the parent's own constraints")
        fun stripsTopLevelUnions() {
            val schema = StringSchema().maxLength(5)
                .oneOf(listOf(StringSchema().minLength(2), StringSchema().minLength(3)))
                .anyOf(listOf(StringSchema().pattern("a"), StringSchema().pattern("b")))

            val stripped = merger.withoutUnionBranches(schema)

            assertThat(stripped).isNotSameAs(schema)
            assertThat(stripped.oneOf).isNull()
            assertThat(stripped.anyOf).isNull()
            assertThat(stripped.maxLength).isEqualTo(5)
            assertThat(stripped.type).isEqualTo("string")
            assertThat(schema.oneOf).hasSize(2)
        }

        @Test
        @DisplayName("withoutUnionBranches keeps a single-branch oneOf (it is a conjunction)")
        fun keepsSingleBranch() {
            val schema = StringSchema().oneOf(listOf(StringSchema().minLength(2)))

            assertThat(merger.withoutUnionBranches(schema)).isSameAs(schema)
        }

        @Test
        @DisplayName("withoutUnionBranches strips unions inside allOf conjuncts and keeps untouched conjuncts by identity")
        fun stripsNestedUnionsInsideAllOf() {
            val plainConjunct = StringSchema().maxLength(9)
            val unionConjunct = StringSchema().anyOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2)))
            val schema = Schema<Any>().allOf(listOf(plainConjunct, unionConjunct))

            val stripped = merger.withoutUnionBranches(schema)

            assertThat(stripped).isNotSameAs(schema)
            assertThat(stripped.allOf).hasSize(2)
            assertThat(stripped.allOf[0]).isSameAs(plainConjunct)
            assertThat(stripped.allOf[1].anyOf).isNull()
            assertThat(unionConjunct.anyOf).hasSize(2)
        }

        @Test
        @DisplayName("merge keeps the parent's scalar constraints when flattening")
        fun mergeKeepsParentConstraints() {
            val source = StringSchema().maxLength(5).title("Name").deprecated(true)
            source.default = "abc"

            val merged = merger.merge(source, listOf(StringSchema().minLength(2)), 0, mutableSetOf()) { it }

            assertThat(merged.maxLength).isEqualTo(5)
            assertThat(merged.minLength).isEqualTo(2)
            assertThat(merged.title).isEqualTo("Name")
            assertThat(merged.deprecated).isTrue()
            assertThat(merged.default).isEqualTo("abc")
        }

        @Test
        @DisplayName("withoutUnionBranches strips repeated shared union schemas consistently across a DAG")
        fun stripsRepeatedSharedUnionInDag() {
            val sharedUnion = StringSchema().oneOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2)))
            val schema = Schema<Any>().allOf(listOf(sharedUnion, sharedUnion))

            val stripped = merger.withoutUnionBranches(schema)

            assertThat(stripped).isNotSameAs(schema)
            assertThat(stripped.allOf).hasSize(2)
            assertThat(stripped.allOf[0].oneOf).isNull()
            assertThat(stripped.allOf[1].oneOf).isNull()
            assertThat(stripped.allOf[0]).isSameAs(stripped.allOf[1])
        }

        @Test
        @DisplayName("withoutUnionBranches strips multi-branch axis while preserving singleton companion axis")
        fun stripsOnlyMultiBranchAxis() {
            val singletonAny = StringSchema().minLength(3)
            val schema = StringSchema()
                .oneOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2)))
                .anyOf(listOf(singletonAny))

            val stripped = merger.withoutUnionBranches(schema)

            assertThat(stripped.oneOf).isNull()
            assertThat(stripped.anyOf).hasSize(1)
        }

        @Test
        @DisplayName("mergeWithSubSchemas handles empty allOf alongside non-empty oneOf")
        fun handlesEmptyAllOfWithNonEmptyOneOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = emptyList()
                oneOf = listOf(StringSchema().minLength(4))
            }

            val merged = merger.mergeWithSubSchemas(schema, 0, mutableSetOf())

            assertThat(merged.minLength).isEqualTo(4)
        }

        @Test
        @DisplayName("getSchemaFlatCombinations charges the budget before materializing the Cartesian product")
        fun budgetIsChargedBeforeProduct() {
            val schema = Schema<Any>().oneOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2), StringSchema().minLength(3)))
            val budget = CombinationBudget(2, ErrorContext.Operation("/p", "GET", "op"))

            assertThatThrownBy { merger.getSchemaFlatCombinations(schema, 0, mutableSetOf(), budget) }
                .isInstanceOf(BudgetExceededException::class.java)
        }

        @Test
        @DisplayName("getSchemaFlatCombinations enforces budget before materializing large oneOf x anyOf outer product")
        fun budgetIsEnforcedBeforeLargeOuterUnionProduct() {
            val oneOfBranches = List(600) { idx -> StringSchema().minLength(idx + 1) }
            val anyOfBranches = List(600) { idx -> StringSchema().maxLength(idx + 1000) }
            val schema = Schema<Any>().oneOf(oneOfBranches).anyOf(anyOfBranches)
            val budget = CombinationBudget(1, ErrorContext.Operation("/p", "GET", "op"))

            assertThatThrownBy { merger.getSchemaFlatCombinations(schema, 0, mutableSetOf(), budget) }
                .isInstanceOf(BudgetExceededException::class.java)
        }

        @Test
        @DisplayName("withoutUnionBranches is order-independent across shared schemas near maxMergedSchemaDepth")
        fun withoutUnionBranchesIsOrderIndependentNearDepthCutoff() {
            val limitedMerger = SchemaMerger(SchemaMergerOptions(maxMergedSchemaDepth = 2))
            val union = StringSchema().oneOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2)))
            val common = Schema<Any>().allOf(listOf(union))
            val via = Schema<Any>().allOf(listOf(common))

            val viaFirst = limitedMerger.withoutUnionBranches(Schema<Any>().allOf(listOf(via, common)))
            val commonFirst = limitedMerger.withoutUnionBranches(Schema<Any>().allOf(listOf(common, via)))

            // Shallow `common` (depth 1 -> union at depth 2) is stripped in BOTH sibling orders
            assertThat(viaFirst.allOf[1].allOf[0].oneOf).isNull()
            assertThat(commonFirst.allOf[0].allOf[0].oneOf).isNull()
            // Deep `via -> common` (union at depth 3 > 2) behaves identically in BOTH sibling orders
            assertThat(viaFirst.allOf[0].allOf[0].allOf[0].oneOf)
                .isEqualTo(commonFirst.allOf[1].allOf[0].allOf[0].oneOf)
        }

        @Test
        @DisplayName("withoutUnionBranches strips multi-branch union inside singleton oneOf wrapper")
        fun withoutUnionBranchesStripsNestedUnionInsideSingletonWrapper() {
            val innerUnion = StringSchema().anyOf(listOf(StringSchema().maxLength(2), StringSchema().maxLength(10)))
            val wrapped = Schema<Any>().oneOf(listOf(innerUnion))

            val stripped = merger.withoutUnionBranches(wrapped)

            assertThat(stripped.oneOf).hasSize(1)
            assertThat(stripped.oneOf[0].anyOf).isNull()
        }

        @Test
        @DisplayName("getSchemaFlatCombinations preserves oneOf constraints when allOf is empty")
        fun flatCombinationsHandlesEmptyAllOfWithOneOf() {
            val schema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = emptyList()
                oneOf = listOf(StringSchema().minLength(5))
            }

            val flat = merger.getSchemaFlatCombinations(schema, 0, mutableSetOf())

            assertThat(flat).hasSize(1)
            assertThat(flat[0].minLength).isEqualTo(5)
        }

        @Test
        @DisplayName("merge combines multipleOf via LCM and merges exclusive bounds order-independently")
        fun mergeCombinesMultipleOfAndExclusiveBoundsOrderIndependently() {
            val strictGt10 = NumberSchema().minimum(BigDecimal.TEN).exclusiveMinimum(true).multipleOf(BigDecimal.valueOf(3))
            val looseGe0 = NumberSchema().minimum(BigDecimal.ZERO).exclusiveMinimum(false).multipleOf(BigDecimal.valueOf(2))

            val orderA = merger.merge(NumberSchema(), listOf(strictGt10, looseGe0), 0, mutableSetOf()) { it }
            val orderB = merger.merge(NumberSchema(), listOf(looseGe0, strictGt10), 0, mutableSetOf()) { it }

            assertThat(orderA.minimum).isEqualByComparingTo(BigDecimal.TEN)
            assertThat(orderA.exclusiveMinimum).isTrue()
            assertThat(orderA.multipleOf).isEqualByComparingTo(BigDecimal.valueOf(6))

            assertThat(orderB.minimum).isEqualByComparingTo(BigDecimal.TEN)
            assertThat(orderB.exclusiveMinimum).isTrue()
            assertThat(orderB.multipleOf).isEqualByComparingTo(BigDecimal.valueOf(6))
        }
    }

    @Nested
    @DisplayName("additionalProperties, Setter Safety, and Value-Equivalence in Merge")
    inner class AdditionalPropertiesAndMergeSafetyTests {

        @Test
        @DisplayName("withoutUnionBranches and getSchemaFlatCombinations preserve additionalProperties across all 4 states")
        fun shouldPreserveAllFourAdditionalPropertiesStates() {
            val apSchema = StringSchema().minLength(3)
            val states: List<Any?> = listOf(null, true, false, apSchema)

            for (state in states) {
                val withUnion = ObjectSchema().apply {
                    specVersion = SpecVersion.V30
                    additionalProperties = state
                    oneOf = listOf(
                        ObjectSchema().apply { addProperty("a", StringSchema()) },
                        ObjectSchema().apply { addProperty("b", NumberSchema()) },
                    )
                }

                val stripped = merger.withoutUnionBranches(withUnion)
                assertThat(stripped).isInstanceOf(ObjectSchema::class.java)
                assertThat(stripped.oneOf).isNull()
                if (state is Schema<*>) {
                    assertThat(stripped.additionalProperties).isSameAs(state)
                } else {
                    assertThat(stripped.additionalProperties).isEqualTo(state)
                }

                val flat = merger.getSchemaFlatCombinations(withUnion)
                assertThat(flat).hasSize(2)
                for (combo in flat) {
                    if (state is Schema<*>) {
                        assertThat(combo.additionalProperties).isSameAs(state)
                    } else {
                        assertThat(combo.additionalProperties).isEqualTo(state)
                    }
                }
            }
        }

        @Test
        @DisplayName("merge deduplicates equivalent additionalProperties schemas without redundant allOf")
        fun shouldDeduplicateEquivalentAdditionalPropertiesSchemas() {
            val source = MapSchema().apply { specVersion = SpecVersion.V30 }
            val a = MapSchema().apply { additionalProperties = StringSchema().minLength(2) }
            val b = MapSchema().apply { additionalProperties = StringSchema().minLength(2) }

            val merged = merger.merge(source, listOf(a, b), 0, mutableSetOf(), ::resolver)

            assertThat(merged.additionalProperties).isInstanceOf(StringSchema::class.java)
            assertThat(merged.additionalProperties).isNotInstanceOf(ComposedSchema::class.java)
        }

        @Test
        @DisplayName("merge preserves JsonSchema string example/default/const without coercing via types")
        fun shouldPreserveJsonSchemaValuesAndFlagsInMerge() {
            val source = JsonSchema().apply {
                specVersion = SpecVersion.V31
                example = "true"
                default = "false"
                setConst("true")
                types = linkedSetOf("boolean")
            }
            val inc = JsonSchema().apply {
                specVersion = SpecVersion.V31
                types = linkedSetOf("boolean", "null")
                description = "extra"
            }

            val merged = merger.merge(source, listOf(inc), 0, mutableSetOf(), ::resolver) as JsonSchema

            assertThat(merged.example).isEqualTo("true")
            assertThat(merged.default).isEqualTo("false")
            assertThat(merged.const).isEqualTo("true")
            assertThat(merged.types).containsExactly("boolean")
            assertThat(merged.exampleSetFlag).isTrue()
            assertThat(merged.defaultSetFlag).isTrue()

            val unsetSource = StringSchema().apply { specVersion = SpecVersion.V30 }
            val unsetMerged = merger.merge(unsetSource, listOf(StringSchema().minLength(2)), 0, mutableSetOf(), ::resolver)
            assertThat(unsetMerged.exampleSetFlag).isFalse()
            assertThat(unsetMerged.defaultSetFlag).isFalse()
        }

        @Test
        @DisplayName("merge preserves required names not present in properties")
        fun shouldPreserveRequiredNamesAbsentFromProperties() {
            val source = ObjectSchema().apply {
                specVersion = SpecVersion.V30
                addProperty("id", StringSchema())
            }
            val inc = ObjectSchema().apply {
                required = listOf("id", "externalOnly")
            }

            val merged = merger.merge(source, listOf(inc), 0, mutableSetOf(), ::resolver)

            assertThat(merged.properties.keys).containsExactly("id")
            assertThat(merged.required).containsExactly("externalOnly", "id")
        }

        @Test
        @DisplayName("merge intersects enums by value equivalence and keeps disjoint 3-way enums empty")
        fun shouldIntersectEnumsByValueEquivalenceAndStayEmptyWhenDisjoint() {
            val byteSource = ByteArraySchema().apply {
                specVersion = SpecVersion.V30
                enum = listOf(byteArrayOf(1, 2), byteArrayOf(3, 4))
            }
            val byteInc = ByteArraySchema().apply {
                specVersion = SpecVersion.V30
                enum = listOf(byteArrayOf(1, 2))
            }

            val byteMerged = merger.merge(byteSource, listOf(byteInc), 0, mutableSetOf(), ::resolver)
            assertThat(byteMerged.enum).hasSize(1)
            assertThat(byteMerged.enum[0] as ByteArray).containsExactly(1, 2)

            val mixedSource = Schema<Any>().apply {
                specVersion = SpecVersion.V30
                enum = listOf(1, "keep", "drop")
            }
            val mixedInc = Schema<Any>().apply {
                specVersion = SpecVersion.V30
                enum = listOf(1L, TextNode("keep"))
            }
            val mixedMerged = merger.merge(mixedSource, listOf(mixedInc), 0, mutableSetOf(), ::resolver)
            assertThat(mixedMerged.enum).containsExactly(1, "keep")

            val disjointSource = StringSchema().apply { specVersion = SpecVersion.V30; enum = listOf("a") }
            val disjointB = StringSchema().apply { enum = listOf("b") }
            val disjointC = StringSchema().apply { enum = listOf("c") }
            val disjointMerged = merger.merge(disjointSource, listOf(disjointB, disjointC), 0, mutableSetOf(), ::resolver)
            assertThat(disjointMerged.enum).isNull()
        }
    }

    @Nested
    @DisplayName("Shared DAG Performance, Memoization Soundness, and Cycle Safety")
    inner class DagPerformanceAndCycleSafetyTests {

        private fun buildDiamondRefRegistry(depth: Int): Map<String, Schema<*>> {
            val registry = LinkedHashMap<String, Schema<*>>()
            registry["#/components/schemas/Leaf"] = ObjectSchema().apply {
                specVersion = SpecVersion.V30
                addProperty("leaf", StringSchema().minLength(1))
                oneOf = listOf(StringSchema().minLength(2), StringSchema().minLength(3))
            }
            for (level in 1..depth) {
                val prevRef = if (level == 1) "#/components/schemas/Leaf" else "#/components/schemas/Node${level - 1}"
                val leftRef = "#/components/schemas/Left$level"
                val rightRef = "#/components/schemas/Right$level"
                registry[leftRef] = ComposedSchema().apply {
                    specVersion = SpecVersion.V30
                    allOf = listOf(
                        Schema<Any>().`$ref`(prevRef),
                        ObjectSchema().apply { addProperty("l$level", StringSchema()) },
                    )
                }
                registry[rightRef] = ComposedSchema().apply {
                    specVersion = SpecVersion.V30
                    allOf = listOf(
                        Schema<Any>().`$ref`(prevRef),
                        ObjectSchema().apply { addProperty("r$level", StringSchema()) },
                    )
                }
                registry["#/components/schemas/Node$level"] = ComposedSchema().apply {
                    specVersion = SpecVersion.V30
                    allOf = listOf(
                        Schema<Any>().`$ref`(leftRef),
                        Schema<Any>().`$ref`(rightRef),
                    )
                }
            }
            return registry
        }

        @Test
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        @DisplayName("should handle 25-level shared ref diamond DAG in linear time across withoutUnionBranches, merge, and getSchemaFlatCombinations")
        fun shouldHandleDeepRefDiamondDagLinearly() {
            val depth = 25
            val registry = buildDiamondRefRegistry(depth)
            val root = registry.getValue("#/components/schemas/Node$depth")
            val refResolveCalls = AtomicInteger(0)
            val totalResolveCalls = AtomicInteger(0)
            val resolve: (Schema<*>) -> Schema<*> = { schema ->
                totalResolveCalls.incrementAndGet()
                val ref = schema.`$ref`
                if (ref != null) {
                    refResolveCalls.incrementAndGet()
                    registry[ref] ?: schema
                } else {
                    schema
                }
            }

            // 1. withoutUnionBranches on 25-level diamond: linear $ref resolution (vs 2^25 = 33.5M)
            val stripped = merger.withoutUnionBranches(root, resolve)
            assertThat(refResolveCalls.get()).isLessThanOrEqualTo(depth * 10)

            // 2. mergeWithSubSchemas on 25-level diamond: strictly linear $ref resolution (8 * depth = 200 vs 2^25)
            val deepMerger = SchemaMerger(SchemaMergerOptions(maxMergedSchemaDepth = 80))
            refResolveCalls.set(0)
            totalResolveCalls.set(0)
            val merged = deepMerger.mergeWithSubSchemas(root, 0, mutableSetOf(), resolve)
            assertThat(refResolveCalls.get()).isLessThanOrEqualTo(depth * 10)
            assertThat(totalResolveCalls.get()).isLessThan(5_000)
            assertThat(merged.properties.keys).contains("leaf", "l1", "r1", "l$depth", "r$depth")

            // 3. getSchemaFlatCombinations on stripped inline shared DAG (post-withoutUnionBranches!)
            refResolveCalls.set(0)
            totalResolveCalls.set(0)
            val flat = deepMerger.getSchemaFlatCombinations(stripped, 0, mutableSetOf(), null, resolve)
            assertThat(flat).hasSize(1)
            assertThat(refResolveCalls.get()).isLessThanOrEqualTo(depth * 10)
            assertThat(totalResolveCalls.get()).isLessThan(5_000)
            assertThat(flat[0].properties.keys).contains("leaf", "l1", "r1", "l$depth", "r$depth")
        }

        @Test
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        @DisplayName("pickFromBothOneOfAndAnyOf handles 25-level shared DAG and cyclic schemas without explosion or StackOverflowError")
        fun pickFromBothOneOfAndAnyOfHandlesSharedDagAndCycles() {
            // 25-level shared diamond DAG in both oneOf and anyOf
            fun buildDag(tag: String): Schema<*> {
                var cur: Schema<*> = ObjectSchema().apply { addProperty(tag, StringSchema()) }
                repeat(25) {
                    val next = ObjectSchema()
                    next.properties = linkedMapOf("a" to cur, "b" to cur)
                    cur = next
                }
                return cur
            }

            val dagShared = buildDag("shared")
            val dagDiff = buildDag("diff")
            val dagSchema = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(dagShared, dagDiff)
                anyOf = listOf(dagShared)
            }
            val mergedDag = merger.mergeWithSubSchemas(dagSchema, 0, mutableSetOf(), ::resolver)
            assertThat(mergedDag.properties).containsKeys("a", "b")

            // Cyclic schema inside both oneOf and anyOf (previously threw StackOverflowError in HashSet.add!)
            val cyclic = ObjectSchema().apply { addProperty("tag", StringSchema()) }
            cyclic.properties["self"] = cyclic
            val cyclicUnion = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(cyclic)
                anyOf = listOf(cyclic)
            }
            val mergedCyclic = merger.mergeWithSubSchemas(cyclicUnion, 0, mutableSetOf(), ::resolver)
            assertThat(mergedCyclic.properties).containsKeys("tag", "self")
        }

        @Test
        @DisplayName("pickFromBothOneOfAndAnyOf preserves exact selection semantics for overlap, symmetric diff, equal sets, and visited refs")
        fun pickFromBothOneOfAndAnyOfPreservesExactSemantics() {
            val sA = ObjectSchema().apply { addProperty("a", StringSchema()) }
            val sB = ObjectSchema().apply { addProperty("b", StringSchema()) }
            val sC = ObjectSchema().apply { addProperty("c", StringSchema()) }

            // anyOf-only symmetric diff: oneOf=[B], anyOf=[B, C] -> picks [C, B]
            val anyOfDiff = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(sB)
                anyOf = listOf(sB, sC)
            }
            val anyOfDiffMerged = merger.mergeWithSubSchemas(anyOfDiff, 0, mutableSetOf(), ::resolver)
            assertThat(anyOfDiffMerged.properties.keys).containsExactlyInAnyOrder("b", "c")

            // Equal sets: oneOf=[A, B, C], anyOf=[C, B, A] -> picks first two from oneOf order: [A, B]
            val equalSets = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(sA, sB, sC)
                anyOf = listOf(sC, sB, sA)
            }
            val equalMerged = merger.mergeWithSubSchemas(equalSets, 0, mutableSetOf(), ::resolver)
            assertThat(equalMerged.properties.keys).containsExactlyInAnyOrder("a", "b")

            // All oneOf refs visited, anyOf still has unvisited -> picks first unvisited anyOf
            val visitedOneOf = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(Schema<Any>().`$ref`("#/components/schemas/Visited"))
                anyOf = listOf(sC)
            }
            val onlyAnyOfMerged = merger.mergeWithSubSchemas(
                visitedOneOf,
                0,
                mutableSetOf("#/components/schemas/Visited"),
                ::resolver,
            )
            assertThat(onlyAnyOfMerged.properties.keys).containsExactly("c")

            // All anyOf refs visited, oneOf still has unvisited -> picks first unvisited oneOf
            val visitedAnyOf = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(sA)
                anyOf = listOf(Schema<Any>().`$ref`("#/components/schemas/Visited"))
            }
            val onlyOneOfMerged = merger.mergeWithSubSchemas(
                visitedAnyOf,
                0,
                mutableSetOf("#/components/schemas/Visited"),
                ::resolver,
            )
            assertThat(onlyOneOfMerged.properties.keys).containsExactly("a")

            // All refs visited in both oneOf and anyOf -> picks nothing
            val allVisited = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                oneOf = listOf(Schema<Any>().`$ref`("#/components/schemas/Visited"))
                anyOf = listOf(Schema<Any>().`$ref`("#/components/schemas/Visited"))
            }
            val noneMerged = merger.mergeWithSubSchemas(
                allVisited,
                0,
                mutableSetOf("#/components/schemas/Visited"),
                ::resolver,
            )
            assertThat(noneMerged.properties).isNull()
        }

        @Test
        @DisplayName("memoization respects depth cutoff without stale cross-depth reuse")
        fun memoizationRespectsDepthCutoff() {
            val limitedMerger = SchemaMerger(SchemaMergerOptions(maxMergedSchemaDepth = 3))
            val leaf = ObjectSchema().apply { addProperty("deepLeaf", StringSchema()) }
            val common = ComposedSchema().apply { specVersion = SpecVersion.V30; allOf = listOf(leaf) }
            val deepWrap = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    ComposedSchema().apply {
                        specVersion = SpecVersion.V30
                        allOf = listOf(common)
                    },
                )
            }
            val deepFirst = ComposedSchema().apply { specVersion = SpecVersion.V30; allOf = listOf(deepWrap, common) }
            val mergedDeepFirst = limitedMerger.mergeWithSubSchemas(deepFirst, 0, mutableSetOf(), ::resolver)
            assertThat(mergedDeepFirst.properties?.keys).contains("deepLeaf")

            val flatDeepFirst = limitedMerger.getSchemaFlatCombinations(deepFirst, 0, mutableSetOf(), null, ::resolver)
            assertThat(flatDeepFirst).hasSize(1)
            assertThat(flatDeepFirst[0].properties?.keys).contains("deepLeaf")

            val sameDepthTruncated = ComposedSchema().apply { specVersion = SpecVersion.V30; allOf = listOf(deepWrap, deepWrap) }
            assertThat(limitedMerger.mergeWithSubSchemas(sameDepthTruncated, 0, mutableSetOf(), ::resolver)).isNotNull()
            assertThat(limitedMerger.getSchemaFlatCombinations(sameDepthTruncated, 0, mutableSetOf(), null, ::resolver)).hasSize(1)
        }

        @Test
        @DisplayName("memoization respects visitedRefs context and terminates cleanly on non-ref cycles")
        fun memoizationRespectsVisitedRefsAndNonRefCycles() {
            val refXTarget = ObjectSchema().apply { addProperty("fromX", StringSchema()) }
            val sharedUsingX = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    Schema<Any>().`$ref`("#/components/schemas/RefX"),
                    ObjectSchema().apply { addProperty("fromShared", StringSchema()) },
                )
            }
            val branchWithXVisited = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                allOf = listOf(
                    Schema<Any>().`$ref`("#/components/schemas/RefX"),
                    sharedUsingX,
                )
            }
            val registry = mapOf("#/components/schemas/RefX" to refXTarget)
            val resolve: (Schema<*>) -> Schema<*> = { s -> s.`$ref`?.let { registry[it] } ?: s }
            val withVisited = merger.mergeWithSubSchemas(branchWithXVisited, 0, mutableSetOf(), resolve)
            assertThat(withVisited.properties.keys).containsExactlyInAnyOrder("fromX", "fromShared")

            val inlineCycle = ComposedSchema().apply { specVersion = SpecVersion.V30 }
            val leafProp = ObjectSchema().apply { addProperty("kept", StringSchema()) }
            inlineCycle.allOf = listOf(inlineCycle, leafProp)

            val cycleMerged = merger.mergeWithSubSchemas(inlineCycle, 0, mutableSetOf(), ::resolver)
            assertThat(cycleMerged.properties?.keys).containsExactly("kept")

            val cycleFlat = merger.getSchemaFlatCombinations(inlineCycle, 0, mutableSetOf(), null, ::resolver)
            assertThat(cycleFlat).hasSize(1)
            assertThat(cycleFlat[0].properties?.keys).containsExactly("kept")
        }
    }

    @Nested
    @DisplayName("OAS 3.0 composed format: byte and format: binary preservation")
    inner class ComposedBinaryFormatTests {

        @ParameterizedTest(name = "format={0}")
        @CsvSource("byte", "binary")
        @DisplayName("should preserve string default, example, and const without double-Base64 encoding")
        fun shouldPreserveStringSourceDefaultExampleConst(format: String) {
            val source = StringSchema().apply {
                specVersion = SpecVersion.V30
                this.format = format
                setDefault("AQI=")
                example = "AQI="
                setConst("AQI=")
                allOf = listOf(Schema<Any>().apply { description = "metadata" })
            }

            val merged = merger.mergeWithSubSchemas(source, 0, mutableSetOf(), ::resolver)

            assertThat(merged.type).isEqualTo("string")
            assertThat(merged.format).isEqualTo(format)
            assertThat(merged.default).isEqualTo("AQI=")
            assertThat(merged.example).isEqualTo("AQI=")
            assertThat(merged.const).isEqualTo("AQI=")
            assertThat(ExampleValueNormalizer.normalize(merged.default, merged)).isEqualTo("AQI=")
        }

        @Test
        @DisplayName("should preserve untyped ComposedSchema source with format: byte subschema")
        fun shouldPreserveUntypedComposedSourceWithByteSubschema() {
            val source = ComposedSchema().apply {
                specVersion = SpecVersion.V30
                default = "AQI="
                example = "AQI="
                setConst("AQI=")
                allOf = listOf(
                    StringSchema().apply {
                        specVersion = SpecVersion.V30
                        format = "byte"
                        description = "byte subschema"
                    },
                )
            }

            val merged = merger.mergeWithSubSchemas(source, 0, mutableSetOf(), ::resolver)

            assertThat(merged.type).isEqualTo("string")
            assertThat(merged.format).isEqualTo("byte")
            assertThat(merged.default).isEqualTo("AQI=")
            assertThat(merged.example).isEqualTo("AQI=")
            assertThat(merged.const).isEqualTo("AQI=")
        }

        @Test
        @DisplayName("should preserve array-item and nested composed format: byte defaults without double-Base64 encoding")
        fun shouldPreserveNestedAndArrayItemComposedByteDefault() {
            val itemSchema = StringSchema().apply {
                specVersion = SpecVersion.V30
                format = "byte"
                setDefault("AQI=")
                allOf = listOf(
                    Schema<Any>().apply {
                        specVersion = SpecVersion.V30
                        description = "nested layer"
                        allOf = listOf(Schema<Any>().apply { specVersion = SpecVersion.V30; title = "inner" })
                    },
                )
            }
            val arraySchema = ArraySchema().apply {
                specVersion = SpecVersion.V30
                items = itemSchema
                minItems = 2
                uniqueItems = true
            }

            val generator = SchemaExampleValueGeneratorFactory(merger).create(
                ExampleValueSettings(useSchemaExampleFallback = true),
            )
            val generated = generator.getExampleValue("arrayUniqueByte", arraySchema, OpenAPI())

            assertThat(generated).isEqualTo(listOf("AQI=", "b"))
        }

        @Test
        @DisplayName("should preserve programmatic ByteArraySchema and BinarySchema byte[] values regardless of swaggerParserBinaryAsString sysprop")
        fun shouldPreserveProgrammaticByteArraySchemaValues() {
            val previousProp = System.getProperty("swaggerParserBinaryAsString")
            val generator = SchemaExampleValueGeneratorFactory(merger).create(
                ExampleValueSettings(useSchemaExampleFallback = true),
            )
            try {
                for (sysPropValue in listOf(null, "true")) {
                    if (sysPropValue == null) {
                        System.clearProperty("swaggerParserBinaryAsString")
                    } else {
                        System.setProperty("swaggerParserBinaryAsString", sysPropValue)
                    }

                    val byteSource = ByteArraySchema().apply {
                        specVersion = SpecVersion.V30
                        setDefault(byteArrayOf(1, 2))
                        example = byteArrayOf(1, 2)
                        setConst(byteArrayOf(1, 2))
                        allOf = listOf(Schema<Any>().apply { description = "meta" })
                    }
                    val binarySource = BinarySchema().apply {
                        specVersion = SpecVersion.V30
                        setDefault(byteArrayOf(1, 2))
                        example = byteArrayOf(1, 2)
                        setConst(byteArrayOf(1, 2))
                        allOf = listOf(Schema<Any>().apply { description = "meta" })
                    }

                    for (source in listOf(byteSource, binarySource)) {
                        val merged = merger.mergeWithSubSchemas(source, 0, mutableSetOf(), ::resolver)
                        assertThat(merged.default).isInstanceOf(ByteArray::class.java)
                        assertThat(merged.default as ByteArray).containsExactly(1, 2)
                        assertThat(ExampleValueNormalizer.normalize(merged.default, merged)).isEqualTo("AQI=")
                        assertThat(ExampleValueNormalizer.normalize(merged.example, merged)).isEqualTo("AQI=")
                        assertThat(ExampleValueNormalizer.normalize(merged.const, merged)).isEqualTo("AQI=")
                        assertThat(generator.getExampleValue("binField", source, OpenAPI())).isEqualTo("AQI=")
                    }
                }
            } finally {
                if (previousProp == null) {
                    System.clearProperty("swaggerParserBinaryAsString")
                } else {
                    System.setProperty("swaggerParserBinaryAsString", previousProp)
                }
            }
        }
    }
}
