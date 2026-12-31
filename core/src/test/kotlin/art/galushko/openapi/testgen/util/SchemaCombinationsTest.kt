package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import art.galushko.openapi.testgen.logging.TestLogCapture
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@Feature("SchemaCombinations")
@DisplayName("SchemaCombinations.forNegativeCases")
class SchemaCombinationsTest {
    private val context = createTestContext(createBasicTestCase(), Operation().operationId("op"), OpenAPI())

    @Test
    @DisplayName("should return the schema itself when it has no composition")
    fun shouldPassThroughPlainSchema() {
        val schema = StringSchema().maxLength(5)

        val result = SchemaCombinations.forNegativeCases(schema, context, 1, null, "q").schemas

        assertThat(result).hasSize(1)
        assertThat(result.single()).isSameAs(schema)
    }

    @Test
    @DisplayName("should merge allOf conjuncts into one flat schema")
    fun shouldMergeAllOf() {
        val schema = Schema<Any>().allOf(listOf(StringSchema().minLength(2), StringSchema().maxLength(5)))

        val result = SchemaCombinations.forNegativeCases(schema, context, 1, null, "q").schemas

        assertThat(result).hasSize(1)
        val flat = result.single()
        assertThat(flat.type).isEqualTo("string")
        assertThat(flat.minLength).isEqualTo(2)
        assertThat(flat.maxLength).isEqualTo(5)
    }

    @Test
    @DisplayName("should keep whole-schema constraints and skip multi-branch oneOf constraints, reporting the skip")
    fun shouldSkipUnionBranches() {
        val schema = StringSchema().maxLength(5).oneOf(listOf(StringSchema().minLength(2), StringSchema().minLength(3)))

        val (result, logs) = TestLogCapture.capture {
            SchemaCombinations.forNegativeCases(schema, context, 1, null, "query parameter 'q'").schemas
        }

        assertThat(result).hasSize(1)
        val flat = result.single()
        assertThat(flat.type).isEqualTo("string")
        assertThat(flat.maxLength).isEqualTo(5)
        assertThat(flat.minLength as Int?).isNull()
        assertThat(flat.oneOf).isNull()
        assertThat(logs).contains(
            "Not generated: unsupported composition at query parameter 'q' of operation op. oneOf/anyOf branch constraints are not mutated " +
                "because a value invalid for one branch may be valid for another; only whole-schema constraints are used."
        )
    }

    @Test
    @DisplayName("should skip anyOf branches nested inside an allOf conjunct")
    fun shouldSkipNestedUnionInsideAllOf() {
        val conjunctWithUnion = StringSchema().anyOf(listOf(StringSchema().minLength(1), StringSchema().minLength(2)))
        val schema = Schema<Any>().allOf(listOf(StringSchema().maxLength(9), conjunctWithUnion))

        val result = SchemaCombinations.forNegativeCases(schema, context, 1, null, "body").schemas

        assertThat(result).hasSize(1)
        val flat = result.single()
        assertThat(flat.maxLength).isEqualTo(9)
        assertThat(flat.minLength as Int?).isNull()
        assertThat(flat.anyOf).isNull()
    }
}
