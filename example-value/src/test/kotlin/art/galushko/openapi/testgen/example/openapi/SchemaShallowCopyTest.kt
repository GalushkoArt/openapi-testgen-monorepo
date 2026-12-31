package art.galushko.openapi.testgen.example.openapi

import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.ExternalDocumentation
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.ArbitrarySchema
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.BinarySchema
import io.swagger.v3.oas.models.media.BooleanSchema
import io.swagger.v3.oas.models.media.ByteArraySchema
import io.swagger.v3.oas.models.media.ComposedSchema
import io.swagger.v3.oas.models.media.DateSchema
import io.swagger.v3.oas.models.media.DateTimeLocalSchema
import io.swagger.v3.oas.models.media.DateTimeSchema
import io.swagger.v3.oas.models.media.Discriminator
import io.swagger.v3.oas.models.media.DurationSchema
import io.swagger.v3.oas.models.media.EmailSchema
import io.swagger.v3.oas.models.media.FileSchema
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.JsonSchema
import io.swagger.v3.oas.models.media.MapSchema
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.PasswordSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.media.TimeLocalSchema
import io.swagger.v3.oas.models.media.TimeSchema
import io.swagger.v3.oas.models.media.UUIDSchema
import io.swagger.v3.oas.models.media.XML
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.lang.reflect.Modifier
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.Date
import java.util.stream.Stream

@Epic("Example Value Generation")
@Feature("Schema Shallow Copy")
@DisplayName("SchemaShallowCopy")
class SchemaShallowCopyTest {

    @ParameterizedTest(name = "should preserve exact runtime subclass {0}")
    @MethodSource("allConcreteSchemaSubclasses")
    fun shouldPreserveExactRuntimeSubclass(input: Schema<*>) {
        val copy = SchemaShallowCopy.copy(input)

        assertThat(copy).isNotSameAs(input)
        assertThat(copy.javaClass).isEqualTo(input.javaClass)
        assertThat(copy.type).isEqualTo(input.type)
        assertThat(copy.format).isEqualTo(input.format)
        assertThat(copy.specVersion).isEqualTo(input.specVersion)
    }

    @Test
    @DisplayName("should fall back to base Schema for unknown custom subclass")
    fun shouldFallbackForUnknownCustomSubclass() {
        val custom = object : Schema<Any>() {}
        custom.title = "custom"
        custom.type = "string"

        val copy = SchemaShallowCopy.copy(custom)

        assertThat(copy.javaClass).isEqualTo(Schema::class.java)
        assertThat(copy.title).isEqualTo("custom")
        assertThat(copy.type).isEqualTo("string")
    }

    @Test
    @DisplayName("should copy every non-static declared field on Schema and verify subclasses declare no extra fields")
    fun shouldCopyAllDeclaredNonStaticFieldsOnSchema() {
        for (subclass in ALL_CONCRETE_SUBCLASS_TYPES) {
            val extraFields = subclass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
            assertThat(extraFields)
                .withFailMessage("Subclass ${subclass.simpleName} declared unexpected non-static fields: $extraFields")
                .isEmpty()
        }

        val input = buildFullyPopulatedSchema()
        val copy = SchemaShallowCopy.copy(input)

        val nonStaticFields = Schema::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) }
            .sortedBy { it.name }
        assertThat(nonStaticFields).isNotEmpty()

        val defaultSchema = Schema<Any>()
        for (field in nonStaticFields) {
            field.isAccessible = true
            val originalValue = field.get(input)
            val defaultValue = field.get(defaultSchema)
            assertThat(originalValue)
                .withFailMessage("Test setup must populate field '${field.name}' to a non-default value")
                .isNotEqualTo(defaultValue)
            val copiedValue = field.get(copy)
            assertThat(copiedValue)
                .withFailMessage("Field '${field.name}' was not faithfully copied")
                .isEqualTo(originalValue)
        }

        // Child Schema references stay shared so DAGs remain O(V)
        assertThat(copy.not).isSameAs(input.not)
        assertThat(copy.items).isSameAs(input.items)
        assertThat(copy.additionalProperties).isSameAs(input.additionalProperties)
        assertThat(copy.properties["p1"]).isSameAs(input.properties["p1"])
        assertThat(copy.allOf[0]).isSameAs(input.allOf[0])

        assertShallowCollectionIndependence(input, copy)
    }

    private fun assertShallowCollectionIndependence(input: Schema<Any>, copy: Schema<*>) {
        copy.properties["added"] = StringSchema()
        copy.required.add("added")
        copy.types.add("number")
        @Suppress("UNCHECKED_CAST")
        (copy as Schema<Any?>).enum.add("added")
        copy.examples.add("added")
        copy.extensions["x-added"] = true
        copy.dependentSchemas["added"] = StringSchema()
        copy.patternProperties["^z"] = StringSchema()
        copy.prefixItems.add(StringSchema())
        copy.allOf.add(StringSchema())
        copy.anyOf.add(StringSchema())
        copy.oneOf.add(StringSchema())
        copy.jsonSchema["added"] = 1
        (copy.dependentRequired["dep"] as MutableList<String>).add("mutated")

        assertThat(input.properties).doesNotContainKey("added")
        assertThat(input.required).doesNotContain("added")
        assertThat(input.types).doesNotContain("number")
        assertThat(input.enum).doesNotContain("added")
        assertThat(input.examples).doesNotContain("added")
        assertThat(input.extensions).doesNotContainKey("x-added")
        assertThat(input.dependentSchemas).doesNotContainKey("added")
        assertThat(input.patternProperties).doesNotContainKey("^z")
        assertThat(input.prefixItems).hasSize(1)
        assertThat(input.allOf).hasSize(1)
        assertThat(input.anyOf).hasSize(1)
        assertThat(input.oneOf).hasSize(1)
        assertThat(input.jsonSchema).doesNotContainKey("added")
        assertThat(input.dependentRequired["dep"]).containsExactly("d1", "d2")
    }

    @Test
    @DisplayName("should copy JsonSchema string example/default/const before setting coercing types")
    fun shouldNotCoerceJsonSchemaValuesWhenCopying() {
        val boolTyped = JsonSchema().apply {
            example = "true"
            default = "false"
            setConst("true")
            types = linkedSetOf("boolean")
        }
        val numTyped = JsonSchema().apply {
            example = "42"
            default = "99"
            setConst("7")
            types = linkedSetOf("number")
        }
        val emptyTyped = JsonSchema().apply {
            example = "raw"
            types = linkedSetOf()
        }

        val boolCopy = SchemaShallowCopy.copy(boolTyped)
        val numCopy = SchemaShallowCopy.copy(numTyped)
        val emptyCopy = SchemaShallowCopy.copy(emptyTyped)

        assertThat(boolCopy).isInstanceOf(JsonSchema::class.java)
        assertThat(boolCopy.example).isEqualTo("true")
        assertThat(boolCopy.default).isEqualTo("false")
        assertThat(boolCopy.const).isEqualTo("true")
        assertThat(boolCopy.types).containsExactly("boolean")

        assertThat(numCopy.example).isEqualTo("42")
        assertThat(numCopy.default).isEqualTo("99")
        assertThat(numCopy.const).isEqualTo("7")
        assertThat(numCopy.types).containsExactly("number")

        assertThat(emptyCopy.example).isEqualTo("raw")
        assertThat(emptyCopy.types).isEmpty()
    }

    @Test
    @DisplayName("should unconditionally override subclass constructor defaults for specVersion, type, format, and types")
    fun shouldOverrideSubclassConstructorDefaults() {
        val arraySchema = ArraySchema().apply {
            specVersion = SpecVersion.V31
            type = null
            format = null
        }
        val dateSchema = DateSchema().apply {
            specVersion = null
            type = null
            format = null
        }
        val jsonSchema = JsonSchema().apply {
            specVersion = SpecVersion.V30
        }

        val arrayCopy = SchemaShallowCopy.copy(arraySchema)
        val dateCopy = SchemaShallowCopy.copy(dateSchema)
        val jsonCopy = SchemaShallowCopy.copy(jsonSchema)

        assertThat(arrayCopy.specVersion).isEqualTo(SpecVersion.V31)
        assertThat(arrayCopy.type).isNull()
        assertThat(dateCopy.specVersion).isNull()
        assertThat(dateCopy.type).isNull()
        assertThat(dateCopy.format).isNull()
        assertThat(jsonCopy.specVersion).isEqualTo(SpecVersion.V30)
    }

    @Test
    @DisplayName("should preserve exampleSetFlag and defaultSetFlag across all flag/value combinations")
    fun shouldPreserveExampleAndDefaultFlagsAccurately() {
        val unset = StringSchema()
        val explicitNulls = StringSchema().apply {
            example = null
            setDefault(null)
        }
        val explicitValues = StringSchema().apply {
            example = "ex"
            setDefault("def")
        }
        val clearedFlags = StringSchema().apply {
            example = "ex"
            setDefault("def")
            exampleSetFlag = false
            defaultSetFlag = false
        }

        val unsetCopy = SchemaShallowCopy.copy(unset)
        val explicitNullsCopy = SchemaShallowCopy.copy(explicitNulls)
        val explicitValuesCopy = SchemaShallowCopy.copy(explicitValues)
        val clearedFlagsCopy = SchemaShallowCopy.copy(clearedFlags)

        assertThat(unsetCopy.example).isNull()
        assertThat(unsetCopy.exampleSetFlag).isFalse()
        assertThat(unsetCopy.default).isNull()
        assertThat(unsetCopy.defaultSetFlag).isFalse()

        assertThat(explicitNullsCopy.example).isNull()
        assertThat(explicitNullsCopy.exampleSetFlag).isTrue()
        assertThat(explicitNullsCopy.default).isNull()
        assertThat(explicitNullsCopy.defaultSetFlag).isTrue()

        assertThat(explicitValuesCopy.example).isEqualTo("ex")
        assertThat(explicitValuesCopy.exampleSetFlag).isTrue()
        assertThat(explicitValuesCopy.default).isEqualTo("def")
        assertThat(explicitValuesCopy.defaultSetFlag).isTrue()

        assertThat(clearedFlagsCopy.example).isEqualTo("ex")
        assertThat(clearedFlagsCopy.exampleSetFlag).isFalse()
        assertThat(clearedFlagsCopy.default).isEqualTo("def")
        assertThat(clearedFlagsCopy.defaultSetFlag).isFalse()
    }

    @Test
    @DisplayName("should preserve required names absent from properties and retain exact ordering")
    fun shouldPreserveRequiredNamesAndOrder() {
        val input = ObjectSchema().apply {
            addProperty("existing", StringSchema())
        }
        SchemaShallowCopy.setRequiredPreservingOrder(input, listOf("zeta", "existing", "alpha"))

        val copy = SchemaShallowCopy.copy(input)

        assertThat(copy.required).containsExactly("zeta", "existing", "alpha")

        val emptyReq = ObjectSchema()
        SchemaShallowCopy.setRequiredPreservingOrder(emptyReq, emptyList())
        val emptyReqCopy = SchemaShallowCopy.copy(emptyReq)
        assertThat(emptyReqCopy.required).isNotNull().isEmpty()

        val nullReq = ObjectSchema()
        val nullReqCopy = SchemaShallowCopy.copy(nullReq)
        assertThat(nullReqCopy.required).isNull()
    }

    @Test
    @DisplayName("should preserve raw ref verbatim without rewriting bare names")
    fun shouldPreserveRawRefVerbatim() {
        val bareRef = Schema<Any>().`raw$ref`("BareModel")
        val fullRef = Schema<Any>().`$ref`("#/components/schemas/FullModel")
        val nullRef = Schema<Any>()

        assertThat(SchemaShallowCopy.copy(bareRef).`$ref`).isEqualTo("BareModel")
        assertThat(SchemaShallowCopy.copy(fullRef).`$ref`).isEqualTo("#/components/schemas/FullModel")
        assertThat(SchemaShallowCopy.copy(nullRef).`$ref`).isNull()
    }

    @Test
    @DisplayName("should preserve temporal, binary, and additionalProperties values across all 4 states")
    fun shouldPreserveTemporalBinaryAndAdditionalProperties() {
        val dateExample = Date(1_703_462_400_000L)
        val dateTimeExample = OffsetDateTime.parse("2024-06-15T10:30:00+02:00")
        val rawBytes = byteArrayOf(1, 2, 3)

        val dateCopy = SchemaShallowCopy.copy(DateSchema().apply { example = dateExample })
        val dateTimeCopy = SchemaShallowCopy.copy(DateTimeSchema().apply { example = dateTimeExample })
        val byteCopy = SchemaShallowCopy.copy(ByteArraySchema().apply { example = rawBytes })

        assertThat(dateCopy.example).isEqualTo(dateExample)
        assertThat(dateTimeCopy.example).isEqualTo(dateTimeExample)
        assertThat(byteCopy.example).isSameAs(rawBytes)

        val apSchema = StringSchema().minLength(2)
        val apNull = SchemaShallowCopy.copy(ObjectSchema())
        val apTrue = SchemaShallowCopy.copy(ObjectSchema().apply { additionalProperties = true })
        val apFalse = SchemaShallowCopy.copy(ObjectSchema().apply { additionalProperties = false })
        val apSub = SchemaShallowCopy.copy(ObjectSchema().apply { additionalProperties = apSchema })

        assertThat(apNull.additionalProperties).isNull()
        assertThat(apTrue.additionalProperties).isEqualTo(true)
        assertThat(apFalse.additionalProperties).isEqualTo(false)
        assertThat(apSub.additionalProperties).isSameAs(apSchema)

        // DependentRequired with null value entry
        val depWithNull = ObjectSchema().apply {
            val map = LinkedHashMap<String, List<String>?>()
            map["a"] = listOf("b")
            map["emptyVal"] = null
            @Suppress("UNCHECKED_CAST")
            dependentRequired = map as Map<String, List<String>>
        }
        val depCopy = SchemaShallowCopy.copy(depWithNull)
        assertThat(depCopy.dependentRequired["a"]).containsExactly("b")
        assertThat(depCopy.dependentRequired).containsKey("emptyVal")
        assertThat(depCopy.dependentRequired["emptyVal"]).isNull()
    }

    private fun buildFullyPopulatedSchema(): Schema<Any> {
        val childSchema = StringSchema().minLength(1)
        return Schema<Any>().apply {
            populateIdentityAndConstraints(this, childSchema)
            populateOas31AndCollectionFields(this, childSchema)
        }
    }

    private fun populateIdentityAndConstraints(schema: Schema<Any>, childSchema: Schema<*>) {
        schema.specVersion = SpecVersion.V31
        schema.name = "FullSchema"
        schema.title = "Full Title"
        schema.multipleOf = BigDecimal("2.5")
        schema.maximum = BigDecimal("100")
        schema.exclusiveMaximum = true
        schema.exclusiveMaximumValue = BigDecimal("99.5")
        schema.minimum = BigDecimal("1")
        schema.exclusiveMinimum = true
        schema.exclusiveMinimumValue = BigDecimal("1.5")
        schema.maxLength = 50
        schema.minLength = 2
        schema.pattern = "^[a-z]+$"
        schema.maxItems = 10
        schema.minItems = 1
        schema.uniqueItems = true
        schema.maxProperties = 20
        schema.minProperties = 2
        schema.type = "object"
        schema.types = linkedSetOf("object", "null")
        schema.not = childSchema
        schema.properties = linkedMapOf("p1" to childSchema)
        SchemaShallowCopy.setRequiredPreservingOrder(schema, listOf("z", "p1"))
        schema.additionalProperties = childSchema
        schema.description = "Full description"
        schema.format = "custom-format"
        schema.`raw$ref`("RawRef")
        schema.nullable = true
        schema.readOnly = true
        schema.writeOnly = true
        schema.example = "example-val"
        schema.default = "default-val"
        schema.setConst("const-val")
        schema.externalDocs = ExternalDocumentation().description("docs").url("https://example.com")
        schema.deprecated = true
        schema.xml = XML().name("item").namespace("urn:test").prefix("t").attribute(true).wrapped(true)
        schema.extensions = linkedMapOf("x-flag" to true)
        schema.enum = mutableListOf("enum1", "enum2")
        schema.discriminator = Discriminator().propertyName("kind").mapping(linkedMapOf("a" to "#/components/schemas/A"))
    }

    private fun populateOas31AndCollectionFields(schema: Schema<Any>, childSchema: Schema<*>) {
        schema.prefixItems = mutableListOf(childSchema)
        schema.allOf = mutableListOf(childSchema)
        schema.anyOf = mutableListOf(childSchema)
        schema.oneOf = mutableListOf(childSchema)
        schema.items = childSchema
        schema.patternProperties = linkedMapOf("^x-" to childSchema)
        schema.contains = childSchema
        schema.`$id` = "https://example.com/schema"
        schema.`$schema` = "https://json-schema.org/draft/2020-12/schema"
        schema.`$anchor` = "root"
        schema.`$vocabulary` = "https://example.com/vocab"
        schema.`$dynamicAnchor` = "dyn"
        schema.`$dynamicRef` = "#dyn"
        schema.contentEncoding = "base64"
        schema.contentMediaType = "application/json"
        schema.contentSchema = childSchema
        schema.propertyNames = childSchema
        schema.unevaluatedProperties = childSchema
        schema.maxContains = 5
        schema.minContains = 1
        schema.additionalItems = childSchema
        schema.unevaluatedItems = childSchema
        schema.`if` = childSchema
        schema.`else` = childSchema
        schema.then = childSchema
        schema.dependentSchemas = linkedMapOf("p1" to childSchema)
        schema.dependentRequired = linkedMapOf("dep" to mutableListOf("d1", "d2"))
        schema.`$comment` = "schema comment"
        schema.examples = mutableListOf("ex1", "ex2")
        schema.booleanSchemaValue = true
        schema.jsonSchema = linkedMapOf("custom" to "val")
        schema.jsonSchemaImpl = "impl-marker"
        schema.exampleSetFlag = true
        schema.defaultSetFlag = true
    }

    companion object {
        private val ALL_CONCRETE_SUBCLASS_TYPES: List<Class<out Schema<*>>> = listOf(
            ArbitrarySchema::class.java,
            ArraySchema::class.java,
            BinarySchema::class.java,
            BooleanSchema::class.java,
            ByteArraySchema::class.java,
            ComposedSchema::class.java,
            DateSchema::class.java,
            DateTimeLocalSchema::class.java,
            DateTimeSchema::class.java,
            DurationSchema::class.java,
            EmailSchema::class.java,
            FileSchema::class.java,
            IntegerSchema::class.java,
            JsonSchema::class.java,
            MapSchema::class.java,
            NumberSchema::class.java,
            ObjectSchema::class.java,
            PasswordSchema::class.java,
            StringSchema::class.java,
            TimeLocalSchema::class.java,
            TimeSchema::class.java,
            UUIDSchema::class.java,
        )

        @JvmStatic
        fun allConcreteSchemaSubclasses(): Stream<Schema<*>> = Stream.of(
            Schema<Any>(),
            ArbitrarySchema(),
            ArraySchema(),
            BinarySchema(),
            BooleanSchema(),
            ByteArraySchema(),
            ComposedSchema(),
            DateSchema(),
            DateTimeLocalSchema(),
            DateTimeSchema(),
            DurationSchema(),
            EmailSchema(),
            FileSchema(),
            IntegerSchema(),
            JsonSchema(),
            MapSchema(),
            NumberSchema(),
            ObjectSchema(),
            PasswordSchema(),
            StringSchema(),
            TimeLocalSchema(),
            TimeSchema(),
            UUIDSchema(),
        )
    }
}
